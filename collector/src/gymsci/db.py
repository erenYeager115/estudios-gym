"""Estado del recopilador en un único fichero SQLite."""

import json
import sqlite3
from dataclasses import asdict, dataclass
from datetime import date, datetime
from pathlib import Path

from gymsci.models import Evidence, Study, Summary


@dataclass
class PubState:
    hash: str
    rev: int
    added_version: int
    added_at: str
    removed: bool


_SCHEMA = """
CREATE TABLE IF NOT EXISTS studies (id TEXT PRIMARY KEY, doi TEXT, pmid TEXT, data TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS studies_doi ON studies (doi);
CREATE INDEX IF NOT EXISTS studies_pmid ON studies (pmid);
CREATE TABLE IF NOT EXISTS evidence (
    older_id TEXT, newer_id TEXT, verdict TEXT, explanation TEXT, created_at TEXT,
    PRIMARY KEY (older_id, newer_id));
CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT);
CREATE TABLE IF NOT EXISTS pub_state (
    id TEXT PRIMARY KEY, hash TEXT, rev INTEGER, added_version INTEGER, added_at TEXT,
    removed INTEGER);
"""


def _dump(study: Study) -> str:
    return json.dumps(asdict(study), default=lambda value: value.isoformat(), ensure_ascii=False)


def _load(text: str) -> Study:
    data = json.loads(text)
    data["published"] = date.fromisoformat(data["published"])
    if data["enriched_at"]:
        data["enriched_at"] = datetime.fromisoformat(data["enriched_at"])
    if data["summary"]:
        summary = data["summary"]
        summary["generated_at"] = datetime.fromisoformat(summary["generated_at"])
        data["summary"] = Summary(**summary)
    return Study(**data)


class Store:
    def __init__(self, path: str | Path):
        self._db = sqlite3.connect(path)
        self._db.executescript(_SCHEMA)

    def close(self) -> None:
        self._db.close()

    def get(self, study_id: str) -> Study | None:
        row = self._db.execute("SELECT data FROM studies WHERE id = ?", (study_id,)).fetchone()
        return _load(row[0]) if row else None

    def save(self, study: Study) -> None:
        with self._db:
            self._db.execute(
                "INSERT OR REPLACE INTO studies (id, doi, pmid, data) VALUES (?, ?, ?, ?)",
                (study.id, study.doi, study.pmid, _dump(study)),
            )

    def _find(self, study: Study) -> Study | None:
        for column, value in (("id", study.id), ("doi", study.doi), ("pmid", study.pmid)):
            if value:
                row = self._db.execute(
                    f"SELECT data FROM studies WHERE {column} = ?", (value,)).fetchone()
                if row:
                    return _load(row[0])
        return None

    def upsert_found(self, found: Study) -> bool:
        """Guarda un resultado de búsqueda sin pisar lo aportado por la IA o por OpenAlex.

        El identificador de un estudio nunca cambia. Devuelve True si es nuevo.
        """
        known = self._find(found)
        if known is None:
            self.save(found)
            return True
        for name in ("source", "source_id", "title", "abstract", "published", "authors",
                     "journal", "language", "pub_types", "mesh", "keywords", "web_url",
                     "open_fulltext"):
            setattr(known, name, getattr(found, name))
        for name in ("doi", "pmid", "pmcid", "pdf_url"):
            setattr(known, name, getattr(found, name) or getattr(known, name))
        known.retracted = known.retracted or found.retracted
        if known.summary is None:
            known.design, known.categories = found.design, found.categories
        if known.enriched_at is None:
            known.citations = found.citations
        self.save(known)
        return False

    def studies(self, include_excluded: bool = False) -> list[Study]:
        rows = self._db.execute("SELECT data FROM studies ORDER BY id").fetchall()
        loaded = (_load(row[0]) for row in rows)
        return [s for s in loaded if include_excluded or not s.excluded]

    def add_evidence(self, evidence: Evidence) -> None:
        with self._db:
            self._db.execute(
                "INSERT OR IGNORE INTO evidence VALUES (?, ?, ?, ?, ?)",
                (evidence.older_id, evidence.newer_id, evidence.verdict, evidence.explanation,
                 evidence.created_at.isoformat()),
            )

    def evidence(self) -> list[Evidence]:
        rows = self._db.execute(
            "SELECT older_id, newer_id, verdict, explanation, created_at FROM evidence "
            "ORDER BY older_id, newer_id").fetchall()
        return [Evidence(*row[:4], datetime.fromisoformat(row[4])) for row in rows]

    def get_meta(self, key: str) -> str | None:
        row = self._db.execute("SELECT value FROM meta WHERE key = ?", (key,)).fetchone()
        return row[0] if row else None

    def set_meta(self, key: str, value: str) -> None:
        with self._db:
            self._db.execute("INSERT OR REPLACE INTO meta VALUES (?, ?)", (key, value))

    def pub_state(self) -> dict[str, PubState]:
        rows = self._db.execute(
            "SELECT id, hash, rev, added_version, added_at, removed FROM pub_state").fetchall()
        return {r[0]: PubState(r[1], r[2], r[3], r[4], bool(r[5])) for r in rows}

    def set_pub_state(self, study_id: str, state: PubState) -> None:
        with self._db:
            self._db.execute(
                "INSERT OR REPLACE INTO pub_state VALUES (?, ?, ?, ?, ?, ?)",
                (study_id, state.hash, state.rev, state.added_version, state.added_at,
                 int(state.removed)),
            )
