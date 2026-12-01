"""Búsqueda, lectura de registros y texto completo en Europe PMC."""

import html
import re
import time
import xml.etree.ElementTree as ET
from collections.abc import Iterator
from datetime import date, timedelta

from gymsci import http
from gymsci.classify import classify_categories, classify_design
from gymsci.models import Study

BASE = "https://www.ebi.ac.uk/europepmc/webservices/rest"
NCBI_EFETCH = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi"

_TRAINING = (
    '(TITLE_ABS:"resistance training" OR TITLE_ABS:"strength training" OR '
    'TITLE_ABS:"resistance exercise" OR TITLE_ABS:"muscle hypertrophy")'
)
_NUTRITION = (
    '(TITLE_ABS:creatine OR TITLE_ABS:"protein supplementation" OR TITLE_ABS:"protein intake" OR '
    'TITLE_ABS:caffeine OR TITLE_ABS:"beta-alanine" OR TITLE_ABS:"dietary supplements" OR '
    'TITLE_ABS:"energy intake") AND (TITLE_ABS:"resistance training" OR TITLE_ABS:strength OR '
    'TITLE_ABS:hypertrophy OR TITLE_ABS:"muscle mass")'
)
_STRONG_DESIGNS = (
    '(PUB_TYPE:"Randomized Controlled Trial" OR PUB_TYPE:"Meta-Analysis" OR '
    'PUB_TYPE:"Systematic Review" OR PUB_TYPE:"systematic-review")'
)


def backfill_queries(year: int, today: date) -> list[str]:
    end = min(date(year, 12, 31), today)
    dates = f"FIRST_PDATE:[{year}-01-01 TO {end.isoformat()}]"
    return [f"{topic} AND {dates} AND {_STRONG_DESIGNS}" for topic in (_TRAINING, _NUTRITION)]


def daily_queries(since: date, today: date) -> list[str]:
    indexed = f"FIRST_IDATE:[{since.isoformat()} TO {today.isoformat()}]"
    oldest = today - timedelta(days=180)
    published = f"FIRST_PDATE:[{oldest.isoformat()} TO {today.isoformat()}]"
    return [f"{topic} AND {indexed} AND {published}" for topic in (_TRAINING, _NUTRITION)]


def search(session, query: str) -> Iterator[dict]:
    """Recorre todas las páginas. Falla si la respuesta llega incompleta."""
    cursor, fetched = "*", 0
    while True:
        params = {"query": query, "format": "json", "resultType": "core",
                  "pageSize": 1000, "cursorMark": cursor}
        response = http.request(session, "GET", f"{BASE}/search", params=params)
        try:
            payload = response.json()
            hits = int(payload["hitCount"])
            results = payload["resultList"]["result"]
        except (ValueError, KeyError, TypeError):
            raise http.HttpError(None, "respuesta de Europe PMC no reconocida") from None
        yield from results
        fetched += len(results)
        following = payload.get("nextCursorMark")
        if not results or not following or following == cursor:
            break
        cursor = following
    # Un 5 % de margen: el índice puede cambiar mientras se pagina.
    if fetched < hits * 0.95:
        raise http.HttpError(None, f"Europe PMC devolvió {fetched} de {hits} resultados")


_INLINE_TAG = re.compile(r"</?(?:i|b|em|strong|sub|sup|u|span|italic|bold)\b[^<>]*>", re.IGNORECASE)
_TAG = re.compile(r"</?[a-zA-Z][^<>]*>")


def _clean(text: str) -> str:
    # Primero las entidades: algunas etiquetas llegan escapadas (&lt;i&gt;).
    text = _TAG.sub(" ", _INLINE_TAG.sub("", html.unescape(text or "")))
    return " ".join(text.split())


def _items(raw: dict, outer: str, inner: str) -> list:
    return (raw.get(outer) or {}).get(inner) or []


def parse_result(raw: dict) -> Study | None:
    source, source_id = raw.get("source"), raw.get("id")
    title = _clean(raw.get("title", ""))
    try:
        published = date.fromisoformat(raw.get("firstPublicationDate") or "")
    except ValueError:
        return None
    if not (source and source_id and title):
        return None

    doi = (raw.get("doi") or "").strip().lower() or None
    pmid = raw.get("pmid") or None
    pmcid = raw.get("pmcid") or None
    if doi:
        study_id = f"doi:{doi}"
    elif pmid:
        study_id = f"pmid:{pmid}"
    else:
        study_id = f"epmc:{source}:{source_id}"

    pub_types = _items(raw, "pubTypeList", "pubType")
    pdf_url = next(
        (u.get("url") for u in _items(raw, "fullTextUrlList", "fullTextUrl")
         if u.get("documentStyle") == "pdf" and u.get("availabilityCode") in ("OA", "F")),
        None,
    )
    study = Study(
        id=study_id,
        source=source,
        source_id=source_id,
        title=title,
        abstract=_clean(raw.get("abstractText", "")),
        published=published,
        doi=doi,
        pmid=pmid,
        pmcid=pmcid,
        authors=_clean(raw.get("authorString", "")),
        journal=_clean(((raw.get("journalInfo") or {}).get("journal") or {}).get("title", "")),
        language=raw.get("language") or "eng",
        pub_types=list(pub_types),
        mesh=[m["descriptorName"] for m in _items(raw, "meshHeadingList", "meshHeading")
              if m.get("descriptorName")],
        keywords=[_clean(k) for k in _items(raw, "keywordList", "keyword")],
        citations=int(raw.get("citedByCount") or 0),
        retracted=any(t.lower() == "retracted publication" for t in pub_types),
        web_url=f"https://doi.org/{doi}" if doi else f"https://europepmc.org/article/{source}/{source_id}",
        pdf_url=pdf_url,
        open_fulltext=bool(pmcid) and raw.get("isOpenAccess") == "Y" and raw.get("inEPMC") == "Y",
    )
    study.design = classify_design(study.pub_types, study.title)
    study.categories = classify_categories(study)
    return study


_BLOCKS = {"sec", "title", "p", "td", "th", "tr", "list-item", "caption", "label"}


def _body_text(content: bytes, max_chars: int) -> str | None:
    try:
        body = ET.fromstring(content).find(".//body")
    except ET.ParseError:
        return None
    if body is None:
        return None
    for element in body.iter():
        if element.tag in _BLOCKS:
            element.text = " " + (element.text or "")
            element.tail = " " + (element.tail or "")
    text = " ".join("".join(body.itertext()).split())
    return text[:max_chars] or None


def fetch_fulltext(session, pmcid: str, max_chars: int = 60000, *,
                   sleep=time.sleep) -> str | None:
    """Texto del cuerpo del artículo, sin referencias; None si no está disponible.

    Prueba Europe PMC y, si falla, el mismo XML en NCBI (PubMed Central).
    """
    sources = (
        (f"{BASE}/{pmcid}/fullTextXML", None, 0),
        (NCBI_EFETCH, {"db": "pmc", "id": pmcid.removeprefix("PMC")}, 1),
    )
    for url, params, retries in sources:
        try:
            response = http.request(session, "GET", url, params=params, retries=retries,
                                    sleep=sleep)
        except http.HttpError:
            continue
        text = _body_text(response.content, max_chars)
        if text:
            return text
    return None
