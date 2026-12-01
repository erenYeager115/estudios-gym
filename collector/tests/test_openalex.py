from datetime import timedelta

import pytest

from factories import NOW, FakeResponse, FakeSession, make_study
from gymsci import http
from gymsci.openalex import enrich, needs_enrichment


def _work(doi, **overrides):
    work = {"id": "https://openalex.org/W9", "doi": f"https://doi.org/{doi}", "cited_by_count": 12,
            "is_retracted": False, "referenced_works": ["https://openalex.org/W1"],
            "best_oa_location": {"pdf_url": "https://oa/x.pdf"}}
    work.update(overrides)
    return work


def _answer(*works):
    return FakeResponse(payload={"results": list(works)})


def _enrich(session, studies):
    return enrich(session, studies, "CLAVE", NOW, sleep=lambda s: None)


def _many(n):
    return [make_study(id=f"doi:10.1/{i}", doi=f"10.1/{i}") for i in range(n)]


def test_applies_fields():
    s = make_study()
    session = FakeSession([_answer(_work("10.1/a"))])
    assert _enrich(session, [s]) == 1
    assert (s.citations, s.openalex_id, s.references, s.enriched_at) == (12, "W9", ["W1"], NOW)
    params = session.requests[0][2]["params"]
    assert params["filter"] == "doi:10.1/a" and params["api_key"] == "CLAVE" and params["per_page"] == 50


def test_pdf_only_fills_gap():
    has, gap = make_study(pdf_url="https://epmc/a.pdf"), make_study(id="doi:10.1/b", doi="10.1/b")
    _enrich(FakeSession([_answer(_work("10.1/a"), _work("10.1/b"))]), [has, gap])
    assert has.pdf_url == "https://epmc/a.pdf" and gap.pdf_url == "https://oa/x.pdf"


def test_missing_oa_location_and_non_https_pdf():
    a, b = make_study(), make_study(id="doi:10.1/b", doi="10.1/b")
    _enrich(FakeSession([_answer(
        _work("10.1/a", best_oa_location=None),
        _work("10.1/b", best_oa_location={"pdf_url": "ftp://x/y.pdf"}))]), [a, b])
    assert a.pdf_url is None and b.pdf_url is None


def test_retraction_or():
    already, found = make_study(retracted=True), make_study(id="doi:10.1/b", doi="10.1/b")
    _enrich(FakeSession([_answer(_work("10.1/a"), _work("10.1/b", is_retracted=True))]), [already, found])
    assert already.retracted and found.retracted


def test_citations_never_go_down_to_a_lower_source():
    s = make_study(citations=30)
    _enrich(FakeSession([_answer(_work("10.1/a", cited_by_count=12))]), [s])
    assert s.citations == 30


def test_batches_of_50():
    session = FakeSession([_answer()])
    assert _enrich(session, _many(120)) == 120
    assert session.calls == 3


def test_doi_match_is_case_insensitive():
    s = make_study()
    _enrich(FakeSession([_answer(_work("10.1/A"))]), [s])
    assert s.openalex_id == "W9"


def test_unknown_or_missing_doi_is_marked_and_keeps_citations():
    unknown, missing = make_study(citations=4), make_study(id="pmid:1", doi=None, citations=7)
    session = FakeSession([_answer()])
    assert _enrich(session, [unknown, missing]) == 2
    assert (unknown.citations, missing.citations) == (4, 7)
    assert unknown.enriched_at == NOW and missing.enriched_at == NOW and session.calls == 1


def test_quota_stops_without_marking_rest():
    studies = _many(120)
    session = FakeSession([_answer(), FakeResponse(429)])
    assert _enrich(session, studies) == 50
    assert all(s.enriched_at == NOW for s in studies[:50])
    assert all(s.enriched_at is None for s in studies[50:])


def test_other_errors_propagate():
    with pytest.raises(http.HttpError):
        _enrich(FakeSession([FakeResponse(401)]), [make_study()])


def test_dois_with_pipe_or_comma_are_skipped():
    odd = [make_study(id="doi:10.1/a|b", doi="10.1/a|b"), make_study(id="doi:10.1/c,d", doi="10.1/c,d")]
    session = FakeSession([_answer()])
    assert _enrich(session, odd) == 2
    assert session.calls == 0


@pytest.mark.parametrize("enriched,expected", [
    (None, True), (NOW - timedelta(days=7), True), (NOW - timedelta(days=6), False)])
def test_needs_enrichment(enriched, expected):
    assert needs_enrichment(make_study(enriched_at=enriched), NOW) is expected
