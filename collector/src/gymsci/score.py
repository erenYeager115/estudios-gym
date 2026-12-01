"""Nota de fiabilidad de 0 a 100, siempre acompañada de su desglose."""

from datetime import date

from gymsci.models import DESIGN_POINTS, Score, ScorePart, Study

_DESIGN_LABELS = {
    "meta_analysis": "Metaanálisis",
    "systematic_review": "Revisión sistemática",
    "rct": "Ensayo aleatorizado",
    "trial": "Otro ensayo",
    "observational": "Estudio observacional",
    "narrative_review": "Revisión narrativa",
    "unknown": "Tipo de estudio desconocido",
    "case_opinion": "Caso u opinión",
}
_REVIEWS = {"meta_analysis", "systematic_review", "narrative_review"}


def _participants(n: int | None) -> ScorePart:
    if n is None:
        return ScorePart("participantes", "Participantes: sin dato", 0, 20)
    points = 20 if n >= 100 else 16 if n >= 40 else 11 if n >= 20 else 6 if n >= 10 else 2
    return ScorePart("participantes", f"{n} participantes", points, 20)


def _duration(weeks: float | None) -> ScorePart:
    if weeks is None:
        return ScorePart("duracion", "Duración: sin dato", 0, 10)
    if weeks <= 0:
        return ScorePart("duracion", "Una sola sesión", 0, 10)
    points = 10 if weeks >= 12 else 8 if weeks >= 8 else 5 if weeks >= 4 else 2
    return ScorePart("duracion", f"{weeks:g} semanas", points, 10)


def _included(n: int | None) -> ScorePart:
    if n is None:
        return ScorePart("estudios_incluidos", "Estudios incluidos: sin dato", 0, 10)
    points = 10 if n >= 10 else 6 if n >= 5 else 3
    return ScorePart("estudios_incluidos", f"{n} estudios incluidos", points, 10)


def _citations(citations: int, published: date, today: date) -> ScorePart:
    age_days = (today - published).days
    if age_days < 365:
        return ScorePart("citas", "Citas: demasiado reciente", 10, 20)
    per_year = citations / (age_days / 365.25)
    if per_year >= 10:
        points = 20
    elif per_year >= 5:
        points = 15
    elif per_year >= 2:
        points = 10
    elif per_year > 0:
        points = 5
    else:
        points = 0
    return ScorePart("citas", f"{citations} citas", points, 20)


def score_study(study: Study, today: date) -> Score:
    provisional = study.summary is None
    if study.retracted:
        return Score(0, provisional, [ScorePart("retractado", "Estudio retractado", 0, 100)])
    design = study.design if study.design in DESIGN_POINTS else "unknown"
    third = (
        _included(study.included_studies)
        if design in _REVIEWS
        else _duration(study.duration_weeks)
    )
    parts = [
        ScorePart("tipo", _DESIGN_LABELS[design], DESIGN_POINTS[design], 50),
        _participants(study.participants),
        third,
        _citations(study.citations, study.published, today),
    ]
    return Score(sum(p.points for p in parts), provisional, parts)
