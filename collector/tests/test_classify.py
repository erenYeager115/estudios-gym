import pytest

from factories import make_study
from gymsci.classify import classify_categories, classify_design


@pytest.mark.parametrize("types,title,expected", [
    (["Meta-Analysis", "Systematic Review"], "x", "meta_analysis"),
    (["systematic-review"], "x", "systematic_review"),
    (["Randomized Controlled Trial"], "x", "rct"),
    (["Clinical Trial"], "x", "trial"),
    (["Observational Study"], "x", "observational"),
    (["review-article", "Review"], "x", "narrative_review"),
    (["Editorial"], "x", "case_opinion"),
    (["Journal Article"], "Creatine and strength: a systematic review and meta-analysis", "meta_analysis"),
    (["Review"], "Creatine and strength: a systematic review", "systematic_review"),
    (["Journal Article"], "A randomised trial of squat depth", "rct"),
    (["Journal Article"], "A non-randomised trial of squat depth", "unknown"),
    (["Journal Article"], "Squat depth: study protocol for a randomised trial", "unknown"),
    (["Journal Article"], "A cross-sectional study of lifters", "observational"),
    (["Journal Article"], "Squat depth", "unknown"),
])
def test_design(types, title, expected):
    assert classify_design(types, title) == expected


def test_hamstring_study():
    s = make_study(title="Seated versus prone leg curl training and hamstring hypertrophy")
    assert classify_categories(s) == ["isquiotibiales"]


def test_multiple_and_nutrition():
    s = make_study(title="Creatine supplementation on bench press and biceps curl")
    assert set(classify_categories(s)) == {"pecho", "biceps", "creatina"}


def test_general_when_no_muscle():
    s = make_study(title="Weekly volume in resistance training", abstract="")
    assert classify_categories(s) == ["general"]


def test_chest_word_does_not_match_inside_other_words():
    s = make_study(title="Backward planning of resistance training", abstract="")
    assert "espalda" not in classify_categories(s)


@pytest.mark.parametrize("title,expected", [
    ("Biceps femoris architecture after training", ["isquiotibiales"]),
    ("Triceps surae adaptations to training", ["gemelos"]),
    ("Back squat depth and training", ["cuadriceps"]),
    ("Abdominal fat and resistance training", ["general"]),
    ("Whey protein and resistance training", ["proteina"]),
    ("Muscle protein synthesis after resistance exercise", ["general"]),
])
def test_ambiguous_terms(title, expected):
    assert classify_categories(make_study(title=title, abstract="")) == expected


def test_abstract_needs_three_mentions():
    twice = make_study(title="Training study", abstract="Quadriceps size rose. Quadriceps strength too.")
    thrice = make_study(title="Training study",
                        abstract="Quadriceps size rose. Quadriceps strength too. Quadriceps fatigue fell.")
    assert classify_categories(twice) == ["general"]
    assert classify_categories(thrice) == ["cuadriceps"]


def test_more_than_three_muscles_means_no_specific_muscle():
    s = make_study(title="Pectoralis, latissimus, deltoid and biceps training", abstract="")
    assert classify_categories(s) == ["general"]


def test_limit_muscles_keeps_nutrition():
    from gymsci.classify import limit_muscles
    many = ["pecho", "espalda", "hombros", "biceps", "creatina"]
    assert limit_muscles(many) == ["creatina"]
    assert limit_muscles(["pecho", "creatina"]) == ["pecho", "creatina"]


def test_keywords_count():
    s = make_study(title="Training study", abstract="", keywords=["Gluteus maximus"])
    assert classify_categories(s) == ["gluteos"]
