import json
from datetime import date, timedelta

import pytest

from factories import NOW, FakeResponse, make_study, make_summary
from gymsci import __main__ as cli
from gymsci import pipeline
from gymsci.db import Store
from gymsci.gemini import GeminiError, QuotaExhausted
from gymsci.http import HttpError

TEXT = "Seated leg curl training increases hamstring hypertrophy compared with prone leg curl."


def raw(n, **overrides):
    record = {"id": str(n), "source": "MED", "pmid": str(n), "doi": f"10.1/{n}",
              "title": f"Leg curl hamstring trial {n}", "abstractText": TEXT,
              "firstPublicationDate": f"2025-01-{(n % 27) + 1:02d}", "language": "eng",
              "pubTypeList": {"pubType": ["Randomized Controlled Trial"]}}
    record.update(overrides)
    return record


class FakeApi:
    """Europe PMC devuelve `records` en la consulta de entrenamiento de 2025."""

    def __init__(self, records, fail_year=None, openalex=None, empty_years=(), empty_daily=False):
        self.empty_years = empty_years
        self.empty_daily = empty_daily
        self.records = records
        self.fail_year = fail_year
        self.openalex = openalex or FakeResponse(payload={"results": []})
        self.queries = []

    def request(self, method, url, **kwargs):
        if "openalex" in url:
            return self.openalex
        query = kwargs["params"]["query"]
        self.queries.append(query)
        if self.fail_year and f"FIRST_PDATE:[{self.fail_year}-" in query:
            return FakeResponse(400)
        wanted = ("FIRST_PDATE:[2025-01-01" in query and "FIRST_IDATE" not in query
                  and "creatine" not in query)
        if wanted:
            results = self.records
        elif any(f"[{y}" in query for y in self.empty_years) or (
                self.empty_daily and "FIRST_IDATE" in query):
            results = []
        else:  # resultado real pero ajeno, que el filtro descarta
            results = [raw(999, title="Strength training in mice")]
        return FakeResponse(payload={"hitCount": len(results), "resultList": {"result": results}})


class FakeGemini:
    model = "modelo-de-prueba"

    def __init__(self, max_calls=1000, fail=()):
        self.max_calls = max_calls
        self.fail = fail  # números de llamada que fallan
        self.calls = 0
        self.kinds = []

    def generate_json(self, prompt, schema):
        if self.calls >= self.max_calls:
            raise QuotaExhausted("fin")
        self.calls += 1
        if self.fail == "all" or self.calls in self.fail:
            raise GeminiError("x")
        if "verdict" in schema["properties"]:
            self.kinds.append("compare")
            return {"verdict": "confirma", "explanation": "Coinciden."}
        self.kinds.append("summary")
        return {"in_scope": True, "title_es": "T", "one_line": "C", "why": "P", "limitations": [],
                "categories": ["isquiotibiales"], "design": "rct", "participants": 20,
                "duration_weeks": 8, "included_studies": None}


@pytest.fixture
def store(tmp_path):
    s = Store(tmp_path / "state.db")
    yield s
    s.close()


def run(store, api, tmp_path, now=NOW, openalex_key="K", gemini=None):
    return pipeline.run(store, api, tmp_path / "site", now, openalex_key, gemini)


def manifest(tmp_path):
    return json.loads((tmp_path / "site" / "manifest.json").read_text(encoding="utf-8"))


def test_full_run_publishes(store, tmp_path):
    report = run(store, FakeApi([raw(1), raw(2)]), tmp_path, gemini=FakeGemini())
    assert (report.new, report.enriched, report.summarized, report.compared, report.version) == (
        2, 2, 2, 1, 1)
    assert manifest(tmp_path)["snapshot"]["count"] == 2


def test_excluded_and_unreadable_records_are_not_stored(store, tmp_path):
    api = FakeApi([raw(1), raw(2, title="Strength training in mice"), {"id": "3"}])
    assert run(store, api, tmp_path).new == 1
    assert [s.id for s in store.studies()] == ["doi:10.1/1"]


def test_backfill_not_repeated(store, tmp_path):
    api = FakeApi([raw(1)])
    run(store, api, tmp_path)
    backfill = [q for q in api.queries if "FIRST_IDATE" not in q]
    assert len(backfill) == 12 * 2  # 2015 a 2026
    api.queries.clear()
    assert run(store, api, tmp_path, now=NOW + timedelta(days=1)).new == 0
    assert all("FIRST_IDATE" in q for q in api.queries)
    # Se solapan 7 días con la ejecución anterior.
    assert "FIRST_IDATE:[2026-11-24 TO 2026-12-02]" in api.queries[0]


def test_first_daily_window_is_30_days(store, tmp_path):
    api = FakeApi([raw(1)])
    run(store, api, tmp_path)
    assert any("FIRST_IDATE:[2026-11-01 TO 2026-12-01]" in q for q in api.queries)


def test_failed_year_is_retried_next_run(store, tmp_path):
    with pytest.raises(HttpError):
        run(store, FakeApi([raw(1)], fail_year=2020), tmp_path)
    api = FakeApi([raw(1)])
    run(store, api, tmp_path)
    years = {q.split("FIRST_PDATE:[")[1][:4] for q in api.queries if "FIRST_IDATE" not in q}
    assert years == {"2015", "2016", "2017", "2018", "2019", "2020"}


def test_search_failure_raises_and_writes_nothing(store, tmp_path):
    with pytest.raises(HttpError):
        run(store, FakeApi([raw(1)], fail_year=2026), tmp_path)
    assert not (tmp_path / "site").exists()
    assert store.get_meta("last_ingest") is None


def test_year_without_results_is_not_marked_done(store, tmp_path):
    report = run(store, FakeApi([raw(1)], empty_years=(2018,)), tmp_path)
    assert 2018 not in json.loads(store.get_meta("backfill_years"))
    assert any("2018" in w for w in report.warnings)
    api = FakeApi([raw(1)])
    run(store, api, tmp_path)
    assert {q.split("FIRST_PDATE:[")[1][:4] for q in api.queries if "FIRST_IDATE" not in q} == {"2018"}


def test_empty_daily_search_fails_the_run(store, tmp_path):
    with pytest.raises(HttpError):
        run(store, FakeApi([raw(1)], empty_daily=True), tmp_path)
    assert not (tmp_path / "site").exists() and store.get_meta("last_ingest") is None


@pytest.mark.parametrize("broken", [
    {"citedByCount": "muchas"}, {"meshHeadingList": {"meshHeading": ["texto"]}},
    {"pubTypeList": {"pubType": [None]}}])
def test_one_malformed_record_is_skipped(store, tmp_path, broken):
    report = run(store, FakeApi([raw(1, **broken), raw(2)]), tmp_path)
    assert report.new == 1 and any("ilegibles" in w for w in report.warnings)


def test_all_records_malformed_fails_the_run(store, tmp_path):
    api = FakeApi([raw(n, citedByCount="muchas") for n in range(1, 13)])
    with pytest.raises(HttpError):
        run(store, api, tmp_path)


def test_ai_stops_when_time_budget_is_spent_and_publishes(store, tmp_path):
    clock = [0.0]

    class SlowGemini(FakeGemini):
        def generate_json(self, prompt, schema):
            clock[0] += 40 * 60
            return super().generate_json(prompt, schema)

    gemini = SlowGemini()
    report = pipeline.run(store, FakeApi([raw(n) for n in range(1, 10)]), tmp_path / "site", NOW,
                          "K", gemini, clock=lambda: clock[0])
    # Presupuesto de 100 minutos: caben llamadas que empiezan en 0, 40 y 80.
    assert gemini.calls == 3 and report.summarized == 3 and report.version == 1


def test_openalex_failure_still_publishes(store, tmp_path):
    report = run(store, FakeApi([raw(1)], openalex=FakeResponse(401)), tmp_path)
    assert report.enriched == 0 and report.version == 1 and report.warnings
    assert store.get("doi:10.1/1").enriched_at is None


def test_without_openalex_key(store, tmp_path):
    assert run(store, FakeApi([raw(1)]), tmp_path, openalex_key=None).enriched == 0


def test_quota_still_publishes_and_keeps_progress(store, tmp_path):
    api = FakeApi([raw(n) for n in range(1, 5)])
    report = run(store, api, tmp_path, gemini=FakeGemini(max_calls=2))
    assert report.summarized == 2 and manifest(tmp_path)["snapshot"]["count"] == 4
    assert sum(s.summary is not None for s in store.studies()) == 2


def test_bad_summary_does_not_stop_others(store, tmp_path):
    api = FakeApi([raw(n) for n in range(1, 4)])
    report = run(store, api, tmp_path, gemini=FakeGemini(fail=(1,)))
    assert report.summarized == 2
    assert sorted(s.summary_attempts for s in store.studies()) == [0, 0, 1]


def test_broken_ai_stops_without_burning_attempts(store, tmp_path):
    gemini = FakeGemini(fail="all")
    report = run(store, FakeApi([raw(n) for n in range(1, 10)]), tmp_path, gemini=gemini)
    assert gemini.calls == 5 and report.warnings and report.version == 1
    assert all(s.summary_attempts == 0 for s in store.studies())


def test_failure_streak_after_a_success_keeps_attempts(store, tmp_path):
    gemini = FakeGemini(fail=(2, 3, 4, 5, 6))
    run(store, FakeApi([raw(n) for n in range(1, 10)]), tmp_path, gemini=gemini)
    assert gemini.calls == 6
    assert sum(s.summary_attempts for s in store.studies()) >= 4


def test_interleaves_comparisons(store, tmp_path):
    for n, day in ((90, date(2020, 1, 1)), (91, date(2021, 1, 1)), (92, date(2022, 1, 1))):
        store.save(make_study(id=f"s{n}", doi=None, title=f"Leg curl hamstring {n}", abstract=TEXT,
                              categories=["isquiotibiales"], published=day, summary=make_summary()))
    gemini = FakeGemini(max_calls=10)
    report = run(store, FakeApi([raw(n) for n in range(1, 13)]), tmp_path, gemini=gemini)
    assert gemini.kinds == ["summary"] * 4 + ["compare"] + ["summary"] * 4 + ["compare"]
    assert (report.summarized, report.compared, len(store.evidence())) == (8, 2, 2)


def test_comparisons_continue_when_summaries_run_out(store, tmp_path):
    report = run(store, FakeApi([raw(n) for n in range(1, 4)]), tmp_path, gemini=FakeGemini())
    assert (report.summarized, report.compared) == (3, 3)


def test_without_gemini_key_publishes(store, tmp_path):
    report = run(store, FakeApi([raw(1)]), tmp_path)
    assert (report.summarized, report.compared, report.version) == (0, 0, 1)


def test_cli_exit_code_on_failure(tmp_path, monkeypatch, capsys):
    def boom(*args, **kwargs):
        raise HttpError(500)

    monkeypatch.setattr(pipeline, "run", boom)
    monkeypatch.setenv("GEMINI_API_KEY", "CLAVE-SECRETA")
    code = cli.main(["run", "--state", str(tmp_path / "s.db"), "--out", str(tmp_path / "site")])
    output = capsys.readouterr()
    assert code == 1 and "CLAVE-SECRETA" not in output.out + output.err


@pytest.mark.parametrize("env,expected", [
    ({}, (None, None)),
    ({"OPENALEX_API_KEY": "", "GEMINI_API_KEY": ""}, (None, None)),
    ({"OPENALEX_API_KEY": "o", "GEMINI_API_KEY": "g", "GEMINI_MODEL": "",
      "GEMINI_MAX_CALLS": ""}, ("o", "gemini-3.8-flash")),
    ({"GEMINI_API_KEY": "g", "GEMINI_MODEL": "otro", "GEMINI_MAX_CALLS": "7"}, (None, "otro")),
])
def test_cli_reads_environment(tmp_path, monkeypatch, env, expected):
    seen = {}

    def fake(store, session, out_dir, now, openalex_key, gemini):
        seen["values"] = (openalex_key, gemini.model if gemini else None)
        return pipeline.RunReport()

    monkeypatch.setattr(pipeline, "run", fake)
    for name in ("OPENALEX_API_KEY", "GEMINI_API_KEY", "GEMINI_MODEL", "GEMINI_MAX_CALLS"):
        monkeypatch.delenv(name, raising=False)
    for name, value in env.items():
        monkeypatch.setenv(name, value)
    assert cli.main(["run", "--state", str(tmp_path / "s.db"), "--out", str(tmp_path / "o")]) == 0
    assert seen["values"] == expected


def test_refilter_excludes_off_topic_and_trims_muscles(store):
    off = make_study(id="doi:off", title="Exercise for primary dysmenorrhea")
    wide = make_study(id="doi:wide", title="Body composition review")
    wide.categories = ["pecho", "espalda", "hombros", "biceps", "proteina"]
    for s in (off, wide):
        store.save(s)
    pipeline._refilter(store)
    kept = {s.id: s for s in store.studies()}
    assert "doi:off" not in kept
    assert kept["doi:wide"].categories == ["proteina"]
