import pytest

from factories import make_study
from gymsci.filters import exclusion_reason


@pytest.mark.parametrize("kw,reason", [
    (dict(source="PPR"), "preprint"),
    (dict(language="ger"), "idioma"),
    (dict(abstract=""), "sin_resumen"),
    (dict(mesh=["Animals", "Rats"]), "animal"),
    (dict(title="Strength training in mice"), "animal"),
    (dict(mesh=["Humans", "Child"]), "menores"),
    (dict(title="Resistance training in adolescents"), "menores"),
    (dict(title="Resistance training in patients with COPD"), "enfermedad"),
    (dict(title="Exercise rehabilitation after ACL surgery"), "enfermedad"),
    (dict(mesh=["Humans", "Diabetes Mellitus, Type 2"]), "enfermedad"),
])
def test_excluded(kw, reason):
    assert exclusion_reason(make_study(**kw)) == reason


@pytest.mark.parametrize("kw", [
    dict(title="Resistance training in healthy older adults"),
    dict(mesh=["Humans", "Adolescent", "Adult"]),
    dict(mesh=["Humans", "Animals"]),
    dict(language="spa"),
    dict(abstract="Unlike patients, healthy lifters trained."),
])
def test_kept(kw):
    assert exclusion_reason(make_study(**kw)) is None
