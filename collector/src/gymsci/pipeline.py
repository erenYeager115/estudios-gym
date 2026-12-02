"""Orden de una ejecución: recopilar, enriquecer, resumir, relacionar y publicar."""

import json
import logging
import time
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta
from pathlib import Path

from gymsci import europepmc, openalex
from gymsci.db import Store
from gymsci.classify import limit_muscles
from gymsci.filters import exclusion_reason
from gymsci.gemini import GeminiError, QuotaExhausted
from gymsci.http import HttpError
from gymsci.publish import publish
from gymsci.relations import candidate_pairs, compare_pair, compute_similar
from gymsci.summarize import InvalidSummary, order_queue, summarize_one

log = logging.getLogger("gymsci")

FIRST_YEAR = 2015
_SUMMARIES_PER_COMPARISON = 4
_MAX_FAILURE_STREAK = 5
# Desde el inicio de la ejecución; el paso del flujo se corta a los 150 minutos
# y hay que dejar margen para publicar.
_AI_TIME_LIMIT = 100 * 60
_MIN_RECORDS_TO_JUDGE = 10


@dataclass
class RunReport:
    new: int = 0
    enriched: int = 0
    summarized: int = 0
    compared: int = 0
    version: int = 0
    warnings: list[str] = field(default_factory=list)


def _warn(report: RunReport, message: str) -> None:
    report.warnings.append(message)
    log.warning(message)


def _ingest_query(store: Store, session, query: str, report: RunReport) -> int:
    """Guarda los resultados válidos y devuelve cuántos registros llegaron."""
    received = broken = 0
    for raw in europepmc.search(session, query):
        received += 1
        try:
            study = europepmc.parse_result(raw)
            excluded = study is not None and exclusion_reason(study)
        except Exception as error:  # un registro raro no debe parar la recopilación
            broken += 1
            log.warning("registro ilegible %s: %s",
                        raw.get("id") if isinstance(raw, dict) else None, type(error).__name__)
            continue
        if study is None or excluded:
            continue
        report.new += store.upsert_found(study)
    if broken:
        if broken == received and received >= _MIN_RECORDS_TO_JUDGE:
            raise HttpError(None, "ningún registro de Europe PMC se puede leer")
        _warn(report, f"{broken} registros ilegibles omitidos")
    return received


def _ingest(store: Store, session, today: date, report: RunReport) -> None:
    done = set(json.loads(store.get_meta("backfill_years") or "[]"))
    for year in range(today.year, FIRST_YEAR - 1, -1):
        if year in done:
            continue
        received = sum(_ingest_query(store, session, query, report)
                       for query in europepmc.backfill_queries(year, today))
        if not received:  # nunca es una respuesta real: se reintenta otro día
            _warn(report, f"la carga inicial de {year} no devolvió resultados; se reintentará")
            continue
        done.add(year)
        store.set_meta("backfill_years", json.dumps(sorted(done)))
        log.info("carga inicial de %s terminada (%s estudios nuevos)", year, report.new)

    last = store.get_meta("last_ingest")
    since = date.fromisoformat(last) - timedelta(days=7) if last else today - timedelta(days=30)
    received = sum(_ingest_query(store, session, query, report)
                   for query in europepmc.daily_queries(since, today))
    if not received:
        # Hay cientos al mes: cero significa que la búsqueda ha dejado de funcionar.
        raise HttpError(None, "la búsqueda diaria no devolvió ningún resultado")
    store.set_meta("last_ingest", today.isoformat())


def _refilter(store: Store) -> None:
    """Aplica el filtro actual a lo ya guardado: los criterios se endurecen con el tiempo."""
    for study in store.studies():
        categories = limit_muscles(study.categories) or ["general"]
        if exclusion_reason(study):
            study.excluded = True
        elif categories != study.categories:
            study.categories = categories
        else:
            continue
        store.save(study)


def _enrich(store: Store, session, key: str, now: datetime, report: RunReport) -> None:
    pending = [s for s in store.studies() if openalex.needs_enrichment(s, now)]
    for start in range(0, len(pending), 50):
        batch = pending[start:start + 50]
        try:
            marked = openalex.enrich(session, batch, key, now)
        except HttpError as error:
            _warn(report, f"OpenAlex no disponible: {error}")
            return
        for study in batch:
            if study.enriched_at == now:
                store.save(study)
        report.enriched += marked
        if marked < len(batch):
            _warn(report, "cupo de OpenAlex agotado; el resto queda para otra ejecución")
            return


def _ai(store: Store, session, gemini, now: datetime, report: RunReport,
        out_of_time) -> None:
    studies = store.studies()
    by_id = {s.id: s for s in studies}
    similar = compute_similar(studies)
    queue = order_queue(studies, now.date())
    compared = {frozenset((e.older_id, e.newer_id)) for e in store.evidence()}

    def fetch(pmcid: str):
        return europepmc.fetch_fulltext(session, pmcid)

    position = since_comparison = streak = 0
    succeeded = False
    unsaved = []  # fallos cuyo intento aún no se ha guardado

    try:
        while True:
            if out_of_time():
                log.info("fin de la fase de IA: tiempo agotado")
                break
            pairs = []
            if since_comparison >= _SUMMARIES_PER_COMPARISON or position >= len(queue):
                since_comparison = 0
                pairs = candidate_pairs(list(by_id.values()), similar, compared)
            if pairs:
                older, newer = pairs[0]
                compared.add(frozenset((older.id, newer.id)))
                try:
                    store.add_evidence(compare_pair(older, newer, gemini, now))
                    report.compared += 1
                    succeeded, streak = True, 0
                except GeminiError:
                    streak += 1
            elif position < len(queue):
                study = queue[position]
                position += 1
                since_comparison += 1
                try:
                    summarize_one(study, gemini, fetch, now)
                    store.save(study)
                    report.summarized += 1
                    succeeded, streak = True, 0
                    if study.excluded:
                        del by_id[study.id]
                except (GeminiError, InvalidSummary) as error:
                    log.warning("no se pudo resumir %s: %s", study.id, error)
                    unsaved.append(study)
                    streak += 1
            else:
                break
            if succeeded:
                for failed in unsaved:
                    store.save(failed)
                unsaved.clear()
            if streak >= _MAX_FAILURE_STREAK:
                _warn(report, "la IA ha fallado 5 veces seguidas; se detiene hasta otra ejecución")
                break
    except QuotaExhausted as error:
        log.info("fin de la fase de IA: %s", error)
        if not succeeded:
            _warn(report, f"la IA no ha respondido: {error}")
    # Sin ningún acierto el problema es del servicio o la clave, no de los estudios.
    if succeeded:
        for failed in unsaved:
            store.save(failed)


def run(store: Store, session, out_dir: Path, now: datetime, openalex_key: str | None,
        gemini, *, clock=time.monotonic) -> RunReport:
    report = RunReport()
    deadline = clock() + _AI_TIME_LIMIT
    _ingest(store, session, now.date(), report)
    _refilter(store)
    if openalex_key:
        _enrich(store, session, openalex_key, now, report)
    else:
        _warn(report, "sin clave de OpenAlex: no se revisan citas ni retractaciones")
    if gemini:
        _ai(store, session, gemini, now, report, lambda: clock() >= deadline)
    else:
        _warn(report, "sin clave de Gemini: no se generan resúmenes")
    studies = store.studies()
    manifest = publish(store, compute_similar(studies), out_dir, now)
    report.version = manifest["version"]
    return report
