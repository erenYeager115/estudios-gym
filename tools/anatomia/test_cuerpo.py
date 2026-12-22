"""Pruebas de cuerpo.py (anatomy.bin v2). Desde tools/anatomia:  python -I test_cuerpo.py -v

Usan el anatomy.bin v1 de la rama feat/mejoras (`git show feat/mejoras:android/app/src/main/assets/anatomy.bin`),
guardado en un temporal, y lo convierten una sola vez (tarda alrededor de un minuto).
"""

import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np

AQUI = Path(__file__).resolve().parent
sys.path.insert(0, str(AQUI))  # -I no añade la carpeta del script
import convertir  # noqa: E402
import cuerpo  # noqa: E402

RAMA_V1 = "feat/mejoras"
RUTA_V1_EN_GIT = "android/app/src/main/assets/anatomy.bin"

_tmp = None
_v1 = None
_v2 = None
_informe = None


def setUpModule():
    global _tmp, _v1, _v2, _informe
    _tmp = Path(tempfile.mkdtemp(prefix="cuerpo_"))
    _v1 = _tmp / "v1.bin"
    datos = subprocess.run(["git", "show", f"{RAMA_V1}:{RUTA_V1_EN_GIT}"], cwd=AQUI, capture_output=True,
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

    def test_suavizado_no_mueve_piezas(self):
        for p in _piezas_v1():
            if p["id"] in cuerpo.REMALLADAS:
                continue  # se rehacen enteras (manos, pies, cráneo, oblicuos): no se comparan vértice a vértice
            w = cuerpo.suavizar_pieza(p)
            d = np.linalg.norm(w - p["v"], axis=1)
            tope_medio = 1.5 if p["kind"] == "muscle" else 2.5
            self.assertLessEqual(d.mean(), tope_medio, f"{p['id']}: desplazamiento medio {d.mean():.2f} mm")
            self.assertLessEqual(d.max(), 6.0, f"{p['id']}: desplazamiento máximo {d.max():.2f} mm")
        # y las piezas escritas, también las simplificadas (distancia a la malla v1)
        for pid, (medio, maximo, kind) in _informe["desplazamiento"].items():
            self.assertLessEqual(medio, 1.5 if kind == "muscle" else 2.5, f"{pid}: media {medio:.2f} mm")
            self.assertLessEqual(maximo, 6.0, f"{pid}: máximo {maximo:.2f} mm")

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

    def test_oblicuos_siguen_en_su_sitio(self):
        antes, despues = (cuerpo._por_id(f()) for f in (_piezas_v1, _piezas_v2))
        for pid in cuerpo.OBLICUOS:
            a, b = antes[pid], despues[pid]
            d = np.minimum(cuerpo.distancia_a_malla(b["v"][::5], a["v"], a["t"], hasta=10.0), 10.0)
            self.assertLessEqual(d.mean(), 3.0, pid)  # lámina algo más gruesa que la v1
            self.assertLessEqual(np.abs(a["v"].min(axis=0) - b["v"].min(axis=0)).max(), 8.0, pid)
            self.assertLessEqual(np.abs(a["v"].max(axis=0) - b["v"].max(axis=0)).max(), 8.0, pid)

    def test_presupuesto(self):
        piezas = _piezas_v2()
        huesos = sum(len(p["t"]) for p in piezas if p["kind"] == "bone")
        for k in cuerpo.CAPAS:
            mus = sum(len(p["t"]) for p in piezas if p["kind"] == "muscle" and p["layer"] >= k)
            base = sum(len(p["t"]) for p in piezas if p["kind"] == "base" and p["layer"] == k)
            self.assertLessEqual(mus + huesos + base, 350_000, f"capa {k}: {mus} + {huesos} + {base}")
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

    def test_v2_ida_y_vuelta(self):
        piezas = _piezas_v2()
        ruta = _tmp / "otra.bin"
        cuerpo.escribir_v2(piezas, ruta)
        otra = cuerpo.leer_piezas(ruta)
        self.assertEqual([p["id"] for p in otra], [p["id"] for p in piezas])
        for a, b in zip(piezas, otra):
            for campo in ("group", "kind", "layer", "side", "muscle", "nameEs"):
                self.assertEqual(a[campo], b[campo], f"{a['id']}.{campo}")
            self.assertEqual(len(a["v"]), len(b["v"]), a["id"])
            self.assertEqual(a["t"].tolist(), b["t"].tolist(), a["id"])
            self.assertLess(np.abs(a["v"] - b["v"]).max(), 0.05, a["id"])
        cab = convertir.leer_bin(ruta)[0]
        self.assertEqual((cab["version"], cab["vertexStride"]), (2, 10))
        self.assertEqual(cuerpo.comprobar_v2(ruta), [])
        self.assertEqual(cuerpo.main(["--check", str(_v2)]), 0)
        # el informe de la conversión da los triángulos por capa
        self.assertEqual(set(_informe["triangulos_capa"]), set(cuerpo.CAPAS))


if __name__ == "__main__":
    unittest.main()
