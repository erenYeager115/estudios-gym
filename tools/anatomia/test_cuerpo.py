"""Pruebas de cuerpo.py (anatomy.bin v2). Desde tools/anatomia:  python -I test_cuerpo.py -v

Usan el anatomy.bin v1 del commit aacc621 (`git show aacc621:android/app/src/main/assets/anatomy.bin`),
guardado en un temporal, y lo convierten una sola vez. Después cada prueba va en su propio proceso, varias
a la vez. Para una sola:  python -I test_cuerpo.py PruebasCuerpo.test_presupuesto
"""

import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

AQUI = Path(__file__).resolve().parent
sys.path.insert(0, str(AQUI))  # -I no añade la carpeta del script
import convertir  # noqa: E402
import cuerpo  # noqa: E402
import pesos  # noqa: E402
import rig  # noqa: E402
from malla import aristas  # noqa: E402

VARIABLE = "CUERPO_CONVERTIDO"
EXCEPCIONES_ESTIRADO = (r"^(chest_.*|lats|delt_.*|rotator_cuff|teres_major|coracobrachialis|biceps_brachii|triceps_brachii|"
                        r"glute_.*|gemelli|obturator_.*|piriformis|quadratus_femoris|iliacus|psoas_major|quadriceps|"
                        r"hamstring_muscles|adductors|pectineus|sartorius|tensor_fasciae_latae)_[LR]$|^body_base_\d_C$")
COMMIT_V1 = "aacc621"  # fijo: una rama se mueve y podría dejar de llevar la v1
RUTA_V1_EN_GIT = "android/app/src/main/assets/anatomy.bin"

# Posturas de ejercicios reales para medir lo que `pesos.arreglar` no ha visto (no están en pesos.POSTURAS y no hay que copiarlas
# allí). Escritas a mano: arriba, a media altura y abajo de cada ejercicio, con agarres y aperturas distintos.
APARTE = {
    "sentadilla con barra": {"hip": {"flex": 120, "abd": 20, "rot": 20}, "knee": {"flex": 130}, "ankle": {"flex": -20},
                             "lumbar": {"flex": 15}, "scapula": {"retr": 15, "elev": 5},
                             "shoulder": {"flex": -45, "abd": 50, "rot": 80}, "elbow": {"flex": 140}},
    "sentadilla frontal": {"hip": {"flex": 112, "abd": 18, "rot": 12}, "knee": {"flex": 128}, "ankle": {"flex": -18},
                           "scapula": {"uprot": 25}, "shoulder": {"flex": 70, "abd": 10}, "elbow": {"flex": 135}},
    "sentadilla sumo": {"hip": {"flex": 95, "abd": 40, "rot": 40}, "knee": {"flex": 105}, "lumbar": {"flex": 8}},
    "sentadilla, punta afuera": {"hip": {"flex": 110, "abd": 30, "rot": 30}, "knee": {"flex": 120}},
    "peso muerto": {"hip": {"flex": 95, "abd": 5}, "knee": {"flex": 50}, "lumbar": {"flex": 10}, "shoulder": {"flex": 60},
                    "forearm": {"pron": 80}},
    "peso muerto rumano": {"hip": {"flex": 100}, "knee": {"flex": 15}, "shoulder": {"flex": 80}, "neck": {"flex": -15}},
    "zancada": {"hip_R": {"flex": 100, "rot": 5}, "knee_R": {"flex": 100}, "hip_L": {"flex": -20}, "knee_L": {"flex": 95},
                "ankle_L": {"flex": -15}, "toes_L": {"flex": -50}},
    "prensa": {"hip": {"flex": 115, "abd": 25, "rot": 15}, "knee": {"flex": 110}, "lumbar": {"flex": 20}},
    "banca abajo, agarre ancho": {"scapula": {"retr": 15}, "shoulder": {"flex": -20, "abd": 75, "rot": 85},
                                  "elbow": {"flex": 95}, "forearm": {"pron": 90}, "hip": {"flex": 60, "abd": 30},
                                  "knee": {"flex": 90}},
    "banca abajo, agarre cerrado": {"scapula": {"retr": 12}, "shoulder": {"flex": -30, "abd": 35, "rot": 40},
                                    "elbow": {"flex": 120}, "forearm": {"pron": 90}},
    "banca a media altura": {"scapula": {"retr": 5, "uprot": 8}, "shoulder": {"flex": 35, "abd": 45, "rot": 55},
                             "elbow": {"flex": 70}, "forearm": {"pron": 90}},
    "banca arriba": {"scapula": {"retr": -8, "uprot": 20}, "shoulder": {"flex": 78, "abd": 0, "rot": 10}, "elbow": {"flex": 8},
                     "forearm": {"pron": 90}},
    "aperturas": {"scapula": {"retr": 15}, "shoulder": {"flex": -15, "abd": 85, "rot": 75}, "elbow": {"flex": 25}},
    "colgado, agarre ancho": {"scapula": {"uprot": 50, "elev": -5}, "shoulder": {"abd": 100, "rot": 60}, "elbow": {"flex": 3},
                              "forearm": {"pron": 100}},
    "colgado, agarre neutro": {"scapula": {"uprot": 57, "elev": -8}, "shoulder": {"flex": 117, "abd": 8},
                               "forearm": {"pron": 80}, "knee": {"flex": 40}},
    "dominada a media altura": {"scapula": {"uprot": 33, "elev": -8}, "shoulder": {"abd": 68, "rot": 60},
                                "elbow": {"flex": 90}, "forearm": {"pron": 100}},
    "dominada arriba": {"scapula": {"uprot": 8, "retr": 14, "elev": -12}, "shoulder": {"flex": -5, "abd": 38, "rot": 50},
                        "elbow": {"flex": 142}, "forearm": {"pron": 90}},
    "remo a una mano arriba": {"hip_R": {"flex": 75}, "knee_R": {"flex": 25}, "hip_L": {"flex": 92}, "knee_L": {"flex": 92},
                               "scapula_R": {"retr": 14}, "shoulder_R": {"flex": -48, "abd": 14}, "elbow_R": {"flex": 95},
                               "forearm_R": {"pron": 80}, "scapula_L": {"uprot": 22}, "shoulder_L": {"flex": 66},
                               "wrist_L": {"flex": -75}, "forearm_L": {"pron": 100}},
    "remo a una mano abajo": {"hip": {"flex": 82}, "knee": {"flex": 25}, "scapula_R": {"retr": -15, "uprot": 15},
                              "shoulder_R": {"flex": 72}, "forearm_R": {"pron": 80}, "thoracic": {"rot": 12}},
    "remo con barra": {"hip": {"flex": 80}, "knee": {"flex": 25}, "scapula": {"retr": 15},
                       "shoulder": {"flex": -50, "abd": 25}, "elbow": {"flex": 110}, "forearm": {"pron": 100}},
    "press militar abajo": {"scapula": {"uprot": 15}, "shoulder": {"flex": 30, "abd": 50, "rot": 60}, "elbow": {"flex": 140},
                            "forearm": {"pron": 120}},
    "press militar arriba": {"scapula": {"uprot": 54, "elev": -5}, "shoulder": {"flex": 15, "abd": 108, "rot": 35},
                             "elbow": {"flex": 8}, "forearm": {"pron": 90}},
    "elevaciones laterales": {"scapula": {"uprot": 30, "elev": -5}, "shoulder": {"abd": 62}, "elbow": {"flex": 15},
                              "forearm": {"pron": 90}},
    "tríceps tras la nuca": {"scapula": {"uprot": 55, "elev": -10}, "shoulder": {"flex": 112, "rot": 20},
                             "elbow": {"flex": 130}},
    "curl": {"shoulder": {"flex": 10}, "elbow": {"flex": 140}, "wrist": {"flex": 20}},
    "flexiones abajo": {"scapula": {"retr": 15}, "shoulder": {"flex": -10, "abd": 45, "rot": 40}, "elbow": {"flex": 105},
                        "forearm": {"pron": 120}, "wrist": {"flex": -85}, "toes": {"flex": -50}},
    "encogimiento con giro": {"lumbar": {"flex": 40, "rot": 10}, "thoracic": {"flex": 28, "rot": 28}, "neck": {"flex": 35},
                              "hip": {"flex": 90}, "knee": {"flex": 90}},
}
# Aristas junto al hombro o la cadera que solo cumplen el margen ancho (×0,1–5): tope por postura. Los 180° de hombro sin que la
# escápula acompañe no los hace ningún ejercicio; las «variadas» están repartidas al azar por todo el recorrido.
MAX_EXCEPCIONES = {"shoulder.flex 180": 1150, "shoulder.abd 180": 1150}
MAX_EXCEPCIONES_VARIADAS = 650
MAX_EXCEPCIONES_RESTO = 450
BASE_MM = (20, 32)  # lo que puede separarse el cuerpo base de lo que rellena, sobre lo de reposo: percentil 99 y máximo
SEMILLA_APARTE = 20261222
DOMINADA = "clip dominada-pronacion 0"
# Inserciones: (músculo, hueso, postura, mediana y p95 máximos en mm de lo que en reposo está a < 3 mm del hueso)
AGARRES = (
    ("hamstring_muscles", "hip_bone", "sentadilla", 6, 12), ("hamstring_muscles", "hip_bone", "remo a una mano", 6, 12),
    ("adductors", "hip_bone", "sentadilla", 5, 10), ("adductors", "femur", "sentadilla", 5, 10),
    ("glute_max", "hip_bone", "sentadilla", 5, 10), ("glute_max", "femur", "sentadilla", 5, 10),
    ("glute_med", "hip_bone", "sentadilla", 5, 10), ("glute_med", "femur", "sentadilla", 5, 10),
    ("quadriceps", "hip_bone", "sentadilla", 5, 10), ("quadriceps", "femur", "sentadilla", 5, 18),
    ("hamstring_muscles", "hip_bone", "peso muerto 0/0", 6, 12), ("glute_max", "hip_bone", "peso muerto 0/0", 5, 10),
    ("adductors", "hip_bone", "peso muerto 40/30", 5, 10), ("quadriceps", "hip_bone", "peso muerto 0/0", 5, 10),
    ("iliacus", "femur", "peso muerto 0/0", 5, 10), ("tensor_fasciae_latae", "hip_bone", "peso muerto 0/0", 5, 10),
    ("chest_mid", "humerus", "colgado", 25, 45), ("chest_mid", "humerus", "press de banca, abajo", 12, 25),
    ("chest_upper", "humerus", "colgado", 8, 18), ("chest_upper", "humerus", "press de banca, abajo", 6, 12),
    ("lats", "humerus", "colgado", 15, 35), ("lats", "humerus", "dominada, arriba", 8, 22),
    ("lats", "humerus", "remo a una mano", 10, 22), ("teres_major", "humerus", "colgado", 10, 30),
    ("triceps_brachii", "scapula", "colgado", 6, 20), ("triceps_brachii", "scapula", "press de banca, abajo", 6, 15),
    ("triceps_brachii", "scapula", "remo a una mano", 6, 15), ("biceps_brachii", "scapula", "colgado", 5, 10),
    ("delt_rear", "scapula", "colgado", 5, 10), ("delt_side", "humerus", "colgado", 5, 10),
    ("coracobrachialis", "humerus", "colgado", 5, 10),
    # y los orígenes: la escápula no puede arrancar el pectoral de las costillas ni el dorsal de la columna o la cadera
    ("chest_mid", "sternum_C", "colgado", 3, 6), ("chest_mid", "costal_cartilages", "colgado", 3, 6),
    ("chest_mid", "rib_5", "colgado", 4, 12), ("chest_mid", "costal_cartilages", "press de banca, abajo", 3, 6),
    ("chest_upper", "clavicle", "colgado", 3, 6), ("lats", "hip_bone", "colgado", 3, 6),
    ("teres_major", "scapula", "colgado", 6, 25),
    # lo mismo como se ve en la app: el principio de la dominada, con los ángulos de su IK
    ("chest_mid", "humerus", DOMINADA, 25, 45), ("chest_upper", "humerus", DOMINADA, 8, 18), ("lats", "humerus", DOMINADA, 15, 35),
    ("teres_major", "humerus", DOMINADA, 10, 30), ("triceps_brachii", "scapula", DOMINADA, 6, 20),
    ("chest_mid", "costal_cartilages", DOMINADA, 3, 6), ("chest_upper", "clavicle", DOMINADA, 3, 6), ("lats", "hip_bone", DOMINADA, 3, 6),
)
# mm² de erector que pueden asomar por detrás, entre el dorsal y el trapecio
ERECTORES_MM2 = 800
# |x| máximo en mm con los brazos arriba, por debajo del codo (en reposo: dorsal 173, pectoral 188)
SILUETA_MM = {"lats": 235, "chest_mid": 238, "chest_upper": 238, "teres_major": 232}
SILUETA_DOMINADA_MM = {"lats": 224, "chest_mid": 200, "chest_upper": 185, "teres_major": 215}

_tmp = None
_v1 = None
_v2 = None
_informe = None


def setUpModule():
    global _tmp, _v1, _v2, _informe
    if VARIABLE in os.environ:  # proceso de una sola prueba: la conversión ya está hecha
        hecho = Path(os.environ[VARIABLE])
        _tmp = Path(tempfile.mkdtemp(prefix="cuerpo_"))
        _v1, _v2 = hecho / "v1.bin", hecho / "v2.bin"
        _informe = json.loads((hecho / "informe.json").read_text(encoding="utf-8"))
        return
    _tmp = Path(tempfile.mkdtemp(prefix="cuerpo_"))
    _v1 = _tmp / "v1.bin"
    datos = subprocess.run(["git", "show", f"{COMMIT_V1}:{RUTA_V1_EN_GIT}"], cwd=AQUI, capture_output=True,
                           check=True).stdout
    _v1.write_bytes(datos)
    _v2 = _tmp / "v2.bin"
    _informe = cuerpo.convertir_v1(_v1, _v2, imprimir=False)


def tearDownModule():
    shutil.rmtree(_tmp, ignore_errors=True)


def _piezas_v1():
    return cuerpo.leer_piezas(_v1)


def _piezas_v2():
    return cuerpo.leer_piezas(_v2)


def _esqueleto():
    return convertir.leer_bin(_v2)[0]["skeleton"]


def _movida(p, duales):
    return pesos.deformar(p["v"], *p["pesos"], duales)


def _de_segmento(p, esqueleto, *segmentos):
    """Parte (0 a 1) de cada vértice que sigue a esos segmentos."""
    ids = [s["id"] for s in esqueleto["segments"]]
    idx, w = p["pesos"]
    return np.where(np.isin(idx, [ids.index(s) for s in segmentos]), w, 0).sum(axis=1) / 255


def _postura(nombre):
    return pesos.POSTURAS[nombre] if nombre in pesos.POSTURAS else pesos.SUELTAS[nombre]


def _visto_desde_detras(mallas, x=(-150, 150), z=(1000, 1300)):
    """Cuántos mm² de cada malla (v, t) se ven mirando desde detrás en ese recuadro, a un punto por mm²."""
    ancho, alto = x[1] - x[0], z[1] - z[0]
    fondo, quien = np.full((alto, ancho), -np.inf), np.full((alto, ancho), -1)
    for k, (v, t) in enumerate(mallas):
        for (ax, ay, az), (bx, by, bz), (cx, cy, cz) in (v - [x[0], 0, z[0]])[t]:
            x0, x1 = max(int(np.ceil(min(ax, bx, cx))), 0), min(int(max(ax, bx, cx)) + 1, ancho)
            z0, z1 = max(int(np.ceil(min(az, bz, cz))), 0), min(int(max(az, bz, cz)) + 1, alto)
            area = (bx - ax) * (cz - az) - (cx - ax) * (bz - az)
            if x0 >= x1 or z0 >= z1 or abs(area) < 1e-9:
                continue
            dx, dz = np.arange(x0, x1) - ax, (np.arange(z0, z1) - az)[:, None]
            b, c = (dx * (cz - az) - (cx - ax) * dz) / area, ((bx - ax) * dz - dx * (bz - az)) / area
            y, trozo = ay + b * (by - ay) + c * (cy - ay), (slice(z0, z1), slice(x0, x1))
            gana = (b >= 0) & (c >= 0) & (b + c <= 1) & (y > fondo[trozo])
            fondo[trozo][gana], quien[trozo][gana] = y[gana], k
    return np.bincount(quien[quien >= 0], minlength=len(mallas))


def _posturas_aparte():
    """APARTE más tres variaciones de cada una: cada ángulo se mueve al azar (semilla fija, desviación de 7°, 4° en la escápula y
    la columna) alrededor del ejercicio, sin salirse de los límites. No son combinaciones de extremos cualesquiera."""
    azar, salida = np.random.default_rng(SEMILLA_APARTE), {}
    for nombre, angulos in APARTE.items():
        salida[nombre] = angulos
        for k in range(3):
            salida[f"{nombre} ~{k + 1}"] = {
                j: {e: float(np.clip(x + azar.normal(0, 4 if rig.sin_lado(j) in ("scapula", *rig.CENTRALES) else 7),
                                     *rig.LIMITES[rig.sin_lado(j)][e])) for e, x in ejes.items()}
                for j, ejes in angulos.items()}
    return salida


def _esfera(n_anillos=40, n_gajos=50, radio=100.0, ruido=2.0, semilla=1):
    """Esfera UV cerrada (n_anillos · n_gajos + 2 vértices) con algo de ruido radial."""
    th = np.linspace(0, np.pi, n_anillos + 2)[1:-1]
    ph = np.linspace(0, 2 * np.pi, n_gajos, endpoint=False)
    T, F = np.meshgrid(th, ph, indexing="ij")
    v = np.stack([np.sin(T) * np.cos(F), np.sin(T) * np.sin(F), np.cos(T)], axis=-1).reshape(-1, 3)
    v = np.vstack([[0, 0, 1.0], v, [0, 0, -1.0]])
    tri = []
    idx = lambda a, g: 1 + a * n_gajos + g % n_gajos  # noqa: E731
    for g in range(n_gajos):
        tri.append([0, idx(0, g), idx(0, g + 1)])
        tri.append([len(v) - 1, idx(n_anillos - 1, g + 1), idx(n_anillos - 1, g)])
        for a in range(n_anillos - 1):
            tri.append([idx(a, g), idx(a + 1, g), idx(a + 1, g + 1)])
            tri.append([idx(a, g), idx(a + 1, g + 1), idx(a, g + 1)])
    r = radio + np.random.default_rng(semilla).normal(0, ruido, len(v))
    return v * r[:, None], np.array(tri)


def _diedros(pos, tri):
    """Ángulo (grados) entre las normales de cada par de triángulos que comparten arista."""
    n = np.cross(pos[tri[:, 1]] - pos[tri[:, 0]], pos[tri[:, 2]] - pos[tri[:, 0]])
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-12)
    e = np.sort(np.concatenate([tri[:, [0, 1]], tri[:, [1, 2]], tri[:, [2, 0]]]), axis=1)
    cara = np.tile(np.arange(len(tri)), 3)
    orden = np.lexsort((e[:, 1], e[:, 0]))
    e, cara = e[orden], cara[orden]
    par = np.all(e[:-1] == e[1:], axis=1)
    c = np.einsum("ij,ij->i", n[cara[:-1][par]], n[cara[1:][par]])
    return np.degrees(np.arccos(np.clip(c, -1, 1)))


def _area(p):
    q = p["v"][p["t"]]
    return np.linalg.norm(np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0]), axis=1).sum() / 2


class PruebasCuerpo(unittest.TestCase):
    def test_taubin_no_encoge(self):
        v, t = _esfera()
        self.assertGreaterEqual(len(v), 2000)
        r0 = np.linalg.norm(v, axis=1).mean()
        w = cuerpo.taubin(v, t, 10)
        r1 = np.linalg.norm(w, axis=1).mean()
        self.assertLess(abs(r1 / r0 - 1), 0.02, f"radio medio {r0:.2f} -> {r1:.2f}")
        # y suaviza de verdad: el ruido radial baja
        self.assertLess(np.linalg.norm(w, axis=1).std(), 0.6 * np.linalg.norm(v, axis=1).std())

    def test_simplificar_aristas(self):
        v, t = _esfera(ruido=0.0)
        w, s = cuerpo.simplificar_aristas(v, t, 800)
        self.assertLessEqual(len(s), 800)
        self.assertGreaterEqual(len(s), 798)
        _, cuenta = cuerpo.aristas(s)
        self.assertTrue((cuenta == 2).all())
        self.assertEqual(convertir.aristas_incoherentes(s), (0, 0))
        self.assertLess(cuerpo.distancia_a_malla(v, w, s, hasta=20.0).max(), 2.0)
        self.assertGreater(_area(dict(v=w, t=s)), 0.97 * _area(dict(v=v, t=t)))
        # una tira de un triángulo de ancho y un triángulo suelto: ni se acorta ni desaparece
        x = np.arange(41) * 2.0
        tira = np.stack([x, np.where(np.arange(41) % 2, 2.0, 0.0), np.zeros(41)], axis=1)
        tt = np.array([[i, i + 1, i + 2] if i % 2 else [i + 1, i, i + 2] for i in range(39)])
        tira = np.vstack([tira, [[0, 0, 50.0], [3, 0, 50.0], [0, 3, 50.0]]])
        tt = np.vstack([tt, [[41, 42, 43]]])
        w, s = cuerpo.simplificar_aristas(tira, tt, 1)
        self.assertLess(cuerpo.distancia_a_malla(tira, w, s, hasta=20.0).max(), 2.0)

    def test_suavizado_no_mueve_piezas(self):
        for p in _piezas_v1():
            if p["id"] in cuerpo.REMALLADAS:
                continue  # se rehacen enteras (manos, pies, cráneo, oblicuos): no se comparan vértice a vértice
            w = cuerpo.suavizar_pieza(p)
            d = np.linalg.norm(w - p["v"], axis=1)
            tope_medio = 1.5 if p["kind"] == "muscle" else 2.5
            self.assertLessEqual(d.mean(), tope_medio, f"{p['id']}: desplazamiento medio {d.mean():.2f} mm")
            self.assertLessEqual(d.max(), 6.0, f"{p['id']}: desplazamiento máximo {d.max():.2f} mm")

    def test_fidelidad_izquierda(self):
        self._fidelidad("L")

    def test_fidelidad_derecha(self):
        self._fidelidad("R")

    def test_fidelidad_centro(self):
        self._fidelidad("C")

    def _fidelidad(self, lado):
        """Cada pieza escrita frente a su malla v1, con todos los vértices: v1 -> v2 (lo que se ha
        perdido) y v2 -> v1 (lo que se ha movido o inventado), y el área que conserva."""
        antes, despues = (cuerpo._por_id(f()) for f in (_piezas_v1, _piezas_v2))
        fallos = []
        for pid, a in antes.items():
            if pid in cuerpo.MANOS_PIES + cuerpo.CRANEO or not pid.endswith("_" + lado):
                continue  # rehechas a propósito, o de otro lado
            b = despues[pid]
            ida = np.minimum(cuerpo.distancia_a_malla(a["v"], b["v"], b["t"], hasta=20.0), 20.0)
            vuelta = np.minimum(cuerpo.distancia_a_malla(b["v"], a["v"], a["t"], hasta=20.0), 20.0)
            medio = 1.5 if a["kind"] == "muscle" or pid in cuerpo.LAMINAS else 2.5
            medidas = [("v2->v1 media", vuelta.mean(), medio), ("v2->v1 máx", vuelta.max(), 6.0)]
            if pid in cuerpo.OBLICUOS + cuerpo.LAMINAS:  # en la v1 se atraviesan: al rehacerlas se funden
                caja = max(np.abs(a["v"].min(axis=0) - b["v"].min(axis=0)).max(),
                           np.abs(a["v"].max(axis=0) - b["v"].max(axis=0)).max())
                medidas += [("contorno", caja, 6.0),
                            ("v1->v2 media", ida.mean(), 3.0), ("v1->v2 p95", np.percentile(ida, 95), 6.0)]
                if a["kind"] == "bone":
                    medidas += [("v1->v2 máx", ida.max(), 6.0), ("área perdida", 1 - _area(b) / _area(a), 0.15)]
            else:
                medidas += [("v1->v2 media", ida.mean(), medio), ("v1->v2 máx", ida.max(), 6.0),
                            ("área perdida", 1 - _area(b) / _area(a), 0.15)]
            topes = getattr(cuerpo, "EXCEPCIONES_FIDELIDAD", {}).get(pid, {})
            for nombre, valor, tope in medidas:
                if valor > topes.get(nombre, tope):
                    fallos.append(f"{pid}: {nombre} {valor:.2f} > {topes.get(nombre, tope)}")
        self.assertEqual(fallos, [], f"{len(fallos)} medidas fuera de límite")

    def test_grupos_completos(self):
        piezas = _piezas_v2()
        musculos = [p for p in piezas if p["kind"] == "muscle"]
        self.assertTrue(musculos)
        for p in musculos:
            self.assertIn(p["group"], cuerpo.NOMBRES_GRUPO, p["id"])
        self.assertEqual(len(cuerpo.NOMBRES_GRUPO), 16)
        self.assertEqual({p["group"] for p in musculos}, set(cuerpo.NOMBRES_GRUPO))
        for p in piezas:
            if p["kind"] == "bone":
                self.assertEqual(p["group"], "bone", p["id"])
            elif p["kind"] == "base":
                self.assertEqual(p["group"], "base", p["id"])
        # algunos casos concretos de la tabla
        self.assertEqual(cuerpo.grupo_de("serratus_posterior_inferior_L"), "erectors")
        self.assertEqual(cuerpo.grupo_de("serratus_R"), "core")
        self.assertEqual(cuerpo.grupo_de("traps_upper_L"), "scap_retractors")
        self.assertEqual(cuerpo.grupo_de("teres_major_R"), "lats")
        self.assertEqual(cuerpo.grupo_de("forearm_flexors_L"), "forearm")
        self.assertEqual(cuerpo.grupo_de("flexor_hallucis_longus_R"), "calves")
        self.assertEqual(cuerpo.grupo_de("extensor_digitorum_longus_L"), "shin")
        # un músculo que no encaja hace fallar la conversión y el mensaje nombra el id
        raras = [dict(id="musculo_inventado_L", kind="muscle")]
        with self.assertRaises(SystemExit) as ctx:
            cuerpo.asignar_grupos(raras)
        self.assertIn("musculo_inventado_L", str(ctx.exception))

    def test_cuerpo_base_cerrado(self):
        bases = [p for p in _piezas_v2() if p["kind"] == "base"]
        self.assertEqual(sorted((p["id"], p["layer"]) for p in bases),
                         [("body_base_0_C", 0), ("body_base_1_C", 1), ("body_base_2_C", 2)])
        for p in bases:
            t = p["t"]
            _, cuenta = cuerpo.aristas(t)
            self.assertTrue((cuenta == 2).all(), f"{p['id']}: aristas con {sorted(set(cuenta.tolist()))} triángulos")
            self.assertEqual(convertir.aristas_incoherentes(t), (0, 0), f"{p['id']}: orientación incoherente")
            distintos = (t[:, 0] != t[:, 1]) & (t[:, 1] != t[:, 2]) & (t[:, 0] != t[:, 2])
            self.assertTrue(distintos.all(), f"{p['id']}: triángulos con índices repetidos")
            q = p["v"][t]
            area = np.linalg.norm(np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0]), axis=1) / 2
            self.assertGreater(area.min(), 1e-3, f"{p['id']}: triángulos sin área")
            # orientado hacia fuera y con cuerpo (al menos rellena el tórax: más de 1 litro)
            self.assertGreater(convertir.volumen_firmado(p["v"], t), 1e6, f"{p['id']}: vacío o al revés")

    def test_cuerpo_base_bajo_su_capa(self):
        piezas = _piezas_v2()
        for k in cuerpo.CAPAS:
            base = next(p for p in piezas if p["kind"] == "base" and p["layer"] == k)
            pts = np.concatenate([p["v"] for p in piezas if p["kind"] == "muscle" and p["layer"] >= k])
            dentro = cuerpo.dentro_de_malla(pts, base["v"], base["t"])
            hondo = np.zeros(len(pts), bool)
            if dentro.any():
                d = cuerpo.distancia_a_malla(pts[dentro], base["v"], base["t"], hasta=0.5)
                hondo[np.flatnonzero(dentro)[d > 0.5]] = True
            fuera = 1 - hondo.mean()
            self.assertGreaterEqual(fuera, 0.98, f"capa {k}: {hondo.sum()} vértices de músculo tapados ({1 - fuera:.2%})")

    def test_ninguna_pieza_baja_del_minimo_de_triangulos(self):
        despues = cuerpo._por_id(_piezas_v2())
        for a in _piezas_v1():
            if a["id"] not in cuerpo.REMALLADAS:
                n = len(despues[a["id"]]["t"])
                self.assertGreaterEqual(n, 0.6 * len(a["t"]), f"{a['id']}: {len(a['t'])} -> {n}")

    def test_laminas_limpias(self):
        """Cerradas, sin pliegues de ida y vuelta (de ahí salían las manchas) y sin pasar al otro lado del
        centro del cuerpo más que en la v1 (la app une ahí las dos mitades)."""
        antes, despues = (cuerpo._por_id(f()) for f in (_piezas_v1, _piezas_v2))
        for pid in cuerpo.LAMINAS:
            a, b = antes[pid], despues[pid]
            _, cuenta = cuerpo.aristas(b["t"])
            self.assertTrue((cuenta == 2).all(), f"{pid}: no es cerrada")
            self.assertLess((_diedros(b["v"], b["t"]) > 90).mean(), 0.12, f"{pid}: plegada")
            lado = 1 if pid.endswith("_L") else -1
            self.assertGreater((b["v"][:, 0] * lado).min(), min(0, (a["v"][:, 0] * lado).min()) - 0.05, pid)

    def test_un_hueso_rehecho_conserva_los_limites_de_hueso(self):
        for pid in ("scapula_L", "scapula_R"):
            self.assertIn(pid, cuerpo.LAMINAS)
            lim = cuerpo.limites_fidelidad(pid, "bone")
            self.assertEqual((lim.get("v1->v2 máx"), lim.get("área perdida")), (6.0, 0.15), pid)
        self.assertNotIn("área perdida", cuerpo.limites_fidelidad("rhomboids_L", "muscle"))

    def test_fondo_del_torax_sin_corte_recto(self):
        """En las capas 1 y 2 el borde de abajo del relleno del tórax sube hacia los lados siguiendo las costillas
        (un corte recto se veía de frente) y junto a la columna baja lo bastante para tapar por detrás."""
        ids = cuerpo._por_id(_piezas_v2())
        for k in (1, 2):
            base = ids[cuerpo.ID_BASE.format(k)]
            pesos = np.array([(i, j, 8 - i - j) for i in range(9) for j in range(9 - i)]) / 8
            v = np.einsum("pk,nkc->npc", pesos, base["v"][base["t"]]).reshape(-1, 3)  # puntos de la superficie
            v = v[(v[:, 2] > 980) & (v[:, 2] < 1300)]
            for lado in (1, -1):
                x = v[:, 0] * lado
                centro, fuera = (v[(x > a) & (x < b), 2].min() for a, b in ((50, 60), (90, 100)))
                self.assertLess(centro, 1070, f"capa {k}: no tapa por detrás")
                self.assertGreater(fuera - centro, 10, f"capa {k}: borde recto")

    def test_el_anatomy_bin_de_la_app_es_el_de_la_herramienta(self):
        """La conversión sale igual byte a byte: si falla, cambió la herramienta y falta regenerar el archivo."""
        app = AQUI.parents[1] / RUTA_V1_EN_GIT
        self.assertTrue(app.read_bytes() == _v2.read_bytes(), "anatomy.bin no es el que escribe cuerpo.py: regenéralo")

    def test_orbitas_sin_agujeritos(self):
        """El fondo de las órbitas es liso: ningún punto se hunde respecto a su alrededor."""
        p = cuerpo._por_id(_piezas_v2())["skull_C"]
        pesos = np.array([(i, j, 12 - i - j) for i in range(13) for j in range(13 - i)]) / 12
        q = np.einsum("pk,nkc->npc", pesos, p["v"][p["t"]]).reshape(-1, 3)
        for lado in (1, -1):
            fondo = np.full((16, 14), np.inf)  # y más adelantada en celdas de 1,5 mm
            c = np.floor((np.column_stack([q[:, 0] * lado, q[:, 2]]) - (15, 1499)) / 1.5).astype(int)
            d = ((c >= 0) & (c < fondo.shape)).all(axis=1)
            np.minimum.at(fondo, tuple(c[d].T), q[d, 1])
            self.assertTrue(np.isfinite(fondo).all())
            alrededor = np.minimum(np.maximum(fondo[:-6, 3:-3], fondo[6:, 3:-3]),
                                   np.maximum(fondo[3:-3, :-6], fondo[3:-3, 6:]))
            self.assertLess((fondo[3:-3, 3:-3] - alrededor).max(), 2.5, f"lado {lado}")

    def test_normales_suavizadas_solo_en_los_musculos_planos(self):
        cab, zona_v, zona_i, _, _ = convertir.leer_bin(_v2)
        self.assertEqual(set(cuerpo.RADIO_NORMALES_MM), {"traps_upper", "traps_mid", "lats", "rectus_abdominis"})
        for p in cab["pieces"]:
            v, n, t = convertir.decodificar(p, zona_v, zona_i, cuerpo.BYTES_VERTICE)
            exactas = convertir.calcular_normales(v, t)
            grados = np.degrees(np.arccos(np.clip((n * exactas).sum(axis=1) / np.linalg.norm(n, axis=1), -1, 1)))
            nombre = p["id"][:-2]
            if nombre not in cuerpo.RADIO_NORMALES_MM:
                self.assertLess(np.percentile(grados, 99), 3, p["id"])
                continue
            a = cuerpo.aristas(t)[0]
            a = a[(exactas[a[:, 0]] * exactas[a[:, 1]]).sum(axis=1) > 0.9]  # sin el filo entre las dos caras
            salto = [np.mean(1 - (m[a[:, 0]] * m[a[:, 1]]).sum(axis=1)) for m in (exactas, n)]
            self.assertLess(salto[1], 0.85 * salto[0], f"{p['id']}: sigue con bultos")
            self.assertLess(np.median(grados), 12, f"{p['id']}: pierde el relieve")

    def test_excepciones_de_fidelidad_con_motivo(self):
        for pid, ex in cuerpo.EXCEPCIONES_FIDELIDAD.items():
            self.assertTrue(ex.get("motivo"), pid)

    def test_la_herramienta_ve_la_superficie_perdida(self):
        v, t = _esfera(ruido=0.0)
        entera = dict(id="lats_L", kind="muscle", v=v, t=t)
        mordida = dict(entera, t=t[(v[t][:, :, 2] < 60).all(axis=1)])  # sin el casquete de arriba
        errores = cuerpo.errores_fidelidad({"lats_L": cuerpo.medir_fidelidad(entera, mordida)})
        self.assertTrue(any("v1->v2 máx" in e for e in errores), errores)
        self.assertFalse(any("v2->v1" in e for e in errores), errores)
        self.assertEqual(cuerpo.errores_fidelidad({"lats_L": cuerpo.medir_fidelidad(entera, entera)}), [])

    def test_presupuesto(self):
        piezas = _piezas_v2()
        huesos = sum(len(p["t"]) for p in piezas if p["kind"] == "bone")
        for k in cuerpo.CAPAS:
            mus = sum(len(p["t"]) for p in piezas if p["kind"] == "muscle" and p["layer"] >= k)
            base = sum(len(p["t"]) for p in piezas if p["kind"] == "base" and p["layer"] == k)
            # en la capa 0 tiene que quedar sitio para el material del gimnasio
            tope = 344_000 if k == 0 else 350_000
            self.assertLessEqual(mus + huesos + base, tope, f"capa {k}: {mus} + {huesos} + {base}")
        self.assertLessEqual(_v2.stat().st_size, 12_000_000)

    def test_manos_y_pies_sin_picos(self):
        piezas = {p["id"]: p for p in _piezas_v2()}
        for pid in cuerpo.MANOS_PIES:
            p = piezas[pid]
            self.assertEqual(p["kind"], "bone")
            e, cuenta = cuerpo.aristas(p["t"])
            largo = np.linalg.norm(p["v"][e[:, 0]] - p["v"][e[:, 1]], axis=1)
            self.assertGreaterEqual(largo.min(), 0.3, f"{pid}: arista de {largo.min():.3f} mm")
            self.assertLess(_diedros(p["v"], p["t"]).mean(), 25.0, pid)
            self.assertTrue((cuenta == 2).all(), f"{pid}: no es cerrada")
            # Euler: una sola pieza sin agujeros (dos dedos pegados solo por la punta harían un anillo)
            self.assertEqual(len(p["v"]) - len(e) + len(p["t"]), 2, pid)

    def test_v2_ida_y_vuelta(self):
        piezas = _piezas_v2()
        ruta = _tmp / "otra.bin"
        cuerpo.escribir_v2(piezas, ruta, _esqueleto())
        otra = cuerpo.leer_piezas(ruta)
        self.assertEqual([p["id"] for p in otra], [p["id"] for p in piezas])
        for a, b in zip(piezas, otra):
            for campo in ("group", "kind", "layer", "side", "muscle", "nameEs"):
                self.assertEqual(a[campo], b[campo], f"{a['id']}.{campo}")
            self.assertEqual(len(a["v"]), len(b["v"]), a["id"])
            self.assertEqual(a["t"].tolist(), b["t"].tolist(), a["id"])
            self.assertLess(np.abs(a["v"] - b["v"]).max(), 0.05, a["id"])
            for x, y in zip(a["pesos"], b["pesos"]):
                self.assertTrue((x == y).all(), a["id"])
        cab = convertir.leer_bin(ruta)[0]
        self.assertEqual((cab["version"], cab["vertexStride"]), (2, 18))
        self.assertEqual(cab["skeleton"], _esqueleto())
        self.assertEqual(cuerpo.comprobar_v2(ruta), [])
        self.assertEqual(cuerpo.main(["--check", str(_v2)]), 0)
        # el informe de la conversión da los triángulos por capa
        self.assertEqual({int(k) for k in _informe["triangulos_capa"]}, set(cuerpo.CAPAS))


    # --- esqueleto y pesos -----------------------------------------------------------------------
    def test_esqueleto_completo(self):
        e = _esqueleto()
        self.assertEqual(rig.validar_formato(e), [])
        lados = [f"{n}_{s}" for n in ("scapula", "shoulder", "elbow", "forearm", "wrist", "hip", "knee", "ankle", "toes",
                                      "fingers", "fingertips", "thumb")
                 for s in "LR"]
        self.assertEqual({j["id"] for j in e["joints"]}, {"root", "lumbar", "thoracic", "neck", *lados})
        # las de la mano llegaron después: van al final para que los índices de las demás no cambien
        self.assertEqual({j["id"][:-2] for j in e["joints"][22:]}, {"fingers", "fingertips", "thumb"})
        self.assertEqual([(s["id"], s["joint"]) for s in e["segments"]], [(j["id"], j["id"]) for j in e["joints"]])
        j = rig.por_id(e)
        for lado in "LR":
            for (n, eje), lim in {("shoulder", "flex"): [-60, 180], ("knee", "flex"): [0, 150],
                                  ("elbow", "flex"): [0, 150], ("hip", "flex"): [-30, 135],
                                  ("ankle", "rot"): [-30, 15], ("ankle", "flex"): [-38, 50], ("fingers", "flex"): [0, 70], ("fingertips", "flex"): [0, 75],
                                  ("thumb", "flex"): [0, 60]}.items():
                self.assertEqual(list(j[f"{n}_{lado}"]["limits"][eje]), lim)
        for x in e["joints"]:
            self.assertEqual(set(x["axes"]), set(x["limits"]), x["id"])

    def test_direcciones_en_los_dos_lados(self):
        """Cada ángulo positivo mueve hacia donde dice su nombre, también a la izquierda y en las articulaciones nuevas."""
        pruebas = rig.comprobar_direcciones(_esqueleto())
        self.assertEqual([n for n, bien in _nombre_y_resultado(pruebas) if not bien], [])
        self.assertGreater(len(pruebas), 40)

    def test_el_lado_izquierdo_es_el_espejo(self):
        """El izquierdo del archivo es el espejo exacto del derecho y, medido en sus propios huesos, sale a ±3 mm."""
        j = rig.por_id(_esqueleto())
        for n in [i[:-2] for i in j if i.endswith("_R")]:
            d, i = j[n + "_R"], j[n + "_L"]
            np.testing.assert_allclose(np.array(d["center"]) * (-1, 1, 1), i["center"], atol=1e-6, err_msg=n)
            for eje in d["axes"]:
                np.testing.assert_allclose(np.array(d["axes"][eje]) * (1, -1, -1), i["axes"][eje], atol=1e-6, err_msg=n)
            self.assertEqual(d["limits"], i["limits"], n)
        medido = rig.diferencia_con_la_izquierda(_esqueleto(), _piezas_v1())
        self.assertEqual(len(medido), 12)
        for n, mm in medido.items():
            self.assertLess(mm, 3.0, n)

    def test_esqueleto_derecho_como_el_de_la_v1(self):
        ruta = "android/app/src/main/assets/anatomy_rig.json"  # ya no está en la app: se lee del commit de la v1
        texto = subprocess.run(["git", "show", f"{COMMIT_V1}:{ruta}"], cwd=AQUI, capture_output=True, check=True).stdout
        hoy, j = json.loads(texto)["joints"], rig.por_id(_esqueleto())
        for n, a in (hoy.items() if isinstance(hoy, dict) else [(x["id"], x) for x in hoy]):
            b = j.get(n) or j[n + "_R"]
            self.assertEqual(list(a["center"]), list(b["center"]), n)
            for eje, k in a["axes"].items():
                self.assertEqual(list(k), list(b["axes"][eje]), f"{n}.{eje}")

    def test_pesos_validos(self):
        """Suman 255, los huesos van enteros con un segmento (el pie y la mano, también con sus dedos) y ningún músculo
        sigue a un segmento a más de dos articulaciones del suyo ni a uno del otro lado."""
        e = _esqueleto()
        ids, padre = [j["id"] for j in e["joints"]], {j["id"]: j["parent"] for j in e["joints"]}

        def camino(i):
            return [i] + (camino(padre[i]) if padre[i] else [])

        def saltos(a, b):
            ca, cb = camino(a), camino(b)
            comun = next(x for x in ca if x in cb)
            return ca.index(comun) + cb.index(comun)

        lejos = np.array([[saltos(a, b) > 2 for b in ids] for a in ids])
        for p in _piezas_v2():
            idx, w = p["pesos"]
            self.assertTrue((w.astype(int).sum(axis=1) == 255).all(), p["id"])
            self.assertLess(idx.max(), len(ids), p["id"])
            usados = {ids[k] for k in np.unique(idx[w > 0])}
            if p["kind"] == "bone":
                suyos = {"foot_bones": ("ankle", "toes"), "hand_bones": ("wrist", "fingers", "fingertips", "thumb")}.get(p["id"][:-2])
                if suyos:
                    self.assertEqual(usados, {f"{s}_{p['side']}" for s in suyos}, p["id"])
                else:
                    self.assertEqual(len(usados), 1, (p["id"], usados))
            elif p["kind"] == "muscle":
                self.assertFalse((lejos[idx[:, :1], idx] & (w > 0)).any(), p["id"])
            if p["side"] in "LR":
                self.assertFalse([s for s in usados if s.endswith("_L" if p["side"] == "R" else "_R")], p["id"])
            else:  # el cuerpo base sí llega a los dos lados, pero cada vértice solo mezcla los del suyo salvo en el centro
                izq, der = (_de_segmento(p, e, *[i for i in ids if i.endswith(s)]) for s in ("_L", "_R"))
                self.assertFalse(((izq > 0) & (der > 0) & (np.abs(p["v"][:, 0]) > 40)).any(), p["id"])

    def test_union_del_centro_no_se_abre(self):
        """Las dos mitades de un músculo llevan en el centro del cuerpo los mismos pesos a la misma altura, y ninguna postura
        separa los bordes que en reposo se tocan."""
        e, ids = _esqueleto(), cuerpo._por_id(_piezas_v2())
        posturas = {n: pesos.transformaciones(e, a) for n, a in pesos.POSTURAS.items()}
        vistos = 0
        for pid, d in ids.items():
            if d["kind"] != "muscle" or not pid.endswith("_R") or "P" in pesos.reparto_de(pid):
                continue
            i = ids[pid[:-1] + "L"]
            a, b = (np.flatnonzero(np.abs(p["v"][:, 0]) < 3) for p in (d, i))
            if not len(a) or not len(b):
                continue
            lejos = np.linalg.norm(d["v"][a][:, None] - i["v"][b][None], axis=2)
            par = lejos.argmin(axis=1)
            junto = lejos.min(axis=1) < 3
            if not junto.any():
                continue
            a, b, lejos = a[junto], b[par[junto]], lejos.min(axis=1)[junto]
            vistos += 1
            n = len(e["segments"])
            pa, pb = np.zeros((len(a), n)), np.zeros((len(a), n))
            for destino, p, k in ((pa, d, a), (pb, i, b)):
                np.add.at(destino, (np.arange(len(k))[:, None], p["pesos"][0][k]), p["pesos"][1][k] / 255)
            self.assertLess(np.abs(pa - pb).max(), 0.07, pid)  # hasta 3 mm de distancia en un campo que cambia con la altura
            for nombre, q in posturas.items():
                hueco = np.linalg.norm(_movida(d, q)[a] - _movida(i, q)[b], axis=1)
                self.assertLess((hueco - lejos).max(), 2.0, f"{pid}: se abre en «{nombre}»")
        self.assertGreaterEqual(vistos, 4)

    def test_los_tendones_siguen_a_la_mano_y_al_pie(self):
        """Lo que en reposo está pegado a la mano o al pie sigue pegado con la muñeca y el tobillo en sus límites."""
        e, ids = _esqueleto(), cuerpo._por_id(_piezas_v2())
        for nombre, hueso, musculos in (
                ("wrist.flex 80", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("wrist.flex -90", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("wrist.abd -30", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("puño", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("mano cerrada en 28 mm", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("mano cerrada en 35 mm", "hand_bones_R", ("forearm_flexors", "forearm_extensors")),
                ("ankle.rot -30", "foot_bones_R", ("tibialis_anterior", "tibialis_posterior")),
                ("ankle.rot 15", "foot_bones_R", ("tibialis_anterior", "tibialis_posterior")),
                ("ankle.flex 50", "foot_bones_R", ("tibialis_anterior", "tibialis_posterior")),
                ("ankle.flex -38", "foot_bones_R", ("tibialis_anterior", "tibialis_posterior"))):
            q = pesos.transformaciones(e, pesos.POSTURAS[nombre])
            h = ids[hueso]
            for m in musculos:
                p = ids[m + "_R"]
                pegado = cuerpo.distancia_a_malla(p["v"], h["v"], h["t"], hasta=20.0) < 4
                self.assertGreater(pegado.sum(), 5, m)
                d = np.minimum(cuerpo.distancia_a_malla(_movida(p, q)[pegado], _movida(h, q), h["t"], hasta=20.0), 20.0)
                self.assertLess(np.percentile(d, 95), 6.0, f"{m} en «{nombre}»")

    def test_la_mano_se_cierra_en_la_barra(self):
        """Con los ángulos de `pesos.AGARRE`, los dedos, el pulgar y la palma tocan una barra de 28 o 35 mm cruzada en la palma, sin que
        entre en ella más que algún vértice suelto; y con la mano abierta no la rodean."""
        e, ids = _esqueleto(), cuerpo._por_id(_piezas_v2())
        centro, filas = pesos.marco_mano(rig.por_id(e))
        for lado, espejo in (("R", (1, 1, 1)), ("L", (-1, 1, 1))):
            mano = ids["hand_bones_" + lado]
            for diametro, cierre in pesos.AGARRE.items():
                def a_la_barra(angulos):
                    q = (_movida(mano, pesos.transformaciones(e, angulos)) * espejo - centro) @ filas.T
                    return np.hypot(q[:, 1] - 11 - diametro / 2, q[:, 2] - 66) - diametro / 2
                cerrada, abierta = a_la_barra(cierre), a_la_barra({})
                for s in ("wrist", "fingers", "fingertips", "thumb"):
                    suyo = _de_segmento(mano, e, f"{s}_{lado}") > 0.5
                    print(f"mano {lado}, barra de {diametro}: {s} a {cerrada[suyo].min():.1f} mm")
                    self.assertLess(abs(cerrada[suyo].min()), 3.0, (lado, diametro, s))
                    if s == "fingertips":
                        self.assertGreater(abierta[suyo].min(), 25.0)
                self.assertLess((cerrada < -1.5).sum(), 6, (lado, diametro))

    def test_las_articulaciones_de_los_dedos_son_las_de_los_huesos(self):
        """Las tablas de `pesos` son lo que `rig` mide en los huesos sueltos de la v1."""
        huesos, mallas = rig.huesos_derechos(_piezas_v1())
        centro, filas = pesos.marco_mano(rig.por_id(_esqueleto()))
        medido = (rig.dedos_de_la_mano(mallas["hand_bones"], filas, centro) - centro) @ filas.T
        np.testing.assert_allclose(np.concatenate([[pesos.PULGAR], pesos.DEDOS[::-1]]), medido, atol=0.2)

    def test_medidor_como_estirado(self):
        """El arreglo mide solo lo que cambia de una vuelta a otra: da lo mismo que medirlo todo."""
        e, p = _esqueleto(), cuerpo._por_id(_piezas_v2())["biceps_brachii_R"]
        a = aristas(p["t"])[0]
        largo = np.linalg.norm(p["v"][a[:, 0]] - p["v"][a[:, 1]], axis=1)
        a, largo = a[largo > 1e-3], largo[largo > 1e-3]
        duales = [pesos.transformaciones(e, pesos.POSTURAS[n]) for n in ("colgado", "sentadilla", "remo a una mano")]
        medidor, azar = pesos._Medidor(p["v"], a, largo, duales), np.random.default_rng(1)
        w = pesos._denso(*p["pesos"], len(e["joints"]))
        for cuales in ([0, 1, 2], [1], [0, 1], [2], [0, 1, 2]):
            r = medidor.medir(w.copy(), cuales)
            for fila, k in zip(r, cuales):
                bien = pesos._estirado(p["v"], pesos.aplicar(w @ duales[k], p["v"]), a, largo)
                np.testing.assert_allclose(fila, bien, rtol=1e-9)
            otros = azar.choice(len(w), 40, replace=False)
            w[otros] = w[azar.permutation(otros)]

    def test_pulir_acaba_mirando_todas_las_posturas(self):
        """Aunque se le acaben las vueltas a medias, las aristas que dice que quedan son las que hay en todas las posturas."""
        e, p = _esqueleto(), cuerpo._por_id(_piezas_v2())["brachialis_R"]
        soldada = pesos.soldar(p["v"], p["t"])
        w = np.zeros((len(soldada[0]), len(e["joints"])))
        ids = [j["id"] for j in e["joints"]]
        codo = soldada[0][:, 2] > np.array(rig.por_id(e)["elbow_R"]["center"])[2]
        w[codo, ids.index("shoulder_R")], w[~codo, ids.index("elbow_R")] = 1, 1  # cortado de golpe por el codo
        libres, vueltas, medir, miradas = np.zeros(len(w), bool), pesos.VUELTAS_PULIR, pesos._Medidor.medir, []

        def apuntar(medidor, mezcla, cuales):
            miradas.append((len(cuales), len(medidor.duales)))
            return medir(medidor, mezcla, cuales)
        try:
            pesos._Medidor.medir = apuntar
            for n in (1, 2, 7):
                pesos.VUELTAS_PULIR = n
                hechos, dice = pesos._pulir(soldada, pesos.cuantizar(w), libres, e)
                duales, a, largo, lo, hi = pesos._por_comprobar(soldada, pesos._denso(*hechos, len(ids)), e)
                medidas = [pesos._estirado(soldada[0], pesos.deformar(soldada[0], *hechos, d), a, largo) for d in duales]
                hay = np.any([(r < lo / pesos.PULIR_HASTA) | (r > hi * pesos.PULIR_HASTA) for r in medidas], axis=0).sum()
                self.assertGreater(hay, 0)
                self.assertEqual(dice, hay, n)
                self.assertEqual(*miradas[-1], n)  # la última medida, con todas
        finally:
            pesos._Medidor.medir = medir
            pesos.VUELTAS_PULIR = vueltas

    def test_estirado_en_todas_las_posturas(self):
        """§4.3.2: ninguna arista por debajo de 0,2 ni por encima de 3 (0,1 y 5 a menos de 40 mm del hombro o la cadera)."""
        piezas = _piezas_v2()
        filas = pesos.medir_estirado(piezas, {p["id"]: p["pesos"] for p in piezas}, _esqueleto())
        filas += pesos.medir_estirado(piezas, {p["id"]: p["pesos"] for p in piezas}, _esqueleto(), pesos.SUELTAS, (1.0,))
        self._informe_estirado(filas)
        self.assertEqual([f for f in filas if f[3]], [])
        for f in filas:  # las excepciones son solo de músculos que cruzan el hombro o la cadera
            self.assertRegex(f[2], EXCEPCIONES_ESTIRADO, f)

    def test_cadera_del_peso_muerto(self):
        """La cadera de un peso muerto desde el suelo, convencional o sumo, con la rodilla y la zona lumbar en lo que puede llevar."""
        e = _esqueleto()
        ids = [j["id"] for j in e["joints"]]
        piezas = [p for p in _piezas_v2() if np.isin(p["pesos"][0][p["pesos"][1] > 0], [ids.index("hip_L"), ids.index("hip_R")]).any()]
        self.assertGreaterEqual(len(piezas), 40)
        posturas = {f"{flex}/{rodilla}/{abd}/{giro}/{lumbar}": {"hip": {"flex": flex, "abd": abd, "rot": giro}, "knee": {"flex": rodilla},
                                                               "lumbar": {"flex": lumbar}}
                    for flex in (115, 125, 130, 135) for rodilla in (60, 105, 150) for abd in (0, 20, 40) for giro in (-30, 0, 30)
                    for lumbar in (0, 15)}
        filas = pesos.medir_estirado(piezas, {p["id"]: p["pesos"] for p in piezas}, e, posturas, (1.0,))
        self._informe_estirado(filas)
        self.assertEqual([f for f in filas if f[3]], [])

    def test_tobillo_con_carga(self):
        """La flexión dorsal de una sentadilla honda, con la rodilla, el giro y la inversión en todo su recorrido: ninguna arista fuera."""
        e = _esqueleto()
        ids = [j["id"] for j in e["joints"]]
        suyos = [ids.index(f"{s}_{lado}") for s in ("ankle", "toes") for lado in "LR"]
        piezas = [p for p in _piezas_v2() if np.isin(p["pesos"][0][p["pesos"][1] > 0], suyos).any()]
        self.assertGreaterEqual(len(piezas), 24)
        posturas = {f"{flex}/{rodilla}/{giro}/{inv}": {"ankle": {"flex": flex, "rot": giro, "inv": inv}, "knee": {"flex": rodilla}}
                    for flex in (-20, -30, -38) for rodilla in (0, 70, 140) for giro in (-30, 0, 15) for inv in (-15, 0, 35)}
        filas = pesos.medir_estirado(piezas, {p["id"]: p["pesos"] for p in piezas}, e, posturas, (1.0,))
        self.assertEqual([f for f in filas if f[3]], [])

    def _informe_estirado(self, filas):
        """Escribe las excepciones de los 40 mm por postura y comprueba que ninguna pasa de su tope."""
        total = {}
        for nombre, _, _, _, lo, hi, n in filas:
            a = total.setdefault(nombre, [0, 9.0, 0.0])
            total[nombre] = [a[0] + n, min(a[1], lo), max(a[2], hi)]  # suma de todos sus instantes
        for nombre, (n, lo, hi) in sorted(total.items(), key=lambda x: -x[1][0]):
            print(f"excepciones {n:4d}  mín {lo:.2f}  máx {hi:.2f}  {nombre}")
        def tope(nombre):
            return MAX_EXCEPCIONES.get(nombre, MAX_EXCEPCIONES_VARIADAS if nombre.startswith("variada") else MAX_EXCEPCIONES_RESTO)
        self.assertEqual([(k, x[0]) for k, x in total.items() if x[0] > tope(k)], [])

    def test_estirado_en_posturas_aparte(self):
        """Lo mismo en posturas de ejercicios reales que `arreglar` no ha visto."""
        posturas = _posturas_aparte()
        self.assertFalse(set(APARTE) & set(pesos.POSTURAS))
        self.assertGreater(len(posturas), 100)
        piezas = _piezas_v2()
        filas = pesos.medir_estirado(piezas, {p["id"]: p["pesos"] for p in piezas}, _esqueleto(), posturas, (0.5, 1.0))
        self._informe_estirado(filas)
        self.assertEqual([(f[0], f[2], f[3], round(f[4], 2), round(f[5], 2)) for f in filas if f[3]], [])

    def test_las_inserciones_siguen_en_su_hueso(self):
        e, ids, fallos = _esqueleto(), cuerpo._por_id(_piezas_v2()), []
        for m, h, nombre, tope_medio, tope_p95 in AGARRES:
            p, b = ids[m + "_R"], ids[h if h.endswith("_C") else h + "_R"]
            pegado = cuerpo.distancia_a_malla(p["v"], b["v"], b["t"], hasta=10.0) < 3
            self.assertGreater(pegado.sum(), 10, (m, h))
            q = pesos.transformaciones(e, _postura(nombre))
            d = np.minimum(cuerpo.distancia_a_malla(_movida(p, q)[pegado], _movida(b, q), b["t"], hasta=150.0), 150.0)
            medio, p95 = np.median(d), np.percentile(d, 95)
            print(f"{m} -> {h}, {nombre}: mediana {medio:.0f}, p95 {p95:.0f} mm")
            if medio > tope_medio or p95 > tope_p95:
                fallos.append(f"{m} -> {h}, {nombre}: {medio:.0f}/{p95:.0f} mm > {tope_medio}/{tope_p95}")
        self.assertEqual(fallos, [])

    def test_silueta_con_los_brazos_arriba(self):
        """El pectoral y el dorsal no se abren como alas."""
        e, ids, fallos = _esqueleto(), cuerpo._por_id(_piezas_v2()), []
        for nombre in ("brazos arriba, abducción", "brazos arriba, flexión", "colgado", "press militar", DOMINADA):
            q = pesos.transformaciones(e, _postura(nombre))
            for m, tope in (SILUETA_DOMINADA_MM if nombre == DOMINADA else SILUETA_MM).items():
                ancho = max(np.abs(_movida(ids[m + s], q)[:, 0]).max() for s in ("_L", "_R"))
                print(f"{m}, {nombre}: {ancho:.0f} mm")
                if ancho > tope:
                    fallos.append(f"{m}, {nombre}: {ancho:.0f} > {tope}")
        self.assertEqual(fallos, [])

    def test_los_erectores_no_asoman_por_el_dorsal(self):
        """Con el brazo en alto el dorsal no se aparta de la columna."""
        e, ids, fallos = _esqueleto(), cuerpo._por_id(_piezas_v2()), []
        nombres = [m + s for m in ("erectors", "lats", "traps_mid", "traps_upper", "rhomboids") for s in ("_L", "_R")]
        for nombre, angulos in (("elevación lateral", pesos.elevar(abd=90)), ("press militar", _postura("press militar")), (DOMINADA, _postura(DOMINADA))):
            q = pesos.transformaciones(e, angulos)
            visto = _visto_desde_detras([(_movida(ids[n], q), ids[n]["t"]) for n in nombres])[:2].sum()
            print(f"{nombre}: {visto} mm² de erector a la vista")
            if visto > ERECTORES_MM2:
                fallos.append(f"{nombre}: {visto} mm² > {ERECTORES_MM2}")
        self.assertEqual(fallos, [])

    def test_el_cuerpo_base_no_se_separa(self):
        """El relleno (cuerpo base) sigue tan cerca de los músculos y huesos que rellena como en reposo: ni hueco ni sale por fuera."""
        e, piezas, fallos = _esqueleto(), _piezas_v2(), []
        for k in cuerpo.CAPAS:
            base = next(p for p in piezas if p["kind"] == "base" and p["layer"] == k)
            otras = [p for p in piezas if p["kind"] == "bone" or (p["kind"] == "muscle" and p["layer"] >= k)]

            def lejos(angulos):
                q = pesos.transformaciones(e, angulos)
                v, o = _movida(base, q)[::2], np.concatenate([_movida(p, q) for p in otras])
                return np.concatenate([np.linalg.norm(v[i:i + 200][:, None] - o[None], axis=2).min(1) for i in range(0, len(v), 200)])
            reposo = lejos({})
            for nombre in ("brazos arriba, abducción", "colgado", "sentadilla", "press de banca, abajo", "remo a una mano"):
                suelto = lejos(pesos.POSTURAS[nombre]) - reposo
                p99, peor = np.percentile(suelto, 99), suelto.max()
                print(f"base {k}, {nombre}: p99 {p99:.0f}, máx {peor:.0f} mm")
                if p99 > BASE_MM[0] or peor > BASE_MM[1]:
                    fallos.append(f"capa {k}, {nombre}: {p99:.0f}/{peor:.0f} mm")
        self.assertEqual(fallos, [])

    def test_en_reposo_no_se_mueve_nada(self):
        q = pesos.transformaciones(_esqueleto(), {})
        for p in _piezas_v2():
            self.assertLess(np.abs(_movida(p, q) - p["v"]).max(), 1e-6, p["id"])

    def test_dual_como_encadenar_giros(self):
        """`transformaciones` y `aplicar` dan lo mismo que girar a mano, del último eje al primero y del hijo al padre."""
        e = _esqueleto()
        j, orden = rig.por_id(e), [x["id"] for x in e["joints"]]
        angulos = {"scapula_R": {"uprot": 40, "elev": -10}, "shoulder_R": {"flex": 100, "abd": 20, "rot": 30},
                   "elbow_R": {"flex": 70}}
        p = np.array([[-240.0, -80.0, 900.0], [-200.0, -60.0, 1000.0]])
        a_mano, hueso = p, "elbow_R"
        while hueso:
            for eje in reversed(list(j[hueso]["axes"])):
                g = angulos.get(hueso, {}).get(eje, 0)
                a_mano = np.array([rig.rodrigues(x, np.array(j[hueso]["center"]), np.array(j[hueso]["axes"][eje]), g)
                                   for x in a_mano])
            hueso = j[hueso]["parent"]
        q = pesos.transformaciones(e, angulos)[orden.index("elbow_R")]
        np.testing.assert_allclose(pesos.aplicar(np.tile(q, (2, 1)), p), a_mano, atol=0.05)

    def test_solo_pesos_da_lo_mismo_que_la_conversion(self):
        """`--pesos` rehace esqueleto y pesos sin tocar la malla, y sale el mismo archivo."""
        ruta = _tmp / "pesos.bin"
        self.assertEqual(cuerpo.main(["--pesos", str(_v1), str(_v2), str(ruta)]), 0)
        self.assertTrue(ruta.read_bytes() == _v2.read_bytes())

    def test_convertir_check_valida_la_v2(self):
        self.assertEqual(convertir.main(["--check", str(_v2)]), 0)
        self.assertEqual(convertir.main(["--check", str(_v1)]), 0)

    def test_visor_lleva_las_posturas_de_la_herramienta(self):
        html = (AQUI / "visor.html").read_text(encoding="utf-8")
        datos = json.loads(html.split('id="posedata">')[1].split("</script>")[0])
        combinadas = {n: a for n, a in pesos.POSTURAS.items() if n in datos}
        self.assertGreaterEqual(len(datos), 14)
        redondas = {n: {j: {e: round(x, 3) for e, x in ejes.items()} for j, ejes in a.items()} for n, a in combinadas.items()}
        self.assertEqual(datos, redondas)


def _nombre_y_resultado(pruebas):
    return [(x[0], x[-1]) for x in pruebas]


def _en_paralelo():
    """Convierte una vez y pasa cada prueba en su proceso. Devuelve 0 si todas van bien."""
    setUpModule()
    try:
        (_tmp / "informe.json").write_text(json.dumps(_informe), encoding="utf-8")
        nombres = [f"PruebasCuerpo.{n}" for n in unittest.TestLoader().getTestCaseNames(PruebasCuerpo)]
        entorno = dict(os.environ, **{VARIABLE: str(_tmp)})

        # `-X cpu_count` no lo heredan los hijos: sin pasárselo, la prueba que rehace los pesos abre un proceso por hilo y no cabe en memoria
        hilos_max = sys._xoptions.get("cpu_count")
        opciones = ["-X", f"cpu_count={hilos_max}"] if hilos_max else []

        def una(nombre):
            return nombre, subprocess.run([sys.executable, "-I", "-X", "utf8", *opciones, __file__, nombre], env=entorno,
                                          capture_output=True, encoding="utf-8")

        fallos = 0
        with ThreadPoolExecutor(4) as hilos:
            for nombre, r in hilos.map(una, nombres):
                bien = r.returncode == 0 and "Ran 1 test" in r.stderr
                fallos += not bien
                print(nombre, "ok" if bien else "FALLA\n" + r.stdout + r.stderr, flush=True)
        print(f"{len(nombres)} pruebas, {fallos} fallos")
        return 1 if fallos else 0
    finally:
        tearDownModule()


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    if any(a.startswith("PruebasCuerpo") for a in sys.argv[1:]):
        unittest.main()
    sys.exit(_en_paralelo())
