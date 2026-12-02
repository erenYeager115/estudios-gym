"""Cliente mínimo de la API Interactions de Gemini con respuesta en JSON."""

import json
import logging
import time

from gymsci import http

log = logging.getLogger(__name__)

URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
# Modelos con capa gratuita, por orden de preferencia. Cada uno tiene su propio cupo
# y puede saturarse por separado, así que se pasa al siguiente cuando falla.
DEFAULT_MODELS = "gemini-3.8-flash,gemini-4-hydrogen,gemini-3.6-flash,gemini-3.5-flash-lite"


class QuotaExhausted(Exception):
    """No tiene sentido seguir llamando en esta ejecución (cupo, clave o servicio)."""


class GeminiError(Exception):
    """Falló esta petición concreta; las siguientes pueden funcionar."""


class GeminiClient:
    def __init__(self, session, api_key: str, model: str = DEFAULT_MODELS,
                 min_interval: float = 6.0, max_calls: int = 500,
                 sleep=time.sleep, clock=time.monotonic):
        self._models = [m.strip() for m in model.split(",") if m.strip()]
        if not self._models:
            raise ValueError("hace falta al menos un modelo")
        self._next = 0
        self.model = self._models[0]  # el que respondió por última vez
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
        headers = {"x-goog-api-key": self._api_key, "Api-Revision": "2026-05-20"}
        last = "ningún modelo disponible"
        while self._next < len(self._models):
            name = self._models[self._next]
            body = {
                "model": name,
                "input": prompt,
                "store": False,
                "response_format": {"type": "text", "mime_type": "application/json",
                                    "schema": schema},
            }
            try:
                # Un servicio sobrecargado (503) necesita esperas largas antes de rendirse.
                response = http.request(self._session, "POST", URL, headers=headers, json=body,
                                        timeout=180, backoff=15, sleep=self._sleep)
            except http.HttpError as error:
                last = f"{name}: {str(error).replace(self._api_key, '***')}"
                if error.status in (401, 403) or error.status is None:
                    raise QuotaExhausted(last) from None
                if error.status in (404, 429) or error.status >= 500:
                    # sin cupo, inexistente o saturado: se prueba otro modelo
                    log.warning("Gemini: se descarta %s", last)
                    self._next += 1
                    continue
                raise GeminiError(last) from None
            self.model = name
            return _parse(response)
        raise QuotaExhausted(last)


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
