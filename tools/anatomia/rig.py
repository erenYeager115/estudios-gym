"""Esqueleto articulado del cuerpo: articulaciones de los dos lados, sus ejes y límites, y el segmento de cada hueso.
Es un módulo de `cuerpo.py`, que lo guarda en la cabecera de `anatomy.bin` (`skeleton`); los pesos los calcula `pesos.py`.

Uso:  python -I rig.py <anatomy.bin>     (v1: calcula el esqueleto y lo imprime; v2: imprime el de su cabecera)

Se calcula con los huesos de la v1 (la mano y el pie de la v2 son de una pieza y no dejan ver el carpo ni los
metatarsianos). Se mide el lado derecho y el izquierdo es su espejo exacto; `validar` mide también el izquierdo de verdad
y falla si algún centro se aparta más de TOLERANCIA_ESPEJO mm.

El modelo está en pose anatómica, con los brazos a unos 10° del tronco y las palmas hacia delante. Es la pose de reposo: todos los
ángulos valen 0 y los ejes, en coordenadas del modelo, quedan fijos respecto a su segmento padre.

Coordenadas en milímetros: +x izquierda del cuerpo, +y espalda, +z arriba; el cuerpo mira hacia −y; el lado derecho
está en x < 0. Un ángulo **positivo** es el giro de la mano derecha sobre el eje y significa el nombre del eje. En los dos lados
el mismo ángulo hace el mismo movimiento anatómico (el eje izquierdo es (x, −y, −z) del derecho). Ejes:

- `flex`: flexión (tobillo y dedos del pie: plantar). `abd`: abducción de hombro y cadera, desviación **radial** de la
  muñeca y, en la columna, flexión lateral a la derecha. `rot`: rotación externa de hombro y cadera; en la columna, giro a
  la izquierda. `elev`, `retr`, `uprot`: elevación, retracción y rotación hacia arriba de la escápula. `pron`:
  pronación (0 = palma hacia delante). `inv`: inversión del pie (la planta mira hacia dentro). `rot` del tobillo: puntas
  hacia fuera, alrededor del eje de la pierna.
- **Orden**: los giros de una articulación se encadenan en el orden de ORDEN_EJES, que es también el de `axes` en la
  cabecera: L = R(primero) · R(segundo) · R(tercero); al punto se le aplica antes el último.

`comprobar_direcciones` comprueba esos signos con la fórmula de Rodrigues en los dos lados.

Centros:

- hombro y cadera: esfera ajustada a la cabeza del húmero (60 mm superiores) y del fémur (80 mm), RANSAC con semilla fija,
  radio entre 15 y 32 mm;
- codo y rodilla: punto medio de los epicóndilos; la recta que los une es el eje;
- antebrazo: el eje va de la cabeza del cúbito a la del radio; el centro es la cabeza del radio. El cúbito es del
  segmento `elbow` y el radio del segmento `forearm`, que gira alrededor de él;
- muñeca: entre el final del radio y el cúbito y el carpo; `flex` según la recta que los une y `abd` perpendicular a ella
  y a la mano;
- tobillo: punto medio de los maléolos; `inv` según el eje largo del pie, en horizontal;
- dedos del pie: recta que mejor pasa por las cabezas de los cinco metatarsianos;
- dedos de la mano: los cuatro juntos, con dos bisagras: los nudillos (`fingers`) y la primera articulación de los dedos
  (`fingertips`), cada una en la recta que mejor pasa por las cuatro. El pulgar (`thumb`) gira entero desde la base de su
  metacarpiano. En los tres, 0 es la mano abierta del modelo y `flex` positivo la cierra;
- lumbar: cuerpo de L3. torácica: disco D12-L1. cuello: disco C7-D1 (parte delantera de los cuerpos);
- escápula: articulación esternoclavicular; la clavícula y la escápula son un solo segmento. `uprot` gira sobre la
  perpendicular (horizontal) al plano de la escápula: con ella el omóplato resbala por su plano y con 60° la clavícula se
  eleva unos 30°, así que basta un centro.

Los ejes de bisagra se hacen perpendiculares al segmento distal; falla si la corrección pasa de MAX_CORRECCION_BISAGRA.
"""

import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
from malla import soldar, trozos  # noqa: E402

DECIMALES_CENTRO = 1
DECIMALES_EJE = 4
TOLERANCIA_UNITARIO = 1e-3     # | |eje| − 1 | máximo tras redondear
TOLERANCIA_PERPENDICULAR = 0.05  # |cos| máximo entre ejes que deben ser perpendiculares (~3°)
TOLERANCIA_ESPEJO = 3.0        # mm entre el centro izquierdo medido y el espejo del derecho
MAX_CORRECCION_BISAGRA = 25.0  # grados que se puede apartar el eje de bisagra del medido
SEMILLA = 0                    # RANSAC reproducible

# (articulación, padre) sin lado; las de miembro se repiten con _L y _R. El orden manda el de la cabecera.
ARTICULACIONES = [
    ("root", None), ("lumbar", "root"), ("thoracic", "lumbar"), ("neck", "thoracic"),
    ("scapula", "thoracic"), ("shoulder", "scapula"), ("elbow", "shoulder"), ("forearm", "elbow"), ("wrist", "forearm"),
    ("hip", "root"), ("knee", "hip"), ("ankle", "knee"), ("toes", "ankle"),
    ("fingers", "wrist"), ("fingertips", "fingers"), ("thumb", "wrist"),
]
AL_FINAL = ("fingers", "fingertips", "thumb")  # se añadieron después: van detrás de todas para no mover los índices de las demás
CENTRALES = ("root", "lumbar", "thoracic", "neck")
ORDEN_EJES = ("flex", "elev", "abd", "inv", "retr", "uprot", "rot", "pron")

# Límites en grados. Fuentes: AAOS = American Academy of Orthopaedic Surgeons, Joint Motion (1965), recogida en Norkin y
# White, Measurement of Joint Motion; WP = White y Panjabi, Clinical Biomechanics of the Spine; Ludewig 2009 = movimiento
# de clavícula y escápula al elevar el brazo. El 0 es la pose del modelo.
LIMITES = {
    "root": {},
    # AAOS da el tronco entero (flexión 80, extensión 20-30, lateral 35, giro 45); el reparto entre los dos tramos, según WP:
    # la zona lumbar flexiona más y casi no gira.
    "lumbar": {"flex": (-15, 50), "abd": (-20, 20), "rot": (-10, 10)},
    "thoracic": {"flex": (-15, 30), "abd": (-20, 20), "rot": (-35, 35)},
    "neck": {"flex": (-45, 45), "abd": (-45, 45), "rot": (-60, 60)},           # AAOS
    "scapula": {"elev": (-15, 30), "retr": (-25, 20), "uprot": (-10, 60)},       # Ludewig 2009; 60 = 1/3 de 180
    # AAOS: flexión 180, extensión 60, abducción 180, rotación externa 90, interna 70. La aducción pasa de 0 porque la
    # aducción horizontal es flex 90 con abd negativa (AAOS: 45 más allá del frente).
    "shoulder": {"flex": (-60, 180), "abd": (-45, 180), "rot": (-70, 90)},
    "elbow": {"flex": (0, 150)},                                                 # AAOS
    "forearm": {"pron": (0, 160)},  # AAOS: supinación 80 + pronación 80 desde el pulgar arriba; el modelo ya está supinado
    # AAOS: flexión 80, radial 20, cubital 30. Extensión: AAOS da 70 activa; 90 es la pasiva con carga, la palma plana en el
    # suelo de las flexiones y la plancha.
    "wrist": {"flex": (-90, 80), "abd": (-30, 20)},
    # AAOS: flexión 120, extensión 30, abducción 45, aducción 30, rotaciones 45. Flexión: hasta 125, Norkin y White (según el plan);
    # de ahí a 135 no hay fuente, es lo que pide un peso muerto con la barra a 225 mm del suelo y la espalda recta en este esqueleto.
    "hip": {"flex": (-30, 135), "abd": (-30, 45), "rot": (-45, 45)},
    "knee": {"flex": (0, 150)},                                                  # AAOS da 135; Norkin y White, 150 (plan)
    # AAOS, menos la flexión dorsal, que allí son 20 sin carga: -38 es con el peso encima y el talón en el suelo (una sentadilla honda pide
    # unos 35-40; cifra dada en el encargo, falta una cita comprobada). `rot` no es del tobillo: es el giro de la tibia con la rodilla
    # doblada (Norkin y White: externa 40, interna 30) y del retropié; se deja en lo que hace falta para que la rodilla siga al pie.
    "ankle": {"flex": (-38, 50), "inv": (-15, 35), "rot": (-30, 15)},
    "toes": {"flex": (-60, 40)},                                                 # AAOS, media de los cinco dedos
    # Menos que AAOS (90 los nudillos y 100 la primera articulación de los dedos): los dedos están pegados en una sola malla y hasta aquí
    # aguanta. Una barra pide unos 60/50 y ningún ejercicio cierra el puño vacío.
    "fingers": {"flex": (0, 70)},
    "fingertips": {"flex": (0, 75)},
    "thumb": {"flex": (0, 60)},        # oposición y flexión juntas; no hay un valor de libro para una sola bisagra
}
EJES = {j: tuple(e for e in ORDEN_EJES if e in lim) for j, lim in LIMITES.items()}
PARES_PERPENDICULARES = {j: (("flex", "abd"), ("flex", "rot"), ("abd", "rot"))
                         for j in ("lumbar", "thoracic", "neck", "shoulder", "hip")}
PARES_PERPENDICULARES.update({"scapula": (("elev", "retr"), ("retr", "uprot")), "wrist": (("flex", "abd"),),
                              "ankle": (("flex", "inv"), ("inv", "rot"))})

# Eje del pulgar derecho en (hacia el pulgar, hacia fuera de la palma, hacia los dedos): con unos 40° la punta sale por delante de la
# palma y cruza sobre el índice
EJE_PULGAR = (0.898, 0.271, -0.347)

# Segmento de cada hueso, los dos sin lado. La rótula va con la tibia (la sujeta el ligamento rotuliano).
HUESO_A_SEGMENTO = {
    **{h: "neck" for h in ("skull", "mandible", "atlas", "axis")}, **{f"c{i}": "neck" for i in range(3, 8)},
    **{f"t{i}": "thoracic" for i in range(1, 13)}, **{f"rib_{i}": "thoracic" for i in range(1, 13)},
    "sternum": "thoracic", "costal_cartilages": "thoracic", **{f"l{i}": "lumbar" for i in range(1, 4)},
    "l4": "root", "l5": "root", "sacrum": "root", "hip_bone": "root",
    "scapula": "scapula", "clavicle": "scapula", "humerus": "shoulder", "ulna": "elbow", "radius": "forearm",
    "hand_bones": "wrist", "femur": "hip", "tibia": "knee", "fibula": "knee", "patella": "knee", "foot_bones": "ankle",
}


class ErrorRig(Exception):
    pass


def con_lado(articulacion, lado):
    return articulacion if articulacion in CENTRALES else f"{articulacion}_{lado}"


def sin_lado(articulacion):
    return articulacion[:-2] if articulacion[-2:] in ("_L", "_R") else articulacion


def segmento_de(pid):
    """Segmento de un hueso por su id (`femur_R` -> `hip_R`)."""
    base, lado = pid.rsplit("_", 1)
    if base not in HUESO_A_SEGMENTO:
        raise ErrorRig(f"el hueso {pid} no está en la tabla HUESO_A_SEGMENTO")
    return con_lado(HUESO_A_SEGMENTO[base], lado)


# ---------------------------------------------------------------------------------------------
# Geometría
# ---------------------------------------------------------------------------------------------
def unitario(v):
    v = np.asarray(v, dtype=float)
    n = np.linalg.norm(v)
    if n < 1e-9:
        raise ErrorRig("vector nulo al normalizar")
    return v / n


def rodrigues(p, centro, eje, grados):
    """Gira el punto `p` alrededor de la recta (centro, eje unitario) `grados`, con la regla de la mano derecha."""
    t = np.radians(grados)
    k = unitario(eje)
    v = np.asarray(p, dtype=float) - np.asarray(centro, dtype=float)
    giro = v * np.cos(t) + np.cross(k, v) * np.sin(t) + k * (k @ v) * (1 - np.cos(t))
    return np.asarray(centro, dtype=float) + giro


def angulo(a, b):
    return float(np.degrees(np.arccos(np.clip(abs(unitario(a) @ unitario(b)), -1, 1))))


def ajustar_esfera(pts):
    """Esfera por mínimos cuadrados (centro, radio)."""
    a = np.c_[2 * pts, np.ones(len(pts))]
    s = np.linalg.lstsq(a, (pts ** 2).sum(1), rcond=None)[0]
    c = s[:3]
    return c, float(np.sqrt(max(s[3] + c @ c, 0.0)))


def esfera_ransac(pts, rmin, rmax, tol=1.5, intentos=4000):
    """Esfera que encaja con más puntos (RANSAC con semilla fija) y reajuste con sus puntos. Devuelve
    (centro, radio, nº de puntos que encajan)."""
    rng = np.random.default_rng(SEMILLA)
    mejor = None
    for _ in range(intentos):
        idx = rng.choice(len(pts), 4, replace=False)
        try:
            c, r = ajustar_esfera(pts[idx])
        except np.linalg.LinAlgError:
            continue
        if not rmin <= r <= rmax:
            continue
        dentro = np.abs(np.linalg.norm(pts - c, axis=1) - r) < tol
        if mejor is None or dentro.sum() > mejor.sum():
            mejor = dentro
    if mejor is None:
        raise ErrorRig("no se encuentra ninguna esfera con el radio esperado")
    for _ in range(5):
        c, r = ajustar_esfera(pts[mejor])
        mejor = np.abs(np.linalg.norm(pts - c, axis=1) - r) < tol
    return c, r, int(mejor.sum())


def distal(pts, profundidad):
    """Vértices de los `profundidad` mm más bajos (z) de un hueso."""
    return pts[pts[:, 2] < pts[:, 2].min() + profundidad]


def proximal(pts, profundidad):
    return pts[pts[:, 2] > pts[:, 2].max() - profundidad]


def extremos_x(pts, fraccion=0.04):
    """(lateral, medial) del lado derecho: media del `fraccion` de vértices con x más baja y más alta."""
    n = max(3, int(len(pts) * fraccion))
    o = np.argsort(pts[:, 0], kind="stable")
    return pts[o[:n]].mean(0), pts[o[-n:]].mean(0)


def distancia_superficie(punto, pts):
    return float(np.linalg.norm(pts - punto, axis=1).min())


def disco(arriba, abajo):
    """Centro del disco entre dos vértebras: parte delantera (40 %) del final de una y del principio de la otra."""
    puntos = []
    for v, es_techo in ((arriba, False), (abajo, True)):
        y0, y1 = v[:, 1].min(), v[:, 1].max()
        cuerpo = v[v[:, 1] < y0 + 0.4 * (y1 - y0)]
        puntos.append((proximal(cuerpo, 6) if es_techo else distal(cuerpo, 6)).mean(0))
    return (puntos[0] + puntos[1]) / 2


def dedos_de_la_mano(mano, marco, centro):
    """Articulaciones de los dedos en la mano derecha de la v1 (pos, tri), que trae cada hueso suelto: 5 × 4 × 3 (pulgar,
    índice… meñique; base, nudillo, falange media, falange distal o punta). El pulgar tiene un hueso menos y acaba en la punta. `marco`:
    filas (hacia el pulgar, hacia fuera de la palma, hacia los dedos)."""
    pos, _, tri = soldar(*mano)
    trozo, huesos = trozos(pos, tri), []
    for k in np.unique(trozo):
        q = (pos[np.unique(tri[trozo == k])] - centro) @ marco.T
        u = np.linalg.svd(q - q.mean(0), full_matrices=False)[2][0]
        s = (q - q.mean(0)) @ (u * np.sign(u[2]))
        huesos.append((np.ptp(s), q[s < s.min() + 4].mean(0), q[s > s.max() - 4].mean(0)))
    metacarpianos = sorted((h for h in huesos if h[0] > 42 and h[1][2] < 32), key=lambda h: -h[1][0] - h[2][0])
    if len(metacarpianos) != 5:
        raise ErrorRig(f"se esperaban 5 metacarpianos y salen {len(metacarpianos)}")
    dedos = []
    for n, hueso in enumerate(metacarpianos):
        puntos = [hueso[1]]
        for _ in range(2 if n == 0 else 3):
            siguiente = min((h for h in huesos if h[1][2] > hueso[1][2] + 10), key=lambda h: np.linalg.norm(h[1] - hueso[2]))
            if np.linalg.norm(siguiente[1] - hueso[2]) > 12:
                raise ErrorRig(f"dedo {n}: no se encuentra la falange que sigue")
            puntos.append((hueso[2] + siguiente[1]) / 2)
            hueso = siguiente
        dedos.append(puntos + [hueso[2]] * (4 - len(puntos)))
    return np.array(dedos) @ marco + centro


def cabezas_metatarsianos(pie):
    """Cabezas de los cinco metatarsianos (mm), del 5.º (lateral) al 1.º, en el pie derecho de la v1 (pos, tri)."""
    pos, _, tri = soldar(*pie)
    trozo = trozos(pos, tri)
    cabezas = []
    for k in np.unique(trozo):
        v = pos[np.unique(tri[trozo == k])]
        if 75 <= np.linalg.norm(np.ptp(v, axis=0)) <= 95 and v[:, 1].min() < -145:  # el calcáneo mide lo mismo, pero va detrás
            cabezas.append(v[v[:, 1] < v[:, 1].min() + 10].mean(0))
    if len(cabezas) != 5:
        raise ErrorRig(f"se esperaban 5 metatarsianos y salen {len(cabezas)}")
    return np.array(sorted(cabezas, key=lambda c: c[0]))


# ---------------------------------------------------------------------------------------------
# Ejes
# ---------------------------------------------------------------------------------------------
def eje_bisagra(lateral, medial, distal_dir, objetivo):
    """Eje de una articulación de bisagra del lado derecho. Parte de la recta medida (lateral -> medial),
    la hace perpendicular al segmento distal (`distal_dir`, unitario) y la orienta para que un giro positivo
    mueva el segmento hacia `objetivo`. Devuelve (eje, grados corregidos respecto a la recta medida)."""
    medido = unitario(medial - lateral)
    d = unitario(distal_dir)
    eje = unitario(medido - (medido @ d) * d)
    if np.cross(eje, d) @ objetivo < 0:
        eje = -eje
    return eje, angulo(medido, eje)


def marco_esferico(hacia_distal):
    """Ejes de hombro y cadera derechos como marco ortonormal. `hacia_distal`: articulación -> codo o rodilla.
    abd = +y; rot = hueso largo proyectado en el plano frontal (hacia abajo: la rotación externa gira el
    frente del miembro hacia −x); flex = y × hueso largo (un giro positivo lleva el miembro hacia −y)."""
    ey = np.array([0.0, 1.0, 0.0])
    largo = unitario(hacia_distal - (hacia_distal @ ey) * ey)
    return {"flex": unitario(np.cross(ey, largo)), "abd": ey, "rot": largo}


# ---------------------------------------------------------------------------------------------
# Construcción
# ---------------------------------------------------------------------------------------------
def huesos_derechos(piezas, lado="R"):
    """({hueso sin lado: posiciones}, {foot_bones y hand_bones: (pos, tri)}) de un lado y del centro. El izquierdo sale reflejado."""
    m = np.array([1.0 if lado == "R" else -1.0, 1.0, 1.0])
    h = {p["id"][:-2]: p["v"] * m for p in piezas if p["kind"] == "bone" and p["side"] in (lado, "C")}
    return h, {p["id"][:-2]: (p["v"] * m, p["t"]) for p in piezas if p["id"] in (f"foot_bones_{lado}", f"hand_bones_{lado}")}


def calcular_articulaciones(h, mallas):
    """{articulación sin lado: {center, axes}} del lado derecho, sin redondear, y notas para el informe."""
    notas = {}
    # Hombro y cadera: esfera de la cabeza del hueso
    c_hombro, r_hombro, n_hombro = esfera_ransac(proximal(h["humerus"], 60), 15, 32)
    c_cadera, r_cadera, n_cadera = esfera_ransac(proximal(h["femur"], 80), 15, 32)
    notas["shoulder"] = (f"esfera de la cabeza del húmero: radio {r_hombro:.1f} mm, {n_hombro} vértices; "
                         f"a {distancia_superficie(c_hombro, h['scapula']):.1f} mm de la escápula")
    notas["hip"] = (f"esfera de la cabeza del fémur: radio {r_cadera:.1f} mm, {n_cadera} vértices; "
                    f"a {distancia_superficie(c_cadera, h['hip_bone']):.1f} mm de la cadera")
    # Codo y rodilla: epicóndilos
    lat_c, med_c = extremos_x(distal(h["humerus"], 45))
    c_codo = (lat_c + med_c) / 2
    lat_r, med_r = extremos_x(distal(h["femur"], 70))
    c_rodilla = (lat_r + med_r) / 2
    # Tobillo: maléolos
    mal_lat = extremos_x(distal(h["fibula"], 40))[0]
    mal_med = extremos_x(distal(h["tibia"], 40))[1]
    c_tobillo = (mal_lat + mal_med) / 2
    # Muñeca: extremos distales de radio y cúbito y carpo
    fin_radio = distal(h["radius"], 15).mean(0)
    fin_cubito = distal(h["ulna"], 15).mean(0)
    mano = h["hand_bones"]
    carpo = proximal(mano, 25).mean(0)
    c_muneca = ((fin_radio + fin_cubito) / 2 + carpo) / 2
    # Lumbar: cuerpo vertebral de L3 (mitad anterior = y más baja)
    l3 = h["l3"]
    ymin, ymax = l3[:, 1].min(), l3[:, 1].max()
    c_lumbar = l3[l3[:, 1] < ymin + 0.5 * (ymax - ymin)].mean(0)
    # Escápula: articulación esternoclavicular
    clav = h["clavicle"]
    c_sc = clav[clav[:, 0] > clav[:, 0].max() - 10].mean(0)
    c_ac = clav[clav[:, 0] < clav[:, 0].min() + 10].mean(0)

    # Direcciones de los segmentos distales
    d_brazo = c_codo - c_hombro
    d_antebrazo = c_muneca - c_codo
    d_mano = mano.mean(0) - c_muneca
    d_muslo = c_rodilla - c_cadera
    d_pierna = c_tobillo - c_rodilla
    # Eje largo del pie en horizontal: del talón (20 mm de atrás) a los dedos (20 mm de delante)
    pie = h["foot_bones"]
    talon = pie[pie[:, 1] > pie[:, 1].max() - 20].mean(0)
    dedos = pie[pie[:, 1] < pie[:, 1].min() + 20].mean(0)
    d_pie = unitario((dedos - talon) * np.array([1.0, 1.0, 0.0]))

    # Giro del pie: alrededor de la pierna, perpendicular al eje largo del pie (hacia abajo: las puntas van hacia fuera)
    eje_pierna = unitario(d_pierna - (d_pierna @ d_pie) * d_pie)

    adelante, atras, abajo = np.array([0.0, -1.0, 0.0]), np.array([0.0, 1.0, 0.0]), np.array([0.0, 0.0, -1.0])
    # Dedos del pie: cabezas de los metatarsianos
    cabezas = cabezas_metatarsianos(mallas["foot_bones"])
    c_dedos = cabezas.mean(0)
    recta = np.linalg.svd(cabezas - c_dedos, full_matrices=False)[2][0] * np.array([1.0, 1.0, 0.0])
    recta = recta * np.sign(recta[0])
    codo, g_codo = eje_bisagra(lat_c, med_c, d_antebrazo, adelante)   # flexión: antebrazo hacia delante
    muneca, g_muneca = eje_bisagra(fin_radio, fin_cubito, d_mano, adelante)
    rodilla, g_rodilla = eje_bisagra(lat_r, med_r, d_pierna, atras)   # flexión: pierna hacia atrás
    tobillo, g_tobillo = eje_bisagra(mal_lat, mal_med, d_pie, abajo)  # flexión plantar: puntas hacia abajo
    dedos_pie, g_dedos = eje_bisagra(c_dedos - recta, c_dedos + recta, d_pie, abajo)
    for nombre, g in (("toes", g_dedos), ("elbow", g_codo), ("wrist", g_muneca), ("knee", g_rodilla), ("ankle", g_tobillo)):
        notas[nombre] = f"eje corregido {g:.1f}° respecto a la recta medida para ser perpendicular al segmento distal"
        if g > MAX_CORRECCION_BISAGRA:
            raise ErrorRig(f"{nombre}: el eje medido se aparta {g:.1f}° del perpendicular al segmento distal "
                           f"(máximo {MAX_CORRECCION_BISAGRA:g}°); revisar los puntos de referencia")
    # Dedos de la mano: nudillos y primera articulación de los cuatro dedos; el pulgar, desde la base
    abd_muneca = unitario(np.cross(d_mano, muneca))
    palma = -abd_muneca
    marco = np.array([muneca, palma, unitario(d_mano - (d_mano @ muneca) * muneca)])
    articulaciones = dedos_de_la_mano(mallas["hand_bones"], marco, c_muneca)
    c_nudillos, c_falanges = articulaciones[1:, 1].mean(0), articulaciones[1:, 2].mean(0)
    puntas = articulaciones[1:, 3].mean(0)
    nudillos, g_nudillos = eje_bisagra(articulaciones[4, 1], articulaciones[1, 1], c_falanges - c_nudillos, palma)
    falanges, g_falanges = eje_bisagra(articulaciones[4, 2], articulaciones[1, 2], puntas - c_falanges, palma)
    pulgar = unitario(np.array(EJE_PULGAR) @ marco)
    notas["fingers"] = f"nudillos de los cuatro dedos; eje corregido {g_nudillos:.1f}° para ser perpendicular a los dedos"
    notas["fingertips"] = f"primera articulación de los cuatro dedos; eje corregido {g_falanges:.1f}°"
    notas["thumb"] = "base del metacarpiano del pulgar; eje elegido a la vista para que cruce por delante de los dedos"
    # Antebrazo: de la cabeza del cúbito a la del radio (hacia arriba: la pronación lleva el pulgar hacia delante)
    cab_radio, cab_cubito = proximal(h["radius"], 8).mean(0), distal(h["ulna"], 12).mean(0)
    # Escápula: elevación = (dirección horizontal de la clavícula) × z; retracción = −z; rotación hacia arriba = normal
    # horizontal del plano de la escápula, hacia atrás
    clav_h = (c_ac - c_sc) * np.array([1.0, 1.0, 0.0])
    elev = unitario(np.cross(unitario(clav_h), np.array([0.0, 0.0, 1.0])))
    normal = np.linalg.svd(h["scapula"] - h["scapula"].mean(0), full_matrices=False)[2][2] * np.array([1.0, 1.0, 0.0])
    uprot = unitario(normal * np.sign(normal[1]))
    notas["root"] = "pelvis: punto medio de las caderas; posición y giro libres"
    notas["lumbar"] = f"centro del cuerpo de L3 ({len(l3)} vértices, mitad anterior); ejes globales"
    notas["thoracic"] = "disco D12-L1; ejes globales"
    notas["neck"] = "disco C7-D1; ejes globales"
    notas["scapula"] = "extremo medial de la clavícula; elev ⟂ clavícula, retr vertical, uprot ⟂ plano de la escápula"
    notas["forearm"] = "cabeza del radio; eje de la cabeza del cúbito a la del radio"
    notas["toes"] += "; centro: media de las cabezas de los cinco metatarsianos"

    def columna():
        return {"flex": np.array([1.0, 0, 0]), "abd": np.array([0, -1.0, 0]), "rot": np.array([0, 0, 1.0])}
    return {
        "root": {"center": np.array([0.0, c_cadera[1], c_cadera[2]]), "axes": {}},
        "lumbar": {"center": c_lumbar, "axes": columna()},
        "thoracic": {"center": disco(h["t12"], h["l1"]), "axes": columna()},
        "neck": {"center": disco(h["c7"], h["t1"]), "axes": columna()},
        "scapula": {"center": c_sc, "axes": {"elev": elev, "retr": np.array([0, 0, -1.0]), "uprot": uprot}},
        "shoulder": {"center": c_hombro, "axes": marco_esferico(d_brazo)},
        "elbow": {"center": c_codo, "axes": {"flex": codo}},
        "forearm": {"center": cab_radio, "axes": {"pron": unitario(cab_radio - cab_cubito)}},
        "wrist": {"center": c_muneca, "axes": {"flex": muneca, "abd": abd_muneca}},
        "hip": {"center": c_cadera, "axes": marco_esferico(d_muslo)},
        "knee": {"center": c_rodilla, "axes": {"flex": rodilla}},
        "ankle": {"center": c_tobillo, "axes": {"flex": tobillo, "inv": d_pie, "rot": eje_pierna}},
        "toes": {"center": c_dedos, "axes": {"flex": dedos_pie}},
        "fingers": {"center": c_nudillos, "axes": {"flex": nudillos}},
        "fingertips": {"center": c_falanges, "axes": {"flex": falanges}},
        "thumb": {"center": articulaciones[0, 0], "axes": {"flex": pulgar}},
    }, notas


def redondear(v, decimales):
    return [round(float(x), decimales) + 0.0 for x in v]  # + 0.0 evita «-0.0»


def _orden():
    """[(articulación sin lado, lado, padre sin lado)] en el orden de la cabecera: centro, izquierda, derecha y, detrás, AL_FINAL."""
    return [(j, lado, padre) for final in (False, True) for lado in ("", "L", "R") for j, padre in ARTICULACIONES
            if (j in CENTRALES) == (lado == "") and (j in AL_FINAL) == final]


def construir(piezas):
    """(esqueleto, notas) a partir de las piezas de la v1. El esqueleto es el `skeleton` de la cabecera:
    {joints: [{id, parent, center, axes, limits}], segments: [{id, joint}]}, un segmento por articulación."""
    derecha, notas = calcular_articulaciones(*huesos_derechos(piezas))
    juntas = []
    for j, lado, padre in _orden():
        c = redondear(derecha[j]["center"], DECIMALES_CENTRO)
        ejes = {e: redondear(derecha[j]["axes"][e], DECIMALES_EJE) for e in EJES[j]}
        if lado == "L":  # espejo: el punto cambia x; el eje (vector axial), y y z
            c = [-c[0] + 0.0, c[1], c[2]]
            ejes = {e: [x, -y + 0.0, -z + 0.0] for e, (x, y, z) in ejes.items()}
        juntas.append(dict(id=con_lado(j, lado), parent=padre and con_lado(padre, lado), center=c, axes=ejes,
                           limits={e: list(LIMITES[j][e]) for e in EJES[j]}))
    esqueleto = dict(joints=juntas, segments=[dict(id=j["id"], joint=j["id"]) for j in juntas])
    return esqueleto, notas


# ---------------------------------------------------------------------------------------------
# Pruebas de dirección (contrato de signos)
# ---------------------------------------------------------------------------------------------
def v3(*xyz):
    return np.array(xyz, dtype=float)


ABAJO, ARRIBA, DELANTE, FUERA = v3(0, 0, -1), v3(0, 0, 1), v3(0, -1, 0), v3(-1, 0, 0)
# (descripción, articulación, eje, grados, punto de prueba relativo al centro (unidad L), componente, signo), para el lado
# derecho; en el izquierdo se cambia de signo la x. La componente tiene que moverse al menos 0,8·L·sen(giro). L = 200 mm.
PRUEBAS = [
    ("hombro, flexión: el brazo colgando va hacia delante", "shoulder", "flex", 90, ABAJO, 1, -1),
    ("hombro, abducción: el brazo colgando va hacia fuera", "shoulder", "abd", 90, ABAJO, 0, -1),
    ("hombro, rotación externa: el frente del brazo va hacia fuera", "shoulder", "rot", 90, DELANTE, 0, -1),
    ("codo, flexión: la mano va hacia delante", "elbow", "flex", 90, ABAJO, 1, -1),
    ("codo, flexión: la mano sube", "elbow", "flex", 90, ABAJO, 2, 1),
    ("antebrazo, pronación: el pulgar (fuera) va hacia delante", "forearm", "pron", 90, FUERA, 1, -1),
    ("antebrazo, pronación: la palma (delante) mira hacia dentro", "forearm", "pron", 90, DELANTE, 0, 1),
    ("muñeca, flexión: la mano va hacia delante", "wrist", "flex", 60, ABAJO, 1, -1),
    ("muñeca, desviación radial: la mano va hacia fuera", "wrist", "abd", 20, ABAJO, 0, -1),
    ("cadera, flexión: el muslo va hacia delante", "hip", "flex", 90, ABAJO, 1, -1),
    ("cadera, abducción: la pierna va hacia fuera", "hip", "abd", 90, ABAJO, 0, -1),
    ("cadera, rotación externa: el frente de la pierna va hacia fuera", "hip", "rot", 90, DELANTE, 0, -1),
    ("rodilla, flexión: el pie va hacia atrás", "knee", "flex", 90, ABAJO, 1, 1),
    ("rodilla, flexión: el pie sube", "knee", "flex", 90, ABAJO, 2, 1),
    ("tobillo, flexión plantar: las puntas bajan", "ankle", "flex", 30, DELANTE, 2, -1),
    ("tobillo, inversión: la planta mira hacia dentro", "ankle", "inv", 30, ABAJO, 0, 1),
    ("tobillo, giro: las puntas van hacia fuera", "ankle", "rot", 15, DELANTE, 0, -1),
    ("dedos del pie, flexión: las puntas bajan", "toes", "flex", 30, DELANTE, 2, -1),
    ("dedos, nudillos: las puntas van hacia la palma", "fingers", "flex", 90, ABAJO, 1, -1),
    ("dedos, falanges: las puntas van hacia la palma", "fingertips", "flex", 90, ABAJO, 1, -1),
    ("pulgar (abierto apunta abajo y hacia fuera): la punta sale por delante de la palma", "thumb", "flex", 60, v3(-0.32, 0, -0.95), 1, -1),
    *[(f"{nombre}, {que}", j, eje, 40, p, comp, signo)
      for nombre, j in (("lumbar", "lumbar"), ("torácica", "thoracic"), ("cuello", "neck"))
      for que, eje, p, comp, signo in (("flexión: lo de arriba va hacia delante", "flex", ARRIBA, 1, -1),
                                       ("flexión lateral: lo de arriba va hacia la derecha", "abd", ARRIBA, 0, -1),
                                       ("giro: el frente va hacia la izquierda", "rot", DELANTE, 0, 1))],
    ("escápula, elevación: el acromion sube", "scapula", "elev", 30, FUERA, 2, 1),
    ("escápula, retracción: el acromion va hacia atrás", "scapula", "retr", 30, FUERA, 1, 1),
    ("escápula, rotación hacia arriba: el acromion sube", "scapula", "uprot", 30, FUERA, 2, 1),
]
LONGITUD_PRUEBA = 200.0


def por_id(esqueleto):
    return {j["id"]: j for j in esqueleto["joints"]}


def comprobar_direcciones(esqueleto):
    """[(descripción, movimiento de la componente en mm, mínimo, ok)] de PRUEBAS en los dos lados, con el esqueleto redondeado."""
    juntas, resultados = por_id(esqueleto), []
    for desc, art, eje, grados, rel, comp, signo in PRUEBAS:
        for lado in ("",) if art in CENTRALES else ("R", "L"):
            j = juntas[con_lado(art, lado)]
            m = np.array([-1.0 if lado == "L" else 1.0, 1.0, 1.0])
            p = np.array(j["center"]) + rel * m * LONGITUD_PRUEBA
            d = (rodrigues(p, j["center"], j["axes"][eje], grados) - p) * m
            minimo = 0.8 * LONGITUD_PRUEBA * np.sin(np.radians(grados))
            resultados.append((f"{desc} ({lado or 'centro'})", float(d[comp]) * signo, minimo, d[comp] * signo >= minimo))
    return resultados


# ---------------------------------------------------------------------------------------------
# Validación
# ---------------------------------------------------------------------------------------------
LIMITES_DISTANCIA = {  # (desde, hasta): mm entre centros consecutivos
    ("shoulder", "elbow"): (220, 340), ("elbow", "wrist"): (200, 310), ("hip", "knee"): (380, 480),
    ("knee", "ankle"): (340, 450), ("ankle", "toes"): (90, 170), ("lumbar", "thoracic"): (50, 110),
    ("thoracic", "neck"): (250, 350), ("wrist", "fingers"): (65, 95), ("fingers", "fingertips"): (28, 50), ("wrist", "thumb"): (18, 40),
}
# (articulación, hueso que debe tocar, mm)
CERCA_DE = (("shoulder", "scapula", 40), ("hip", "hip_bone", 40), ("scapula", "sternum", 30), ("lumbar", "l3", 30),
            ("thoracic", "t12", 30), ("thoracic", "l1", 30), ("neck", "c7", 30), ("neck", "t1", 30), ("forearm", "radius", 20))


def validar_formato(esqueleto):
    """Errores de un `skeleton` por sí solo (sin huesos): ids, padres, ejes, límites y direcciones."""
    e = []
    esperadas = [(con_lado(j, lado), padre and con_lado(padre, lado)) for j, lado, padre in _orden()]
    if [(j["id"], j["parent"]) for j in esqueleto["joints"]] != esperadas:
        return [f"articulaciones distintas de lo esperado: {[j['id'] for j in esqueleto['joints']]}"]
    if esqueleto["segments"] != [dict(id=j, joint=j) for j, _ in esperadas]:
        e.append("segments: se esperaba uno por articulación, con su mismo id y orden")
    for j in esqueleto["joints"]:
        n, base = j["id"], sin_lado(j["id"])
        if tuple(j["axes"]) != EJES[base] or tuple(j["limits"]) != EJES[base]:
            e.append(f"{n}: ejes {list(j['axes'])}, límites {list(j['limits'])}; se esperaban {EJES[base]}")
            continue
        if len(j["center"]) != 3 or not np.isfinite(j["center"]).all():
            e.append(f"{n}: centro {j['center']} no válido")
        for a, v in j["axes"].items():
            if abs(np.linalg.norm(v) - 1) > TOLERANCIA_UNITARIO:
                e.append(f"{n}.{a}: el eje no es unitario")
            if not j["limits"][a][0] <= 0 <= j["limits"][a][1]:
                e.append(f"{n}.{a}: los límites {j['limits'][a]} no contienen el reposo")
        for a, b in PARES_PERPENDICULARES.get(base, ()):
            c = abs(float(np.dot(j["axes"][a], j["axes"][b])))
            if c > TOLERANCIA_PERPENDICULAR:
                e.append(f"{n}: {a} y {b} no son perpendiculares (|cos| = {c:.3f})")
    if not e:
        e += [f"prueba de dirección fallida: {d} ({mm:.0f} mm, mínimo {minimo:.0f})"
              for d, mm, minimo, ok in comprobar_direcciones(esqueleto) if not ok]
    return e


def validar(esqueleto, piezas):
    """Lista de errores (vacía si todo está bien), con los huesos de la v1 delante."""
    e = validar_formato(esqueleto)
    if e:
        return e
    huesos = [p["id"] for p in piezas if p["kind"] == "bone"]
    sobran = set(HUESO_A_SEGMENTO) - {pid[:-2] for pid in huesos}
    if sobran:
        e.append(f"HUESO_A_SEGMENTO nombra huesos que no existen en el modelo: {sorted(sobran)}")
    ids = {j["id"] for j in esqueleto["joints"]}
    e += [f"hueso {pid}: sin segmento válido" for pid in huesos if segmento_de(pid) not in ids]
    h, _ = huesos_derechos(piezas)
    juntas = por_id(esqueleto)
    c = {j: np.array(juntas[con_lado(j, "R")]["center"]) for j, _ in ARTICULACIONES}
    for (a, b), (lo, hi) in LIMITES_DISTANCIA.items():
        d = float(np.linalg.norm(c[a] - c[b]))
        if not lo <= d <= hi:
            e.append(f"distancia {a}-{b} = {d:.0f} mm fuera de {lo}-{hi} mm")
    for j, hueso, tope in CERCA_DE:
        if distancia_superficie(c[j], h[hueso]) > tope:
            e.append(f"el centro de {j} está a más de {tope} mm de {hueso}")
    for j, d in diferencia_con_la_izquierda(esqueleto, piezas).items():
        if d > TOLERANCIA_ESPEJO:
            e.append(f"{j}: el centro medido en la izquierda está a {d:.1f} mm del espejo del derecho")
    return e


def diferencia_con_la_izquierda(esqueleto, piezas):
    """{articulación: mm} entre cada centro izquierdo del esqueleto (espejo) y el medido en los huesos izquierdos."""
    medida, _ = calcular_articulaciones(*huesos_derechos(piezas, "L"))
    juntas = por_id(esqueleto)
    return {j: float(np.linalg.norm(medida[j]["center"] * [-1, 1, 1] - juntas[f"{j}_L"]["center"]))
            for j, _ in ARTICULACIONES if j not in CENTRALES}


def calcular(piezas):
    """(esqueleto, notas) de las piezas de la v1. Lanza ErrorRig si algo no cuadra."""
    esqueleto, notas = construir(piezas)
    errores = validar(esqueleto, piezas)
    if errores:
        raise ErrorRig("validación fallida:\n  " + "\n  ".join(errores))
    return esqueleto, notas


def resumen(esqueleto, notas=None):
    print("== Articulaciones (ejes unitarios en coordenadas del modelo; límites en grados) ==")
    for j in esqueleto["joints"]:
        print(f"{j['id']:12s} padre {str(j['parent']):12s} centro ({', '.join(f'{x:7.1f}' for x in j['center'])})")
        for a, v in j["axes"].items():
            print(f"             {a:5s} ({', '.join(f'{x:7.4f}' for x in v)})  {j['limits'][a]}")
        if notas and not j["id"].endswith("_L"):
            print(f"             {notas[sin_lado(j['id'])]}")
    print("== Pruebas de dirección ==")
    for desc, despl, minimo, ok in comprobar_direcciones(esqueleto):
        print(f"{'OK ' if ok else 'MAL'} {desc}  [{despl:.0f} mm, mínimo {minimo:.0f}]")


def main(argv):
    from convertir import leer_bin
    from cuerpo import leer_piezas
    sys.stdout.reconfigure(encoding="utf-8")  # la consola de Windows no es UTF-8 por defecto
    sys.stderr.reconfigure(encoding="utf-8")
    if len(argv) != 1:
        raise SystemExit(__doc__)
    try:
        esqueleto, notas = leer_bin(argv[0])[0].get("skeleton"), None
        if esqueleto is None:
            esqueleto, notas = calcular(leer_piezas(argv[0]))
    except (ErrorRig, OSError, ValueError) as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1
    resumen(esqueleto, notas)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
