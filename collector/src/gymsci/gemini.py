"""Cliente mínimo de la API Interactions de Gemini con respuesta en JSON."""

import json
import time

from gymsci import http

URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
DEFAULT_MODEL = "gemini-4-hydrogen"


class QuotaExhausted(Exception):
    """No tiene sentido seguir llamando en esta ejecución (cupo, clave o servicio)."""


class GeminiError(Exception):
    """Falló esta petición concreta; las siguientes pueden funcionar."""


class GeminiClient:
    def __init__(self, session, api_key: str, model: str = DEFAULT_MODEL,
                 min_interval: float = 6.0, max_calls: int = 500,
                 sleep=time.sleep, clock=time.monotonic):
        self.model = model
        self.calls = 0
        self._session = session
        self._api_key = api_key
        self._min_interval = min_interval
        self._max_calls = max_calls
        self._sleep = sleep
        self._clock = clock
        self._last_call: float | None = None

    def generate_json(self, prompt: str, schema: dict) -> dict:
        if self.calls >= self._max_calls:
            raise QuotaExhausted("alcanzado el máximo de llamadas de esta ejecución")
        if self._last_call is not None:
            wait = self._min_interval - (self._clock() - self._last_call)
            if wait > 0:
                self._sleep(wait)
        self.calls += 1
        self._last_call = self._clock()
        body = {
            "model": self.model,
            "input": prompt,
            "store": False,
            "response_format": {"type": "text", "mime_type": "application/json", "schema": schema},
        }
        headers = {"x-goog-api-key": self._api_key, "Api-Revision": "2026-05-20"}
        try:
            response = http.request(self._session, "POST", URL, headers=headers, json=body,
                                    timeout=180, backoff=15, sleep=self._sleep)
        except http.HttpError as error:
            # Un servicio sobrecargado (503) necesita esperas largas antes de rendirse.
            message = str(error).replace(self._api_key, "***")
            if error.status in (401, 403, 404, 429) or error.status is None or error.status >= 500:
                raise QuotaExhausted(message) from None
            raise GeminiError(message) from None
        return _parse(response)


def _parse(response) -> dict:
    try:
        payload = response.json()
        if payload["status"] != "completed":
            raise GeminiError(f"respuesta en estado {payload['status']}")
        text = "".join(
            part["text"]
            for step in payload["steps"] if step["type"] == "model_output"
            for part in step["content"] if part["type"] == "text"
        )
        result = json.loads(text)
    except (ValueError, KeyError, TypeError):
        raise GeminiError("respuesta de Gemini no reconocida") from None
    if not isinstance(result, dict):
        raise GeminiError("la respuesta no es un objeto JSON")
    return result
