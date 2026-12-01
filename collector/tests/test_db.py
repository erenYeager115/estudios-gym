from datetime import date

import pytest

from factories import ID, NOW, make_study, make_summary
from gymsci.db import PubState, Store
from gymsci.models import Evidence


@pytest.fixture
def store(tmp_path):
    s = Store(tmp_path / "state.db")
    yield s
    s.close()


def test_roundtrip(store):
    s = make_study(summary=make_summary(), enriched_at=NOW, duration_weeks=6.5,
                   categories=["pecho"], references=["W1"])
    store.save(s)
    assert store.get(s.id) == s


def test_missing_study_is_none(store):
    assert store.get("doi:nada") is None


def test_refound_study_keeps_ai_and_enrichment(store):
    store.save(make_study(summary=make_summary(), categories=["pecho"], participants=30, citations=9,
                          design="rct", references=["W1"], excluded=False, summary_attempts=1,
                          openalex_id="W9", enriched_at=NOW, pdf_url="https://x/oa.pdf"))
    new = make_study(title="Nuevo título", categories=["general"], design="unknown", citations=2,
                     published=date(2024, 2, 1))
    assert store.upsert_found(new) is False
    s = store.get(ID)
    assert (s.title, s.categories, s.participants, s.citations, s.design) == (
        "Nuevo título", ["pecho"], 30, 9, "rct")
    assert s.summary is not None and s.references == ["W1"]
    assert (s.summary_attempts, s.openalex_id, s.enriched_at) == (1, "W9", NOW)
    assert s.pdf_url == "https://x/oa.pdf" and s.published == date(2024, 2, 1)


def test_refound_without_summary_updates_classification(store):
    store.upsert_found(make_study(design="unknown", categories=["general"]))
    store.upsert_found(make_study(design="rct", categories=["pecho"]))
    s = store.get(ID)
    assert (s.design, s.categories) == ("rct", ["pecho"])


def test_new_study_returns_true(store):
    assert store.upsert_found(make_study()) is True


def test_dedupe_by_pmid_when_doi_appears_later(store):
    store.upsert_found(make_study(id="pmid:1", pmid="1", doi=None))
    assert store.upsert_found(make_study(id="doi:10.1/a", pmid="1", doi="10.1/a")) is False
    assert [s.id for s in store.studies()] == ["pmid:1"]
    assert store.get("pmid:1").doi == "10.1/a"


def test_dedupe_by_doi(store):
    store.upsert_found(make_study(id="doi:10.1/a", doi="10.1/a"))
    assert store.upsert_found(make_study(id="pmid:2", doi="10.1/a", pmid="2")) is False
    assert len(store.studies()) == 1


def test_retraction_is_sticky(store):
    store.save(make_study(retracted=True))
    store.upsert_found(make_study(retracted=False))
    assert store.get(ID).retracted is True
    store.save(make_study(retracted=False))
    store.upsert_found(make_study(retracted=True))
    assert store.get(ID).retracted is True


def test_excluded_hidden_by_default(store):
    store.save(make_study(excluded=True))
    store.upsert_found(make_study())  # volver a encontrarlo no lo recupera
    assert store.studies() == []
    assert len(store.studies(include_excluded=True)) == 1


def test_evidence_unique_per_pair(store):
    store.add_evidence(Evidence("a", "b", "confirma", "x", NOW))
    store.add_evidence(Evidence("a", "b", "contradice", "y", NOW))
    assert store.evidence() == [Evidence("a", "b", "confirma", "x", NOW)]


def test_meta(store):
    assert store.get_meta("k") is None
    store.set_meta("k", "1")
    store.set_meta("k", "2")
    assert store.get_meta("k") == "2"


def test_pub_state(store):
    state = PubState("h", 3, 1, "2026-12-01T05:00:00+00:00", False)
    store.set_pub_state(ID, state)
    assert store.pub_state() == {ID: state}


def test_persists_after_reopen(tmp_path):
    path = tmp_path / "state.db"
    first = Store(path)
    first.save(make_study())
    first.set_meta("k", "v")
    first.close()
    second = Store(path)
    assert second.get(ID) == make_study() and second.get_meta("k") == "v"
    second.close()
