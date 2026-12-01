import gzip
import hashlib
import json
from datetime import date, timedelta

import pytest

from factories import NOW, make_study, make_summary
from gymsci.db import Store
from gymsci.models import Evidence
from gymsci.publish import PublishGuardError, publish


@pytest.fixture
def store(tmp_path):
    s = Store(tmp_path / "state.db")
    yield s
    s.close()


@pytest.fixture
def out(tmp_path):
    return tmp_path / "site"


def add(store, name, **kw):
    s = make_study(id=name, doi=None, **kw)
    store.save(s)
    return s


def read(out, name):
    return json.loads(gzip.decompress((out / name).read_bytes()))


def ids(document):
    return [s["id"] for s in document["studies"]]


def later(days=1):
    return NOW + timedelta(days=days)


def test_first_publish_writes_snapshot_and_delta_1(store, out):
    add(store, "a", summary=make_summary(), pdf_url="https://x/a.pdf", web_url="https://x/a")
    manifest = publish(store, {}, out, NOW)
    assert manifest == json.loads((out / "manifest.json").read_text(encoding="utf-8"))
    assert (manifest["schema"], manifest["version"], manifest["generated_at"]) == (1, 1, NOW.isoformat())
    assert manifest["snapshot"]["path"] == "snapshot-1.json.gz" and manifest["snapshot"]["count"] == 1
    assert [d["path"] for d in manifest["deltas"]] == ["delta-1.json.gz"]
    snapshot = read(out, "snapshot-1.json.gz")
    assert (snapshot["schema"], snapshot["version"], snapshot["removed"]) == (1, 1, [])
    study = snapshot["studies"][0]
    assert set(study) == {
        "id", "source", "source_id", "doi", "pmid", "pmcid", "title", "title_es", "authors",
        "journal", "published", "added_version", "added_at", "categories", "design",
        "participants", "duration_weeks", "included_studies", "citations", "retracted", "score",
        "summary", "links", "similar", "evidence"}
    assert study["title_es"] == "Título en español" and study["published"] == "2024-01-15"
    assert set(study["summary"]) == {"one_line", "why", "limitations", "source", "model", "generated_at"}
    assert study["links"] == {"web": "https://x/a", "pdf": "https://x/a.pdf"}
    assert set(study["score"]) == {"total", "provisional", "parts"}
    assert (study["added_version"], study["added_at"]) == (1, NOW.isoformat())


def test_unsummarized_study_has_null_summary(store, out):
    add(store, "a")
    publish(store, {}, out, NOW)
    study = read(out, "snapshot-1.json.gz")["studies"][0]
    assert study["summary"] is None and study["title_es"] is None


def test_no_change_keeps_version_updates_generated_at(store, out):
    add(store, "a")
    publish(store, {}, out, NOW)
    first = (out / "snapshot-1.json.gz").read_bytes()
    manifest = publish(store, {}, out, later())
    assert manifest["version"] == 1 and manifest["generated_at"] == later().isoformat()
    assert (out / "snapshot-1.json.gz").read_bytes() == first


def test_change_appears_in_new_delta_only_that_study(store, out):
    a = add(store, "a")
    add(store, "b")
    publish(store, {}, out, NOW)
    a.citations = 50
    store.save(a)
    assert publish(store, {}, out, later())["version"] == 2
    assert ids(read(out, "delta-2.json.gz")) == ["a"]
    assert ids(read(out, "delta-1.json.gz")) == ["b"]
    assert not (out / "snapshot-1.json.gz").exists()


def test_retraction_after_publish_sets_score_zero_in_delta(store, out):
    a = add(store, "a", summary=make_summary())
    publish(store, {}, out, NOW)
    a.retracted = True
    store.save(a)
    publish(store, {}, out, later())
    study = read(out, "delta-2.json.gz")["studies"][0]
    assert study["retracted"] is True and study["score"]["total"] == 0


def test_exclusion_goes_to_removed(store, out):
    studies = [add(store, n) for n in "abcdef"]
    publish(store, {}, out, NOW)
    studies[0].excluded = True
    store.save(studies[0])
    publish(store, {}, out, later())
    assert read(out, "delta-2.json.gz")["removed"] == ["a"]
    assert "a" not in ids(read(out, "snapshot-2.json.gz"))
    # Sin más cambios, la baja no genera versiones nuevas.
    assert publish(store, {}, out, later(2))["version"] == 2


def test_added_version_is_stable(store, out):
    a = add(store, "a")
    publish(store, {}, out, NOW)
    add(store, "b")
    a.citations = 9
    store.save(a)
    publish(store, {}, out, later())
    by_id = {s["id"]: s for s in read(out, "snapshot-2.json.gz")["studies"]}
    assert (by_id["a"]["added_version"], by_id["a"]["added_at"]) == (1, NOW.isoformat())
    assert (by_id["b"]["added_version"], by_id["b"]["added_at"]) == (2, later().isoformat())


def test_evidence_mirrored_on_both_studies(store, out):
    add(store, "old", published=date(2020, 1, 1), design="trial")
    add(store, "new", published=date(2024, 1, 1), design="meta_analysis")
    store.add_evidence(Evidence("old", "new", "contradice", "Motivo.", NOW))
    publish(store, {}, out, NOW)
    by_id = {s["id"]: s for s in read(out, "snapshot-1.json.gz")["studies"]}
    common = {"verdict": "contradice", "explanation": "Motivo.", "highlight": True,
              "created_at": NOW.isoformat()}
    assert by_id["old"]["evidence"] == [{"other_id": "new", "other_is_newer": True, **common}]
    assert by_id["new"]["evidence"] == [{"other_id": "old", "other_is_newer": False, **common}]


def test_references_to_removed_studies_dropped(store, out):
    add(store, "a")
    add(store, "b", excluded=True)
    add(store, "c")
    store.add_evidence(Evidence("a", "b", "confirma", "x", NOW))
    publish(store, {"a": [("b", 0.9), ("c", 0.5)]}, out, NOW)
    study = read(out, "snapshot-1.json.gz")["studies"][0]
    assert study["similar"] == ["c"] and study["evidence"] == []


def test_replaying_deltas_equals_snapshot(store, out):
    studies = [add(store, n) for n in "abcdef"]
    publish(store, {}, out, NOW)
    studies[0].citations = 3
    store.save(studies[0])
    publish(store, {}, out, later())
    studies[1].excluded = True
    store.save(studies[1])
    add(store, "g")
    studies[0].citations = 4
    store.save(studies[0])
    manifest = publish(store, {}, out, later(2))
    replayed = {}
    for delta in sorted(manifest["deltas"], key=lambda d: d["version"]):
        document = read(out, delta["path"])
        replayed.update({s["id"]: s for s in document["studies"]})
        for removed in document["removed"]:
            replayed.pop(removed, None)
    snapshot = read(out, manifest["snapshot"]["path"])
    assert replayed == {s["id"]: s for s in snapshot["studies"]}


def test_old_deltas_trimmed(store, out):
    a = add(store, "a")
    for n in range(1, 6):
        a.citations = n
        store.save(a)
        manifest = publish(store, {}, out, later(n), keep_deltas=3)
    assert [d["version"] for d in manifest["deltas"]] == [3, 4, 5]
    assert sorted(p.name for p in out.glob("delta-*")) == [
        "delta-3.json.gz", "delta-4.json.gz", "delta-5.json.gz"]


def test_checksums_match_files(store, out):
    add(store, "a")
    manifest = publish(store, {}, out, NOW)
    for entry in [manifest["snapshot"], *manifest["deltas"]]:
        content = (out / entry["path"]).read_bytes()
        assert entry["sha256"] == hashlib.sha256(content).hexdigest()
        assert entry["bytes"] == len(content)


@pytest.mark.parametrize("keep", [0, 7])
def test_guard_on_shrink_leaves_state_untouched(store, out, keep):
    studies = [add(store, f"s{i}") for i in range(10)]
    publish(store, {}, out, NOW)
    for s in studies[keep:]:
        s.excluded = True
        store.save(s)
    before = (store.pub_state(), store.get_meta("version"), (out / "manifest.json").read_bytes())
    with pytest.raises(PublishGuardError):
        publish(store, {}, out, later())
    assert (store.pub_state(), store.get_meta("version"), (out / "manifest.json").read_bytes()) == before


def test_guard_allows_exactly_80_percent(store, out):
    studies = [add(store, f"s{i}") for i in range(10)]
    publish(store, {}, out, NOW)
    for s in studies[8:]:
        s.excluded = True
        store.save(s)
    assert publish(store, {}, out, later())["snapshot"]["count"] == 8


def test_empty_catalog_is_never_published(store, out):
    with pytest.raises(PublishGuardError):
        publish(store, {}, out, NOW)
    assert not out.exists()


def test_no_abstract_in_any_output(store, out):
    add(store, "a", abstract="SECRETO-ABSTRACT", summary=make_summary())
    publish(store, {}, out, NOW)
    for f in out.glob("*.gz"):
        assert b"SECRETO-ABSTRACT" not in gzip.decompress(f.read_bytes())
