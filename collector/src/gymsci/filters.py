"""Primer filtro por reglas: solo adultos sanos, estudios revisados y con resumen."""

import re

from gymsci.models import Study


def _rx(*patterns: str) -> re.Pattern:
    return re.compile(r"\b(?:" + "|".join(patterns) + r")\b", re.IGNORECASE)


_LANGUAGES = {"eng", "spa"}
_ANIMAL_TITLE = _rx(r"rats?", r"mice", r"mouse", r"murine", r"rodents?", r"porcine", r"bovine",
                    r"broilers?", r"pigs?", r"piglets?", r"horses?", r"dogs?", r"zebrafish",
                    r"in vitro", r"myotubes?", r"C2C12")
_MINORS_TITLE = _rx(r"children", r"childhood", r"adolescents?", r"p(?:a)?ediatric", r"school-?aged?",
                    r"prepubertal", r"niños", r"adolescentes")
_MINOR_MESH = {"child", "child, preschool", "adolescent", "infant"}
_ADULT_MESH = {"adult", "young adult", "middle aged", "aged", "aged, 80 and over"}
_DISEASE = _rx(
    r"patients?", r"cancer", r"neoplasms?", r"tumou?rs?", r"stroke", r"copd",
    r"pulmonary disease, chronic obstructive", r"diabet(?:es|ic)", r"osteoarthritis", r"arthritis",
    r"sarcopenia", r"sarcopenic", r"rehabilitation", r"injury", r"injuries", r"surgery", r"surgical",
    r"disease", r"diseases", r"dialysis", r"fibromyalgia", r"parkinson(?:'s)?", r"alzheimer(?:'s)?",
    r"multiple sclerosis", r"pacientes", r"prediabet\w*", r"dystrophy", r"spinal muscular atrophy",
    r"h(?:a)?emophilia",
)
# Condiciones y poblaciones clínicas ajenas a entrenar en el gimnasio (solo en el título).
_OFF_TOPIC_TITLE = _rx(
    r"hypothyroid\w*", r"hiv", r"dysmenorrh\w*", r"pregnan\w*", r"gestational", r"postpartum",
    r"infertil\w*", r"arterial stiffness", r"bariatric", r"gastrectomy", r"osteopor\w*",
    r"bone mineral density", r"depress\w*", r"insomnia", r"hypertensi\w*", r"blood pressure",
    r"cardiac autonomic",
)
# Demasiado amplias para MeSH, que las usa también como tema en personas sanas.
_DISEASE_TITLE_ONLY = _rx(r"syndromes?", r"disorders?")


def exclusion_reason(study: Study) -> str | None:
    if study.source == "PPR" or any(t.lower() == "preprint" for t in study.pub_types):
        return "preprint"
    languages = {x.strip().lower() for x in re.split(r"[;,]", study.language) if x.strip()}
    if languages and not languages & _LANGUAGES:
        return "idioma"
    if not study.abstract.strip():
        return "sin_resumen"
    mesh = {m.lower() for m in study.mesh}
    if ("animals" in mesh and "humans" not in mesh) or _ANIMAL_TITLE.search(study.title):
        return "animal"
    if (mesh & _MINOR_MESH and not mesh & _ADULT_MESH) or _MINORS_TITLE.search(study.title):
        return "menores"
    if _OFF_TOPIC_TITLE.search(study.title):
        return "fuera_de_tema"
    if (_DISEASE.search(study.title) or _DISEASE_TITLE_ONLY.search(study.title)
            or any(_DISEASE.search(m) for m in study.mesh)):
        return "enfermedad"
    return None
