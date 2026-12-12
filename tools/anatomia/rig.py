"""Esqueleto articulado: centros y ejes de las articulaciones, segmento de cada hueso y de cada músculo.
Escribe `anatomy_rig.json`, que usan las animaciones de la ficha (tareas 10 y 11).

Uso:  python -I rig.py [anatomy.bin] [anatomy_zones.json] [anatomy_rig.json] [--muscles Muscles.kt] [--info anatomy_es.json]

Sin argumentos usa los archivos de `android/app/src/main/assets/`. Solo mira los huesos del lado derecho
(`R`) y del centro (`C`): el lado izquierdo se obtiene en la app reflejando (x con signo cambiado y `_R` ->
`_L` en el id), igual que las zonas de `zonas.py`.

El modelo es una pose anatómica con los brazos algo separados (~10° del tronco). Todo se calcula con los
huesos de esa pose: es la pose de reposo y los ejes quedan **fijos respecto a su segmento padre**.

Coordenadas en milímetros: +x izquierda del cuerpo, +y espalda, +z arriba; el cuerpo mira hacia −y; el
lado derecho está en x < 0. Un ángulo **positivo** sobre un eje es el giro de la mano derecha (antihorario
visto desde la punta del eje hacia el origen) y significa el nombre del eje: flexión (en el tobillo,
flexión plantar), abducción, rotación externa (hombro y cadera), elevación, retracción; en el tronco,
`abd` es flexión lateral a la derecha y `rot` es giro a la izquierda. Los signos salen de este
razonamiento (para el lado derecho) y `comprobar_direcciones` los vuelve a comprobar aplicando la fórmula
de Rodrigues a puntos de prueba; son el contrato en el que se apoyan las pruebas de dirección de la app:

- punto colgando bajo la articulación (0,0,−L): flexión de hombro, codo, muñeca y cadera lo llevan hacia −y
  (eje ≈ −x); la flexión de rodilla lo lleva hacia +y (eje ≈ +x); la abducción de hombro y cadera, hacia −x
  (eje ≈ +y);
- rotación externa de hombro y cadera: el frente del miembro (0,−L,0) gira hacia −x, es decir, eje hacia
  abajo siguiendo el hueso largo;
- tronco: la cabeza (0,0,+L) va hacia −y con la flexión (eje +x), hacia −x con la flexión lateral derecha
  (eje −y); el frente (0,−L,0) va hacia +x con el giro a la izquierda (eje +z);
- tobillo: las puntas del pie (0,−L,0) bajan con la flexión plantar (eje ≈ +x);
- escápula: el acromion (−L,0,0) sube con la elevación y va hacia +y (atrás) con la retracción.

Cómo se obtiene cada centro (todo sobre los vértices de los huesos del modelo):

- hombro: esfera ajustada a la cabeza del húmero (RANSAC con semilla fija sobre los 60 mm superiores,
  radio entre 15 y 32 mm, tolerancia 1,5 mm, y reajuste con los puntos que encajan);
- cadera: lo mismo con la cabeza del fémur (80 mm superiores);
- codo: punto medio de los epicóndilos (el 4 % de los vértices más laterales y más mediales de los 45 mm
  distales del húmero); la recta que los une es el eje (la línea de centros de tróclea y cóndilo);
- rodilla: igual con los epicóndilos femorales (70 mm distales del fémur);
- tobillo: punto medio entre el extremo más lateral del peroné (maléolo lateral) y el más medial de la
  tibia (maléolo medial), 40 mm distales de cada uno; la recta que los une es el eje (queda girada ~17° en horizontal
  y ~14° en vertical respecto a x: el pie del modelo está abierto ~18° y el maléolo lateral es más bajo);
- muñeca: media del extremo distal de radio y cúbito (15 mm) y del carpo (25 mm superiores de la mano);
  la recta del extremo del cúbito al del radio es el eje;
- lumbar: centro del cuerpo vertebral de L3 (media de los vértices de su mitad anterior);
- escápula: centro del extremo medial de la clavícula (articulación esternoclavicular, vértices a ≤ 10 mm
  del extremo medial); el eje de elevación es horizontal y perpendicular a la clavícula, el de retracción
  es vertical.

Ejes de bisagra (codo, muñeca, rodilla, tobillo): la recta medida se hace perpendicular al segmento
distal (Gram-Schmidt) y se orienta para que el ángulo positivo mueva el segmento distal hacia donde dice el
nombre; el script avisa del ángulo que se ha corregido y falla si pasa de 25°. Hombro y cadera usan un
marco ortonormal propio: `abd` = +y (anteroposterior), `rot` = el hueso largo proyectado en el plano
frontal (articulación hacia el codo/rodilla), `flex` = y × hueso largo.

Segmentos de los músculos (`zonas.py` da las zonas): `originSegment` e `insertionSegment` son los de la
zona **más grande** (mayor `radius`; a igualdad, la primera de la lista, que sigue el orden de la tabla de
`zonas.py`) de cada tipo, según el hueso de su `pieceId`. `axisFrom` y `axisTo` son la media de los
`center` de las zonas de ese tipo **que están en ese mismo segmento** (así cada extremo cuelga de su
segmento). Si origen e inserción caen en el mismo segmento se elige la zona más grande del otro tipo
que esté en otro segmento (si la hay) y se avisa.

**Excepción documentada (`ORIGEN_PROXIMAL`)**: la regla de la zona más grande pierde la articulación
proximal de tres músculos de dos articulaciones cuyo origen grande está en el hueso del propio miembro
(las zonas anchas saturan a 40 mm). Para que sus movimientos tengan pivote se fuerza el segmento de
origen: `TRICEPS_BRACHII` -> `SCAPULA` (cabeza larga, escápula), `QUADRICEPS` -> `PELVIS` (recto femoral,
espina ilíaca anteroinferior) y `HAMSTRING_MUSCLES` -> `PELVIS` (tuberosidad isquiática); `axisFrom` es la
media de las zonas de origen de ese segmento. No es una regla global («el origen más proximal»): rompería
`FOREARM_FLEXORS` y `FOREARM_EXTENSORS`, que solo mueven la muñeca (origen en el antebrazo).

**Pivote de cada movimiento**: `validar` lee las funciones de cada músculo de `anatomy_es.json` y, con la
tabla `MOVIMIENTO_A_ARTICULACION`, exige que el subárbol del segmento que mueve la articulación contenga
**exactamente uno** de los dos segmentos (origen o inserción); si contiene los dos o ninguno el músculo no
se podría deformar en ese movimiento y el script falla.

Falla (código 1, sin escribir) si: algún hueso R o C no tiene segmento o la tabla nombra uno que no existe;
un eje no es unitario o el par que debe ser perpendicular no lo es (a ≤ 3°); un centro queda fuera de
sitio (a más de 40 mm del hueso que lo debe tocar o entre articulaciones a una distancia imposible); algún
músculo de `Muscle` no tiene origen e inserción en segmentos válidos; o una prueba de dirección falla.
La salida es determinista (valores redondeados, claves en orden fijo, saltos de línea `\\n`).
"""

import json
import re
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
from convertir import RUTA_MUSCLES_KT, decodificar, leer_bin, leer_muscles_kt  # noqa: E402

RAIZ = Path(__file__).resolve().parents[2]
ASSETS = RAIZ / "android" / "app" / "src" / "main" / "assets"
DECIMALES_CENTRO = 1
DECIMALES_EJE = 4
TOLERANCIA_UNITARIO = 1e-3     # | |eje| − 1 | máximo tras redondear
TOLERANCIA_PERPENDICULAR = 0.05  # |cos| máximo entre ejes que deben ser perpendiculares (~3°)
MAX_CORRECCION_BISAGRA = 25.0  # grados que se puede apartar el eje de bisagra del medido
SEMILLA = 0                    # RANSAC reproducible
RUTA_INFO = ASSETS / "anatomy_es.json"

# Segmentos y su jerarquía, tal como los define la tarea (el orden manda el orden del JSON).
SEGMENTOS = [
    ("PELVIS", None, None), ("TORSO", "PELVIS", "lumbar"), ("SCAPULA", "TORSO", "scapula"),
    ("ARM", "SCAPULA", "shoulder"), ("FOREARM", "ARM", "elbow"), ("HAND", "FOREARM", "wrist"),
    ("THIGH", "PELVIS", "hip"), ("SHANK", "THIGH", "knee"), ("FOOT", "SHANK", "ankle"),
]
IDS_SEGMENTO = [s[0] for s in SEGMENTOS]
ARTICULACIONES = ("lumbar", "scapula", "shoulder", "elbow", "wrist", "hip", "knee", "ankle")
EJES_ARTICULACION = {
    "lumbar": ("flex", "abd", "rot"), "scapula": ("elev", "retr"), "shoulder": ("flex", "abd", "rot"),
    "hip": ("flex", "abd", "rot"), "elbow": ("flex",), "wrist": ("flex",), "knee": ("flex",), "ankle": ("flex",),
}
# Pares de ejes de una misma articulación que deben ser perpendiculares.
PARES_PERPENDICULARES = {
    "lumbar": (("flex", "abd"), ("flex", "rot"), ("abd", "rot")),
    "shoulder": (("flex", "abd"), ("flex", "rot"), ("abd", "rot")),
    "hip": (("flex", "abd"), ("flex", "rot"), ("abd", "rot")),
    "scapula": (("elev", "retr"),),
}

# Segmento de cada hueso (nombre sin el sufijo de lado). Esqueleto axial por encima de L3 (L3 incluida,
# porque su cuerpo es el centro de la articulación lumbar) -> TORSO; L4, L5, sacro y cadera -> PELVIS.
# La rótula va con la tibia (se mueve con ella por el ligamento rotuliano) y el cráneo con el tronco
# (el cuello no se anima).
HUESO_A_SEGMENTO = {
    **{h: "TORSO" for h in ("skull", "mandible", "atlas", "axis", "sternum", "costal_cartilages")},
    **{f"c{i}": "TORSO" for i in range(3, 8)}, **{f"t{i}": "TORSO" for i in range(1, 13)},
    **{f"l{i}": "TORSO" for i in range(1, 4)}, **{f"rib_{i}": "TORSO" for i in range(1, 13)},
    "l4": "PELVIS", "l5": "PELVIS", "sacrum": "PELVIS", "hip_bone": "PELVIS",
    "scapula": "SCAPULA", "clavicle": "SCAPULA", "humerus": "ARM", "radius": "FOREARM", "ulna": "FOREARM",
    "hand_bones": "HAND", "femur": "THIGH", "tibia": "SHANK", "fibula": "SHANK", "patella": "SHANK",
    "foot_bones": "FOOT",
}


# Segmento de origen forzado (ver la cabecera): el origen grande de estos músculos está en el miembro y
# les quitaría la articulación proximal que sus movimientos necesitan.
ORIGEN_PROXIMAL = {"TRICEPS_BRACHII": "SCAPULA", "QUADRICEPS": "PELVIS", "HAMSTRING_MUSCLES": "PELVIS"}

# Articulación que mueve cada id de `MOVEMENT_IDS` (el segmento de esa articulación y sus descendientes
# son lo que se mueve).
MOVIMIENTO_A_ARTICULACION = {
    **{m: "shoulder" for m in (
        "shoulder-flexion", "shoulder-extension", "shoulder-abduction", "shoulder-adduction",
        "shoulder-internal-rotation", "shoulder-external-rotation", "shoulder-horizontal-adduction",
        "shoulder-horizontal-abduction")},
    **{m: "scapula" for m in ("scapula-retraction", "scapula-protraction", "scapula-elevation", "scapula-depression")},
    "elbow-flexion": "elbow", "elbow-extension": "elbow", "wrist-flexion": "wrist", "wrist-extension": "wrist",
    **{m: "lumbar" for m in ("trunk-flexion", "trunk-extension", "trunk-lateral-flexion", "trunk-rotation")},
    **{m: "hip" for m in ("hip-flexion", "hip-extension", "hip-abduction", "hip-adduction", "hip-external-rotation")},
    "knee-flexion": "knee", "knee-extension": "knee", "ankle-plantarflexion": "ankle",
}


class ErrorRig(Exception):
    pass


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
def cargar_huesos(ruta_bin):
    cab, zona_v, zona_i, _, _ = leer_bin(ruta_bin)
    huesos = {}
    for p in cab["pieces"]:
        if p["kind"] == "bone" and p["side"] in ("R", "C"):
            huesos[p["id"]] = decodificar(p, zona_v, zona_i, cab["vertexStride"])[0]
    return huesos


def segmento_de(pid):
    base = pid.rsplit("_", 1)[0]
    if base not in HUESO_A_SEGMENTO:
        raise ErrorRig(f"el hueso {pid} no está en la tabla HUESO_A_SEGMENTO")
    return HUESO_A_SEGMENTO[base]


def calcular_articulaciones(h):
    """{articulación: {center, axes}} sin redondear, más un diccionario de notas para el informe."""
    notas = {}
    # Hombro y cadera: esfera de la cabeza del hueso
    c_hombro, r_hombro, n_hombro = esfera_ransac(proximal(h["humerus_R"], 60), 15, 32)
    c_cadera, r_cadera, n_cadera = esfera_ransac(proximal(h["femur_R"], 80), 15, 32)
    notas["shoulder"] = (f"esfera de la cabeza del húmero: radio {r_hombro:.1f} mm, {n_hombro} vértices; "
                         f"a {distancia_superficie(c_hombro, h['scapula_R']):.1f} mm de la escápula")
    notas["hip"] = (f"esfera de la cabeza del fémur: radio {r_cadera:.1f} mm, {n_cadera} vértices; "
                    f"a {distancia_superficie(c_cadera, h['hip_bone_R']):.1f} mm de la cadera")
    # Codo y rodilla: epicóndilos
    lat_c, med_c = extremos_x(distal(h["humerus_R"], 45))
    c_codo = (lat_c + med_c) / 2
    lat_r, med_r = extremos_x(distal(h["femur_R"], 70))
    c_rodilla = (lat_r + med_r) / 2
    # Tobillo: maléolos
    mal_lat = extremos_x(distal(h["fibula_R"], 40))[0]
    mal_med = extremos_x(distal(h["tibia_R"], 40))[1]
    c_tobillo = (mal_lat + mal_med) / 2
    # Muñeca: extremos distales de radio y cúbito y carpo
    fin_radio = distal(h["radius_R"], 15).mean(0)
    fin_cubito = distal(h["ulna_R"], 15).mean(0)
    mano = h["hand_bones_R"]
    carpo = proximal(mano, 25).mean(0)
    c_muneca = ((fin_radio + fin_cubito) / 2 + carpo) / 2
    # Lumbar: cuerpo vertebral de L3 (mitad anterior = y más baja)
    l3 = h["l3_C"]
    ymin, ymax = l3[:, 1].min(), l3[:, 1].max()
    c_lumbar = l3[l3[:, 1] < ymin + 0.5 * (ymax - ymin)].mean(0)
    # Escápula: articulación esternoclavicular
    clav = h["clavicle_R"]
    c_sc = clav[clav[:, 0] > clav[:, 0].max() - 10].mean(0)
    c_ac = clav[clav[:, 0] < clav[:, 0].min() + 10].mean(0)

    # Direcciones de los segmentos distales
    d_brazo = c_codo - c_hombro
    d_antebrazo = c_muneca - c_codo
    d_mano = mano.mean(0) - c_muneca
    d_muslo = c_rodilla - c_cadera
    d_pierna = c_tobillo - c_rodilla
    # Eje largo del pie en horizontal: del talón (20 mm de atrás) a los dedos (20 mm de delante)
    pie = h["foot_bones_R"]
    talon = pie[pie[:, 1] > pie[:, 1].max() - 20].mean(0)
    dedos = pie[pie[:, 1] < pie[:, 1].min() + 20].mean(0)
    d_pie = unitario((dedos - talon) * np.array([1.0, 1.0, 0.0]))

    adelante, atras, abajo = np.array([0.0, -1.0, 0.0]), np.array([0.0, 1.0, 0.0]), np.array([0.0, 0.0, -1.0])
    codo, g_codo = eje_bisagra(lat_c, med_c, d_antebrazo, adelante)   # flexión: antebrazo hacia delante
    muneca, g_muneca = eje_bisagra(fin_radio, fin_cubito, d_mano, adelante)
    rodilla, g_rodilla = eje_bisagra(lat_r, med_r, d_pierna, atras)   # flexión: pierna hacia atrás
    tobillo, g_tobillo = eje_bisagra(mal_lat, mal_med, d_pie, abajo)  # flexión plantar: puntas hacia abajo
    for nombre, g in (("elbow", g_codo), ("wrist", g_muneca), ("knee", g_rodilla), ("ankle", g_tobillo)):
        notas[nombre] = f"eje corregido {g:.1f}° respecto a la recta medida para ser perpendicular al segmento distal"
        if g > MAX_CORRECCION_BISAGRA:
            raise ErrorRig(f"{nombre}: el eje medido se aparta {g:.1f}° del perpendicular al segmento distal "
                           f"(máximo {MAX_CORRECCION_BISAGRA:g}°); revisar los puntos de referencia")
    notas["lumbar"] = f"centro del cuerpo de L3 ({len(l3)} vértices, mitad anterior); ejes globales"
    notas["scapula"] = "extremo medial de la clavícula; elevación horizontal ⟂ clavícula, retracción vertical"

    # Escápula: eje de elevación = (dirección horizontal de la clavícula) × z; retracción = −z
    clav_h = (c_ac - c_sc) * np.array([1.0, 1.0, 0.0])
    elev = unitario(np.cross(unitario(clav_h), np.array([0.0, 0.0, 1.0])))
    return {
        "lumbar": {"center": c_lumbar, "axes": {"flex": np.array([1.0, 0, 0]), "abd": np.array([0, -1.0, 0]),
                                                "rot": np.array([0, 0, 1.0])}},
        "scapula": {"center": c_sc, "axes": {"elev": elev, "retr": np.array([0, 0, -1.0])}},
        "shoulder": {"center": c_hombro, "axes": marco_esferico(d_brazo)},
        "elbow": {"center": c_codo, "axes": {"flex": codo}},
        "wrist": {"center": c_muneca, "axes": {"flex": muneca}},
        "hip": {"center": c_cadera, "axes": marco_esferico(d_muslo)},
        "knee": {"center": c_rodilla, "axes": {"flex": rodilla}},
        "ankle": {"center": c_tobillo, "axes": {"flex": tobillo}},
    }, notas


def zona_mas_grande(zonas):
    """Primera zona de mayor radio."""
    return max(zonas, key=lambda z: z["radius"])


def calcular_musculos(zonas_por_musculo, avisos):
    salida = {}
    for muscle, zonas in zonas_por_musculo.items():
        origenes = [z for z in zonas if z["kind"] == "ORIGIN"]
        inserciones = [z for z in zonas if z["kind"] == "INSERTION"]
        if not origenes or not inserciones:
            raise ErrorRig(f"{muscle}: le falta origen o inserción en anatomy_zones.json")
        seg_o = segmento_de(zona_mas_grande(origenes)["pieceId"])
        if muscle in ORIGEN_PROXIMAL:
            seg_o = ORIGEN_PROXIMAL[muscle]
            if not any(segmento_de(z["pieceId"]) == seg_o for z in origenes):
                raise ErrorRig(f"{muscle}: no hay zona de origen en {seg_o} (ORIGEN_PROXIMAL)")
        seg_i = segmento_de(zona_mas_grande(inserciones)["pieceId"])
        if seg_o == seg_i:
            otras = [z for z in inserciones if segmento_de(z["pieceId"]) != seg_o]
            if otras:
                seg_i = segmento_de(zona_mas_grande(otras)["pieceId"])
                avisos.append(f"{muscle}: origen e inserción grandes en {seg_o}; se toma la inserción de {seg_i}")
            else:
                avisos.append(f"{muscle}: origen e inserción solo en {seg_o} (sin articulación entre ellos)")

        def media(lista, seg):
            return np.mean([z["center"] for z in lista if segmento_de(z["pieceId"]) == seg], axis=0)

        salida[muscle] = {"originSegment": seg_o, "insertionSegment": seg_i,
                          "axisFrom": media(origenes, seg_o), "axisTo": media(inserciones, seg_i)}
    return salida


def redondear(v, decimales):
    return [round(float(x), decimales) + 0.0 for x in v]  # + 0.0 evita «-0.0»


def construir(huesos, zonas_por_musculo):
    """(rig, notas, avisos): el diccionario ya redondeado, tal como se escribe."""
    avisos = []
    articulaciones, notas = calcular_articulaciones(huesos)
    musculos = calcular_musculos(zonas_por_musculo, avisos)
    rig = {
        "segments": [({"id": i, "parent": p} if j is None else {"id": i, "parent": p, "joint": j})
                     for i, p, j in SEGMENTOS],
        "joints": {n: {"center": redondear(articulaciones[n]["center"], DECIMALES_CENTRO),
                       "axes": {a: redondear(articulaciones[n]["axes"][a], DECIMALES_EJE)
                                for a in EJES_ARTICULACION[n]}} for n in ARTICULACIONES},
        "boneSegments": {pid: segmento_de(pid) for pid in huesos},
        "muscles": {m: {"originSegment": d["originSegment"], "insertionSegment": d["insertionSegment"],
                        "axisFrom": redondear(d["axisFrom"], DECIMALES_CENTRO),
                        "axisTo": redondear(d["axisTo"], DECIMALES_CENTRO)} for m, d in musculos.items()},
    }
    return rig, notas, avisos


# ---------------------------------------------------------------------------------------------
# Pruebas de dirección (contrato de signos)
# ---------------------------------------------------------------------------------------------
def v3(*xyz):
    return np.array(xyz, dtype=float)


# (descripción, articulación, eje, grados, punto de prueba relativo al centro (unidad L), componente, signo)
# signo: +1 = la componente debe subir al menos 0,8·|giro|; −1 = debe bajar. L = 200 mm.
PRUEBAS = [
    ("hombro, flexión +90°: el brazo colgando va hacia delante (y baja)", "shoulder", "flex", 90, v3(0, 0, -1), 1, -1),
    ("hombro, abducción +90°: el brazo colgando va hacia la derecha (x baja)", "shoulder", "abd", 90, v3(0, 0, -1), 0, -1),
    ("hombro, rotación externa +90°: el frente del brazo va hacia fuera (x baja)", "shoulder", "rot", 90, v3(0, -1, 0), 0, -1),
    ("codo, flexión +90°: la mano va hacia delante (y baja)", "elbow", "flex", 90, v3(0, 0, -1), 1, -1),
    ("codo, flexión +90°: la mano sube (z sube)", "elbow", "flex", 90, v3(0, 0, -1), 2, 1),
    ("muñeca, flexión +60°: la mano va hacia delante (y baja)", "wrist", "flex", 60, v3(0, 0, -1), 1, -1),
    ("cadera, flexión +90°: el muslo va hacia delante (y baja)", "hip", "flex", 90, v3(0, 0, -1), 1, -1),
    ("cadera, abducción +90°: la pierna va hacia la derecha (x baja)", "hip", "abd", 90, v3(0, 0, -1), 0, -1),
    ("cadera, rotación externa +90°: el frente de la pierna va hacia fuera (x baja)", "hip", "rot", 90, v3(0, -1, 0), 0, -1),
    ("rodilla, flexión +90°: el pie va hacia atrás (y sube)", "knee", "flex", 90, v3(0, 0, -1), 1, 1),
    ("rodilla, flexión +90°: el pie sube (z sube)", "knee", "flex", 90, v3(0, 0, -1), 2, 1),
    ("tobillo, flexión plantar +30°: las puntas bajan (z baja)", "ankle", "flex", 30, v3(0, -1, 0), 2, -1),
    ("lumbar, flexión +90°: la cabeza va hacia delante (y baja)", "lumbar", "flex", 90, v3(0, 0, 1), 1, -1),
    ("lumbar, flexión lateral derecha +90°: la cabeza va hacia la derecha (x baja)", "lumbar", "abd", 90, v3(0, 0, 1), 0, -1),
    ("lumbar, giro a la izquierda +90°: el frente va hacia la izquierda (x sube)", "lumbar", "rot", 90, v3(0, -1, 0), 0, 1),
    ("escápula, elevación +30°: el acromion sube (z sube)", "scapula", "elev", 30, v3(-1, 0, 0), 2, 1),
    ("escápula, retracción +30°: el acromion va hacia atrás (y sube)", "scapula", "retr", 30, v3(-1, 0, 0), 1, 1),
]
LONGITUD_PRUEBA = 200.0


def comprobar_direcciones(rig):
    """Aplica Rodrigues a los puntos de prueba con los ejes del rig ya redondeado. Devuelve
    [(descripción, desplazamiento de la componente en mm, esperado >= 0,8·giro, ok)]."""
    resultados = []
    for desc, art, eje, grados, rel, comp, signo in PRUEBAS:
        j = rig["joints"][art]
        centro, k = np.array(j["center"]), np.array(j["axes"][eje])
        p = centro + rel * LONGITUD_PRUEBA
        q = rodrigues(p, centro, k, grados)
        despl = float((q - p)[comp]) * signo
        minimo = 0.8 * LONGITUD_PRUEBA * np.sin(np.radians(grados))
        resultados.append((desc, despl, minimo, despl >= minimo))
    return resultados


# ---------------------------------------------------------------------------------------------
# Validación
# ---------------------------------------------------------------------------------------------
LIMITES_DISTANCIA = {  # (desde, hasta, mínimo, máximo) mm entre centros consecutivos
    "hombro-codo": ("shoulder", "elbow", 220, 340), "codo-muñeca": ("elbow", "wrist", 200, 310),
    "cadera-rodilla": ("hip", "knee", 380, 480), "rodilla-tobillo": ("knee", "ankle", 340, 450),
}


def subarbol(rig, raiz):
    """Ids del segmento `raiz` y de todos sus descendientes."""
    dentro = {raiz}
    cambio = True
    while cambio:
        cambio = False
        for s in rig["segments"]:
            if s["parent"] in dentro and s["id"] not in dentro:
                dentro.add(s["id"])
                cambio = True
    return dentro


def validar(rig, huesos, zonas_por_musculo, muscles, movimientos=None):
    """Lista de errores (vacía si todo está bien)."""
    e = []
    ids = [s["id"] for s in rig["segments"]]
    if ids != IDS_SEGMENTO:
        e.append(f"segmentos distintos de lo esperado: {ids}")
    for s in rig["segments"]:
        if s["parent"] is not None and s["parent"] not in ids:
            e.append(f"segmento {s['id']}: padre {s['parent']} no existe")
        if s.get("joint") is not None and s["joint"] not in rig["joints"]:
            e.append(f"segmento {s['id']}: la articulación {s['joint']} no está en joints")
    # huesos
    sobran = set(HUESO_A_SEGMENTO) - {pid.rsplit("_", 1)[0] for pid in huesos}
    if sobran:
        e.append(f"HUESO_A_SEGMENTO nombra huesos que no existen en el modelo: {sorted(sobran)}")
    for pid in huesos:
        if rig["boneSegments"].get(pid) not in ids:
            e.append(f"hueso {pid}: sin segmento válido")
    extra = set(rig["boneSegments"]) - set(huesos)
    if extra:
        e.append(f"boneSegments tiene huesos que no existen: {sorted(extra)}")
    # lumbar: lo que va a TORSO está por encima del centro de L3 y lo de PELVIS por debajo
    zl = rig["joints"]["lumbar"]["center"][2]
    for pid, seg in rig["boneSegments"].items():
        if seg in ("TORSO", "PELVIS"):
            zc = huesos[pid][:, 2].mean()
            if seg == "TORSO" and zc < zl - 5:
                e.append(f"{pid}: va a TORSO pero su centro (z={zc:.0f}) está por debajo de L3 (z={zl:.0f})")
            if seg == "PELVIS" and zc > zl + 5:
                e.append(f"{pid}: va a PELVIS pero su centro (z={zc:.0f}) está por encima de L3 (z={zl:.0f})")
    # articulaciones y ejes
    for n in ARTICULACIONES:
        j = rig["joints"].get(n)
        if j is None:
            e.append(f"falta la articulación {n}")
            continue
        if set(j["axes"]) != set(EJES_ARTICULACION[n]):
            e.append(f"{n}: ejes {sorted(j['axes'])}, se esperaban {sorted(EJES_ARTICULACION[n])}")
            continue
        if not np.isfinite(j["center"]).all() or j["center"][0] >= 0 and n != "lumbar":
            e.append(f"{n}: centro {j['center']} no es finito o no está del lado derecho")
        for a, v in j["axes"].items():
            norma = float(np.linalg.norm(v))
            if abs(norma - 1) > TOLERANCIA_UNITARIO:
                e.append(f"{n}.{a}: el eje no es unitario (|v| = {norma:.5f})")
        for a, b in PARES_PERPENDICULARES.get(n, ()):
            c = abs(float(np.dot(j["axes"][a], j["axes"][b])))
            if c > TOLERANCIA_PERPENDICULAR:
                e.append(f"{n}: {a} y {b} no son perpendiculares (|cos| = {c:.3f})")
    if not e:
        c = {n: np.array(rig["joints"][n]["center"]) for n in ARTICULACIONES}
        for nombre, (a, b, lo, hi) in LIMITES_DISTANCIA.items():
            d = float(np.linalg.norm(c[a] - c[b]))
            if not lo <= d <= hi:
                e.append(f"distancia {nombre} = {d:.0f} mm fuera de {lo}-{hi} mm")
        if distancia_superficie(c["shoulder"], huesos["scapula_R"]) > 40:
            e.append("el centro del hombro está a más de 40 mm de la escápula")
        if distancia_superficie(c["hip"], huesos["hip_bone_R"]) > 40:
            e.append("el centro de la cadera está a más de 40 mm del hueso de la cadera")
        if distancia_superficie(c["scapula"], huesos["sternum_C"]) > 30:
            e.append("el centro esternoclavicular está a más de 30 mm del esternón")
        if distancia_superficie(c["lumbar"], huesos["l3_C"]) > 30:
            e.append("el centro lumbar está a más de 30 mm de L3")
    # músculos
    faltan = [m for m in muscles if m not in rig["muscles"]]
    if faltan:
        e.append(f"faltan músculos en el rig: {faltan}")
    for m, d in rig["muscles"].items():
        if m not in muscles:
            e.append(f"{m}: no es un Muscle")
        for campo in ("originSegment", "insertionSegment"):
            if d[campo] not in ids:
                e.append(f"{m}: {campo} = {d[campo]} no es un segmento")
        for campo in ("axisFrom", "axisTo"):
            if len(d[campo]) != 3 or not np.isfinite(d[campo]).all():
                e.append(f"{m}: {campo} no es un punto válido")
        if float(np.linalg.norm(np.array(d["axisFrom"]) - np.array(d["axisTo"]))) < 20:
            e.append(f"{m}: axisFrom y axisTo a menos de 20 mm")
    # pivote de cada movimiento de cada músculo
    for m, movs in (movimientos or {}).items():
        d = rig["muscles"].get(m)
        if d is None:
            continue
        for mov in movs:
            art = MOVIMIENTO_A_ARTICULACION.get(mov)
            if art is None:
                e.append(f"{m}: el movimiento {mov} no está en MOVIMIENTO_A_ARTICULACION")
                continue
            raiz = next(s["id"] for s in rig["segments"] if s.get("joint") == art)
            sub = subarbol(rig, raiz)
            dentro = (d["originSegment"] in sub) + (d["insertionSegment"] in sub)
            if dentro != 1:
                e.append(f"{m}: {mov} sin pivote (articulación {art}; origen {d['originSegment']}, inserción "
                         f"{d['insertionSegment']}; el subárbol {sorted(sub)} contiene {dentro} de los dos)")
    # direcciones
    for desc, despl, minimo, ok in comprobar_direcciones(rig):
        if not ok:
            e.append(f"prueba de dirección fallida: {desc} (desplazamiento {despl:.0f} mm, mínimo {minimo:.0f})")
    return e


# ---------------------------------------------------------------------------------------------
# Salida
# ---------------------------------------------------------------------------------------------
def serializar(rig):
    """JSON con sangría de 1 y los vectores numéricos en una línea."""
    texto = json.dumps(rig, ensure_ascii=False, indent=1)
    texto = re.sub(r"\[\s+(-?[\d.]+(?:,\s+-?[\d.]+)+)\s+\]", lambda m: "[" + re.sub(r",\s+", ", ", m.group(1)) + "]", texto)
    return texto + "\n"


def escribir(rig, ruta):
    with open(ruta, "w", encoding="utf-8", newline="\n") as f:
        f.write(serializar(rig))


def fmt(v):
    return "(" + ", ".join(f"{x:8.1f}" for x in v) + ")"


def fmt_eje(v):
    return "(" + ", ".join(f"{x:7.4f}" for x in v) + ")"


def resumen(rig, notas, avisos):
    print("== Articulaciones (lado derecho; ejes unitarios en coordenadas del modelo) ==")
    por_segmento = {}
    for pid, seg in rig["boneSegments"].items():
        por_segmento.setdefault(seg, []).append(pid)
    for n in ARTICULACIONES:
        j = rig["joints"][n]
        seg = next(s["id"] for s in rig["segments"] if s.get("joint") == n)
        print(f"{n:9s} centro {fmt(j['center'])}   mueve el segmento {seg}")
        for a, v in j["axes"].items():
            print(f"            eje {a:5s} {fmt_eje(v)}")
        print(f"            {notas[n]}")
    print("\n== Huesos por segmento ==")
    for seg in IDS_SEGMENTO:
        print(f"{seg:8s} ({len(por_segmento.get(seg, []))}): {' '.join(por_segmento.get(seg, []))}")
    print("\n== Músculos: segmento de origen -> inserción, axisFrom -> axisTo ==")
    for m, d in rig["muscles"].items():
        print(f"{m:19s} {d['originSegment']:8s} -> {d['insertionSegment']:8s} {fmt(d['axisFrom'])} -> {fmt(d['axisTo'])}")
    print("\n== Pruebas de dirección (Rodrigues sobre el JSON redondeado) ==")
    for desc, despl, minimo, ok in comprobar_direcciones(rig):
        print(f"{'OK ' if ok else 'MAL'} {desc}  [{despl:.0f} mm, mínimo {minimo:.0f}]")
    for a in avisos:
        print(f"AVISO: {a}")


def cargar_movimientos(ruta_info):
    """{músculo: [ids de movimiento]} de `anatomy_es.json`."""
    info = json.loads(Path(ruta_info).read_text(encoding="utf-8"))
    return {m: [f["movement"] for f in v.get("functions", [])] for m, v in info.items()}


def calcular(ruta_bin, ruta_zonas, ruta_muscles=RUTA_MUSCLES_KT, ruta_info=RUTA_INFO):
    """(rig, notas, avisos, huesos). Lanza ErrorRig si algo no cuadra."""
    huesos = cargar_huesos(ruta_bin)
    muscles = list(leer_muscles_kt(ruta_muscles))
    zonas = json.loads(Path(ruta_zonas).read_text(encoding="utf-8"))
    if list(zonas) != muscles:
        raise ErrorRig(f"{ruta_zonas}: los músculos no coinciden con el enum Muscle ({len(zonas)} frente a {len(muscles)})")
    rig, notas, avisos = construir(huesos, zonas)
    errores = validar(rig, huesos, zonas, muscles, cargar_movimientos(ruta_info))
    if errores:
        raise ErrorRig("validación fallida:\n  " + "\n  ".join(errores))
    return rig, notas, avisos


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8")  # la consola de Windows no es UTF-8 por defecto
    sys.stderr.reconfigure(encoding="utf-8")
    ruta_muscles = RUTA_MUSCLES_KT
    if "--muscles" in argv:
        i = argv.index("--muscles")
        if i + 1 >= len(argv):
            raise SystemExit(__doc__)
        ruta_muscles = argv[i + 1]
        del argv[i:i + 2]
    ruta_info = RUTA_INFO
    if "--info" in argv:
        i = argv.index("--info")
        if i + 1 >= len(argv):
            raise SystemExit(__doc__)
        ruta_info = argv[i + 1]
        del argv[i:i + 2]
    if len(argv) > 3:
        raise SystemExit(__doc__)
    ruta_bin = argv[0] if argv else ASSETS / "anatomy.bin"
    ruta_zonas = argv[1] if len(argv) > 1 else ASSETS / "anatomy_zones.json"
    ruta_json = argv[2] if len(argv) > 2 else ASSETS / "anatomy_rig.json"
    try:
        rig, notas, avisos = calcular(ruta_bin, ruta_zonas, ruta_muscles, ruta_info)
    except (ErrorRig, OSError, ValueError) as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1
    escribir(rig, ruta_json)
    resumen(rig, notas, avisos)
    print(f"\n{len(rig['boneSegments'])} huesos, {len(rig['joints'])} articulaciones, {len(rig['muscles'])} músculos -> {ruta_json}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
