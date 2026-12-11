"""Dibuja anatomy.bin en un PNG de prueba (sin OpenGL: salpicado de puntos con z-buffer).

Uso:  python -I vista.py <anatomy.bin> <salida.png> [--view VISTA] [--muscle NOMBRE] [--zones]
                         [--zoom ZMIN,ZMAX[,CENTRO]] [--hide PREFIJO,PREFIJO...]

VISTA: front, back, left, right, back_right, back_left, front_right, front_left.
`--muscle` resalta las piezas de ese `Muscle` (p. ej. QUADRICEPS) y apaga el resto; el nombre tiene
que estar en el binario. `--zones` (necesita `--muscle`) pinta las zonas de `anatomy_zones.json` (junto
al .bin; origen en verde, inserción en naranja) sobre el músculo y sobre los huesos (y no dibuja los demás músculos), en los dos lados
(el izquierdo con las zonas reflejadas como hará la app: x cambiada de signo y `_R` por `_L`). `--zoom` encuadra solo esa franja de alturas (mm), con CENTRO (mm, en
horizontal según la vista) en medio de la imagen si se da. `--hide` no dibuja las piezas cuyo id
empieza por alguno de los prefijos (p. ej. `--hide humerus,triceps,delt`).
Solo se pintan los triángulos que miran a la cámara: una pieza con los triángulos al revés
se ve hueca, así que sirve también para comprobar la orientación.
"""

import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
from convertir import BYTES_VERTICE, decodificar, leer_bin  # noqa: E402

ALTO, ANCHO = 1500, 900
_R2 = 1 / np.sqrt(2)
# Por vista: eje de profundidad (hacia donde mira la cámara). La «derecha» de la imagen es
# profundidad × z.
VISTAS = {
    "front": (0, 1.0), "back": (0, -1.0), "left": (-1.0, 0), "right": (1.0, 0),
    "back_right": (_R2, -_R2), "back_left": (-_R2, -_R2),
    "front_right": (_R2, _R2), "front_left": (-_R2, _R2),
}
HUESO, MUSCULO, OTRO, RESALTE, APAGADO = (232, 222, 200), (196, 52, 48), (150, 110, 105), (255, 190, 40), (205, 205, 205)
ZONA_ORIGEN, ZONA_INSERCION = (30, 170, 60), (255, 120, 0)  # --zones: origen verde, inserción naranja
GENERADO = (215, 95, 40)  # músculos generados (dorsal ancho y recto abdominal), en otro tono


def ejes(vista):
    px, py = VISTAS[vista]
    prof = np.array([px, py, 0.0])
    return np.cross(prof, [0, 0, 1.0]), prof


def salpicar(pos, tri, color, img, zb, derecha, prof, rng, escala, centro, zonas=()):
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
    col = np.tile(np.array(color, np.float64), (len(q), 1))
    for c, r, color_zona in zonas:  # zonas: (centro, radio, color) que caen sobre esta pieza
        col[np.linalg.norm(q - c, axis=1) <= r] = color_zona
    sx = (centro[0] + (q @ derecha) * escala).astype(int)
    sy = (centro[1] - q[:, 2] * escala).astype(int)
    prof_q = q @ prof
    sombra = np.clip(-(nn @ prof) * 0.6 + nn[:, 2] * 0.3 + 0.2, 0.15, 1.0)
    dentro = (sx >= 0) & (sx < ANCHO - 1) & (sy >= 0) & (sy < ALTO - 1)
    sx, sy, prof_q, sombra, col = sx[dentro], sy[dentro], prof_q[dentro], sombra[dentro], col[dentro]
    orden = np.argsort(-prof_q)  # los lejanos primero; los cercanos pisan
    sx, sy, prof_q, sombra, col = sx[orden], sy[orden], prof_q[orden], sombra[orden], col[orden]
    for dx in (0, 1):
        for dy in (0, 1):
            x2, y2 = sx + dx, sy + dy
            cerca = prof_q < zb[y2, x2]
            zb[y2[cerca], x2[cerca]] = prof_q[cerca]
            img[y2[cerca], x2[cerca]] = (col[cerca] * sombra[cerca, None]).astype(np.uint8)


def zonas_por_pieza(ruta_bin, muscle):
    """{id de pieza: [(centro, radio, color)]} con las zonas del músculo en los dos lados. Cada zona
    cae sobre su músculo (misma zona en el hueso se pinta en el hueso) y sobre su hueso."""
    ruta = Path(ruta_bin).with_name("anatomy_zones.json")
    todas = json.loads(ruta.read_text(encoding="utf-8"))
    if muscle not in todas:
        raise SystemExit(f"{ruta}: no hay zonas de {muscle}")
    salida = {}
    cab = leer_bin(ruta_bin)[0]
    piezas_musculo = {p["side"]: p["id"] for p in cab["pieces"] if p["muscle"] == muscle}
    for z in todas[muscle]:
        color = ZONA_ORIGEN if z["kind"] == "ORIGIN" else ZONA_INSERCION
        c = np.array(z["center"], np.float64)
        for lado in ("R", "L"):
            cc = c if lado == "R" else c * np.array([-1.0, 1.0, 1.0])  # reflejo: x con signo cambiado
            hueso = z["pieceId"] if lado == "R" else (z["pieceId"][:-2] + "_L" if z["pieceId"].endswith("_R") else z["pieceId"])
            for pid in (hueso, piezas_musculo.get(lado)):
                if pid:
                    salida.setdefault(pid, []).append((cc, z["radius"], color))
    return salida


def dibujar(ruta_bin, ruta_png, vista="front", muscle=None, zoom=None, ocultar=(), zonas=False):
    cab, zona_v, zona_i, _, _ = leer_bin(ruta_bin)
    if muscle and not any(p["muscle"] == muscle for p in cab["pieces"]):
        nombres = sorted({p["muscle"] for p in cab["pieces"] if p["muscle"]})
        raise SystemExit(f"--muscle {muscle}: no hay ninguna pieza de ese músculo. Válidos: {', '.join(nombres)}")
    stride = cab.get("vertexStride", BYTES_VERTICE)
    derecha, prof = ejes(vista)
    lo, hi = np.array(cab["min"]), np.array(cab["max"])
    z0, z1 = zoom[:2] if zoom else (lo[2], hi[2])
    escala = (ALTO - 80) / (z1 - z0)
    # lo que cae en medio de la imagen (con --zoom se puede dar)
    centro_ref = zoom[2] if zoom and len(zoom) > 2 else float(derecha @ ((lo + hi) / 2))
    centro = (ANCHO / 2 - centro_ref * escala, ALTO - 40 + z0 * escala)
    img = np.full((ALTO, ANCHO, 3), 255, np.uint8)
    zb = np.full((ALTO, ANCHO), 1e9, np.float32)
    rng = np.random.default_rng(1)
    por_pieza = zonas_por_pieza(ruta_bin, muscle) if zonas else {}
    # huesos primero, pero comparten z-buffer con los músculos: se tapan entre sí
    for p in sorted(cab["pieces"], key=lambda p: p["kind"] != "bone"):
        if any(p["id"].startswith(o) for o in ocultar):
            continue
        if zonas and p["kind"] == "muscle" and p["muscle"] != muscle:
            continue  # con --zones solo se ve el músculo elegido y los huesos
        if zoom and (p["max"][2] < z0 - 50 or p["min"][2] > z1 + 50):
            continue
        pos, _, tri = decodificar(p, zona_v, zona_i, stride)
        if muscle:
            color = RESALTE if p["muscle"] == muscle else APAGADO
        elif p["kind"] == "bone":
            color = HUESO
        elif p.get("generated"):
            color = GENERADO
        else:
            color = MUSCULO if p["muscle"] else OTRO
        salpicar(pos, tri, color, img, zb, derecha, prof, rng, escala, centro, por_pieza.get(p["id"], ()))
    Image.fromarray(img).save(ruta_png)


def main(argv):
    vista, muscle, zoom, ocultar, zonas = "front", None, None, (), False
    if "--zones" in argv:
        argv.remove("--zones")
        zonas = True
    for opcion in ("--view", "--muscle", "--zoom", "--hide"):
        if opcion in argv:
            i = argv.index(opcion)
            if i + 1 >= len(argv):
                raise SystemExit(__doc__)
            valor = argv[i + 1]
            del argv[i:i + 2]
            if opcion == "--view":
                vista = valor
            elif opcion == "--muscle":
                muscle = valor
            elif opcion == "--zoom":
                zoom = tuple(float(x) for x in valor.split(","))
                if len(zoom) not in (2, 3) or zoom[1] <= zoom[0]:
                    raise SystemExit("--zoom ZMIN,ZMAX[,CENTRO] con ZMIN < ZMAX")
            else:
                ocultar = tuple(x for x in valor.split(",") if x)
    if len(argv) != 2 or vista not in VISTAS:
        raise SystemExit(__doc__)
    if zonas and not muscle:
        raise SystemExit("--zones necesita --muscle")
    dibujar(argv[0], argv[1], vista, muscle, zoom, ocultar, zonas)
    print(f"{argv[1]} ({vista}{', ' + muscle if muscle else ''})")


if __name__ == "__main__":
    main(sys.argv[1:])
