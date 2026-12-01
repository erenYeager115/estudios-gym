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


class FakeResponse:
    def __init__(self, status: int = 200, payload=None, text: str = "", headers=None):
        self.status_code = status
        self._payload = payload
        self.text = text
        self.content = text.encode("utf-8")
        self.headers = headers or {}

    def json(self):
        if self._payload is None:
            raise ValueError("sin JSON")
        return self._payload


class FakeSession:
    """Devuelve las respuestas en orden; la última se repite. Admite excepciones."""

    def __init__(self, responses: list):
        self.responses = list(responses)
        self.calls = 0
        self.requests: list[tuple[str, str, dict]] = []

    def request(self, method: str, url: str, **kwargs):
        self.requests.append((method, url, kwargs))
        response = self.responses[min(self.calls, len(self.responses) - 1)]
        self.calls += 1
        if isinstance(response, Exception):
            raise response
        return response
