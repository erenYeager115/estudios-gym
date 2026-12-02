import json

import pytest

from factories import FakeResponse, FakeSession
from gymsci.gemini import GeminiClient, GeminiError, QuotaExhausted

SCHEMA = {"type": "object"}


def _answer(text='{"a": 1}', status="completed", steps=None):
    if steps is None:
        steps = [{"type": "model_output", "content": [{"type": "text", "text": text}]}]
    return FakeResponse(payload={"status": status, "steps": steps})


class Clock:
    def __init__(self):
        self.now = 1000.0
        self.sleeps = []

    def __call__(self):
        return self.now

    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.now += seconds


def _client(session, clock=None, **kwargs):
    clock = clock or Clock()
    kwargs.setdefault("model", "gemini-4-hydrogen")
    return GeminiClient(session, "CLAVE", sleep=clock.sleep, clock=clock, **kwargs)


def _models_asked(session):
    return [request[2]["json"]["model"] for request in session.requests]


def test_sends_expected_request():
    session = FakeSession([_answer()])
    _client(session).generate_json("hola", SCHEMA)
    method, url, kwargs = session.requests[0]
    assert (method, url) == ("POST", "https://generativelanguage.googleapis.com/v1beta/interactions")
    assert kwargs["headers"]["x-goog-api-key"] == "CLAVE"
    assert kwargs["headers"]["Api-Revision"] == "2026-05-20"
    body = kwargs["json"]
    assert body == {"model": "gemini-4-hydrogen", "input": "hola", "store": False,
                    "response_format": {"type": "text", "mime_type": "application/json", "schema": SCHEMA}}
    assert "CLAVE" not in url and "CLAVE" not in json.dumps(body)


def test_parses_json_from_model_output():
    steps = [{"type": "thought", "content": [{"type": "text", "text": "pienso"}]},
             {"type": "model_output", "content": [{"type": "text", "text": '{"a":'},
                                                  {"type": "text", "text": " 2}"}]}]
    assert _client(FakeSession([_answer(steps=steps)])).generate_json("x", SCHEMA) == {"a": 2}


@pytest.mark.parametrize("response", [
    _answer(status="failed"),
    _answer(text="no es json"),
    _answer(text="[1, 2]"),
    _answer(steps=[]),
    _answer(steps=[None]),
    FakeResponse(text="<html>"),
    FakeResponse(400),
])
def test_bad_answers_raise_GeminiError(response):
    with pytest.raises(GeminiError):
        _client(FakeSession([response])).generate_json("x", SCHEMA)


def test_persistent_429_raises_QuotaExhausted():
    session = FakeSession([FakeResponse(429)])
    with pytest.raises(QuotaExhausted):
        _client(session).generate_json("x", SCHEMA)
    assert session.calls == 4


@pytest.mark.parametrize("status", [401, 403])
def test_rejected_key_stops_the_ai_stage(status):
    with pytest.raises(QuotaExhausted):
        _client(FakeSession([FakeResponse(status)])).generate_json("x", SCHEMA)


def test_error_message_explains_the_cause_without_leaking_the_key():
    body = '{"error": {"message": "Key CLAVE is overloaded"}}'
    with pytest.raises(QuotaExhausted) as error:
        _client(FakeSession([FakeResponse(503, text=body)])).generate_json("x", SCHEMA)
    assert "overloaded" in str(error.value) and "CLAVE" not in str(error.value)


def test_overloaded_service_gets_long_waits_before_giving_up():
    clock = Clock()
    session = FakeSession([FakeResponse(503)])
    with pytest.raises(QuotaExhausted):
        _client(session, clock).generate_json("x", SCHEMA)
    assert clock.sleeps == [15, 30, 60]


def test_moves_to_the_next_model_when_one_is_overloaded_and_remembers_it():
    session = FakeSession([FakeResponse(503)] * 4 + [_answer('{"a": 1}'), _answer('{"a": 2}')])
    client = _client(session, model="uno, dos")
    assert client.generate_json("x", SCHEMA) == {"a": 1}
    assert client.model == "dos"
    assert client.generate_json("x", SCHEMA) == {"a": 2}
    assert _models_asked(session) == ["uno"] * 4 + ["dos"] * 2


@pytest.mark.parametrize("status", [429, 404])
def test_moves_to_the_next_model_when_one_has_no_quota_or_does_not_exist(status):
    attempts = 4 if status == 429 else 1  # un 404 no se reintenta
    session = FakeSession([FakeResponse(status)] * attempts + [_answer()])
    client = _client(session, model="uno,dos")
    client.generate_json("x", SCHEMA)
    assert client.model == "dos"


def test_stops_when_every_model_fails():
    session = FakeSession([FakeResponse(503)])
    with pytest.raises(QuotaExhausted):
        _client(session, model="uno,dos").generate_json("x", SCHEMA)
    assert _models_asked(session) == ["uno"] * 4 + ["dos"] * 4


def test_a_rejected_key_does_not_try_other_models():
    session = FakeSession([FakeResponse(403)])
    with pytest.raises(QuotaExhausted):
        _client(session, model="uno,dos").generate_json("x", SCHEMA)
    assert session.calls == 1


def test_a_failed_answer_does_not_switch_models():
    session = FakeSession([_answer(text="no es json")])
    client = _client(session, model="uno,dos")
    with pytest.raises(GeminiError):
        client.generate_json("x", SCHEMA)
    assert client.model == "uno"


def test_service_down_stops_the_ai_stage():
    with pytest.raises(QuotaExhausted):
        _client(FakeSession([FakeResponse(503)])).generate_json("x", SCHEMA)


def test_unknown_model_stops_the_ai_stage():
    with pytest.raises(QuotaExhausted):
        _client(FakeSession([FakeResponse(404)])).generate_json("x", SCHEMA)


def test_max_calls_raises_QuotaExhausted_without_request():
    session = FakeSession([_answer()])
    client = _client(session, max_calls=1)
    client.generate_json("x", SCHEMA)
    with pytest.raises(QuotaExhausted):
        client.generate_json("x", SCHEMA)
    assert session.calls == 1 and client.calls == 1


def test_respects_min_interval():
    clock = Clock()
    client = _client(FakeSession([_answer()]), clock, min_interval=6.0)
    client.generate_json("x", SCHEMA)
    client.generate_json("x", SCHEMA)
    assert clock.sleeps == [6.0]
    assert client.model == "gemini-4-hydrogen"
