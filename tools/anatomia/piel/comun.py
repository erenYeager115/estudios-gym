"""Lo que comparten los scripts de la piel: el cuerpo de la app con su esqueleto y cuatro cuentas (solo numpy)."""
import json
import struct
import sys
from pathlib import Path

import numpy as np

ANATOMIA = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ANATOMIA))
import convertir  # noqa: E402
import cuerpo  # noqa: E402
import malla  # noqa: E402
import pesos  # noqa: E402

RECURSOS = ANATOMIA.parents[1] / "android/app/src/main/assets"
BIN = RECURSOS / "anatomy.bin"

_b = BIN.read_bytes()
CABECERA = json.loads(_b[8:8 + struct.unpack("<I", _b[4:8])[0]])
ESQ = CABECERA["skeleton"]
JUNTAS = {j["id"]: j for j in ESQ["joints"]}
NOMBRES = [j["id"] for j in ESQ["joints"]]
NUM = {n: i for i, n in enumerate(NOMBRES)}
# el segmento del otro lado de cada uno (los del centro, ellos mismos)
ESPEJO = np.array([NUM[n[:-1] + {"L": "R", "R": "L"}[n[-1]]] if n[-2:] in ("_L", "_R") else NUM[n] for n in NOMBRES])


def suave(x, a, b):
    """0 hasta a, 1 desde b y una curva suave entre medias."""
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)
