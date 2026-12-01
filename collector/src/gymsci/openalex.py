"""Citas, referencias, retractaciones y PDF abiertos desde OpenAlex."""

import time
from datetime import datetime, timedelta

from gymsci import http
from gymsci.models import Study

URL = "https://api.openalex.org/works"
_BATCH = 50
_SELECT = "id,doi,cited_by_count,is_retracted,referenced_works,best_oa_location"


def needs_enrichment(study: Study, now: datetime) -> bool:
    return study.enriched_at is None or now - study.enriched_at >= timedelta(days=7)


def _short_id(url: str) -> str:
    return url.rsplit("/", 1)[-1]


def _apply(study: Study, work: dict) -> None:
    # Se conserva el mayor de los recuentos conocidos (Europe PMC u OpenAlex).
    study.citations = max(study.citations, int(work.get("cited_by_count") or 0))
    study.retracted = study.retracted or bool(work.get("is_retracted"))
    study.openalex_id = _short_id(work["id"])
    study.references = [_short_id(r) for r in work.get("referenced_works") or []]
    pdf = (work.get("best_oa_location") or {}).get("pdf_url")
    if not study.pdf_url and pdf and pdf.startswith(("https://", "http://")):
        study.pdf_url = pdf


def enrich(session, studies: list[Study], api_key: str, now: datetime, *, sleep=time.sleep) -> int:
    """Modifica los estudios y devuelve cuántos quedan marcados como revisados.

    Si se agota el cupo, los restantes se dejan para otra ejecución.
    """
    # `|` y `,` rompen la sintaxis del filtro: esos DOI no se consultan.
    askable = [s for s in studies if s.doi and "|" not in s.doi and "," not in s.doi]
    asked = {s.id for s in askable}
    marked = 0
    for study in studies:
        if study.id not in asked:
            study.enriched_at = now
            marked += 1
    for start in range(0, len(askable), _BATCH):
        batch = askable[start:start + _BATCH]
        params = {"filter": "doi:" + "|".join(s.doi for s in batch), "per_page": _BATCH,
                  "select": _SELECT, "api_key": api_key}
        try:
            response = http.request(session, "GET", URL, params=params, sleep=sleep)
        except http.HttpError as error:
            if error.status == 429:
                break
            raise
        try:
            works = response.json()["results"]
        except (ValueError, KeyError, TypeError):
            raise http.HttpError(None, "respuesta de OpenAlex no reconocida") from None
        by_doi = {(w.get("doi") or "").lower().removeprefix("https://doi.org/"): w for w in works}
        for study in batch:
            work = by_doi.get(study.doi.lower())
            if work:
                _apply(study, work)
            study.enriched_at = now
            marked += 1
    return marked
