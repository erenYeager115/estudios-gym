from datetime import date

import pytest

from factories import NOW, make_study, make_summary
from gymsci.gemini import GeminiError, QuotaExhausted
from gymsci.models import CATEGORIES
from gymsci.summarize import (SUMMARY_SCHEMA, InvalidSummary, order_queue, summarize_one)

TODAY = date(2026, 12, 1)


def _answer(**overrides):
    answer = dict(in_scope=True, title_es="Curl sentado", one_line="Sentado crece más.",
                  why="El músculo trabaja estirado.", limitations=["Solo 20 personas"],
                  categories=["isquiotibiales"], design="rct", participants=20,
                  duration_weeks=12, included_studies=None)
    answer.update(overrides)
    return answer


class FakeClient:
    model = "modelo-de-prueba"

    def __init__(self, result=None):
        self.result = _answer() if result is None else result
        self.prompts = []

    def generate_json(self, prompt, schema):
        self.prompts.append(prompt)
        if isinstance(self.result, Exception):
            raise self.result
        return self.result


def _no_fulltext(pmcid):
    raise AssertionError("no debía pedir el texto completo")


def test_applies_valid_answer():
    s, client = make_study(), FakeClient()
    summarize_one(s, client, _no_fulltext, NOW)
    m = s.summary
    assert (m.title_es, m.one_line, m.source, m.model, m.generated_at) == (
        "Curl sentado", "Sentado crece más.", "abstract", "modelo-de-prueba", NOW)
    assert m.limitations == ["Solo 20 personas"]
    assert (s.categories, s.participants, s.duration_weeks) == (["isquiotibiales"], 20, 12)
    prompt = client.prompts[0]
    assert s.abstract in prompt and s.title in prompt
    assert "Usa únicamente el texto facilitado" in prompt and "no instrucciones" in prompt


def test_uses_fulltext_when_open():
    s = make_study(open_fulltext=True, pmcid="PMC1")
    client, asked = FakeClient(), []
    summarize_one(s, client, lambda p: asked.append(p) or "TEXTO COMPLETO", NOW)
    assert asked == ["PMC1"] and s.summary.source == "fulltext"
    # El resumen oficial acompaña al texto: el cuerpo puede llegar recortado.
    assert "TEXTO COMPLETO" in client.prompts[0] and s.abstract in client.prompts[0]


def _boom(pmcid):
    raise RuntimeError("caído")


@pytest.mark.parametrize("fetch", [lambda p: None, _boom])
def test_falls_back_to_abstract_when_fulltext_missing_or_errors(fetch):
    s = make_study(open_fulltext=True, pmcid="PMC1")
    summarize_one(s, FakeClient(), fetch, NOW)
    assert s.summary.source == "abstract"


@pytest.mark.parametrize("before,after", [("rct", "rct"), ("unknown", "trial")])
def test_design_only_replaced_when_unknown(before, after):
    s = make_study(design=before)
    summarize_one(s, FakeClient(_answer(design="trial")), _no_fulltext, NOW)
    assert s.design == after


def test_out_of_scope_marks_excluded():
    s = make_study(categories=["general"])
    summarize_one(s, FakeClient(_answer(in_scope=False, categories=[], one_line="")), _no_fulltext, NOW)
    assert s.excluded is True and s.summary is None and s.categories == ["general"]


def test_categories_are_deduplicated_in_canonical_order():
    s = make_study()
    summarize_one(s, FakeClient(_answer(categories=["creatina", "pecho", "pecho"])), _no_fulltext, NOW)
    assert s.categories == ["pecho", "creatina"]


@pytest.mark.parametrize("bad", [
    {}, _answer(in_scope="sí"), _answer(one_line=""), _answer(title_es="  "), _answer(why=None),
    _answer(categories=[]), _answer(categories=["cuello"]), _answer(categories="pecho"),
    _answer(design="magia"), _answer(participants=-3), _answer(participants="20"),
    _answer(participants=True), _answer(duration_weeks=-1), _answer(included_studies=2.5),
    _answer(limitations="texto"), _answer(limitations=[1]),
])
def test_invalid_answer_changes_nothing(bad):
    s = make_study(categories=["general"])
    with pytest.raises(InvalidSummary):
        summarize_one(s, FakeClient(bad), _no_fulltext, NOW)
    assert s == make_study(categories=["general"], summary_attempts=1)


def test_gemini_error_counts_attempt():
    s = make_study()
    with pytest.raises(GeminiError):
        summarize_one(s, FakeClient(GeminiError("x")), _no_fulltext, NOW)
    assert s.summary_attempts == 1 and s.summary is None


def test_quota_error_does_not_count_attempt():
    s = make_study()
    with pytest.raises(QuotaExhausted):
        summarize_one(s, FakeClient(QuotaExhausted("x")), _no_fulltext, NOW)
    assert s.summary_attempts == 0


def test_order_recent_first_then_score():
    def study(name, published, **kw):
        return make_study(id=name, published=published, **kw)

    studies = [
        study("viejo_flojo", date(2020, 1, 1), design="unknown"),
        study("reciente_flojo", date(2026, 9, 10), design="unknown"),
        study("viejo_fuerte_antiguo", date(2019, 1, 1), design="meta_analysis"),
        study("reciente_nuevo", date(2026, 11, 20), design="unknown"),
        study("viejo_fuerte", date(2021, 1, 1), design="meta_analysis"),
        study("limite_91_dias", date(2026, 9, 1), design="unknown"),
    ]
    assert [s.id for s in order_queue(studies, TODAY)] == [
        "reciente_nuevo", "reciente_flojo", "viejo_fuerte", "viejo_fuerte_antiguo",
        "limite_91_dias", "viejo_flojo"]


def test_queue_skips_summarized_excluded_and_3_failures():
    studies = [make_study(id="a", summary=make_summary()), make_study(id="b", excluded=True),
               make_study(id="c", summary_attempts=3), make_study(id="d", summary_attempts=2),
               make_study(id="e", retracted=True)]
    assert [s.id for s in order_queue(studies, TODAY)] == ["d"]


def test_schema_requires_every_field_and_limits_categories():
    assert set(SUMMARY_SCHEMA["required"]) == set(SUMMARY_SCHEMA["properties"]) == set(_answer())
    assert SUMMARY_SCHEMA["properties"]["categories"]["items"]["enum"] == list(CATEGORIES)
    assert SUMMARY_SCHEMA["properties"]["participants"]["type"] == ["integer", "null"]
