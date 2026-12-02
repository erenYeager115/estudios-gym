"""Peticiones HTTP con reintentos. Los errores nunca incluyen cabeceras ni parámetros."""

import json
import time

import requests

USER_AGENT = "gymsci-collector"
_MAX_WAIT = 120


class HttpError(Exception):
    def __init__(self, status: int | None, detail: str = ""):
        self.status = status
        message = f"error HTTP {status}" if status is not None else "error de red o de respuesta"
        super().__init__(f"{message}: {detail}" if detail else message)


def _wait_seconds(response, attempt: int, backoff: int) -> int:
    value = response.headers.get("Retry-After", "") if response is not None else ""
    seconds = int(value) if value.isdigit() else backoff * 2 ** attempt
    return min(seconds, _MAX_WAIT)


def _snippet(response) -> str:
    """Explicación breve que da el servicio; ayuda a saber por qué falla."""
    text = getattr(response, "text", "") or ""
    try:
        message = json.loads(text)["error"]["message"]
        text = message if isinstance(message, str) else text
    except (ValueError, KeyError, TypeError):
        pass
    return " ".join(text.split())[:200]


def request(session, method: str, url: str, *, retries: int = 3, backoff: int = 2,
            sleep=time.sleep, **kwargs) -> requests.Response:
    headers = {"User-Agent": USER_AGENT, **kwargs.pop("headers", {})}
    kwargs.setdefault("timeout", 90)
    for attempt in range(retries + 1):
        try:
            response = session.request(method, url, headers=headers, **kwargs)
        except requests.RequestException as error:
            response, status, detail = None, None, type(error).__name__
        else:
            status, detail = response.status_code, ""
            if status < 400:
                return response
            detail = _snippet(response)
            if status != 429 and status < 500:
                break
        if attempt < retries:
            sleep(_wait_seconds(response, attempt, backoff))
    # `from None`: la excepción original puede contener la URL con la clave.
    raise HttpError(status, detail) from None
