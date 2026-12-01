"""Datos de ejemplo y dobles de prueba compartidos."""

from datetime import date, datetime, timezone

from gymsci.models import Study, Summary

NOW = datetime(2026, 12, 1, 5, 0, tzinfo=timezone.utc)
ID = "doi:10.1/a"


def make_summary(**overrides) -> Summary:
    values = dict(
        title_es="Título en español",
        one_line="Conclusión.",
        why="Porque sí.",
        limitations=["Pocos participantes"],
        source="abstract",
        model="modelo-de-prueba",
        generated_at=NOW,
    )
    values.update(overrides)
    return Summary(**values)


def make_study(**overrides) -> Study:
    values = dict(
        id=ID,
        source="MED",
        source_id="1",
        title="Resistance training study",
        abstract="Participants performed resistance training.",
        published=date(2024, 1, 15),
        doi="10.1/a",
    )
    values.update(overrides)
    return Study(**values)
