"""Cuerpo nuevo (anatomy.bin versión 2) a partir del anatomy.bin v1 actual.

Uso:  python -I cuerpo.py <entrada_v1.bin> <salida_v2.bin>
      python -I cuerpo.py --pesos <v1.bin> <v2.bin> <salida_v2.bin>   (solo esqueleto y pesos: la malla se queda igual)
      python -I cuerpo.py --check <v2.bin>

No necesita el zip de BodyParts3D: todo sale del anatomy.bin v1. Pasos:
  1. Suaviza todas las piezas (Taubin, no encoge; bordes abiertos fijos; más fuerte en huesos y
     mucho más en el cráneo).
  2. Asigna a cada músculo su grupo (tabla GRUPOS, §4.1.2 del diseño). Un músculo sin grupo para
     la conversión.
  3. Genera tres cuerpos base (`body_base_<k>_C`, uno por capa visible): unión de las piezas que se
     ven en esa capa pasada a vóxeles, cerrada, rellena, sin lo que ocupan los músculos de esa
     capa, convertida en malla (surface nets), suavizada y metida hacia dentro.
  4. Sustituye los huesecillos de manos y pies por una mano y un pie lisos (mismo id:
     `hand_bones_L/R`, `foot_bones_L/R`), hechos con vóxeles más finos.
     También se rehacen con vóxeles el cráneo, la mandíbula, los oblicuos y las láminas finas de
     espalda, cuello, costado y antebrazo (LAMINAS).
  5. Para caber en el presupuesto, simplifica (colapso de aristas) lo rehecho con vóxeles y los
     cuerpos base y, si hace falta, los músculos de la capa 2, de la 1 y al final de la 0.
  6. Calcula el esqueleto (rig.py, con los huesos de la v1) y los pesos de cada vértice (pesos.py).
  7. Mide cada pieza contra la v1 en los dos sentidos y, si todas cumplen los límites, escribe la v2
     (formato en el README) e imprime el informe.
Las operaciones con mallas y vóxeles están en malla.py.
"""

import json
import math
import re
import struct
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
import convertir  # noqa: E402
import pesos  # noqa: E402
import rig  # noqa: E402
from malla import (  # noqa: E402,F401
    aristas, colapsar_cortas, difuminar, dilatar, dentro_de_malla, distancia_a_malla, erosionar,
    quitar_trocitos, rasterizar, rejilla, rellenar, rellenar_cortes, remallar, simplificar_aristas,
    soldar, surface_nets, taubin, trozos,
)

VERSION = 2
BYTES_VERTICE = 10 + pesos.BYTES_PESOS  # posición, normal, relleno, 4 índices de segmento y 4 pesos
MAX_BYTES = 12_000_000
MAX_TRIANGULOS_CAPA = 350_000       # por capa visible: músculos que se ven + huesos + su cuerpo base
MAX_VERTICES_PIEZA = 65_535
CAPAS = (0, 1, 2)

# Grupos de músculos (§4.1.2). Expresión regular sobre el id sin el sufijo _L/_R/_C; tiene que encajar
# entera (`serratus` es el serrato anterior, abdomen; `serratus_posterior_*` va con los erectores).
GRUPOS = [
    ("chest", r"chest_.*|pectoralis_minor|subclavius"),
    ("shoulder", r"delt_.*|rotator_cuff"),
    ("neck", r"sternocleidomastoid|scalenus_.*"),
    ("scap_retractors", r"traps_.*|rhomboids|levator_scapulae"),
    ("lats", r"lats|teres_major"),
    ("erectors", r"erectors|splenius_.*|semispinalis_.*|serratus_posterior_.*"),
    ("elbow_flexors", r"biceps_brachii|brachialis|coracobrachialis"),
    ("elbow_extensors", r"triceps_brachii"),
    ("forearm", r"forearm_.*"),
    ("core", r"rectus_abdominis|obliques|serratus"),
    ("glutes", r"glute_.*|piriformis|gemelli|obturator_.*|quadratus_femoris|tensor_fasciae_latae"),
    ("quads", r"quadriceps|sartorius|iliacus|psoas_major"),
    ("hamstrings", r"hamstring_muscles"),
    ("adductors", r"adductors|pectineus"),
    ("shin", r"tibialis_anterior|extensor_.*|fibularis_.*"),
    ("calves", r"gastrocnemius|soleus|plantaris|popliteus|flexor_.*|tibialis_posterior"),
]
_GRUPOS_RE = [(g, re.compile(p)) for g, p in GRUPOS]
NOMBRES_GRUPO = tuple(g for g, _ in GRUPOS)
GRUPO_HUESO, GRUPO_BASE = "bone", "base"

ID_BASE = "body_base_{}_C"
MANOS_PIES = ("hand_bones_L", "hand_bones_R", "foot_bones_L", "foot_bones_R")
CRANEO = ("skull_C", "mandible_C")
OBLICUOS = ("obliques_L", "obliques_R")
# Láminas finas que en la v1 se doblan y se atraviesan: salían con manchas, motas y agujeros. Con cuántos triángulos
# se queda cada mitad.
TRIANGULOS_LAMINAS = {
    "rhomboids": 1_400, "serratus_posterior_superior": 900, "serratus_posterior_inferior": 1_200, "erectors": 5_600,
    "semispinalis_thoracis": 700, "semispinalis_cervicis": 450, "semispinalis_capitis": 450, "splenius_cervicis": 600,
    "splenius_capitis": 700, "levator_scapulae": 500, "scalenus_anterior": 180, "scalenus_medius": 240,
    "scalenus_posterior": 160, "sternocleidomastoid": 800, "serratus": 3_600, "pectoralis_minor": 650,
    "subclavius": 160, "forearm_extensors": 5_400, "forearm_flexors": 5_800, "traps_mid": 4_000,
    "scapula": 1_400,
}
LAMINAS = tuple(f"{n}_{lado}" for n in TRIANGULOS_LAMINAS for lado in "LR")
REMALLADAS = MANOS_PIES + CRANEO + OBLICUOS + LAMINAS  # se rehacen enteras con vóxeles (no se suavizan vértice a vértice)

# Suavizado (Taubin solo en la dirección normal, con tope de desplazamiento por vértice)
ITERACIONES = {"muscle": 8, "bone": 10, "generated": 3}
TOPE_SUAVIZADO_MM = 4.0
# Cuerpo base: vóxeles de 4 mm, campo muestreado cada 2 (malla de ~8 mm), cierre de 2 pasos,
# hueco de 1 paso alrededor de cada pieza, y 2,5 mm hacia dentro por la normal.
BASE_VOXEL_MM = 4.0
BASE_SUB = 2
BASE_CIERRE = 2
BASE_HUECO = 1
BASE_DENTRO_MM = 2.5
# Tórax y vientre bajo tienen aberturas demasiado anchas para el cierre (entre costillas, sobre la ingle): se
# rellenan aparte (envolvente convexa de cada corte horizontal) y se meten estos pasos hacia dentro.
BASE_EROSION_CAVIDAD = 3
BASE_EROSION_VIENTRE = 1  # menos: si no, sobre la ingle queda un foso oscuro
# Cúpula del tórax en las capas 1 y 2 (_torax_con_cupula)
CUPULA_CENTRO_MM = 20.0          # eje de los ángulos: por delante de la D12
# mm que queda el borde por encima del filo de las costillas, según los grados (0 = atrás): junto a la columna, poco,
# para tapar por detrás; a los lados, más, para que las costillas flotantes lo escondan de frente.
CUPULA_SOBRE_COSTILLA = ((20.0, 40.0, 60.0, 80.0, 110.0), (10.0, 18.0, 45.0, 62.0, 14.0))
CUPULA_PARED_MM = 30.0           # hasta esta hondura baja del todo (junto a la columna la pared queda honda)
CUPULA_CUERDA_MM = 50.0          # lado de la envolvente que mira adelante y mide más que esto: es el hueco del arco
CUPULA_FONDO_MM = 45.0           # y en estos mm más ya ha subido a la altura del esternón
BASE_TROZO_MINIMO_MM3 = 3_000.0
# Manos y pies: vóxeles de 1,5 mm, campo cada 3 (malla de 4,5 mm), 3 mm de «carne» sobre los huesos.
MANO_VOXEL_MM = 1.5
MANO_SUB = 3
MANO_CARNE = 2
MUNECA_ANTES_MM = 12.0   # la mano empieza 12 mm antes del final del radio (queda bajo el antebrazo)
TOBILLO_ARRIBA_MM = 40.0  # el pie sube 40 mm por encima del final de la tibia (tobillo y maléolos)
ARISTA_MINIMA_MM = 0.5
# Cráneo y mandíbula: vóxeles de 1,5 mm, cierre de 2 pasos (tapa agujeros de hasta ~6 mm)
CRANEO_VOXEL_MM = 1.5
CRANEO_SUB = 3
ORBITA_CIERRE = 6  # pasos de cierre en el fondo de las órbitas: la fisura salía como dos agujeritos
# Oblicuos: su malla v1 son láminas finas que se atraviesan (de ahí las manchas). Se rehacen con vóxeles
# de 2 mm (malla de 4 mm), 1 paso de grosor extra y casi todo ese grosor de vuelta hacia dentro.
OBLICUOS_VOXEL_MM = 2.0
OBLICUOS_SUB = 2
OBLICUOS_DENTRO_MM = 1.6
OBLICUOS_SUAVIZADO = 30
# Las demás láminas: vóxeles de 1,5 mm (malla de 3 mm), trozo a trozo. (pasos de grosor extra, mm hacia dentro): se
# prueba en orden hasta que no se pierda ninguna punta.
LAMINA_VOXEL_MM = 1.5
LAMINA_SUB = 2
LAMINA_CIERRE = 3
LAMINA_GROSORES = ((1, 1.2), (2, 2.8))
# hundir_bajo: (lámina de debajo, la de encima, mm de sitio). Los serratos posteriores (capa 2) van por encima de los
# erectores (capa 1) y la app los dibuja 3 mm más hondos; el romboides y el esplenio son de la misma capa.
BAJO_OTRA = (("erectors", "serratus_posterior_inferior", 5.0), ("erectors", "serratus_posterior_superior", 5.0),
             ("erectors", "rhomboids", 2.0), ("splenius_capitis", "rhomboids", 2.0),
             ("splenius_cervicis", "rhomboids", 2.0))
TOPE_BAJO_MM = 4.5  # lo más que se mueve un vértice
CONTORNO_MAXIMO_MM = 6.0  # cuánto puede moverse un extremo de la caja de una lámina rehecha
# Radio de la media de las normales guardadas (normales); el del recto abdominal, corto, para que se lean sus segmentos
RADIO_NORMALES_MM = {"traps_upper": 25.0, "traps_mid": 25.0, "lats": 25.0, "rectus_abdominis": 10.0}
# Presupuesto
OBJETIVO_TRIANGULOS = 343_000  # deja sitio en la capa 0 para el material del gimnasio
# Triángulos con los que se quedan las piezas hechas con vóxeles (salen con 2 a 5 veces más, repartidos por igual)
TRIANGULOS_REHECHAS = {"skull_C": 5_900, "mandible_C": 1_200, "obliques_L": 5_200, "obliques_R": 5_200,
                       "hand_bones_L": 2_400, "hand_bones_R": 2_400, "foot_bones_L": 2_700, "foot_bones_R": 2_700,
                       "body_base_0_C": 5_200, "body_base_1_C": 3_600, "body_base_2_C": 3_600,
                       **{f"{n}_{lado}": k for n, k in TRIANGULOS_LAMINAS.items() for lado in "LR"}}
MINIMO_FRACCION = 0.6           # ninguna otra pieza baja de esta parte de sus triángulos de la v1
# Fidelidad con la v1 (en los dos sentidos; ver limites_fidelidad): por encima no se escribe nada
MEDIA_MAXIMA_MM = {"muscle": 1.5, "bone": 2.5}
DISTANCIA_MAXIMA_MM = 6.0
AREA_PERDIDA_MAXIMA = 0.15
AREA_TRAS_SUAVIZAR = 0.88
# Piezas que pueden pasarse de un límite: {id: {medida: tope propio, "motivo": por qué}}. Solo para defectos
# que ya están en la v1 (p. ej. trozos sueltos), nunca para tapar superficie perdida.
EXCEPCIONES_FIDELIDAD = {}


def grupo_de(pieza_id):
    """Grupo de un músculo (tabla GRUPOS) a partir de su id. ValueError si no encaja en ninguno."""
    clave = re.sub(r"_[LRC]$", "", pieza_id)
    for g, patron in _GRUPOS_RE:
        if patron.fullmatch(clave):
            return g
    raise ValueError(f"{pieza_id}: músculo sin grupo (no encaja en ninguna fila de GRUPOS)")


# ---------------------------------------------------------------------------------------------
# Piezas
# ---------------------------------------------------------------------------------------------
def leer_piezas(ruta):
    """Piezas de un anatomy.bin (v1 o v2): los campos de la cabecera más `v` (posiciones en mm) y
    `t` (triángulos) y, si los lleva, `pesos` (índices y pesos u8, n × 4). En la v1 no hay `group` ni pesos."""
    cab, zona_v, zona_i, _, _ = convertir.leer_bin(ruta)
    stride = cab.get("vertexStride", BYTES_VERTICE)
    piezas = []
    for p in cab["pieces"]:
        v, _, t = convertir.decodificar(p, zona_v, zona_i, stride)
        q = {k: x for k, x in p.items() if k not in ("vertexOffset", "indexOffset", "vertexCount", "indexCount",
                                                     "min", "max")}
        q.setdefault("group", None)
        q["v"], q["t"] = v, t
        if stride >= BYTES_VERTICE:
            q["pesos"] = leer_pesos(p, zona_v, stride)
        piezas.append(q)
    return piezas


def leer_pesos(p, zona_v, stride):
    """(índices de segmento, pesos) u8, n × 4, de una pieza de la cabecera."""
    crudo = np.frombuffer(zona_v, np.uint8, p["vertexCount"] * stride, p["vertexOffset"]).reshape(-1, stride)
    k = BYTES_VERTICE - pesos.BYTES_PESOS
    return crudo[:, k:k + pesos.INFLUENCIAS].copy(), crudo[:, k + pesos.INFLUENCIAS:BYTES_VERTICE].copy()


def asignar_grupos(piezas):
    """Pone `group` a cada pieza (músculos por la tabla GRUPOS, huesos «bone», cuerpo base «base»).
    Si algún músculo no encaja, para (SystemExit) con un mensaje que nombra cada id."""
    malos = []
    for p in piezas:
        if p["kind"] == "muscle":
            try:
                p["group"] = grupo_de(p["id"])
            except ValueError as e:
                malos.append(str(e))
        else:
            p["group"] = GRUPO_HUESO if p["kind"] == "bone" else GRUPO_BASE
    if malos:
        raise SystemExit("Músculos sin grupo (añádelos a GRUPOS):\n  " + "\n  ".join(malos))
    return piezas


def area_de(pos, tri):
    q = pos[tri]
    return float(np.linalg.norm(np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0]), axis=1).sum() / 2)


def suavizar_pieza(p):
    """Posiciones suavizadas de una pieza (Taubin normal; más en huesos, poco en las generadas, que
    ya son lisas). Las piezas pequeñas y finas de la v1 (costillas, vértebras) tienen tan pocos
    triángulos que el suavizado las adelgaza: ahí se hacen menos iteraciones, hasta que la pieza
    conserve AREA_TRAS_SUAVIZAR de su área."""
    it = ITERACIONES["generated"] if p.get("generated") else ITERACIONES[p["kind"]]
    area = area_de(p["v"], p["t"])
    while True:
        w = taubin(p["v"], p["t"], it, tope=TOPE_SUAVIZADO_MM)
        if it == 0 or area_de(w, p["t"]) >= AREA_TRAS_SUAVIZAR * area:
            return w
        it -= 1


def _por_id(piezas):
    return {p["id"]: p for p in piezas}


# Piezas que forman la mano o el pie (además de sus huesecillos): huesos del antebrazo o de la pierna y
# los músculos cuyos tendones llegan a la mano o al pie.
PIEZAS_MANO = re.compile(r"(radius|ulna|forearm_.*)_[LR]")
PIEZAS_PIE = re.compile(r"(tibia|fibula|tibialis_.*|extensor_.*|flexor_.*|fibularis_.*|gastrocnemius|soleus|plantaris)_[LR]")


def recorte_mano_pie(piezas, pid):
    """Zona de una mano o un pie: (eje, corte, lo, hi). Un punto x está en la zona si x · eje > corte y
    cae en la caja [lo, hi]. Mano: eje del antebrazo (radio y cúbito) hacia la mano, corte
    MUNECA_ANTES_MM antes del final del radio. Pie: hacia abajo, corte TOBILLO_ARRIBA_MM por encima del
    final de la tibia. La caja es la de los huesecillos con 25 mm de margen, alargada hasta el corte."""
    ids = _por_id(piezas)
    lado = pid[-1]
    if pid.startswith("hand"):
        antebrazo = np.concatenate([ids[f"radius_{lado}"]["v"], ids[f"ulna_{lado}"]["v"]])
        centro = antebrazo.mean(axis=0)
        eje = np.linalg.svd(antebrazo - centro, full_matrices=False)[2][0]
        if (ids[pid]["v"].mean(axis=0) - centro) @ eje < 0:
            eje = -eje
        hueso = ids[f"radius_{lado}"]["v"]
        corte = float((hueso @ eje).max()) - MUNECA_ANTES_MM
    else:
        eje = np.array([0.0, 0.0, -1.0])
        hueso = ids[f"tibia_{lado}"]["v"]
        corte = float((hueso @ eje).max()) - TOBILLO_ARRIBA_MM
    zona = ids[pid]["v"]
    cerca = hueso[(hueso @ eje) > corte - 10]
    lo = np.minimum(zona.min(axis=0), cerca.min(axis=0)) - 25
    hi = np.maximum(zona.max(axis=0), cerca.max(axis=0)) + 25
    return eje, corte, lo, hi


def en_zona(puntos, zona, holgura=0.0):
    """True para los puntos de la zona (eje, corte, lo, hi) de una mano o un pie; `holgura` mm la
    agranda hacia el antebrazo o la pierna."""
    eje, corte, lo, hi = zona
    return (puntos @ eje > corte - holgura) & np.all((puntos >= lo) & (puntos <= hi), axis=1)


def mano_y_pie(piezas, pid):
    """Mano o pie liso que sustituye a los huesecillos: unión de lo que hay más allá de la muñeca o el
    tobillo (huesecillos, huesos del antebrazo o de la pierna y tendones de sus músculos) en vóxeles
    de MANO_VOXEL_MM, cerrada, rellena, con MANO_CARNE pasos de «carne» encima, recortada por el plano
    de la muñeca o el tobillo, en malla, suavizada y sin aristas cortas. Devuelve (pos, tri)."""
    zona = recorte_mano_pie(piezas, pid)
    eje, corte, lo, hi = zona
    lado = pid[-1]
    patron = PIEZAS_MANO if pid.startswith("hand") else PIEZAS_PIE
    mallas = []
    for p in piezas:
        if p["id"] != pid and not (p["side"] == lado and patron.fullmatch(p["id"])):
            continue
        q = p["v"][p["t"]].reshape(-1, 3)
        sel = en_zona(q, zona, holgura=5).reshape(-1, 3).any(axis=1)
        if sel.any():
            mallas.append((p["v"], p["t"][sel]))
    for cierre in (2, 1, 0) if pid.startswith("hand") else (4, 5, 6, 7, 8):
        pos, tri = remallar(mallas, MANO_VOXEL_MM, cierre=cierre, carne=MANO_CARNE, sub=MANO_SUB,
                            recorte=lambda x: x @ eje > corte, caja=(lo, hi))
        pos, tri = quitar_trocitos(pos, tri, 1_000.0)  # burbujas de dentro
        if len(pos) - len(aristas(tri)[0]) + len(tri) == 2:
            break  # sin anillos (Euler). Los dedos de la mano se separan cerrando menos; los del pie, juntándolos más
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


def _fondo_orbitas(q):
    """Puntos del fondo de las dos órbitas (mm del modelo)."""
    x = np.abs(q[:, 0])
    return (x > 12) & (x < 40) & (q[:, 1] < -95) & (q[:, 2] > 1497) & (q[:, 2] < 1522)


def craneo(p):
    """Cráneo o mandíbula rehechos: vóxeles finos, cierre que tapa los agujeros pequeños (las órbitas
    y la nariz, más grandes, se quedan), bóveda maciza (relleno por cortes horizontales y sagitales) y
    Taubin. Devuelve (pos, tri)."""
    cortes = (2, 0) if p["id"] == "skull_C" else ()
    orbitas = (ORBITA_CIERRE, _fondo_orbitas) if p["id"] == "skull_C" else None
    pos, tri = remallar([(p["v"], p["t"])], CRANEO_VOXEL_MM, cierre=2, sub=CRANEO_SUB, cortes=cortes, cierre_en=orbitas)
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


def oblicuos(p):
    """Oblicuos rehechos como una sola lámina lisa y cerrada. Devuelve (pos, tri)."""
    pos, tri = remallar([(p["v"], p["t"])], OBLICUOS_VOXEL_MM, cierre=2, carne=1, sub=OBLICUOS_SUB,
                        suavizado=OBLICUOS_SUAVIZADO)
    pos = pos - convertir.calcular_normales(pos, tri) * OBLICUOS_DENTRO_MM
    pos, tri = quitar_trocitos(pos, tri, 1_000.0)
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


def lamina(p):
    """Lámina rehecha (malla v1 de `p`): cada trozo suelto (cada músculo de la pieza) por separado, para que
    los que se tocan no se fundan y se pierda lo que hay entre ellos. No pasa al otro lado del centro del
    cuerpo: la app une ahí las dos mitades y lo que pasa se queda sin unir. Devuelve (pos, tri)."""
    P, _, T = soldar(p["v"], p["t"])
    trozo = trozos(P, T)
    if p["id"].startswith("rhomboids_"):  # menor y mayor, juntos: por la rendija entre los dos se veía lo de debajo
        trozo[:] = 0
    partes, n = [], 0
    for k in np.unique(trozo):
        v0, t0 = convertir.compactar(P, T[trozo == k])
        if len(t0) < 4:
            continue
        mejor = None
        for carne, dentro in LAMINA_GROSORES:
            v, t = remallar([(v0, t0)], LAMINA_VOXEL_MM, cierre=LAMINA_CIERRE, carne=carne, sub=LAMINA_SUB,
                            suavizado=OBLICUOS_SUAVIZADO)
            v = v - convertir.calcular_normales(v, t) * dentro
            v, t = quitar_trocitos(v, t, 30.0)
            if not len(t):
                continue  # astilla suelta de menos de 30 mm³ (la de traps_mid, 0,8 cm² de lámina)
            falta = max(contorno(v0, v), np.minimum(distancia_a_malla(v0, v, t, hasta=20.0), 20.0).max())
            if mejor is None or falta < mejor[0]:
                mejor = (falta, v, t)
            if falta <= CONTORNO_MAXIMO_MM:
                break
        if mejor is None:
            continue
        partes.append((mejor[1], mejor[2] + n))
        n += len(mejor[1])
    pos, tri = np.concatenate([v for v, _ in partes]), np.concatenate([t for _, t in partes])
    return colapsar_cortas(sin_cruzar(pos, p["side"]), tri, ARISTA_MINIMA_MM)


def sin_cruzar(pos, side):
    """Los vértices del otro lado del centro del cuerpo pasan al plano x = 0."""
    lado = 1.0 if side == "L" else -1.0
    return np.column_stack([np.maximum(pos[:, 0] * lado, 0.0) * lado, pos[:, 1:]])


def hundir_bajo(pos, tri, encima, holgura, tope=TOPE_BAJO_MM):
    """Aparta hacia delante (−y) la cara de detrás de una malla donde queda a menos de `holgura` mm de la cara
    de detrás de `encima` (pos, tri), o la atraviesa, como mucho `tope` mm. La app dibuja más hondas las capas de
    dentro, así que un músculo de una capa inferior que va por encima necesita ese sitio para taparlo."""
    v, t = encima
    pesos = np.array([(i, j, 6 - i - j) for i in range(7) for j in range(7 - i)]) / 6.0
    puntos = np.einsum("pk,nkc->npc", pesos, v[t]).reshape(-1, 3)
    celda = 3.0
    origen = puntos[:, [0, 2]].min(axis=0) - 2 * celda
    forma = tuple(((puntos[:, [0, 2]].max(axis=0) - origen) / celda).astype(int) + 4)
    fuera = np.full(forma, -np.inf)
    i, k = ((puntos[:, [0, 2]] - origen) / celda).astype(int).T
    np.maximum.at(fuera, (i, k), puntos[:, 1])
    q = np.floor((pos[:, [0, 2]] - origen) / celda).astype(int)
    dentro = ((q >= 0) & (q < forma)).all(axis=1)
    altura = np.full(len(pos), -np.inf)
    altura[dentro] = fuera[q[dentro, 0], q[dentro, 1]]
    falta = holgura - (altura - pos[:, 1])
    mover = (falta > 0) & (falta < 2 * holgura) & (convertir.calcular_normales(pos, tri)[:, 1] > 0)
    d = np.where(mover, np.minimum(falta, tope), 0.0)
    a = aristas(tri)[0]
    for _ in range(3):  # sin escalón en el borde de la zona
        suma, n = np.zeros(len(pos)), np.zeros(len(pos))
        for x, y in (a.T, a.T[::-1]):
            np.add.at(suma, x, d[y])
            np.add.at(n, x, 1)
        d = np.maximum(d, 0.8 * suma / np.maximum(n, 1))
    return pos - np.column_stack([np.zeros(len(pos)), d, np.zeros(len(pos))])


def contorno(a, b):
    """Lo que más se separan (mm) los extremos de las cajas de dos nubes de puntos."""
    return float(max(np.abs(a.min(axis=0) - b.min(axis=0)).max(), np.abs(a.max(axis=0) - b.max(axis=0)).max()))


# Partes del cuerpo que se cierran y rellenan por separado, para que el cuerpo base no haga una telilla entre
# los dos muslos ni entre el brazo y el costado. La cabeza no lleva cuerpo base (se vería por la boca).
_BRAZO = re.compile(r"(humerus|radius|ulna|hand_bones|biceps_brachii|brachialis|coracobrachialis|triceps_brachii|forearm_.*)_[LR]")
_PIERNA = re.compile(r"(femur|patella|tibia|fibula|foot_bones|quadriceps|sartorius|hamstring_muscles|adductors|pectineus|"
                     r"tibialis_.*|extensor_.*|fibularis_.*|gastrocnemius|soleus|plantaris|popliteus|flexor_.*)_[LR]")


def parte_del_cuerpo(pid):
    if pid in CRANEO:
        return "head"
    for nombre, patron in (("arm_", _BRAZO), ("leg_", _PIERNA)):
        if patron.fullmatch(pid):
            return nombre + pid[-1]
    return "trunk"


def _solido_pieza(rej, p):
    """Vóxeles que ocupa una pieza (superficie más su interior), en la rejilla `rej`."""
    origen, lado, forma = rej
    lo = np.maximum(np.floor((p["v"].min(axis=0) - origen) / lado).astype(int) - 2, 0)
    hi = np.minimum(np.ceil((p["v"].max(axis=0) - origen) / lado).astype(int) + 3, np.array(forma))
    sub = (origen + lo * lado, lado, tuple(int(x) for x in hi - lo))
    g = rellenar(rasterizar(sub, p["v"], p["t"]))
    return g, lo, hi


_CAJA_TORACICA = re.compile(r"(t\d+|sternum|rib_\d+|costal_cartilages)_[LRC]")
_VIENTRE = re.compile(r"(rectus_abdominis|obliques|hip_bone|sacrum)_[LRC]")


def _envolvente(puntos):
    """Vértices, en orden antihorario, de la envolvente convexa de unos puntos 2D enteros."""
    pts = np.unique(puntos, axis=0).tolist()
    if len(pts) < 3:
        return pts

    def media(orden):
        h = []
        for p in orden:
            while len(h) > 1 and ((h[-1][0] - h[-2][0]) * (p[1] - h[-2][1])
                                  - (h[-1][1] - h[-2][1]) * (p[0] - h[-2][0])) <= 0:
                h.pop()
            h.append(p)
        return h[:-1]
    return media(pts) + media(pts[::-1])


def _relleno_convexo(rej, piezas, patron, z0, z1, erosion):
    """Vóxeles dentro de la envolvente convexa de cada corte horizontal de las piezas de `patron`, entre las
    alturas z0 y z1, `erosion` pasos hacia dentro."""
    origen, lado, forma = rej
    g = np.zeros(forma, bool)
    for p in piezas:
        if patron.fullmatch(p["id"]):
            rasterizar(rej, p["v"], p["t"], g)
    k0, k1 = (int(round((z - origen[2]) / lado)) for z in (z0, z1))
    x, y = np.indices(forma[:2])
    lleno = np.zeros(forma, bool)
    for k in range(k0, k1 + 1):
        h = _envolvente(np.argwhere(g[:, :, k]))
        if len(h) < 3:
            continue
        dentro = np.ones(forma[:2], bool)
        for (ax, ay), (bx, by) in zip(h, h[1:] + h[:1]):
            dentro &= (bx - ax) * (y - ay) - (by - ay) * (x - ax) >= 0
        lleno[:, :, k] = dentro
    return erosionar(lleno, erosion)


def cavidades(rej, piezas):
    """Interior del tórax a la altura del esternón y, si se ve la pared abdominal, del vientre bajo (del pubis
    a la cresta ilíaca). Si no se ve, el tórax acaba por debajo en una cúpula (`_torax_con_cupula`)."""
    ids = _por_id(piezas)
    if "rectus_abdominis_R" not in ids:
        return _torax_con_cupula(rej, piezas)
    z = ids["sternum_C"]["v"][:, 2]
    return (_relleno_convexo(rej, piezas, _CAJA_TORACICA, z.min(), z.max(), BASE_EROSION_CAVIDAD)
            | _relleno_convexo(rej, piezas, _VIENTRE, ids["rectus_abdominis_R"]["v"][:, 2].min(),
                               ids["hip_bone_R"]["v"][:, 2].max(), BASE_EROSION_VIENTRE))


def _torax_con_cupula(rej, piezas):
    """Interior del tórax, para que no se vea el fondo entre las costillas. El borde de abajo sigue el arco costal
    (costillas y cartílagos) y por dentro sube como el diafragma, sin tapar el psoas ni la columna lumbar: un corte
    recto se veía de frente como dos placas oscuras."""
    origen, lado, forma = rej
    ids = _por_id(piezas)
    esternon, t12 = ids["sternum_C"]["v"][:, 2], ids["t12_C"]["v"]
    costillas = np.concatenate([p["v"] for p in piezas if re.fullmatch(r"(rib_\d+|costal_cartilages)_[LR]", p["id"])])
    cy = t12[:, 1].min() - CUPULA_CENTRO_MM
    # altura de lo más bajo de las costillas según el ángulo alrededor del cuerpo (0° = atrás), igual a los dos lados
    angulo = np.degrees(np.arctan2(np.abs(costillas[:, 0]), costillas[:, 1] - cy))
    grados = np.arange(0.0, 181.0, 5.0)
    borde = np.array([costillas[np.abs(angulo - a) <= 7.5, 2].min(initial=np.inf) for a in grados])
    borde = np.interp(grados, grados[np.isfinite(borde)], borde[np.isfinite(borde)])
    for _ in range(3):
        borde = np.convolve(np.pad(borde, 1, mode="edge"), [0.25, 0.5, 0.25], mode="valid")
    borde += np.interp(grados, *CUPULA_SOBRE_COSTILLA)
    x, y = (origen[k] + np.arange(forma[k]) * lado for k in (0, 1))
    x, y = np.meshgrid(x, y, indexing="ij")
    theta = np.degrees(np.arctan2(np.abs(x), y - cy))
    suave = lambda t: np.clip(t, 0, 1) ** 2 * (3 - 2 * np.clip(t, 0, 1))  # noqa: E731
    z0 = np.interp(theta, grados, borde)
    g = np.zeros(forma, bool)
    for p in piezas:
        if _CAJA_TORACICA.fullmatch(p["id"]):
            rasterizar(rej, p["v"], p["t"], g)
    dentro_mm = BASE_EROSION_CAVIDAD * lado
    lleno = np.zeros(forma, bool)
    i, j = np.indices(forma[:2])
    for k in range(forma[2]):
        z = origen[2] + k * lado
        if not borde.min() <= z <= esternon.max() - dentro_mm:
            continue
        h = _envolvente(np.argwhere(g[:, :, k]))
        if len(h) < 3:
            continue
        borde_mm = np.full(forma[:2], np.inf)  # mm hacia dentro desde la envolvente
        hondo = np.full(forma[:2], np.inf)     # lo mismo sin la cuerda que cierra por delante el arco costal: ahí no hay pared
        for (ax, ay), (bx, by) in zip(h, h[1:] + h[:1]):
            largo = math.hypot(bx - ax, by - ay)
            d = ((bx - ax) * (j - ay) - (by - ay) * (i - ax)) * lado / largo
            borde_mm = np.minimum(borde_mm, d)
            if not (largo * lado > CUPULA_CUERDA_MM and bx - ax > 0.5 * largo):
                hondo = np.minimum(hondo, d)
        sube = suave((hondo - CUPULA_PARED_MM) / CUPULA_FONDO_MM)
        lleno[:, :, k] = (borde_mm >= dentro_mm) & (z >= z0 + (np.maximum(esternon.min(), z0) - z0) * sube)
    return lleno


def cuerpo_base(piezas, capa_min, voxel_mm=BASE_VOXEL_MM, hacia_dentro_mm=BASE_DENTRO_MM, recortes=()):
    """Cuerpo base de la capa visible `capa_min`: lo que queda dentro del cuerpo (las piezas que se ven
    en esa capa: huesos y músculos con layer ≥ capa_min, cerradas y rellenas por partes del cuerpo,
    también corte a corte en horizontal, más `cavidades`) quitando lo que ocupan esas piezas más BASE_HUECO pasos alrededor (así queda debajo
    de todas ellas), sin las zonas de manos y pies (`recortes`: zonas de `recorte_mano_pie`). Malla por surface nets
    (campo muestreado cada BASE_SUB vóxeles), Taubin y hacia dentro `hacia_dentro_mm` por la normal.
    Devuelve (pos, tri)."""
    visibles = [p for p in piezas if p["kind"] == "bone" or (p["kind"] == "muscle" and p["layer"] >= capa_min)]
    todos = np.concatenate([p["v"] for p in visibles])
    rej = rejilla(todos.min(axis=0), todos.max(axis=0), voxel_mm, (BASE_CIERRE + 3) * voxel_mm)
    ocupado = np.zeros(rej[2], bool)
    solido = np.zeros(rej[2], bool)
    uniones = {}
    for p in visibles:
        g, lo, hi = _solido_pieza(rej, p)
        caja = (slice(lo[0], hi[0]), slice(lo[1], hi[1]), slice(lo[2], hi[2]))
        ocupado[caja] |= g
        parte = parte_del_cuerpo(p["id"])
        if parte != "head":
            uniones.setdefault(parte, np.zeros(rej[2], bool))[caja] |= g
    for union in uniones.values():
        cerrado = erosionar(dilatar(union, BASE_CIERRE), BASE_CIERRE)
        solido |= rellenar(cerrado) | rellenar_cortes(cerrado, 2)
    solido |= cavidades(rej, visibles)
    region = solido & ~dilatar(ocupado, BASE_HUECO)
    if recortes:
        puntos = rej[0] + np.indices(rej[2]).reshape(3, -1).T * voxel_mm
        fuera = np.zeros(len(puntos), bool)
        for zona in recortes:
            fuera |= en_zona(puntos, zona, holgura=2 * voxel_mm)
        region &= ~fuera.reshape(rej[2])
    campo = difuminar(region, 1)[::BASE_SUB, ::BASE_SUB, ::BASE_SUB]
    pos, tri = surface_nets(campo, rej[0], voxel_mm * BASE_SUB)
    pos = taubin(pos, tri, 10, solo_normal=False)
    pos = pos - convertir.calcular_normales(pos, tri) * hacia_dentro_mm
    pos = taubin(pos, tri, 2, solo_normal=False)
    pos, tri = quitar_trocitos(pos, tri, BASE_TROZO_MINIMO_MM3)
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


# ---------------------------------------------------------------------------------------------
# Presupuesto
# ---------------------------------------------------------------------------------------------
def triangulos_por_capa(piezas):
    """{capa: músculos con layer ≥ capa + huesos + cuerpo base de esa capa}."""
    huesos = sum(len(p["t"]) for p in piezas if p["kind"] == "bone")
    return {k: huesos
            + sum(len(p["t"]) for p in piezas if p["kind"] == "muscle" and p["layer"] >= k)
            + sum(len(p["t"]) for p in piezas if p["kind"] == "base" and p["layer"] == k)
            for k in CAPAS}


def _tandas_simplificar(piezas):
    """Grupos de piezas que se pueden simplificar, en orden: músculos de la capa 2, de la capa 1 y, si
    no queda otra, de la capa 0. Los huesos no: en la v1 ya tienen muy pocos triángulos."""
    return [[p for p in piezas if p["kind"] == "muscle" and p["layer"] == k and p["id"] not in REMALLADAS]
            for k in (2, 1, 0)]


def simplificar_fiel(p, original, meta):
    """Simplifica la pieza `p` (ya suavizada) hacia `meta` triángulos sin pasarse de los límites de
    fidelidad con su malla v1: si se pasa, lo intenta con más triángulos, y si no hay manera la deja
    como estaba. Devuelve si ha cambiado."""
    n = len(p["t"])
    for intento in range(4):
        objetivo = n - (n - meta) // 2 ** intento
        v, t = simplificar_aristas(p["v"], p["t"], objetivo)
        nueva = dict(p, v=v, t=t)
        if len(t) < n and not errores_fidelidad({p["id"]: medir_fidelidad(original, nueva)}):
            p["v"], p["t"] = v, t
            return True
    return False


def ajustar_presupuesto(piezas, originales, objetivo=OBJETIVO_TRIANGULOS):
    """Simplifica por tandas, con el mismo factor para toda la tanda, hasta que la capa más cargada
    quede por debajo de `objetivo`. Cada pieza conserva al menos MINIMO_FRACCION de sus triángulos y
    cumple los límites de fidelidad. Devuelve {id: (triángulos v1, después)}."""
    cambios = {}
    for tanda in _tandas_simplificar(piezas):
        for _ in range(4):
            exceso = max(triangulos_por_capa(piezas).values()) - objetivo
            if exceso <= 0:
                return cambios
            f = 1 - exceso * 1.05 / sum(len(p["t"]) for p in tanda)
            antes = exceso
            for p in tanda:
                o = originales[p["id"]]
                # + 1: un colapso quita dos triángulos y podría pasarse por uno
                meta = max(int(len(p["t"]) * f), math.ceil(MINIMO_FRACCION * len(o["t"])) + 1)
                if meta < len(p["t"]) and simplificar_fiel(p, o, meta):
                    cambios[p["id"]] = (len(o["t"]), len(p["t"]))
            if max(triangulos_por_capa(piezas).values()) - objetivo == antes:
                break  # esta tanda no da más
    return cambios


# ---------------------------------------------------------------------------------------------
# Fidelidad con la v1
# ---------------------------------------------------------------------------------------------
def medir_fidelidad(antes, despues):
    """Compara una pieza con su malla v1, con todos los vértices de las dos: «v1->v2» es lo que se ha
    perdido y «v2->v1» lo que se ha movido o inventado (mm); «área perdida», la fracción de área."""
    m = {}
    for sentido, a, b in (("v1->v2", antes, despues), ("v2->v1", despues, antes)):
        d = np.minimum(distancia_a_malla(a["v"], b["v"], b["t"], hasta=20.0), 20.0)
        m[f"{sentido} media"] = float(d.mean())
        m[f"{sentido} p95"] = float(np.percentile(d, 95))
        m[f"{sentido} máx"] = float(d.max())
    m["área perdida"] = 1 - area_de(despues["v"], despues["t"]) / area_de(antes["v"], antes["t"])
    m["contorno"] = contorno(antes["v"], despues["v"])
    m["kind"] = antes["kind"]
    return m


def limites_fidelidad(pid, kind):
    """{medida: tope} de una pieza, con sus excepciones (EXCEPCIONES_FIDELIDAD) ya aplicadas."""
    media = MEDIA_MAXIMA_MM["muscle" if pid in LAMINAS else kind]  # la escápula, con el tope más estricto
    lim = {"v2->v1 media": media, "v2->v1 máx": DISTANCIA_MAXIMA_MM}
    if pid in OBLICUOS + LAMINAS:
        # En la v1 son láminas que se atraviesan; al rehacerlas se funden y las de dentro desaparecen.
        lim.update({"v1->v2 media": 3.0, "v1->v2 p95": 6.0, "contorno": CONTORNO_MAXIMO_MM})
        if kind == "bone":  # un hueso rehecho (la escápula) no tiene láminas de dentro que perder
            lim.update({"v1->v2 máx": DISTANCIA_MAXIMA_MM, "área perdida": AREA_PERDIDA_MAXIMA})
    else:
        lim.update({"v1->v2 media": media, "v1->v2 máx": DISTANCIA_MAXIMA_MM, "área perdida": AREA_PERDIDA_MAXIMA})
    lim.update({k: x for k, x in EXCEPCIONES_FIDELIDAD.get(pid, {}).items() if k != "motivo"})
    return lim


def errores_fidelidad(medidas):
    """Medidas ({id: medir_fidelidad(...)}) que se pasan de su límite, como lista de textos."""
    return [f"{pid}: {k} {m[k]:.2f}, el límite es {tope}"
            for pid, m in medidas.items() for k, tope in limites_fidelidad(pid, m["kind"]).items() if m[k] > tope]


def fidelidad(originales, piezas):
    """{id: medir_fidelidad} de todas las piezas que vienen de la v1, salvo las que se rehacen a propósito
    con otra forma (manos, pies, cráneo y mandíbula)."""
    medir = [p for p in piezas if p["id"] in originales and p["id"] not in MANOS_PIES + CRANEO]
    with ProcessPoolExecutor() as procesos:
        medidas = list(procesos.map(medir_fidelidad, [originales[p["id"]] for p in medir], medir, chunksize=4))
    return {p["id"]: m for p, m in zip(medir, medidas)}


# ---------------------------------------------------------------------------------------------
# Escritura y comprobación de la v2
# ---------------------------------------------------------------------------------------------
def normales(pid, pos, tri):
    """Normales que se guardan. En los músculos grandes y planos (RADIO_NORMALES_MM) son la media de las de alrededor,
    sin mover los vértices: con los tres tonos de la app, cada bulto pequeño salía como una mancha."""
    n = convertir.calcular_normales(pos, tri)
    radio = RADIO_NORMALES_MM.get(pid[:-2])
    if radio is None:
        return n
    q = pos[tri]
    area = np.linalg.norm(np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0]), axis=1)
    peso = sum(np.bincount(tri[:, k], area, len(pos)) for k in range(3))
    d2 = ((pos[:, None] - pos[None]) ** 2).sum(axis=2)
    w = np.exp(-2 * d2 / radio ** 2) * peso * (n @ n.T > 0.5)  # solo la misma cara de la lámina
    suma = w @ n + n * 1e-9
    return suma / np.linalg.norm(suma, axis=1, keepdims=True)


def cuantizar_posiciones(v):
    """(posiciones i16, mínimo, máximo) con las que se guarda una pieza."""
    lo, hi = np.floor(v.min(axis=0) * 1000) / 1000, np.ceil(v.max(axis=0) * 1000) / 1000
    rango = np.where(hi > lo, hi - lo, 1.0)
    return np.clip(np.rint((v - lo) / rango * 65535) - 32768, -32768, 32767).astype("<i2"), lo, hi


def como_se_leen(piezas):
    """Las piezas con las posiciones que leerá la app: los pesos salen de ellas, y por eso `--pesos` da lo mismo que la
    conversión entera."""
    salida = []
    for p in piezas:
        q, lo, hi = cuantizar_posiciones(np.asarray(p["v"], np.float64))
        salida.append(dict(p, v=lo + (q.astype(np.float64) + 32768) / 65535 * (hi - lo)))
    return salida


def escribir_v2(piezas, ruta, esqueleto):
    """Escribe anatomy.bin v2 (formato en el README). Cada pieza lleva ya sus `pesos`."""
    zona_v, zona_i, cabecera = bytearray(), bytearray(), []
    todos = np.concatenate([p["v"] for p in piezas])
    for p in piezas:
        v, t = np.asarray(p["v"], np.float64), np.asarray(p["t"], np.int64)
        if len(v) > MAX_VERTICES_PIEZA:
            raise SystemExit(f"{p['id']}: {len(v)} vértices, el máximo es {MAX_VERTICES_PIEZA}")
        q, lo, hi = cuantizar_posiciones(v)
        n = np.clip(np.rint(normales(p["id"], v, t) * 127), -127, 127).astype("i1")
        reg = np.zeros(len(v), dtype=[("p", "<i2", 3), ("n", "i1", 3), ("r", "u1"),
                                      ("s", "u1", pesos.INFLUENCIAS), ("w", "u1", pesos.INFLUENCIAS)])
        reg["p"], reg["n"] = q, n
        reg["s"], reg["w"] = p["pesos"]
        cabecera.append(dict(
            id=p["id"], nameEn=p["nameEn"], nameEs=p["nameEs"], kind=p["kind"], group=p["group"],
            muscle=p["muscle"], side=p["side"], layer=int(p["layer"]), generated=bool(p["generated"]),
            min=[float(x) for x in lo], max=[float(x) for x in hi],
            vertexOffset=len(zona_v), vertexCount=len(v), indexOffset=len(zona_i), indexCount=int(t.size)))
        zona_v += reg.tobytes()
        zona_i += t.astype("<u2").tobytes()
    cab = dict(version=VERSION, vertexStride=BYTES_VERTICE,
               min=[float(x) for x in np.floor(todos.min(axis=0))], max=[float(x) for x in np.ceil(todos.max(axis=0))],
               vertexBytes=len(zona_v), indexBytes=len(zona_i), skeleton=esqueleto, pieces=cabecera)
    _escribir_archivo(ruta, cab, zona_v, zona_i)


def _escribir_archivo(ruta, cab, zona_v, zona_i):
    js = json.dumps(cab, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    relleno = b"\0" * (-len(js) % 4)
    Path(ruta).write_bytes(b"ANAT" + struct.pack("<I", len(js)) + js + relleno + bytes(zona_v) + bytes(zona_i))


def rehacer_pesos(ruta_v1, ruta_v2, salida):
    """Vuelve a calcular el esqueleto (con la v1) y los pesos de una v2 ya hecha, con o sin pesos, sin tocar la malla."""
    esqueleto, _ = rig.calcular(leer_piezas(ruta_v1))
    cab, zona_v, zona_i, _, _ = convertir.leer_bin(ruta_v2)
    nuevos = pesos.calcular_pesos(leer_piezas(ruta_v2), esqueleto, print)
    antes, malla = cab["vertexStride"], BYTES_VERTICE - pesos.BYTES_PESOS
    zona, piezas = bytearray(), []
    for p in cab["pieces"]:
        n = p["vertexCount"]
        crudo = np.frombuffer(zona_v, np.uint8, n * antes, p["vertexOffset"]).reshape(n, antes)[:, :malla]
        piezas.append(dict(p, vertexOffset=len(zona)))
        zona += np.concatenate([crudo, *nuevos[p["id"]]], axis=1).tobytes()
    del cab["pieces"]
    cab.pop("skeleton", None)
    _escribir_archivo(salida, dict(cab, vertexStride=BYTES_VERTICE, vertexBytes=len(zona), skeleton=esqueleto, pieces=piezas),
                      zona, zona_i)


def comprobar_v2(ruta, ruta_kt=convertir.RUTA_MUSCLES_KT):
    """Valida un anatomy.bin v2. Devuelve la lista de errores (vacía si todo está bien)."""
    errores = []
    try:
        cab, zona_v, zona_i, total, h = convertir.leer_bin(ruta)
    except Exception as e:  # archivo ilegible
        return [f"no se puede leer {ruta}: {e}"]
    if cab.get("version") != VERSION:
        errores.append(f"versión {cab.get('version')}, se esperaba {VERSION}")
    if cab.get("vertexStride") != BYTES_VERTICE:
        errores.append(f"vertexStride {cab.get('vertexStride')}, se esperaba {BYTES_VERTICE}")
        return errores
    if total > MAX_BYTES:
        errores.append(f"tamaño {total:,} B > {MAX_BYTES:,} B")
    if 8 + h + (-h % 4) + cab["vertexBytes"] + cab["indexBytes"] != total:
        errores.append("longitudes de cabecera, vértices e índices no cuadran con el tamaño del archivo")
        return errores
    esqueleto = cab.get("skeleton")
    if esqueleto is None:
        return errores + ["la cabecera no lleva skeleton"]
    errores += [f"skeleton: {e}" for e in rig.validar_formato(esqueleto)]
    if errores:
        return errores
    etiquetas = convertir.leer_muscles_kt(ruta_kt)
    vistos, sig_v, sig_i, piezas = set(), 0, 0, []
    gmin, gmax = np.array(cab["min"], float), np.array(cab["max"], float)
    for p in cab["pieces"]:
        pid = p.get("id", "?")
        if pid in vistos:
            errores.append(f"{pid}: id repetido")
        vistos.add(pid)
        kind, grupo = p.get("kind"), p.get("group")
        if kind not in ("muscle", "bone", "base"):
            errores.append(f"{pid}: kind {kind}")
        elif kind == "muscle":
            try:
                esperado = grupo_de(pid)
            except ValueError as e:
                esperado = None
                errores.append(str(e))
            if grupo != esperado:
                errores.append(f"{pid}: group {grupo}, según la tabla es {esperado}")
        elif kind == "bone" and grupo != GRUPO_HUESO:
            errores.append(f"{pid}: un hueso tiene group {grupo}")
        elif kind == "base" and grupo != GRUPO_BASE:
            errores.append(f"{pid}: un cuerpo base tiene group {grupo}")
        if p.get("layer") not in CAPAS:
            errores.append(f"{pid}: layer {p.get('layer')}")
        if kind == "bone" and p.get("layer") != 2:
            errores.append(f"{pid}: un hueso tiene que ir en la capa 2")
        if p.get("muscle") is not None and p["muscle"] not in etiquetas:
            errores.append(f"{pid}: muscle {p['muscle']} no es un Muscle")
        if kind != "muscle" and p.get("muscle") is not None:
            errores.append(f"{pid}: solo los músculos llevan muscle")
        if not str(p.get("nameEs", "")).strip():
            errores.append(f"{pid}: nameEs vacío")
        if p["vertexCount"] > MAX_VERTICES_PIEZA or p["indexCount"] % 3:
            errores.append(f"{pid}: vertexCount o indexCount no válidos")
        if p["vertexOffset"] != sig_v or p["indexOffset"] != sig_i:
            errores.append(f"{pid}: las piezas no van seguidas en las zonas")
        sig_v = p["vertexOffset"] + p["vertexCount"] * BYTES_VERTICE
        sig_i = p["indexOffset"] + p["indexCount"] * 2
        if sig_v > cab["vertexBytes"] or sig_i > cab["indexBytes"]:
            errores.append(f"{pid}: se sale de su zona")
            continue
        if (np.array(p["min"]) < gmin - 1e-6).any() or (np.array(p["max"]) > gmax + 1e-6).any():
            errores.append(f"{pid}: su caja se sale del min/max global")
        v, nor, t = convertir.decodificar(p, zona_v, zona_i, BYTES_VERTICE)
        if len(t) and (t.min() < 0 or t.max() >= p["vertexCount"]):
            errores.append(f"{pid}: índices fuera de rango")
            continue
        if not np.isfinite(v).all():
            errores.append(f"{pid}: posiciones no finitas")
        errores += pesos.errores_pesos(p, *leer_pesos(p, zona_v, BYTES_VERTICE), esqueleto)
        cx = (p["min"][0] + p["max"][0]) / 2
        lado = p.get("side")
        if (lado == "L" and cx <= 0) or (lado == "R" and cx >= 0) or (lado == "C" and abs(cx) > convertir.TOLERANCIA_CENTRO) \
                or lado not in ("L", "R", "C"):
            errores.append(f"{pid}: side {lado} pero el centro está en x = {cx:.1f}")
        if kind == "base" or pid in REMALLADAS:
            _, cuenta = aristas(t)
            if not (cuenta == 2).all() or convertir.aristas_incoherentes(t) != (0, 0):
                errores.append(f"{pid}: malla no cerrada o con triángulos al revés")
        piezas.append(dict(p, t=t))
    bases = sorted((p["layer"], p["id"]) for p in piezas if p["kind"] == "base")
    if bases != [(k, ID_BASE.format(k)) for k in CAPAS]:
        errores.append(f"cuerpos base: {bases}, se esperaban {[ID_BASE.format(k) for k in CAPAS]}")
    for pid in MANOS_PIES:
        if pid not in vistos:
            errores.append(f"falta {pid} (lo usa anatomy_zones.json)")
    sin = [m for m in etiquetas if not any(p.get("muscle") == m for p in piezas)]
    if sin:
        errores.append(f"músculos de la app sin pieza: {', '.join(sin)}")
    for k, n in triangulos_por_capa(piezas).items():
        if n > MAX_TRIANGULOS_CAPA:
            errores.append(f"capa {k}: {n:,} triángulos > {MAX_TRIANGULOS_CAPA:,}")
    return errores


# ---------------------------------------------------------------------------------------------
# Conversión
# ---------------------------------------------------------------------------------------------
def _pieza_base(k, pos, tri):
    return dict(id=ID_BASE.format(k), nameEn=f"Body base (layer {k})", nameEs=f"Cuerpo base (capa {k})",
                kind="base", group=GRUPO_BASE, muscle=None, side="C", layer=k, generated=False, v=pos, t=tri)


def convertir_v1(entrada, salida, imprimir=True):
    """Convierte un anatomy.bin v1 en v2 (pasos en la cabecera del módulo). Devuelve el informe
    {fidelidad, triangulos_capa, simplificadas, remalladas, bytes}. No escribe nada si no cabe
    en el presupuesto, si una pieza se aleja demasiado de la v1 o si la comprobación falla (SystemExit)."""
    def say(*a):
        if imprimir:
            print(*a, flush=True)

    piezas = leer_piezas(entrada)
    if any(p.get("group") for p in piezas):
        raise SystemExit(f"{entrada}: ya es una v2")
    asignar_grupos(piezas)
    originales = {p["id"]: dict(p) for p in piezas}
    ids = _por_id(piezas)
    for pid in REMALLADAS:
        if pid not in ids:
            raise SystemExit(f"{entrada}: falta la pieza {pid}")

    # 1. Suavizado
    for p in piezas:
        if p["id"] not in MANOS_PIES + CRANEO + OBLICUOS:  # las láminas también: manos y pies usan sus tendones
            p["v"] = suavizar_pieza(p)
    say("Suavizado: hecho")

    # 2. Cráneo, oblicuos, láminas (desde la v1 sin suavizar), manos y pies (con las piezas ya suavizadas alrededor)
    remalladas = {}
    recortes = [recorte_mano_pie(piezas, pid) for pid in MANOS_PIES]
    nuevas = {pid: craneo(ids[pid]) for pid in CRANEO}
    nuevas.update({pid: oblicuos(ids[pid]) for pid in OBLICUOS})
    with ProcessPoolExecutor() as procesos:
        nuevas.update(zip(LAMINAS, procesos.map(lamina, [originales[pid] for pid in LAMINAS])))
    for lado in "LR":
        for debajo, encima, holgura in BAJO_OTRA:
            pos, tri = nuevas[f"{debajo}_{lado}"]
            nuevas[f"{debajo}_{lado}"] = (hundir_bajo(pos, tri, nuevas[f"{encima}_{lado}"], holgura), tri)
    nuevas.update({pid: mano_y_pie(piezas, pid) for pid in MANOS_PIES})
    for pid, (pos, tri) in nuevas.items():
        remalladas[pid] = [len(ids[pid]["t"]), len(tri)]
        ids[pid]["v"], ids[pid]["t"] = pos, tri  # sin simplificar: los cuerpos base se hacen con estas

    # 3. Cuerpos base
    for k in CAPAS:
        pos, tri = cuerpo_base(piezas, k, recortes=recortes)
        remalladas[ID_BASE.format(k)] = [0, len(tri)]
        nuevas[ID_BASE.format(k)] = (pos, tri)
    piezas += [_pieza_base(k, *nuevas[ID_BASE.format(k)]) for k in CAPAS]
    ids = _por_id(piezas)

    # 4. Presupuesto: primero lo rehecho con vóxeles (mallas regulares, a las que les sobran triángulos en lo
    # plano); después, si hace falta, músculos de dentro afuera.
    for pid, (pos, tri) in nuevas.items():
        pos, tri = simplificar_aristas(pos, tri, TRIANGULOS_REHECHAS[pid], arista_minima=2 * ARISTA_MINIMA_MM)
        if pid in LAMINAS:
            pos = sin_cruzar(pos, ids[pid]["side"])
        ids[pid]["v"], ids[pid]["t"] = pos, tri
        remalladas[pid].append(len(tri))
        say(f"  {pid}: " + " -> ".join(f"{n:,}" for n in remalladas[pid]) + " triángulos")
    simplificadas = ajustar_presupuesto(piezas, originales)
    por_capa = triangulos_por_capa(piezas)
    if max(por_capa.values()) > MAX_TRIANGULOS_CAPA:
        raise SystemExit(f"No cabe en el presupuesto: {por_capa}. No se escribe nada.")

    # 5. Esqueleto (con los huesos de la v1: la mano y el pie de la v2 son de una pieza) y pesos
    esqueleto, _ = rig.calcular(list(originales.values()))
    for pid, w in pesos.calcular_pesos(como_se_leen(piezas), esqueleto, say).items():
        ids[pid]["pesos"] = w

    # 6. Escritura y comprobación (en un temporal: si falla, no se pisa la salida)
    salida = Path(salida)
    tmp = salida.with_name(salida.name + ".tmp")
    escribir_v2(piezas, tmp, esqueleto)
    errores = comprobar_v2(tmp)
    medidas = fidelidad(originales, leer_piezas(tmp))  # lo escrito, no lo que hay en memoria
    errores += errores_fidelidad(medidas)
    if errores:
        tmp.unlink()
        raise SystemExit("La v2 no pasa la comprobación:\n  " + "\n  ".join(errores))
    tmp.replace(salida)
    informe = dict(fidelidad=medidas, triangulos_capa=por_capa, simplificadas=simplificadas,
                   remalladas=remalladas, bytes=salida.stat().st_size)
    if imprimir:
        imprimir_informe(informe, piezas)
    return informe


def imprimir_informe(inf, piezas):
    print("\n== Informe ==")
    for kind in ("muscle", "bone"):
        d = {pid: m for pid, m in inf["fidelidad"].items() if m["kind"] == kind}
        print(f"Fidelidad con la v1, {kind} ({len(d)} piezas; peores tres de cada medida):")
        for k in ("v1->v2 media", "v1->v2 p95", "v1->v2 máx", "v2->v1 media", "v2->v1 máx", "área perdida", "contorno"):
            peores = sorted(d, key=lambda pid: -d[pid][k])[:3]
            print(f"  {k}: " + ", ".join(f"{pid} {d[pid][k]:.2f}" for pid in peores))
    for pid, ex in EXCEPCIONES_FIDELIDAD.items():
        print(f"  Excepción: {pid} " + ", ".join(f"{k} ≤ {x}" for k, x in ex.items() if k != "motivo")
              + f" ({ex['motivo']})")
    print("Rehechas con vóxeles: " + ", ".join(f"{pid} " + "->".join(f"{n:,}" for n in ns) for pid, ns in inf["remalladas"].items()))
    if inf["simplificadas"]:
        antes = sum(a for a, _ in inf["simplificadas"].values())
        despues = sum(b for _, b in inf["simplificadas"].values())
        print(f"Simplificadas para caber: {len(inf['simplificadas'])} piezas, {antes:,} -> {despues:,} triángulos")
    tipos = {}
    for p in piezas:
        tipos[p["kind"]] = tipos.get(p["kind"], 0) + len(p["t"])
    print("Triángulos por tipo: " + ", ".join(f"{k} {n:,}" for k, n in tipos.items()))
    for k, n in inf["triangulos_capa"].items():
        print(f"Capa {k}: {n:,} triángulos (máx. {MAX_TRIANGULOS_CAPA:,})")
    print(f"Tamaño: {inf['bytes']:,} B ({inf['bytes'] / 1e6:.2f} MB, máx. {MAX_BYTES / 1e6:.0f} MB)")


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8")
    if argv and argv[0] == "--check":
        if len(argv) != 2:
            raise SystemExit(__doc__)
        errores = comprobar_v2(argv[1])
        piezas = leer_piezas(argv[1]) if not errores else []
        if piezas:
            for k, n in triangulos_por_capa(piezas).items():
                print(f"Capa {k}: {n:,} triángulos")
        if errores:
            print(f"FALLA: {len(errores)} error(es)")
            for e in errores:
                print(" -", e)
            return 1
        print(f"CORRECTO: {argv[1]} ({Path(argv[1]).stat().st_size:,} B, {len(piezas)} piezas)")
        return 0
    if argv and argv[0] == "--pesos" and len(argv) == 4:
        rehacer_pesos(*argv[1:])
        print(f"Escrito {argv[3]}")
        return 0
    if len(argv) != 2:
        raise SystemExit(__doc__)
    convertir_v1(argv[0], argv[1])
    print(f"\nEscrito {argv[1]}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
