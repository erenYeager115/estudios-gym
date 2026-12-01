"""Genera los ficheros que lee la app. El formato está en docs/formato-datos.md."""

import gzip
import hashlib
import json
from collections import defaultdict
from dataclasses import asdict
from datetime import datetime
from pathlib import Path

from gymsci.db import PubState, Store
from gymsci.models import Score, Study
from gymsci.relations import is_highlight
from gymsci.score import score_study

SCHEMA = 1
MIN_KEPT_RATIO = 0.8


class PublishGuardError(Exception):
    pass


def _canonical(value) -> bytes:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()


def _serialize(study: Study, score: Score, similar: list[str], evidence: list[dict]) -> dict:
    """Solo datos publicables: nunca el resumen oficial ni el texto completo."""
    summary = None
    if study.summary:
        m = study.summary
        summary = {"one_line": m.one_line, "why": m.why, "limitations": m.limitations,
                   "source": m.source, "model": m.model,
                   "generated_at": m.generated_at.isoformat()}
    return {
        "id": study.id, "source": study.source, "source_id": study.source_id,
        "doi": study.doi, "pmid": study.pmid, "pmcid": study.pmcid,
        "title": study.title,
        "title_es": study.summary.title_es if study.summary else None,
        "authors": study.authors, "journal": study.journal,
        "published": study.published.isoformat(),
        "categories": study.categories, "design": study.design,
        "participants": study.participants, "duration_weeks": study.duration_weeks,
        "included_studies": study.included_studies, "citations": study.citations,
        "retracted": study.retracted, "score": asdict(score), "summary": summary,
        "links": {"web": study.web_url, "pdf": study.pdf_url},
        "similar": similar, "evidence": evidence,
    }


def _documents(store: Store, similar: dict, now: datetime) -> dict[str, dict]:
    studies = store.studies()
    scores = {s.id: score_study(s, now.date()) for s in studies}
    evidence = defaultdict(list)
    for e in store.evidence():
        if e.older_id not in scores or e.newer_id not in scores:
            continue
        highlight = is_highlight(e, scores[e.older_id], scores[e.newer_id])
        for own, other, newer in ((e.older_id, e.newer_id, True), (e.newer_id, e.older_id, False)):
            evidence[own].append({
                "other_id": other, "verdict": e.verdict, "explanation": e.explanation,
                "other_is_newer": newer, "highlight": highlight,
                "created_at": e.created_at.isoformat()})
    return {
        s.id: _serialize(
            s, scores[s.id],
            [other for other, _ in similar.get(s.id, []) if other in scores],
            sorted(evidence[s.id], key=lambda x: (x["created_at"], x["other_id"])))
        for s in studies
    }


def _write_gzip(path: Path, document: dict) -> dict:
    content = gzip.compress(_canonical(document), mtime=0)
    path.write_bytes(content)
    return {"path": path.name, "sha256": hashlib.sha256(content).hexdigest(),
            "bytes": len(content)}


def publish(store: Store, similar: dict, out_dir: Path, now: datetime,
            keep_deltas: int = 30) -> dict:
    documents = _documents(store, similar, now)
    states = store.pub_state()
    published = sum(not s.removed for s in states.values())
    if not documents or len(documents) < published * MIN_KEPT_RATIO:
        raise PublishGuardError(
            f"quedarían {len(documents)} estudios publicados (antes {published})")

    last = int(store.get_meta("version") or 0)
    new = last + 1
    changes: dict[str, PubState] = {}
    for study_id, document in documents.items():
        digest = hashlib.sha256(_canonical(document)).hexdigest()
        state = states.get(study_id)
        if state is None:
            changes[study_id] = PubState(digest, new, new, now.isoformat(), False)
        elif state.removed or state.hash != digest:
            changes[study_id] = PubState(digest, new, state.added_version, state.added_at, False)
    for study_id, state in states.items():
        if study_id not in documents and not state.removed:
            changes[study_id] = PubState(state.hash, new, state.added_version, state.added_at, True)
    version = new if changes else last
    states.update(changes)

    for study_id, document in documents.items():
        document["added_version"] = states[study_id].added_version
        document["added_at"] = states[study_id].added_at

    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    for stale in [*out_dir.glob("snapshot-*.json.gz"), *out_dir.glob("delta-*.json.gz")]:
        stale.unlink()

    snapshot = _write_gzip(out_dir / f"snapshot-{version}.json.gz", {
        "schema": SCHEMA, "version": version,
        "studies": list(documents.values()), "removed": []})
    snapshot["count"] = len(documents)

    changed, removed = defaultdict(list), defaultdict(list)
    for study_id, state in sorted(states.items()):
        if state.removed:
            removed[state.rev].append(study_id)
        else:
            changed[state.rev].append(documents[study_id])
    deltas = []
    for v in range(max(1, version - keep_deltas + 1), version + 1):
        entry = _write_gzip(out_dir / f"delta-{v}.json.gz", {
            "schema": SCHEMA, "version": v, "studies": changed[v], "removed": removed[v]})
        deltas.append({"version": v, **entry})

    manifest = {"schema": SCHEMA, "version": version, "generated_at": now.isoformat(),
                "snapshot": snapshot, "deltas": deltas}
    (out_dir / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")

    # El estado se actualiza al final, cuando los ficheros ya están escritos.
    for study_id, state in changes.items():
        store.set_pub_state(study_id, state)
    store.set_meta("version", str(version))
    return manifest
