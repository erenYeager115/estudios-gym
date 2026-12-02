import json
from datetime import date
from pathlib import Path

import pytest
import requests

from factories import FakeResponse, FakeSession
from gymsci import http
from gymsci.europepmc import (backfill_queries, daily_queries, fetch_fulltext,
                              parse_result, search)

FIXTURES = Path(__file__).parent / "fixtures"


@pytest.fixture
def raw():
    return json.loads((FIXTURES / "epmc_result.json").read_text(encoding="utf-8"))


def test_parse_full_record(raw):
    s = parse_result(raw)
    assert s.id == "doi:10.3390/nu18121961"
    assert s.published == date(2026, 6, 17) and s.design == "rct"
    assert s.pdf_url == "https://europepmc.org/articles/PMC13305566?pdf=render"
    assert s.web_url == "https://doi.org/10.3390/nu18121961" and s.open_fulltext is True
    assert (s.source, s.source_id, s.journal, s.citations) == ("MED", "42356347", "Nutrients", 3)
    assert s.mesh == ["Muscle, Skeletal", "Humans"] and s.categories == ["dieta_energia"]


def test_html_is_stripped(raw):
    raw["title"] = "Effect of <i>creatine</i> &amp; training."
    raw["abstractText"] = "<h4>Aim</h4>To test."
    s = parse_result(raw)
    assert s.title == "Effect of creatine & training." and s.abstract == "Aim To test."


def test_less_than_sign_is_not_treated_as_a_tag(raw):
    raw["abstractText"] = "Loads were &lt;30% and p < 0.05 for strength > baseline."
    assert parse_result(raw).abstract == "Loads were <30% and p < 0.05 for strength > baseline."


def test_escaped_tags_are_stripped_too(raw):
    raw["title"] = "VO&lt;sub&gt;2&lt;/sub&gt;max and &lt;i&gt;load&lt;/i&gt; below &lt;30%"
    assert parse_result(raw).title == "VO2max and load below <30%"


def test_doi_lowercased_and_fallback_ids(raw):
    raw["doi"] = "10.1/ABC"
    assert parse_result(raw).id == "doi:10.1/abc"
    del raw["doi"]
    assert parse_result(raw).id == f"pmid:{raw['pmid']}"
    del raw["pmid"]
    assert parse_result(raw).id == f"epmc:{raw['source']}:{raw['id']}"


def test_web_url_without_doi(raw):
    del raw["doi"]
    assert parse_result(raw).web_url == "https://europepmc.org/article/MED/42356347"


def test_subscription_pdf_is_not_offered(raw):
    for u in raw["fullTextUrlList"]["fullTextUrl"]:
        u["availabilityCode"] = "S"
    assert parse_result(raw).pdf_url is None


@pytest.mark.parametrize("field", ["title", "firstPublicationDate", "id", "source"])
def test_unusable_record_returns_none(raw, field):
    del raw[field]
    assert parse_result(raw) is None


def test_bad_date_returns_none(raw):
    raw["firstPublicationDate"] = "2026"
    assert parse_result(raw) is None


def test_missing_optional_fields():
    s = parse_result({"id": "9", "source": "MED", "title": "Squat", "firstPublicationDate": "2020-01-01"})
    assert (s.abstract, s.doi, s.pdf_url, s.open_fulltext) == ("", None, None, False)


def test_retracted_pubtype(raw):
    raw["pubTypeList"]["pubType"].append("Retracted Publication")
    assert parse_result(raw).retracted


def _page(ids, cursor):
    return FakeResponse(payload={"hitCount": 3, "nextCursorMark": cursor,
                                 "resultList": {"result": [{"id": i} for i in ids]}})


def test_search_follows_cursor_until_it_repeats():
    fake = FakeSession([_page(["1", "2"], "abc"), _page(["3"], "abc")])
    assert len(list(search(fake, "q"))) == 3
    assert fake.calls == 2
    assert fake.requests[0][2]["params"]["cursorMark"] == "*"
    assert fake.requests[1][2]["params"]["cursorMark"] == "abc"


def test_search_with_no_hits_is_empty():
    empty = FakeResponse(payload={"hitCount": 0, "resultList": {"result": []}})
    assert list(search(FakeSession([empty]), "q")) == []


@pytest.mark.parametrize("response", [
    FakeResponse(payload={}),
    FakeResponse(text="<html>"),
    FakeResponse(payload={"hitCount": 50, "resultList": {"result": []}}),
])
def test_search_raises_on_malformed_payload(response):
    with pytest.raises(http.HttpError):
        list(search(FakeSession([response]), "q"))


def test_search_raises_when_results_stop_early():
    # La segunda página llega vacía aunque quedan resultados por leer.
    fake = FakeSession([_page(["1", "2"], "abc"), _page([], "def")])
    with pytest.raises(http.HttpError):
        list(search(fake, "q"))


def test_fulltext_returns_body_only_and_truncates():
    xml = (FIXTURES / "epmc_fulltext.xml").read_text(encoding="utf-8")
    text = fetch_fulltext(FakeSession([FakeResponse(text=xml)]), "PMC1", max_chars=40)
    assert "References" not in text and len(text) <= 40
    full = fetch_fulltext(FakeSession([FakeResponse(text=xml)]), "PMC1")
    assert "trained for eight weeks" in full and "Someone" not in full


@pytest.mark.parametrize("response", [FakeResponse(404), FakeResponse(text="<article><body>"),
                                      FakeResponse(text="<article/>")])
def test_fulltext_unavailable_returns_none(response):
    assert fetch_fulltext(FakeSession([response]), "PMC1") is None


def test_fulltext_falls_back_to_ncbi_when_europepmc_fails():
    xml = (FIXTURES / "epmc_fulltext.xml").read_text(encoding="utf-8")
    fake = FakeSession([FakeResponse(500), FakeResponse(text=f"<pmc-articleset>{xml.split('?>', 1)[1]}</pmc-articleset>")])
    sleeps = []
    assert "trained for eight weeks" in fetch_fulltext(fake, "PMC123", sleep=sleeps.append)
    assert fake.calls == 2 and sleeps == []
    method, url, kwargs = fake.requests[1]
    assert url == "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi"
    assert kwargs["params"] == {"db": "pmc", "id": "123"}


def test_fulltext_gives_up_when_both_sources_fail():
    fake = FakeSession([FakeResponse(500)])
    assert fetch_fulltext(fake, "PMC123", sleep=lambda s: None) is None
    assert fake.calls == 3  # Europe PMC una vez; NCBI con un reintento


def test_request_retries_429_then_succeeds():
    fake = FakeSession([FakeResponse(429, headers={"Retry-After": "7"}), FakeResponse(200)])
    sleeps = []
    assert http.request(fake, "GET", "u", sleep=sleeps.append).status_code == 200
    assert fake.calls == 2 and sleeps == [7]


def test_request_retries_network_errors_then_fails_without_leaking_secrets():
    fake = FakeSession([requests.ConnectionError("https://x?api_key=SECRETO")])
    with pytest.raises(http.HttpError) as error:
        http.request(fake, "GET", "https://x", params={"api_key": "SECRETO"}, sleep=lambda s: None)
    assert fake.calls == 4 and error.value.status is None
    assert "SECRETO" not in str(error.value)
    assert error.value.__cause__ is None and error.value.__suppress_context__


def test_http_error_carries_a_short_body_snippet():
    body = "x" * 50 + '{"error": {"message": "El modelo está sobrecargado"}}' + "y" * 600
    fake = FakeSession([FakeResponse(503, text=body)])
    with pytest.raises(http.HttpError) as error:
        http.request(fake, "GET", "u", retries=0)
    assert "sobrecargado" in str(error.value) and len(str(error.value)) < 400


def test_backoff_base_is_configurable():
    fake = FakeSession([FakeResponse(503), FakeResponse(503), FakeResponse(200)])
    sleeps = []
    http.request(fake, "GET", "u", backoff=15, sleep=sleeps.append)
    assert sleeps == [15, 30]


def test_request_does_not_retry_client_errors():
    fake = FakeSession([FakeResponse(400)])
    with pytest.raises(http.HttpError) as error:
        http.request(fake, "GET", "u", sleep=lambda s: None)
    assert fake.calls == 1 and error.value.status == 400


def test_request_sends_timeout_and_generic_user_agent():
    fake = FakeSession([FakeResponse(200)])
    http.request(fake, "GET", "u")
    kwargs = fake.requests[0][2]
    assert kwargs["timeout"] and kwargs["headers"]["User-Agent"] == "gymsci-collector"


def test_backfill_queries_cap_end_date():
    queries = backfill_queries(2026, date(2026, 12, 1))
    assert len(queries) == 2
    assert all("FIRST_PDATE:[2026-01-01 TO 2026-12-01]" in q for q in queries)
    assert all('PUB_TYPE:"Randomized Controlled Trial"' in q for q in queries)


def test_daily_queries_use_index_date_and_recent_publication():
    queries = daily_queries(date(2026, 11, 20), date(2026, 12, 1))
    assert len(queries) == 2
    for q in queries:
        assert "FIRST_IDATE:[2026-11-20 TO 2026-12-01]" in q
        assert "FIRST_PDATE:[2026-06-04 TO 2026-12-01]" in q
        assert "PUB_TYPE" not in q
