"""Tipos compartidos por todo el recopilador. Las fechas y horas van en UTC."""

from dataclasses import dataclass, field
from datetime import date, datetime

CATEGORIES: tuple[str, ...] = (
    "pecho", "espalda", "hombros", "biceps", "triceps", "antebrazo", "abdomen",
    "gluteos", "cuadriceps", "isquiotibiales", "gemelos", "general",
    "proteina", "creatina", "cafeina", "otros_suplementos", "dieta_energia",
)

DESIGN_POINTS: dict[str, int] = {
    "meta_analysis": 50,
    "systematic_review": 45,
    "rct": 38,
    "trial": 28,
    "observational": 18,
    "narrative_review": 10,
    "unknown": 10,
    "case_opinion": 5,
}

VERDICTS: tuple[str, ...] = ("confirma", "amplia", "contradice", "sin_relacion")


@dataclass
class Summary:
    title_es: str
    one_line: str
    why: str
    limitations: list[str]
    source: str  # "fulltext" o "abstract"
    model: str
    generated_at: datetime


@dataclass
class Study:
    id: str
    source: str
    source_id: str
    title: str
    abstract: str
    published: date
    doi: str | None = None
    pmid: str | None = None
    pmcid: str | None = None
    authors: str = ""
    journal: str = ""
    language: str = "eng"
    pub_types: list[str] = field(default_factory=list)
    mesh: list[str] = field(default_factory=list)
    keywords: list[str] = field(default_factory=list)
    design: str = "unknown"
    categories: list[str] = field(default_factory=list)
    participants: int | None = None
    duration_weeks: float | None = None
    included_studies: int | None = None
    citations: int = 0
    retracted: bool = False
    references: list[str] = field(default_factory=list)
    openalex_id: str | None = None
    web_url: str = ""
    pdf_url: str | None = None
    open_fulltext: bool = False
    summary: Summary | None = None
    summary_attempts: int = 0
    excluded: bool = False
    enriched_at: datetime | None = None


@dataclass
class Evidence:
    older_id: str
    newer_id: str
    verdict: str
    explanation: str
    created_at: datetime


@dataclass
class ScorePart:
    factor: str
    label: str
    points: int
    max: int


@dataclass
class Score:
    total: int
    provisional: bool
    parts: list[ScorePart]
