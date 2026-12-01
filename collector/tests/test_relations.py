from datetime import date

import pytest

from factories import NOW, make_study, make_summary
from gymsci.gemini import GeminiError
from gymsci.models import Evidence, Score
from gymsci.relations import candidate_pairs, compare_pair, compute_similar, is_highlight


def study(name, text, categories, year=2022, **kw):
    return make_study(id=name, title=text, abstract=text, categories=categories,
                      published=date(year, 1, 1), **kw)


HAM = "seated leg curl training increases hamstring hypertrophy compared with prone leg curl"
HAM2 = "prone versus seated leg curl and hamstring muscle hypertrophy after training"
CREA = "creatine supplementation improves bench press strength in trained lifters"


def corpus(**kw):
    return [study("h1", HAM, ["isquiotibiales"], 2020, **kw),
            study("h2", HAM2, ["isquiotibiales"], 2024, **kw),
            study("c1", CREA, ["creatina"], 2023, **kw)]


def ids(similar, key):
    return [i for i, _ in similar.get(key, [])]


def test_similar_hamstring_studies_rank_above_creatine():
    similar = compute_similar(corpus())
    assert ids(similar, "h1") == ["h2"] and ids(similar, "h2") == ["h1"]
    assert ids(similar, "c1") == []


def test_requires_shared_category():
    a, b = study("a", HAM, ["pecho"]), study("b", HAM, ["espalda"])
    assert compute_similar([a, b, study("c", CREA, ["creatina"])]).get("a", []) == []


def test_top_limit_and_no_self():
    studies = [study(f"s{i}", HAM, ["isquiotibiales"]) for i in range(8)]
    studies.append(study("c1", CREA, ["creatina"]))
    similar = compute_similar(studies, top=5)
    assert len(similar["s0"]) == 5 and "s0" not in ids(similar, "s0")
    assert all(0 < score <= 1 for _, score in similar["s0"])


def test_citation_raises_similarity():
    base = corpus()
    plain = dict(compute_similar(base)["h2"])["h1"]
    base = corpus()
    base[0].openalex_id, base[1].references = "W1", ["W1"]
    assert dict(compute_similar(base)["h2"])["h1"] == pytest.approx(plain + 0.2)


def test_citation_alone_makes_a_candidate():
    a = study("a", "alpha beta gamma", ["pecho"], openalex_id="W1")
    b = study("b", "delta epsilon zeta", ["pecho"], references=["W1"])
    assert ids(compute_similar([a, b]), "a") == ["b"]


def test_terms_shared_by_the_whole_corpus_still_count():
    studies = [study("a", HAM, ["isquiotibiales"]), study("b", HAM, ["isquiotibiales"])]
    assert dict(compute_similar(studies)["a"])["b"] == pytest.approx(0.8)


def test_empty_corpus_and_empty_text():
    assert compute_similar([]) == {}
    assert compute_similar([study("a", "", ["pecho"]), study("b", "", ["pecho"])]) == {}


def test_pairs_need_both_summaries():
    studies = corpus()
    studies[0].summary = make_summary()
    assert candidate_pairs(studies, compute_similar(studies), set(), min_sim=0.1) == []


def test_pairs_order_older_newer_and_skip_same_date():
    studies = corpus(summary=make_summary())
    similar = compute_similar(studies)
    pairs = candidate_pairs(studies, similar, set(), min_sim=0.1)
    assert [(o.id, n.id) for o, n in pairs] == [("h1", "h2")]
    studies[1].published = studies[0].published
    assert candidate_pairs(studies, similar, set(), min_sim=0.1) == []


def test_pairs_skip_already_compared_and_low_similarity():
    studies = corpus(summary=make_summary())
    similar = compute_similar(studies)
    assert candidate_pairs(studies, similar, {frozenset({"h1", "h2"})}, min_sim=0.1) == []
    assert candidate_pairs(studies, similar, set(), min_sim=0.99) == []


def test_pairs_skip_retracted_and_sort_by_similarity():
    studies = [study(n, n, ["pecho"], y, summary=make_summary())
               for n, y in (("a", 2020), ("b", 2021), ("c", 2022))]
    similar = {"a": [("b", 0.4), ("c", 0.8)]}
    assert [n.id for _, n in candidate_pairs(studies, similar, set())] == ["c", "b"]
    studies[2].retracted = True
    assert [n.id for _, n in candidate_pairs(studies, similar, set())] == ["b"]


class FakeClient:
    def __init__(self, result):
        self.result = result
        self.prompt = ""

    def generate_json(self, prompt, schema):
        self.prompt = prompt
        return self.result


def _pair():
    older = study("h1", HAM, ["isquiotibiales"], 2020, design="rct", participants=20,
                  summary=make_summary(one_line="CONCLUSION-VIEJA"))
    newer = study("h2", HAM2, ["isquiotibiales"], 2024,
                  summary=make_summary(one_line="CONCLUSION-NUEVA"))
    return older, newer


def test_compare_returns_evidence():
    older, newer = _pair()
    client = FakeClient({"verdict": "amplia", "explanation": " Añade datos. "})
    assert compare_pair(older, newer, client, NOW) == Evidence("h1", "h2", "amplia", "Añade datos.", NOW)
    assert "CONCLUSION-VIEJA" in client.prompt and "CONCLUSION-NUEVA" in client.prompt
    assert older.abstract not in client.prompt


@pytest.mark.parametrize("answer", [
    {"verdict": "supera", "explanation": "x"}, {"verdict": "amplia", "explanation": ""}, {},
    {"verdict": ["amplia"], "explanation": "x"}])
def test_compare_rejects_unknown_verdict(answer):
    with pytest.raises(GeminiError):
        compare_pair(*_pair(), FakeClient(answer), NOW)


@pytest.mark.parametrize("verdict,old,new,expected", [
    ("contradice", 60, 60, True), ("amplia", 60, 70, True),
    ("confirma", 60, 59, False), ("sin_relacion", 10, 90, False)])
def test_highlight(verdict, old, new, expected):
    e = Evidence("a", "b", verdict, "x", NOW)
    assert is_highlight(e, Score(old, False, []), Score(new, False, [])) is expected
