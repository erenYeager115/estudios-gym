"""Tipo de estudio y categorías a partir de reglas. La IA las corrige al resumir."""

import re

from gymsci.models import CATEGORIES, Study


def _rx(*patterns: str) -> re.Pattern:
    return re.compile(r"\b(?:" + "|".join(patterns) + r")\b", re.IGNORECASE)


_MUSCLES = {
    "pecho": _rx(r"pectoral(?:is|es)?", r"chest press", r"bench[- ]press", r"pecho", r"press de banca"),
    "espalda": _rx(
        r"latissimus", r"lats", r"upper back", r"lower back", r"back muscles?",
        r"lat[- ]?pull[- ]?downs?", r"pull[- ]?downs?", r"(?:seated|bent[- ]over|barbell) rows?",
        r"trapezius", r"erector spinae", r"espalda", r"dorsal(?:es)? anchos?",
    ),
    "hombros": _rx(r"shoulders?", r"delto(?:id|ids|ideus)", r"overhead press", r"military press",
                   r"lateral raises?", r"hombros?", r"deltoides"),
    "biceps": _rx(r"biceps(?!\s+femoris)", r"bíceps(?!\s+femoral)", r"elbow flex(?:or|ors|ion)",
                  r"(?:arm|preacher) curls?"),
    "triceps": _rx(r"triceps(?!\s+surae)", r"tríceps(?!\s+sural)", r"elbow extens(?:or|ors|ion)",
                   r"skull crushers?"),
    "antebrazo": _rx(r"forearms?", r"wrist (?:flex|extens|curl)\w*", r"antebrazos?"),
    "abdomen": _rx(r"abdominal(?!\s+(?:fat|adipos\w*|obesity|pain|surgery))", r"abdominals",
                   r"rectus abdominis", r"oblique muscles?", r"core (?:training|stability|muscles?|exercises?)",
                   r"crunch(?:es)?", r"abdomen", r"abdominales"),
    "gluteos": _rx(r"glutes?", r"glute(?:al|us)(?: \w+)?", r"hip thrusts?", r"glúteos?"),
    "cuadriceps": _rx(r"quadriceps", r"vast(?:us|i)", r"rectus femoris", r"knee extens(?:or|ors|ion)",
                      r"leg extensions?", r"squats?", r"squatting", r"leg[- ]press", r"cuádriceps",
                      r"sentadillas?"),
    "isquiotibiales": _rx(r"hamstrings?", r"biceps femoris", r"semitendinosus", r"semimembranosus",
                          r"leg curls?", r"nordic (?:hamstring|curl)s?", r"romanian deadlifts?",
                          r"knee flex(?:or|ors|ion)", r"curl femoral", r"isquio(?:s|tibiales)?"),
    "gemelos": _rx(r"calf(?: raises?)?", r"calves", r"gastrocnemius", r"soleus", r"triceps surae",
                   r"plantar[- ]?flex(?:or|ors|ion)", r"gemelos?", r"sóleo"),
}

_NUTRITION = {
    "proteina": _rx(
        r"protein[- ](?:supplement\w*|intake|ingestion|consumption|dose|dosing|timing|diets?)",
        r"high[- ]protein", r"(?:plant|dairy|soy|milk|pea)[- ]protein", r"whey", r"casein",
        r"leucine", r"amino acid supplement\w*",
        r"(?:suplementación|ingesta|consumo) (?:con |de )?proteínas?",
    ),
    "creatina": _rx(r"creatine(?!\s+kinase)", r"creatina(?!\s+(?:quinasa|cinasa))"),
    "cafeina": _rx(r"caffeine", r"coffee", r"cafeína"),
    "otros_suplementos": _rx(
        r"beta[- ]alanine", r"citrulline", r"nitrate", r"beetroot", r"HMB", r"hydroxy[- ]?methylbutyrate",
        r"ashwagandha", r"bicarbonate", r"omega[- ]?3", r"vitamin D", r"dietary supplement\w*",
        r"pre[- ]?workout", r"multi[- ]ingredient",
    ),
    "dieta_energia": _rx(
        r"energy (?:intake|deficit|restriction|availability|surplus|balance)", r"cal[o]?ric (?:restriction|deficit)",
        r"calorie\w*", r"diets?", r"dietary (?:carbohydrate|fat|pattern)s?", r"ketogenic",
        r"carbohydrate (?:intake|supplementation|ingestion|periodi[sz]ation)", r"intermittent fasting",
        r"time[- ]restricted (?:eating|feeding)", r"dieta",
    ),
}


MAX_MUSCLES = 3


def _match_group(group: dict, strong: str, abstract: str, mentions: int = 2) -> list[str]:
    found = [code for code, rx in group.items() if rx.search(strong)]
    if found:
        return found
    return [code for code, rx in group.items() if len(rx.findall(abstract)) >= mentions]


def limit_muscles(categories) -> list[str]:
    """Un estudio de más de 3 músculos trata del cuerpo entero: se queda sin músculo concreto."""
    if len([c for c in categories if c in _MUSCLES]) <= MAX_MUSCLES:
        return list(categories)
    return [c for c in categories if c not in _MUSCLES]


def classify_categories(study: Study) -> list[str]:
    strong = " . ".join([study.title, *study.keywords])
    found = set(_match_group(_MUSCLES, strong, study.abstract, mentions=3))
    if len(found) > MAX_MUSCLES:
        found = set()
    found |= set(_match_group(_NUTRITION, strong, study.abstract))
    if not found:
        return ["general"]
    return [c for c in CATEGORIES if c in found]


_TITLE_PROTOCOL = _rx(r"study protocol", r"protocol for", r"a protocol")
_TITLE_META = _rx(r"meta[- ]?analys[ie]s", r"metaanálisis", r"meta-análisis")
_TITLE_SYSTEMATIC = _rx(r"systematic review", r"revisión sistemática")
_TITLE_RCT = re.compile(r"(?<!non-)(?<!non )(?<!non)\b(?:randomi[sz]ed|aleatorizado)\b", re.IGNORECASE)
_TITLE_TRIAL = _rx(r"cross-?over (?:trial|study|design)", r"controlled trial")
_TITLE_OBSERVATIONAL = _rx(r"cross-sectional", r"cohort", r"observational")


def classify_design(pub_types: list[str], title: str) -> str:
    types = {t.strip().lower() for t in pub_types}
    # Un protocolo no tiene resultados: no puede puntuar como el ensayo que anuncia.
    if _TITLE_PROTOCOL.search(title) or "clinical trial protocol" in types:
        return "unknown"
    if "meta-analysis" in types or _TITLE_META.search(title):
        return "meta_analysis"
    if types & {"systematic review", "systematic-review"} or _TITLE_SYSTEMATIC.search(title):
        return "systematic_review"
    if "randomized controlled trial" in types:
        return "rct"
    non_randomised = re.search(r"\bnon[- ]?randomi[sz]ed\b", title, re.IGNORECASE)
    if _TITLE_RCT.search(title) and not non_randomised:
        return "rct"
    if any("clinical trial" in t for t in types):
        return "trial"
    if "observational study" in types:
        return "observational"
    if types & {"review", "review-article"}:
        return "narrative_review"
    if types & {"editorial", "comment", "letter", "case reports", "case-report"}:
        return "case_opinion"
    if non_randomised:
        return "unknown"
    if _TITLE_TRIAL.search(title):
        return "trial"
    if _TITLE_OBSERVATIONAL.search(title):
        return "observational"
    return "unknown"
