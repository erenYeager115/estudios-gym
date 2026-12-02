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
    (dict(title="Physical exercise training for type 3 spinal muscular atrophy."), "enfermedad"),
    (dict(title="Interventions for Reversing Prediabetes"), "enfermedad"),
    (dict(title="Exercise in adults with myotonic dystrophy type 1"), "enfermedad"),
    (dict(title="Training and craving in methamphetamine use disorder"), "enfermedad"),
    (dict(title="Elastic band training for metabolic syndrome components"), "enfermedad"),
    (dict(title="Resistance training in adults with haemophilia"), "enfermedad"),
    (dict(title="Exercise for primary dysmenorrhea: a network meta-analysis"), "fuera_de_tema"),
    (dict(title="Strength training and depressive symptoms in adults"), "fuera_de_tema"),
    (dict(title="Aerobic and resistance exercise on blood pressure in pregnancy"), "fuera_de_tema"),
])
def test_excluded(kw, reason):
    assert exclusion_reason(make_study(**kw)) == reason


@pytest.mark.parametrize("kw", [
    dict(title="Resistance training in healthy older adults"),
    dict(mesh=["Humans", "Adolescent", "Adult"]),
    dict(mesh=["Humans", "Animals"]),
    dict(language="spa"),
    dict(title="Resistance training and mood in young adults", mesh=["Humans", "Anxiety Disorders"]),
    dict(title="Resistance training to prevent disuse muscle atrophy"),
    dict(title="Protein intake during weight loss in adults with obesity"),
    dict(abstract="Unlike patients, healthy lifters trained."),
])
def test_kept(kw):
    assert exclusion_reason(make_study(**kw)) is None
