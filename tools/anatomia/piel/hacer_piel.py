"""Hace `skin.bin`, la piel de cuerpo entero, a partir del `anatomy.bin` de la app (mismo esqueleto y mismas proporciones).

Uso (desde cualquier carpeta):  python -I hacer_piel.py [salida.bin] [--brazos 1.8]

Sin `salida` escribe el de la app. Tarda unos 10 minutos y solo necesita numpy. Pasos: un campo de distancias con los músculos y
unas formas sencillas (`construir.py`), su superficie simplificada, los pesos copiados de los músculos (`pesar.py`) y un retoque
para que estiren lo mínimo en muchas posturas (`ajustar.py`). El formato está en el README de esta carpeta."""
import argparse
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comun import *  # noqa: E402,F403
import ajustar  # noqa: E402
import construir  # noqa: E402
import pesar  # noqa: E402

BRAZOS = 1.8  # volumen del brazo que lleva la app: 0 = A (el del primer prototipo), 1 = B, 1.8 = C (el elegido); vale cualquier punto intermedio
TRIANGULOS = 60000
VUELTAS = 110
MAX_BYTES = 1_000_000


def _color(h):
    return [round(int(h[i:i + 2], 16) / 255, 5) for i in (1, 3, 5)]


def pintura():
    """Los colores van por la posición en reposo (con |x|), sin textura: el sombreador lee esto de la cabecera."""
    f = lambda a: [round(float(x), 5) for x in a]
    return dict(skin=_color("#F3712B"), shorts=_color("#2b3040"), eye=[1.0, 0.99, 0.97], eyeCenterXZ=[29.5, 1523.0], eyeRadiiXZ=[17.0, 21.5], eyeMaxY=-90.0,
                hemOrigin=f(construir.CADERA), hemAxis=f(construir.EJE_MUSLO), hemMm=construir.BAJO_MM + 1.9,
                waistZ=construir.CINTURA_Z + 1.9, waistSlopeY=0.10, waistY0=-90.0)


def exportar(m, ruta):
    """Escribe la piel en el envase de `anatomy.bin` v2, con una sola pieza."""
    v, t = construir.reflejar(m["pos"], m["tri"])
    nor = np.concatenate([m["nor"], m["nor"][np.abs(m["pos"][:, 0]) >= 1e-6] * (-1, 1, 1)])
    assert len(v) < 65536 and len(np.unique(t)) == len(v)
    assert (malla.aristas(t)[1] == 2).all() and len(np.unique(malla.trozos(v, t))) == 1, "la piel no es una sola malla cerrada"
    assert (m["w"].astype(int).sum(1) == 255).all() and m["idx"].max() < len(NOMBRES)
    q, lo, hi = cuerpo.cuantizar_posiciones(v)
    reg = np.zeros(len(v), dtype=[("p", "<i2", 3), ("n", "i1", 3), ("r", "u1"), ("s", "u1", 4), ("w", "u1", 4)])
    reg["p"], reg["n"], reg["s"], reg["w"] = q, np.clip(np.rint(nor * 127), -127, 127), m["idx"], m["w"]
    pieza = dict(id="skin_C", nameEn="Skin", nameEs="Piel", kind="skin", group=None, muscle=None, side="C", layer=0, generated=True,
                 min=lo.tolist(), max=hi.tolist(), vertexOffset=0, vertexCount=len(v), indexOffset=0, indexCount=int(t.size))
    cab = dict(version=CABECERA["version"], vertexStride=reg.itemsize, min=np.floor(lo).tolist(), max=np.ceil(hi).tolist(), vertexBytes=reg.nbytes,
               indexBytes=int(t.size * 2), skeleton=ESQ, paint=pintura(), pieces=[pieza])
    cuerpo._escribir_archivo(ruta, cab, reg.tobytes(), t.astype("<u2").tobytes())
    n = Path(ruta).stat().st_size
    assert n <= MAX_BYTES, f"{n} bytes: no cabe en {MAX_BYTES}"
    print(f"{ruta}: {len(v)} vértices, {len(t)} triángulos, {n} bytes")


def main(argv):
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("salida", nargs="?", type=Path, default=RECURSOS / "skin.bin")
    a.add_argument("--brazos", type=float, default=BRAZOS, help="volumen del brazo: 0 = A, 1 = B, 1.8 = C (sin decir nada, %(default)s)")
    a = a.parse_args(argv)
    t0 = time.time()
    paso = lambda que: print(f"{que} ({time.time() - t0:.0f} s)", flush=True)
    paso("campo de distancias")
    F, lado = construir.campo(cuerpo.leer_piezas(BIN), a.brazos)
    paso("superficie")
    densa, m = construir.hacer(F, lado, 4), construir.hacer(F, lado, 2.6, TRIANGULOS)
    paso("pesos")
    m["idx"], m["w"] = pesar.pesar(densa, m)
    paso("retoque de los pesos")
    m["idx"], m["w"] = ajustar.retocar(m, VUELTAS)
    exportar(m, a.salida)
    paso("hecho")


if __name__ == "__main__":
    main(sys.argv[1:])
