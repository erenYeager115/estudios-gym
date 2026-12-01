from datetime import date

import pytest

from factories import make_study, make_summary
from gymsci.score import score_study

TODAY = date(2026, 12, 1)
OLD = date(2024, 12, 1)  # 2 años


def test_rct_example():
    s = make_study(design="rct", participants=20, duration_weeks=12, citations=12, published=OLD)
    r = score_study(s, TODAY)
    assert r.total == 38 + 11 + 10 + 15
    assert [p.max for p in r.parts] == [50, 20, 10, 20]


def test_meta_analysis_uses_included_studies_not_duration():
    s = make_study(design="meta_analysis", participants=100, included_studies=10, citations=40, published=OLD)
    assert score_study(s, TODAY).total == 100


@pytest.mark.parametrize("n,pts", [(None, 0), (9, 2), (10, 6), (19, 6), (20, 11), (39, 11), (40, 16), (99, 16), (100, 20)])
def test_participant_bands(n, pts):
    assert score_study(make_study(participants=n), TODAY).parts[1].points == pts


@pytest.mark.parametrize("w,pts", [(None, 0), (0, 0), (1, 2), (3.9, 2), (4, 5), (7.9, 5), (8, 8), (11.9, 8), (12, 10)])
def test_duration_bands(w, pts):
    assert score_study(make_study(design="rct", duration_weeks=w), TODAY).parts[2].points == pts


@pytest.mark.parametrize("n,pts", [(None, 0), (4, 3), (5, 6), (9, 6), (10, 10)])
def test_included_bands(n, pts):
    s = make_study(design="systematic_review", included_studies=n)
    assert score_study(s, TODAY).parts[2].points == pts


@pytest.mark.parametrize("c,pts", [(0, 0), (1, 5), (4, 10), (10, 15), (19, 15), (20, 20)])
def test_citations_per_year(c, pts):
    assert score_study(make_study(citations=c, published=OLD), TODAY).parts[3].points == pts


def test_recent_study_gets_neutral_citations():
    p = score_study(make_study(citations=0, published=date(2026, 6, 1)), TODAY).parts[3]
    assert p.points == 10 and "demasiado reciente" in p.label


def test_retracted_is_zero():
    r = score_study(make_study(design="meta_analysis", retracted=True), TODAY)
    assert r.total == 0
    assert [p.factor for p in r.parts] == ["retractado"]


def test_provisional_until_summarized():
    assert score_study(make_study(), TODAY).provisional is True
    assert score_study(make_study(summary=make_summary()), TODAY).provisional is False


def test_missing_data_is_labelled():
    r = score_study(make_study(design="rct"), TODAY)
    assert "sin dato" in r.parts[1].label and "sin dato" in r.parts[2].label
