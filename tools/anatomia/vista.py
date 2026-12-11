"""Dibuja anatomy.bin en un PNG de prueba (sin OpenGL: salpicado de puntos con z-buffer).

Uso:  python -I vista.py <anatomy.bin> <salida.png> [--view front|back|left] [--muscle NOMBRE]

`--muscle` resalta las piezas de ese `Muscle` (p. ej. QUADRICEPS) y apaga el resto.
Solo se pintan los triángulos que miran a la cámara: una pieza con los triángulos al revés
se ve hueca, así que sirve también para comprobar la orientación.
"""

import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
from convertir import BYTES_VERTICE, decodificar, leer_bin  # noqa: E402

ALTO, ANCHO = 1500, 900
# Por vista: vector «derecha» de la imagen y eje de profundidad (hacia donde mira la cámara).
VISTAS = {
    "front": (np.array([1.0, 0, 0]), np.array([0, 1.0, 0])),
    "back": (np.array([-1.0, 0, 0]), np.array([0, -1.0, 0])),
    "left": (np.array([0, 1.0, 0]), np.array([-1.0, 0, 0])),
}
HUESO, MUSCULO, OTRO, RESALTE, APAGADO = (232, 222, 200), (196, 52, 48), (150, 110, 105), (255, 190, 40), (205, 205, 205)


def salpicar(pos, tri, color, img, zb, derecha, prof, rng, escala, centro):
    """Reparte puntos por los triángulos que miran a la cámara y los pinta con z-buffer."""
    p = pos[tri]
    n = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    area = np.linalg.norm(n, axis=1) / 2
    ok = area > 1e-9
    p, n, area = p[ok], n[ok], area[ok]
    n = n / (2 * area[:, None])
    de_frente = n @ prof < 0  # la normal apunta hacia la cámara
    p, n, area = p[de_frente], n[de_frente], area[de_frente]
    if not len(p):
        return
    k = np.minimum(np.maximum(1, np.ceil(area * escala * escala * 3.0).astype(int)), 3000)
    idx = np.repeat(np.arange(len(p)), k)
    r1, r2 = rng.random(len(idx)), rng.random(len(idx))
    f = r1 + r2 > 1
    r1[f], r2[f] = 1 - r1[f], 1 - r2[f]
    q = p[idx, 0] + (p[idx, 1] - p[idx, 0]) * r1[:, None] + (p[idx, 2] - p[idx, 0]) * r2[:, None]
    nn = n[idx]
    sx = (centro[0] + (q @ derecha) * escala).astype(int)
    sy = (centro[1] - q[:, 2] * escala).astype(int)
    prof_q = q @ prof
    sombra = np.clip(-(nn @ prof) * 0.6 + nn[:, 2] * 0.3 + 0.2, 0.15, 1.0)
    dentro = (sx >= 0) & (sx < ANCHO - 1) & (sy >= 0) & (sy < ALTO - 1)
    sx, sy, prof_q, sombra = sx[dentro], sy[dentro], prof_q[dentro], sombra[dentro]
    orden = np.argsort(-prof_q)  # los lejanos primero; los cercanos pisan
    sx, sy, prof_q, sombra = sx[orden], sy[orden], prof_q[orden], sombra[orden]
    for dx in (0, 1):
        for dy in (0, 1):
            x2, y2 = sx + dx, sy + dy
            cerca = prof_q < zb[y2, x2]
            zb[y2[cerca], x2[cerca]] = prof_q[cerca]
            img[y2[cerca], x2[cerca]] = (np.array(color)[None, :] * sombra[cerca, None]).astype(np.uint8)


def dibujar(ruta_bin, ruta_png, vista="front", muscle=None):
    cab, zona_v, zona_i, _, _ = leer_bin(ruta_bin)
    stride = cab.get("vertexStride", BYTES_VERTICE)
    derecha, prof = VISTAS[vista]
    lo, hi = np.array(cab["min"]), np.array(cab["max"])
    alto_cuerpo = hi[2] - lo[2]
    escala = (ALTO - 80) / alto_cuerpo
    centro_ref = float(derecha @ ((lo + hi) / 2))  # lo que cae en medio de la imagen
    centro = (ANCHO / 2 - centro_ref * escala, ALTO - 40 + lo[2] * escala)
    img = np.full((ALTO, ANCHO, 3), 255, np.uint8)
    zb = np.full((ALTO, ANCHO), 1e9, np.float32)
    rng = np.random.default_rng(1)
    # huesos primero, pero comparten z-buffer con los músculos: se tapan entre sí
    for p in sorted(cab["pieces"], key=lambda p: p["kind"] != "bone"):
        pos, _, tri = decodificar(p, zona_v, zona_i, stride)
        if muscle:
            color = RESALTE if p["muscle"] == muscle else APAGADO
        elif p["kind"] == "bone":
            color = HUESO
        else:
            color = MUSCULO if p["muscle"] else OTRO
        salpicar(pos, tri, color, img, zb, derecha, prof, rng, escala, centro)
    Image.fromarray(img).save(ruta_png)


def main(argv):
    vista, muscle = "front", None
    for opcion in ("--view", "--muscle"):
        if opcion in argv:
            i = argv.index(opcion)
            valor = argv[i + 1]
            del argv[i:i + 2]
            if opcion == "--view":
                vista = valor
            else:
                muscle = valor
    if len(argv) != 2 or vista not in VISTAS:
        raise SystemExit(__doc__)
    dibujar(argv[0], argv[1], vista, muscle)
    print(f"{argv[1]} ({vista}{', ' + muscle if muscle else ''})")


if __name__ == "__main__":
    main(sys.argv[1:])
