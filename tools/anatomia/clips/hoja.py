"""Hoja de contactos de los clips: un PNG por clip para mirarlos sin móvil.

Uso (desde cualquier carpeta):  python -I hoja.py [id...] [--out CARPETA] [--solo-dibujar]

Cada `id` es un clip o un ejercicio (el que comparte clip sale con el dibujo del clip); sin ninguno salen todos. En cada
PNG las columnas son el principio, la mitad y el final del esfuerzo (en un `loop`, sus cuatro cuartos) y hay dos filas: arriba de frente, abajo desde el lado derecho del cuerpo (mira hacia la derecha de la imagen). La
línea oscura es el suelo; el material va en azul y deja ver el cuerpo que tapa.

Las posturas las calcula la app (la prueba `ClipSheetExport`, que este programa lanza con Gradle, sin red); aquí solo se
dibujan. `--solo-dibujar` no vuelve a lanzar Gradle y usa lo que se exportó la última vez.
"""

import argparse
import os
import struct
import subprocess
import sys
import zlib
from pathlib import Path

import numpy as np

REPO = Path(__file__).resolve().parents[3]
ANDROID = REPO / "android"
TRABAJO = ANDROID / "app" / "build" / "clip-sheets"

CELDA_W, CELDA_H = 440, 560
FONDO, SUELO, RAYA = (255, 255, 255), (70, 70, 70), (190, 190, 190)
CUERPO = np.array([(196, 62, 55), (236, 224, 198), (208, 160, 130)], float)  # músculo, hueso, cuerpo base (PieceKind)
MATERIAL = np.array((70, 100, 160), float)
OPACIDAD = 0.6  # del material cuando tapa al cuerpo
# Por vista: hacia la derecha de la imagen y hacia dentro de ella (mundo: +x izquierda del cuerpo, +y espalda).
VISTAS = ((np.array((1.0, 0, 0)), np.array((0, 1.0, 0))),     # de frente
          (np.array((0, -1.0, 0)), np.array((1.0, 0, 0))))    # desde la derecha del cuerpo


def exportar(ids):
    """Lanza la prueba que escribe las posturas en `TRABAJO/data`. Lo pedido va en una variable de entorno: muere con
    este proceso, así que cortarlo no deja nada que haga exportar a las pruebas normales."""
    gradle = ANDROID / ("gradlew.bat" if os.name == "nt" else "gradlew")
    subprocess.run([str(gradle), "testDebugUnitTest", "--tests", "*.ClipSheetExport", "--rerun",
                    "--offline", "--max-workers=2", "--quiet", "--console=plain"], cwd=ANDROID, check=True,
                   env={**os.environ, "CLIP_SHEET_IDS": ",".join(ids) or "*"})


def salpicar(tri, color, img, zb, derecha, dentro, escala, centro, rng):
    """Pinta triángulos (n, 3, 3) repartiendo puntos por ellos, con z-buffer (como `vista.py`). `color` es (n, 3)."""
    x = centro[0] + (tri @ derecha) * escala
    y = centro[1] - tri[:, :, 2] * escala
    h, w = zb.shape
    fuera = (x.max(1) < 0) | (x.min(1) >= w) | (y.max(1) < 0) | (y.min(1) >= h)
    n = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
    largo = np.linalg.norm(n, axis=1)
    ok = ~fuera & (largo > 1e-9)
    tri, color, x, y, n = tri[ok], color[ok], x[ok], y[ok], n[ok] / largo[ok, None]
    if not len(tri):
        return
    luz = dentro * -0.75 + np.array((0.0, 0, 0.45)) + derecha * -0.35
    sombra = 0.3 + 0.7 * np.abs(n @ (luz / np.linalg.norm(luz)))
    area = np.abs((x[:, 1] - x[:, 0]) * (y[:, 2] - y[:, 0]) - (x[:, 2] - x[:, 0]) * (y[:, 1] - y[:, 0])) / 2
    k = np.ceil(area * 3).astype(int) + 2
    i = np.repeat(np.arange(len(tri)), k)
    a, b = rng.random(len(i)), rng.random(len(i))
    pasa = a + b > 1
    a[pasa], b[pasa] = 1 - a[pasa], 1 - b[pasa]
    pesos = np.stack((1 - a - b, a, b), 1)
    sx = (x[i] * pesos).sum(1).astype(int)
    sy = (y[i] * pesos).sum(1).astype(int)
    z = ((tri @ dentro)[i] * pesos).sum(1)
    col = color[i] * sombra[i, None]
    dentro_img = (sx >= 0) & (sx < w - 1) & (sy >= 0) & (sy < h - 1)
    sx, sy, z, col = sx[dentro_img], sy[dentro_img], z[dentro_img], col[dentro_img]
    orden = np.argsort(-z)  # los lejanos primero; los cercanos pisan
    sx, sy, z, col = sx[orden], sy[orden], z[orden], col[orden]
    for dx in (0, 1):
        for dy in (0, 1):
            cerca = z < zb[sy + dy, sx + dx]
            zb[sy[cerca] + dy, sx[cerca] + dx] = z[cerca]
            img[sy[cerca] + dy, sx[cerca] + dx] = col[cerca]


def celda(cuerpo, color_cuerpo, material, vista, escala, medio, abajo, rng):
    derecha, dentro = vista
    centro = (CELDA_W / 2 - float(medio @ derecha) * escala, CELDA_H - 14 + abajo * escala)
    capas = []
    for tri, color in ((cuerpo, color_cuerpo), (material, np.tile(MATERIAL, (len(material), 1)))):
        img = np.full((CELDA_H, CELDA_W, 3), FONDO, float)
        zb = np.full((CELDA_H, CELDA_W), np.inf)
        salpicar(tri, color, img, zb, derecha, dentro, escala, centro, rng)
        capas.append((img, zb))
    (img, zb), (gear, gz) = capas
    delante = gz < zb
    mezcla = np.where(np.isinf(zb), 1.0, OPACIDAD)
    img[delante] = gear[delante] * mezcla[delante, None] + img[delante] * (1 - mezcla[delante, None])
    suelo = int(centro[1])
    if 0 <= suelo < CELDA_H - 1:
        img[suelo:suelo + 2][np.isinf(zb[suelo:suelo + 2])] = SUELO
    img[:, -1] = img[-1] = RAYA
    return img


def escribir_png(ruta, img):
    h, w, _ = img.shape
    crudo = b"".join(b"\0" + img[f].tobytes() for f in range(h))

    def trozo(tipo, datos):
        return struct.pack(">I", len(datos)) + tipo + datos + struct.pack(">I", zlib.crc32(tipo + datos))

    ruta.write_bytes(b"\x89PNG\r\n\x1a\n" + trozo(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                     + trozo(b"IDAT", zlib.compress(crudo, 6)) + trozo(b"IEND", b""))


def elegir(datos, ids):
    """(clips que hay que dibujar, ids pedidos que no están en la última exportación)."""
    if not ids:
        return (datos / "clips.txt").read_text(encoding="utf-8").split(), []
    alias = dict(linea.split() for linea in (datos / "alias.txt").read_text(encoding="utf-8").splitlines())
    return list(dict.fromkeys(alias[i] for i in ids if i in alias)), [i for i in ids if i not in alias]


def hoja(datos, clip, indices, color_cuerpo, salida):
    instantes = range(len(list(datos.glob(f"{clip}.*.body"))))
    cuerpos = [np.fromfile(datos / f"{clip}.{k}.body", "<f4").reshape(-1, 3).astype(float) for k in instantes]
    materiales = [np.fromfile(datos / f"{clip}.{k}.gear", "<f4").reshape(-1, 3, 3).astype(float) for k in instantes]
    # Se encuadra el cuerpo con un margen: una barra olímpica entera lo dejaría diminuto.
    lo = np.min([c.min(0) for c in cuerpos], 0) - 200
    hi = np.max([c.max(0) for c in cuerpos], 0) + 200
    abajo = min(0.0, lo[2] + 200)
    escala = min((CELDA_W - 8) / max(hi[0] - lo[0], hi[1] - lo[1]), (CELDA_H - 24) / (hi[2] - abajo))
    medio = (lo + hi) / 2
    rng = np.random.default_rng(1)
    filas = [np.hstack([celda(cuerpos[k][indices], color_cuerpo, materiales[k], vista, escala, medio, abajo, rng) for k in instantes])
             for vista in VISTAS]
    ruta = salida / f"{clip}.png"
    escribir_png(ruta, np.vstack(filas).clip(0, 255).astype(np.uint8))
    return ruta


def main(argv):
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("ids", nargs="*")
    args.add_argument("--out", type=Path, default=TRABAJO / "png")
    args.add_argument("--solo-dibujar", action="store_true")
    a = args.parse_args(argv)
    if not a.solo_dibujar:
        exportar(a.ids)
    datos = TRABAJO / "data"
    indices = np.fromfile(datos / "body.idx", "<i4").reshape(-1, 3)
    color_cuerpo = CUERPO[np.fromfile(datos / "body.kind", "u1")]
    clips, faltan = elegir(datos, a.ids)
    a.out.mkdir(parents=True, exist_ok=True)
    for clip in clips:
        print(hoja(datos, clip, indices, color_cuerpo, a.out))
    if faltan:
        sys.exit(f"No están en la última exportación (quita --solo-dibujar): {', '.join(faltan)}")


if __name__ == "__main__":
    main(sys.argv[1:])
