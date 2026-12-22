"""Convierte las mallas de BodyParts3D (CC BY 4.0) en un único archivo binario para la app.

Uso:  python -I convertir.py <zip> <isa_element_parts.txt> <isa_parts_list_e.txt> <salida.bin>
      python -I convertir.py --check <anatomy.bin> [--muscles <Muscles.kt>]

El zip se lee sin extraerlo. Elige las mallas con la tabla MAPA, junta las que forman cada
músculo de la app, las simplifica (agrupando vértices con numpy, con posición por cuádricas),
recalcula normales y escribe `anatomy.bin` (formato en el README). `--check` valida el binario.
El dorsal ancho y el recto abdominal (que BodyParts3D no trae) los genera `faltantes.py` y entran
por `piezas_generadas`; sus zonas de origen e inserción van a `generated_zones.json`.
"""

import json
import re
import struct
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script (faltantes.py)

# ---------------------------------------------------------------------------------------------
# Presupuesto y formato
# ---------------------------------------------------------------------------------------------
MAX_BYTES = 12_000_000          # tamaño máximo del archivo
MAX_TRIANGULOS = 350_000        # en total
MAX_VERTICES_PIEZA = 65_535     # índices u16
PRESUPUESTO_MUSCULOS = 295_000  # objetivo; la agrupación se queda ~8 % por debajo y deja hueco a los generados
PRESUPUESTO_HUESOS = 62_000
MIN_TRIANGULOS_PIEZA = 150
PESO_OTROS = 0.6                # los músculos que no son de la app llevan menos detalle
TOLERANCIA_CENTRO = 30.0        # mm: una pieza «C» tiene su centro a menos de esto del plano x = 0
MAX_TRIANGULOS_GENERADA = 4_500  # por pieza generada (dorsal ancho, recto abdominal)
GENERADOS = ("LATS", "RECTUS_ABDOMINIS")  # músculos de la app que no vienen de BodyParts3D
RUTA_ZONAS = Path(__file__).resolve().parent / "generated_zones.json"
BYTES_VERTICE = 10              # int16 x3 + int8 x3 + 1 de relleno
VERSION = 1

RUTA_MUSCLES_KT = (Path(__file__).resolve().parents[2] / "android" / "app" / "src" / "main" / "java"
                   / "com" / "estudiosgym" / "app" / "domain" / "training" / "Muscles.kt")


# ---------------------------------------------------------------------------------------------
# Tablas: qué mallas de BodyParts3D forman cada pieza
# ---------------------------------------------------------------------------------------------
# Cada fila: (clave, nombre en inglés, músculo de la app o None, tipo, centro, nombres, patrón).
#  - `nombres`: nombres de BodyParts3D sin el lado («right»/«left»), p. ej. «clavicular part of
#    pectoralis major»; `patrón`: expresión regular sobre ese mismo nombre (para manos y pies).
#  - `centro`: True junta los dos lados en una sola pieza «C» (cráneo, vértebras…).
#  - Para los músculos de la app la clave es el nombre del `Muscle` en minúsculas.
# Una pieza por clave y lado (L/R): las mallas que comparten clave se juntan en una sola.
def _m(clave, en, muscle, nombres=(), patron=None, kind="muscle", centro=False):
    return (clave, en, muscle, kind, centro, frozenset(nombres), re.compile(patron) if patron else None)


MAPA = [
    # --- Los 27 músculos de la app (LATS y RECTUS_ABDOMINIS no tienen malla: los añade faltantes.py)
    _m("chest_upper", "pectoralis major (clavicular part)", "CHEST_UPPER",
       ["clavicular part of pectoralis major"]),
    _m("chest_mid", "pectoralis major (sternocostal and abdominal parts)", "CHEST_MID",
       ["sternocostal part of pectoralis major", "abdominal part of pectoralis major"]),
    _m("serratus", "serratus anterior", "SERRATUS", ["serratus anterior"]),
    _m("teres_major", "teres major", "TERES_MAJOR", ["teres major"]),
    _m("traps_upper", "trapezius (descending part)", "TRAPS_UPPER", ["descending part of trapezius"]),
    _m("traps_mid", "trapezius (transverse and ascending parts)", "TRAPS_MID",
       ["transverse part of trapezius", "ascending part of trapezius"]),
    _m("rhomboids", "rhomboids", "RHOMBOIDS", ["rhomboid major", "rhomboid minor"]),
    _m("erectors", "erector spinae", "ERECTORS",
       ["iliocostalis cervicis", "iliocostalis thoracis", "iliocostalis lumborum",
        "longissimus capitis", "longissimus cervicis", "longissimus thoracis", "spinalis thoracis"]),
    _m("delt_front", "deltoid (clavicular part)", "DELT_FRONT", ["clavicular part of deltoid"]),
    _m("delt_side", "deltoid (acromial part)", "DELT_SIDE", ["acromial part of deltoid"]),
    _m("delt_rear", "deltoid (spinal part)", "DELT_REAR", ["spinal part of deltoid"]),
    _m("rotator_cuff", "rotator cuff", "ROTATOR_CUFF",
       ["supraspinatus", "infraspinatus muscle", "subscapularis", "teres minor"]),
    _m("biceps_brachii", "biceps brachii", "BICEPS_BRACHII",
       ["long head of biceps brachii", "short head of biceps brachii"]),
    _m("brachialis", "brachialis", "BRACHIALIS", ["brachialis"]),
    _m("triceps_brachii", "triceps brachii", "TRICEPS_BRACHII",
       ["long head of triceps brachii", "medial head of triceps brachii", "lateral head of triceps brachii"]),
    _m("forearm_flexors", "forearm flexors and pronators", "FOREARM_FLEXORS",
       ["flexor carpi radialis", "humeral head of flexor carpi ulnaris", "ulnar head of flexor carpi ulnaris",
        "palmaris longus", "humeral head of pronator teres", "ulnar head of pronator teres",
        "pronator quadratus", "flexor digitorum superficialis", "flexor digitorum profundus",
        "flexor pollicis longus"]),
    _m("forearm_extensors", "forearm extensors, supinator and brachioradialis", "FOREARM_EXTENSORS",
       ["extensor carpi radialis longus", "extensor carpi radialis brevis", "extensor carpi ulnaris",
        "extensor digitorum", "extensor digiti minimi", "extensor indicis", "extensor pollicis longus",
        "extensor pollicis brevis", "abductor pollicis longus", "supinator", "brachioradialis", "anconeus"]),
    _m("obliques", "external oblique", "OBLIQUES", ["external oblique"]),
    _m("glute_max", "gluteus maximus", "GLUTE_MAX", ["gluteus maximus"]),
    _m("glute_med", "gluteus medius and minimus", "GLUTE_MED", ["gluteus medius", "gluteus minimus"]),
    _m("quadriceps", "quadriceps femoris", "QUADRICEPS",
       ["rectus femoris", "vastus lateralis", "vastus medialis", "vastus intermedius"]),
    _m("adductors", "hip adductors and gracilis", "ADDUCTORS",
       ["adductor magnus", "adductor longus", "adductor brevis", "adductor minimus", "gracilis"]),
    _m("hamstring_muscles", "hamstrings", "HAMSTRING_MUSCLES",
       ["long head of biceps femoris", "short head of biceps femoris", "semitendinosus", "semimembranosus"]),
    _m("gastrocnemius", "gastrocnemius", "GASTROCNEMIUS",
       ["medial head of gastrocnemius", "lateral head of gastrocnemius"]),
    _m("soleus", "soleus", "SOLEUS", ["soleus"]),

    # --- Otros músculos del modelo (solo nombre, sin ficha)
    _m("pectoralis_minor", "pectoralis minor", None, ["pectoralis minor"]),
    _m("subclavius", "subclavius", None, ["subclavius"]),
    _m("serratus_posterior_superior", "serratus posterior superior", None, ["serratus posterior superior"]),
    _m("serratus_posterior_inferior", "serratus posterior inferior", None, ["serratus posterior inferior"]),
    _m("levator_scapulae", "levator scapulae", None, ["levator scapulae"]),
    _m("sternocleidomastoid", "sternocleidomastoid", None, ["sternocleidomastoid"]),
    _m("splenius_capitis", "splenius capitis", None, ["splenius capitis"]),
    _m("splenius_cervicis", "splenius cervicis", None, ["splenius cervicis"]),
    _m("scalenus_anterior", "scalenus anterior", None, ["scalenus anterior"]),
    _m("scalenus_medius", "scalenus medius", None, ["scalenus medius"]),
    _m("scalenus_posterior", "scalenus posterior", None, ["scalenus posterior"]),
    _m("semispinalis_capitis", "semispinalis capitis", None, ["semispinalis capitis"]),
    _m("semispinalis_cervicis", "semispinalis cervicis", None, ["semispinalis cervicis"]),
    _m("semispinalis_thoracis", "semispinalis thoracis", None, ["semispinalis thoracis"]),
    _m("coracobrachialis", "coracobrachialis", None, ["coracobrachialis"]),
    _m("psoas_major", "psoas major", None, ["psoas major"]),
    _m("iliacus", "iliacus", None, ["iliacus"]),
    _m("tensor_fasciae_latae", "tensor fasciae latae", None, ["tensor fasciae latae"]),
    _m("sartorius", "sartorius", None, ["sartorius"]),
    _m("pectineus", "pectineus", None, ["pectineus"]),
    _m("piriformis", "piriformis", None, ["piriformis"]),
    _m("quadratus_femoris", "quadratus femoris", None, ["quadratus femoris"]),
    _m("obturator_externus", "obturator externus", None, ["obturator externus"]),
    _m("obturator_internus", "obturator internus", None, ["obturator internus"]),
    _m("gemelli", "gemellus superior and inferior", None, ["gemellus superior", "gemellus inferior"]),
    _m("tibialis_anterior", "tibialis anterior", None, ["tibialis anterior"]),
    _m("tibialis_posterior", "tibialis posterior", None, ["tibialis posterior"]),
    _m("fibularis_longus", "fibularis longus", None, ["fibularis longus"]),
    _m("fibularis_brevis", "fibularis brevis", None, ["fibularis brevis"]),
    _m("fibularis_tertius", "fibularis tertius", None, ["fibularis tertius"]),
    _m("extensor_digitorum_longus", "extensor digitorum longus", None, ["extensor digitorum longus"]),
    _m("extensor_hallucis_longus", "extensor hallucis longus", None, ["extensor hallucis longus"]),
    _m("flexor_digitorum_longus", "flexor digitorum longus", None, ["flexor digitorum longus"]),
    _m("flexor_hallucis_longus", "flexor hallucis longus", None, ["flexor hallucis longus"]),
    _m("plantaris", "plantaris", None, ["plantaris"]),
    _m("popliteus", "popliteus", None, ["popliteus"]),

    # --- Huesos
    _m("skull", "skull", None, kind="bone", centro=True, nombres=[
        "frontal bone", "occipital bone", "sphenoid bone", "ethmoid", "vomer", "parietal bone",
        "temporal bone", "maxilla", "zygomatic bone", "nasal bone", "lacrimal bone", "palatine bone",
        "inferior nasal concha"]),
    _m("mandible", "mandible", None, ["mandible"], kind="bone", centro=True),
    _m("atlas", "atlas (C1)", None, ["atlas"], kind="bone", centro=True),
    _m("axis", "axis (C2)", None, ["axis"], kind="bone", centro=True),
    *[_m(f"c{i}", f"cervical vertebra C{i}", None, [f"{o} cervical vertebra"], kind="bone", centro=True)
      for i, o in zip(range(3, 8), ("third", "fourth", "fifth", "sixth", "seventh"))],
    *[_m(f"t{i}", f"thoracic vertebra T{i}", None, [f"{o} thoracic vertebra"], kind="bone", centro=True)
      for i, o in zip(range(1, 13), ("first", "second", "third", "fourth", "fifth", "sixth", "seventh",
                                     "eighth", "ninth", "tenth", "eleventh", "twelfth"))],
    *[_m(f"l{i}", f"lumbar vertebra L{i}", None, [f"{o} lumbar vertebra"], kind="bone", centro=True)
      for i, o in zip(range(1, 6), ("first", "second", "third", "fourth", "fifth"))],
    _m("sacrum", "sacrum", None, ["sacrum"], kind="bone", centro=True),
    _m("sternum", "sternum", None, ["manubrium", "body of sternum", "xiphoid process"], kind="bone", centro=True),
    *[_m(f"rib_{i}", f"rib {i}", None, [f"{o} rib"], kind="bone")
      for i, o in zip(range(1, 13), ("first", "second", "third", "fourth", "fifth", "sixth", "seventh",
                                     "eighth", "ninth", "tenth", "eleventh", "twelfth"))],
    _m("costal_cartilages", "costal cartilages", None, kind="bone",
       patron=r"^(first|second|third|fourth|fifth|sixth|seventh) costal cartilage$"),
    _m("clavicle", "clavicle", None, ["clavicle"], kind="bone"),
    _m("scapula", "scapula", None, ["scapula"], kind="bone"),
    _m("humerus", "humerus", None, ["humerus"], kind="bone"),
    _m("radius", "radius", None, ["radius"], kind="bone"),
    _m("ulna", "ulna", None, ["ulna"], kind="bone"),
    _m("hand_bones", "hand bones", None, kind="bone", nombres=[
        "capitate", "hamate", "lunate", "pisiform", "scaphoid", "trapezium", "trapezoid", "triquetral"],
       patron=r"^((first|second|third|fourth|fifth) metacarpal bone|(proximal|middle|distal) phalanx of "
              r"(thumb|index finger|middle finger|ring finger|little finger))$"),
    _m("hip_bone", "hip bone", None, ["hip bone"], kind="bone"),
    _m("femur", "femur", None, ["femur"], kind="bone"),
    _m("patella", "patella", None, ["patella"], kind="bone"),
    _m("tibia", "tibia", None, ["tibia"], kind="bone"),
    _m("fibula", "fibula", None, ["fibula"], kind="bone"),
    _m("foot_bones", "foot bones", None, kind="bone", nombres=[
        "calcaneus", "talus", "cuboid bone", "navicular bone of foot", "medial cuneiform bone",
        "intermediate cuneiform bone", "lateral cuneiform bone", "sesamoid bone of foot"],
       patron=r"^((first|second|third|fourth|fifth) metatarsal bone|(proximal|middle|distal) phalanx of "
              r"(big toe|second toe|third toe|fourth toe|little toe))$"),
]

# Nombre en español de cada pieza distinta. Los 27 músculos de la app usan `Muscle.label`
# (se lee de Muscles.kt) y no están aquí. Los dos lados llevan el mismo nombre.
NOMBRES = {
    "pectoralis_minor": "Pectoral menor", "subclavius": "Subclavio",
    "serratus_posterior_superior": "Serrato posterior superior",
    "serratus_posterior_inferior": "Serrato posterior inferior",
    "levator_scapulae": "Elevador de la escápula", "sternocleidomastoid": "Esternocleidomastoideo",
    "splenius_capitis": "Esplenio de la cabeza", "splenius_cervicis": "Esplenio del cuello",
    "scalenus_anterior": "Escaleno anterior", "scalenus_medius": "Escaleno medio",
    "scalenus_posterior": "Escaleno posterior",
    "semispinalis_capitis": "Semiespinoso de la cabeza", "semispinalis_cervicis": "Semiespinoso del cuello",
    "semispinalis_thoracis": "Semiespinoso del tórax",
    "coracobrachialis": "Coracobraquial", "psoas_major": "Psoas mayor", "iliacus": "Ilíaco",
    "tensor_fasciae_latae": "Tensor de la fascia lata", "sartorius": "Sartorio", "pectineus": "Pectíneo",
    "piriformis": "Piriforme", "quadratus_femoris": "Cuadrado femoral",
    "obturator_externus": "Obturador externo", "obturator_internus": "Obturador interno",
    "gemelli": "Gemelos de la cadera",
    "tibialis_anterior": "Tibial anterior", "tibialis_posterior": "Tibial posterior",
    "fibularis_longus": "Peroneo largo", "fibularis_brevis": "Peroneo corto",
    "fibularis_tertius": "Peroneo tercero", "extensor_digitorum_longus": "Extensor largo de los dedos",
    "extensor_hallucis_longus": "Extensor largo del dedo gordo",
    "flexor_digitorum_longus": "Flexor largo de los dedos", "flexor_hallucis_longus": "Flexor largo del dedo gordo",
    "plantaris": "Plantar delgado", "popliteus": "Poplíteo",
    "skull": "Cráneo", "mandible": "Mandíbula", "atlas": "Atlas (C1)", "axis": "Axis (C2)",
    "sacrum": "Sacro", "sternum": "Esternón", "costal_cartilages": "Cartílagos costales",
    "clavicle": "Clavícula", "scapula": "Escápula", "humerus": "Húmero", "radius": "Radio", "ulna": "Cúbito",
    "hand_bones": "Huesos de la mano", "hip_bone": "Hueso coxal", "femur": "Fémur", "patella": "Rótula",
    "tibia": "Tibia", "fibula": "Peroné", "foot_bones": "Huesos del pie",
    **{f"c{i}": f"Vértebra cervical C{i}" for i in range(3, 8)},
    **{f"t{i}": f"Vértebra torácica T{i}" for i in range(1, 13)},
    **{f"l{i}": f"Vértebra lumbar L{i}" for i in range(1, 6)},
    **{f"rib_{i}": f"Costilla {i}" for i in range(1, 13)},
}

# Capa de cada músculo: 0 = lo que se ve al quitar la piel; 1 = lo que queda al quitar eso;
# 2 = el resto (lo que queda tapado por la capa 1). Un músculo que va en parte tapado por uno de
# la capa 0 pasa a la 1; las piezas que juntan varias mallas llevan la capa de su parte mayor.
# Los huesos son siempre 2.
CAPAS = {
    # Capa 0: superficiales
    "chest_upper": 0, "chest_mid": 0, "traps_upper": 0, "traps_mid": 0,
    "delt_front": 0, "delt_side": 0, "delt_rear": 0,
    "biceps_brachii": 0, "triceps_brachii": 0, "forearm_flexors": 0, "forearm_extensors": 0,
    "obliques": 0, "glute_max": 0, "quadriceps": 0, "adductors": 0, "hamstring_muscles": 0,
    "gastrocnemius": 0,
    "sternocleidomastoid": 0, "tensor_fasciae_latae": 0, "sartorius": 0,
    "tibialis_anterior": 0, "fibularis_longus": 0,
    # Capa 1: tapados en parte por los superficiales
    "serratus": 1, "teres_major": 1, "rhomboids": 1, "erectors": 1, "rotator_cuff": 1, "brachialis": 1,
    "glute_med": 1, "soleus": 1,
    "pectoralis_minor": 1, "levator_scapulae": 1, "splenius_capitis": 1, "splenius_cervicis": 1,
    "scalenus_anterior": 1, "scalenus_medius": 1, "semispinalis_capitis": 1, "coracobrachialis": 1,
    "pectineus": 1, "piriformis": 1, "quadratus_femoris": 1, "fibularis_brevis": 1,
    "fibularis_tertius": 1, "extensor_digitorum_longus": 1, "extensor_hallucis_longus": 1,
    # Capa 2: profundos
    "subclavius": 2, "serratus_posterior_superior": 2, "serratus_posterior_inferior": 2,
    "scalenus_posterior": 2, "semispinalis_cervicis": 2, "semispinalis_thoracis": 2,
    "psoas_major": 2, "iliacus": 2, "obturator_externus": 2, "obturator_internus": 2, "gemelli": 2,
    "tibialis_posterior": 2, "flexor_digitorum_longus": 2, "flexor_hallucis_longus": 2,
    "plantaris": 2, "popliteus": 2,
}


# ---------------------------------------------------------------------------------------------
# Lectura de datos
# ---------------------------------------------------------------------------------------------
def leer_muscles_kt(ruta):
    """Devuelve {NOMBRE: etiqueta} del enum `Muscle` de Muscles.kt, en orden."""
    texto = Path(ruta).read_text(encoding="utf-8")
    inicio = texto.index("enum class Muscle(")
    return dict(re.findall(r'^\s+([A-Z_]+)\("([^"]+)",\s*MuscleGroup', texto[inicio:], re.M))


def separar_lado(nombre):
    """('L'|'R'|None, nombre sin el lado): «clavicular part of left deltoid» -> clavicular part of deltoid."""
    m = re.match(r"^(left|right) (.+)$", nombre)
    if m:
        return ("L" if m[1] == "left" else "R"), m[2]
    m = re.match(r"^(.+ of) (left|right) (.+)$", nombre)
    if m:
        return ("L" if m[2] == "left" else "R"), f"{m[1]} {m[3]}"
    return None, nombre


def leer_elementos(ruta_elementos, ruta_lista):
    """Filas (concepto, nombre, archivo) de isa_element_parts.txt. La lista de piezas sirve para
    comprobar que cada concepto elegido existe con el mismo nombre (avisa si no)."""
    filas = []
    for linea in Path(ruta_elementos).read_text(encoding="utf-8", errors="replace").splitlines()[1:]:
        partes = linea.split("\t")
        if len(partes) == 3:
            filas.append(tuple(partes))
    conceptos = {}
    for linea in Path(ruta_lista).read_text(encoding="utf-8", errors="replace").splitlines()[1:]:
        partes = linea.split("\t")
        if len(partes) == 3:
            conceptos[partes[0]] = partes[2]
    return filas, conceptos


def leer_obj(zf, archivo):
    """Vértices (n,3) float64 en mm y triángulos (m,3) int64 de un .obj del zip."""
    v, t = [], []
    for linea in zf.read(f"isa_BP3D_4.0_obj_99/{archivo}.obj").decode("utf-8", "replace").splitlines():
        if linea.startswith("v "):
            v.append(linea.split()[1:4])
        elif linea.startswith("f "):
            ids = [int(p.split("/")[0]) - 1 for p in linea.split()[1:]]
            for i in range(1, len(ids) - 1):  # abanico por si hubiera cuadriláteros
                t.append((ids[0], ids[i], ids[i + 1]))
    return np.array(v, dtype=np.float64), np.array(t, dtype=np.int64).reshape(-1, 3)


def volumen_firmado(v, t):
    """Volumen con signo respecto al centro de la malla: positivo si los triángulos van
    antihorarios vistos desde fuera (en un sistema de ejes de mano derecha, como el del modelo)."""
    p = v[t] - v.mean(axis=0)
    return float(np.einsum("ij,ij->i", p[:, 0], np.cross(p[:, 1], p[:, 2])).sum() / 6.0)


def elegir_mallas(filas, conceptos):
    """Asigna cada archivo de BodyParts3D a una pieza (clave, lado). Devuelve {(clave, lado): [archivos]}."""
    por_nombre = defaultdict(list)  # (lado, nombre sin lado) -> [(concepto, nombre, archivo)]
    for concepto, nombre, archivo in filas:
        lado, base = separar_lado(nombre)
        por_nombre[(lado, base)].append((concepto, nombre, archivo))
    piezas = defaultdict(list)
    usados = {}
    for (lado, base), items in por_nombre.items():
        for clave, _, _, _, centro, nombres, patron in MAPA:
            if base in nombres or (patron and patron.match(base)):
                break
        else:
            continue
        if lado is None and not centro:
            continue  # nombre de grupo sin lado: sus archivos ya están en «left …» y «right …»
        for concepto, nombre, archivo in items:
            if conceptos and conceptos.get(concepto, nombre) != nombre:
                print(f"AVISO: {archivo}: el concepto {concepto} se llama distinto en la lista de piezas", file=sys.stderr)
            if archivo in usados:
                if usados[archivo] != clave:  # si es la misma pieza es un nombre de grupo: no hace falta avisar
                    print(f"AVISO: {archivo} ({nombre}) ya estaba en {usados[archivo]}", file=sys.stderr)
                continue
            usados[archivo] = clave
            piezas[(clave, "C" if centro else lado)].append(archivo)
    return piezas


# ---------------------------------------------------------------------------------------------
# Simplificación por agrupación de vértices con posición por cuádricas
# ---------------------------------------------------------------------------------------------
def _ids_celda(v, malla, origen, s):
    """Una celda de lado s por vértice, separada por malla de origen (no se mezclan mallas vecinas)."""
    q = np.floor((v - origen) / s).astype(np.int64)
    clave = (malla.astype(np.int64) << 51) | (q[:, 0] << 34) | (q[:, 1] << 17) | q[:, 2]
    return np.unique(clave, return_inverse=True)[1].reshape(-1)


def _triangulos_validos(cid, t):
    a = cid[t]
    return (a[:, 0] != a[:, 1]) & (a[:, 1] != a[:, 2]) & (a[:, 0] != a[:, 2])


def simplificar(v, t, malla, objetivo):
    """Reduce (v, t) a unos `objetivo` triángulos. `malla` = índice de la malla de origen de cada vértice."""
    if len(t) <= objetivo:
        return compactar(v, t)
    origen = v.min(axis=0)
    ancho = float((v.max(axis=0) - origen).max()) + 1e-6
    lo, hi = np.log(ancho / 100_000), np.log(ancho)
    for _ in range(16):  # búsqueda binaria del lado de celda
        medio = (lo + hi) / 2
        n = _triangulos_validos(_ids_celda(v, malla, origen, np.exp(medio)), t).sum()
        if n > objetivo:
            lo = medio
        else:
            hi = medio
    s = np.exp(hi)
    cid = _ids_celda(v, malla, origen, s)
    k = cid.max() + 1
    # Cuádrica de cada celda: suma de los planos de sus triángulos, ponderada por el área.
    p = v[t]
    n = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    area = np.linalg.norm(n, axis=1) / 2
    bueno = area > 1e-12
    n = n[bueno] / (2 * area[bueno, None])
    w = area[bueno]
    p0 = p[bueno, 0]
    nn = np.einsum("ij,ik->ijk", n, n) * w[:, None, None]
    nd = n * (np.einsum("ij,ij->i", n, p0) * w)[:, None]
    A = np.zeros((k, 3, 3))
    b = np.zeros((k, 3))
    peso = np.zeros(k)
    for j in range(3):
        c = cid[t[bueno, j]]
        for r in range(3):
            b[:, r] += np.bincount(c, nd[:, r], k)
            for q in range(3):
                A[:, r, q] += np.bincount(c, nn[:, r, q], k)
        peso += np.bincount(c, w, k)
    cuenta = np.bincount(cid, minlength=k).astype(np.float64)
    centro = np.stack([np.bincount(cid, v[:, d], k) for d in range(3)], axis=1) / cuenta[:, None]
    eps = 0.05 * peso + 1e-9  # tira hacia el centro de la celda donde el plano no decide
    A += eps[:, None, None] * np.eye(3)
    b += eps[:, None] * centro
    x = np.linalg.solve(A, b[..., None])[..., 0]
    x = np.clip(x, centro - 0.75 * s, centro + 0.75 * s)  # que no se escape de su celda
    nt = cid[t]
    ok = _triangulos_validos(cid, t)
    nt = nt[ok]
    # Triángulos repetidos (mismos tres vértices): se queda uno.
    _, primero = np.unique(np.sort(nt, axis=1), axis=0, return_index=True)
    return compactar(x, nt[np.sort(primero)])


def compactar(v, t):
    """Quita los vértices sin usar y los triángulos degenerados."""
    t = t[(t[:, 0] != t[:, 1]) & (t[:, 1] != t[:, 2]) & (t[:, 0] != t[:, 2])]
    usados, nuevo = np.unique(t, return_inverse=True)
    return v[usados], nuevo.reshape(-1, 3)


def calcular_normales(v, t):
    """Normales por vértice, media ponderada por el área de los triángulos vecinos."""
    p = v[t]
    n = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    out = np.zeros_like(v)
    for d in range(3):
        for j in range(3):
            out[:, d] += np.bincount(t[:, j], n[:, d], len(v))
    largo = np.linalg.norm(out, axis=1, keepdims=True)
    return np.where(largo > 1e-12, out / np.maximum(largo, 1e-12), [0.0, 0.0, 1.0])


def repartir(piezas, presupuesto, pesos):
    """Triángulos objetivo por pieza: reparto por área^0,85 sin pasar de lo que tiene cada una."""
    claves = list(piezas)
    area = np.array([piezas[c]["area"] for c in claves]) ** 0.85 * np.array([pesos[c] for c in claves])
    tope = np.array([int(0.9 * piezas[c]["triangulos"]) for c in claves], dtype=float)
    objetivo = np.zeros(len(claves))
    libre = np.ones(len(claves), bool)
    resto = float(presupuesto)
    for _ in range(20):
        base = resto * area * libre / area[libre].sum()
        pasa = libre & (np.maximum(base, MIN_TRIANGULOS_PIEZA) >= tope)
        if not pasa.any():
            objetivo[libre] = np.maximum(base[libre], MIN_TRIANGULOS_PIEZA)
            break
        objetivo[pasa] = tope[pasa]
        libre &= ~pasa
        resto = presupuesto - objetivo.sum()
    return {c: int(max(o, MIN_TRIANGULOS_PIEZA)) for c, o in zip(claves, objetivo)}


# ---------------------------------------------------------------------------------------------
# Construcción del modelo
# ---------------------------------------------------------------------------------------------
def nombre_es(clave, muscle, etiquetas):
    return etiquetas[muscle] if muscle else NOMBRES[clave]


def construir(ruta_zip, ruta_elementos, ruta_lista, etiquetas):
    filas, conceptos = leer_elementos(ruta_elementos, ruta_lista)
    elegidas = elegir_mallas(filas, conceptos)
    fila_mapa = {f[0]: f for f in MAPA}
    for clave, _, muscle, kind, *_ in MAPA:
        assert kind == "bone" or clave in CAPAS, f"falta la capa de {clave}"
        assert muscle or clave in NOMBRES, f"falta el nombre en español de {clave}"
        assert not muscle or muscle in etiquetas, f"{muscle} no es un Muscle"
    crudas = {}
    volteadas = 0
    with zipfile.ZipFile(ruta_zip) as zf:
        for (clave, lado), archivos in sorted(elegidas.items(), key=lambda it: ([f[0] for f in MAPA].index(it[0][0]), it[0][1])):
            vs, ts, ms, off, area = [], [], [], 0, 0.0
            for i, archivo in enumerate(sorted(archivos)):
                try:
                    v, t = leer_obj(zf, archivo)
                except KeyError:
                    raise SystemExit(f"ERROR: falta {archivo}.obj en el zip (pieza {clave}_{lado}); "
                                     "¿es el zip correcto?") from None
                if len(t) == 0:
                    continue
                if volumen_firmado(v, t) < 0:  # orientación: los triángulos deben mirar hacia fuera
                    t = t[:, [0, 2, 1]]
                    volteadas += 1
                p = v[t]
                area += float(np.linalg.norm(np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0]), axis=1).sum() / 2)
                vs.append(v); ts.append(t + off); ms.append(np.full(len(v), i)); off += len(v)
            if vs:
                crudas[(clave, lado)] = dict(v=np.concatenate(vs), t=np.concatenate(ts), malla=np.concatenate(ms),
                                              area=area, triangulos=sum(len(t) for t in ts), archivos=len(archivos))
    print(f"Mallas leídas: {sum(len(a) for a in elegidas.values())} archivos en {len(crudas)} piezas; "
          f"{volteadas} mallas con la orientación invertida y corregidas; "
          f"{sum(p['triangulos'] for p in crudas.values()):,} triángulos sin simplificar")
    piezas = []
    for tipo, presupuesto in (("muscle", PRESUPUESTO_MUSCULOS), ("bone", PRESUPUESTO_HUESOS)):
        grupo = {c: p for c, p in crudas.items() if fila_mapa[c[0]][3] == tipo}
        pesos = {c: 1.0 if fila_mapa[c[0]][2] or tipo == "bone" else PESO_OTROS for c in grupo}
        objetivos = repartir(grupo, presupuesto, pesos)
        for (clave, lado), p in grupo.items():
            v, t = simplificar(p["v"], p["t"], p["malla"], objetivos[(clave, lado)])
            _, en, muscle, kind, *_ = fila_mapa[clave]
            prefijo = {"L": "left ", "R": "right ", "C": ""}[lado]
            piezas.append(dict(id=f"{clave}_{lado}", nameEn=prefijo + en,
                               nameEs=nombre_es(clave, muscle, etiquetas), kind=kind, muscle=muscle,
                               side=lado, layer=CAPAS.get(clave, 2) if kind == "muscle" else 2,
                               generated=False, v=v, t=t, clave=clave, crudos=p["triangulos"]))
    orden = {f[0]: i for i, f in enumerate(MAPA)}
    piezas.sort(key=lambda p: (orden[p["clave"]], p["side"]))
    # PUNTO DE ENGANCHE: aquí se añaden las piezas que no vienen de BodyParts3D (dorsal ancho y
    # recto abdominal). Cada una es un dict como los de arriba, con `generated=True`.
    piezas += piezas_generadas(piezas, etiquetas)
    return piezas


def _mallas_por_id(piezas):
    """({id: (v, t)} de huesos, {id: (v, t)} de músculos) de las piezas ya simplificadas."""
    huesos = {p["id"]: (p["v"], p["t"]) for p in piezas if p["kind"] == "bone"}
    musculos = {p["id"]: (p["v"], p["t"]) for p in piezas if p["kind"] == "muscle"}
    return huesos, musculos


def piezas_generadas(piezas, etiquetas):
    """Piezas extra ya construidas (id, nameEn, nameEs, kind, muscle, side, layer, generated=True,
    v en mm, t antihorarios): dorsal ancho y recto abdominal, que hace `faltantes.py` apoyándolos
    sobre los huesos y músculos ya simplificados. No pasan por la simplificación."""
    import faltantes  # noqa: PLC0415 (mismo directorio)
    huesos, musculos = _mallas_por_id(piezas)
    return faltantes.piezas(huesos, musculos, etiquetas)


def escribir_zonas(piezas, ruta):
    """Escribe `generated_zones.json` (zonas de origen e inserción del lado derecho de los
    músculos generados) para la tarea de zonas."""
    import faltantes  # noqa: PLC0415
    huesos, musculos = _mallas_por_id([p for p in piezas if not p["generated"]])
    datos = faltantes.zonas(huesos, musculos)
    Path(ruta).write_text(json.dumps(datos, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# ---------------------------------------------------------------------------------------------
# Escritura del binario
# ---------------------------------------------------------------------------------------------
def escribir(piezas, ruta):
    zona_v, zona_i, cabecera = bytearray(), bytearray(), []
    todos = np.concatenate([p["v"] for p in piezas])
    for p in piezas:
        v, t = p["v"], p["t"].astype(np.int64)
        if len(v) > MAX_VERTICES_PIEZA:
            raise SystemExit(f"{p['id']}: {len(v)} vértices, el máximo es {MAX_VERTICES_PIEZA}")
        lo, hi = np.floor(v.min(axis=0) * 1000) / 1000, np.ceil(v.max(axis=0) * 1000) / 1000
        rango = np.where(hi > lo, hi - lo, 1.0)
        q = np.clip(np.rint((v - lo) / rango * 65535) - 32768, -32768, 32767).astype("<i2")
        n = np.clip(np.rint(calcular_normales(v, t) * 127), -127, 127).astype("i1")
        reg = np.zeros(len(v), dtype=[("p", "<i2", 3), ("n", "i1", 3), ("r", "u1")])
        reg["p"], reg["n"] = q, n
        assert reg.dtype.itemsize == BYTES_VERTICE
        cabecera.append(dict(
            id=p["id"], nameEn=p["nameEn"], nameEs=p["nameEs"], kind=p["kind"], muscle=p["muscle"],
            side=p["side"], layer=p["layer"], generated=p["generated"],
            min=[float(x) for x in lo], max=[float(x) for x in hi],
            vertexOffset=len(zona_v), vertexCount=len(v), indexOffset=len(zona_i), indexCount=int(t.size)))
        zona_v += reg.tobytes()
        zona_i += t.astype("<u2").tobytes()
    cab = dict(version=VERSION, vertexStride=BYTES_VERTICE,
               min=[float(x) for x in np.floor(todos.min(axis=0))], max=[float(x) for x in np.ceil(todos.max(axis=0))],
               vertexBytes=len(zona_v), indexBytes=len(zona_i), pieces=cabecera)
    js = json.dumps(cab, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    relleno = b"\0" * (-len(js) % 4)  # ceros hasta múltiplo de 4; no cuentan en H
    Path(ruta).write_bytes(b"ANAT" + struct.pack("<I", len(js)) + js + relleno + bytes(zona_v) + bytes(zona_i))


# ---------------------------------------------------------------------------------------------
# Lectura y comprobación del binario
# ---------------------------------------------------------------------------------------------
def leer_bin(ruta):
    """(cabecera, memoria de vértices, memoria de índices) de un anatomy.bin."""
    datos = Path(ruta).read_bytes()
    if datos[:4] != b"ANAT":
        raise ValueError("no empieza por ANAT")
    (h,) = struct.unpack_from("<I", datos, 4)
    cab = json.loads(datos[8:8 + h].decode("utf-8"))
    ini = 8 + h + (-h % 4)
    return cab, datos[ini:ini + cab["vertexBytes"]], datos[ini + cab["vertexBytes"]:], len(datos), h


def decodificar(pieza, zona_v, zona_i, stride):
    """(posiciones float64 (n,3) en mm, normales (n,3), triángulos (m,3)) de una pieza."""
    n = pieza["vertexCount"]
    crudo = np.frombuffer(zona_v, dtype=np.uint8, count=n * stride, offset=pieza["vertexOffset"]).reshape(n, stride)
    q = np.ascontiguousarray(crudo[:, :6]).view("<i2").reshape(n, 3).astype(np.float64)
    nor = crudo[:, 6:9].astype(np.int8).astype(np.float64) / 127.0
    lo, hi = np.array(pieza["min"]), np.array(pieza["max"])
    pos = lo + (q + 32768) / 65535 * (hi - lo)
    idx = np.frombuffer(zona_i, dtype="<u2", count=pieza["indexCount"], offset=pieza["indexOffset"]).astype(np.int64)
    return pos, nor, idx.reshape(-1, 3)


def aristas_incoherentes(tri):
    """(aristas dirigidas repetidas, aristas dirigidas sin su inversa) de una malla. En una malla
    cerrada y con todos los triángulos en el mismo sentido las dos cuentas son 0."""
    e = np.concatenate([tri[:, [0, 1]], tri[:, [1, 2]], tri[:, [2, 0]]]).astype(np.int64)
    clave = e[:, 0] * (MAX_VERTICES_PIEZA + 1) + e[:, 1]
    unicas, cuenta = np.unique(clave, return_counts=True)
    inversa = np.unique(e[:, 1] * (MAX_VERTICES_PIEZA + 1) + e[:, 0])
    return int((cuenta > 1).sum()), int((~np.isin(unicas, inversa)).sum())


def comprobar(ruta, ruta_kt=RUTA_MUSCLES_KT):
    """Valida el binario. Devuelve la lista de errores (vacía si todo está bien) e imprime el resumen."""
    errores, avisos = [], []
    etiquetas = leer_muscles_kt(ruta_kt)
    try:
        cab, zona_v, zona_i, total, h = leer_bin(ruta)
    except Exception as e:  # archivo ilegible
        return [f"no se puede leer {ruta}: {e}"]
    if cab.get("version") == 2:  # la que lleva la app: la valida quien la escribe
        import cuerpo  # aquí y no arriba: cuerpo.py importa este módulo

        return cuerpo.comprobar_v2(ruta, ruta_kt)
    stride = cab.get("vertexStride", BYTES_VERTICE)
    if cab.get("version") != VERSION:
        errores.append(f"versión {cab.get('version')}, se esperaba {VERSION}")
    if total > MAX_BYTES:
        errores.append(f"tamaño {total:,} B > {MAX_BYTES:,} B")
    if (8 + h + (-h % 4) + cab["vertexBytes"] + cab["indexBytes"]) != total:
        errores.append("longitudes de cabecera, vértices e índices no cuadran con el tamaño del archivo")
    elif any(Path(ruta).read_bytes()[8 + h:8 + h + (-h % 4)]):
        errores.append("el relleno tras la cabecera no son ceros")
    triangulos, vistos, muscles_con_malla = 0, set(), defaultdict(int)
    lados_vistos = set()
    gmin, gmax = np.array(cab["min"], float), np.array(cab["max"], float)
    siguiente_v = siguiente_i = 0
    for p in cab["pieces"]:
        nombre = p.get("id", "?")
        if nombre in vistos:
            errores.append(f"{nombre}: id repetido")
        vistos.add(nombre)
        if not str(p.get("nameEs", "")).strip():
            errores.append(f"{nombre}: nameEs vacío")
        if p["kind"] not in ("muscle", "bone"):
            errores.append(f"{nombre}: kind {p['kind']}")
        if p["muscle"] is not None and p["muscle"] not in etiquetas:
            errores.append(f"{nombre}: muscle {p['muscle']} no es un Muscle")
        if p["kind"] == "bone" and p["muscle"] is not None:
            errores.append(f"{nombre}: un hueso no puede llevar muscle")
        if p["layer"] not in (0, 1, 2):
            errores.append(f"{nombre}: layer {p['layer']}")
        if p["kind"] == "bone" and p["layer"] != 2:
            errores.append(f"{nombre}: un hueso tiene que ir en la capa 2 (tiene {p['layer']})")
        if p["muscle"] is not None:
            if (p["muscle"], p["side"]) in lados_vistos:
                errores.append(f"{nombre}: hay dos piezas de {p['muscle']} en el lado {p['side']}")
            lados_vistos.add((p["muscle"], p["side"]))
        if (np.array(p["min"]) < gmin - 1e-6).any() or (np.array(p["max"]) > gmax + 1e-6).any():
            errores.append(f"{nombre}: su caja se sale del min/max global de la cabecera")
        if p["generated"] and p["indexCount"] // 3 > MAX_TRIANGULOS_GENERADA:
            errores.append(f"{nombre}: pieza generada con {p['indexCount'] // 3} triángulos > {MAX_TRIANGULOS_GENERADA}")
        if p["side"] not in ("L", "R", "C"):
            errores.append(f"{nombre}: side {p['side']}")
        if p["vertexCount"] > MAX_VERTICES_PIEZA:
            errores.append(f"{nombre}: {p['vertexCount']} vértices > {MAX_VERTICES_PIEZA}")
        if p["indexCount"] % 3:
            errores.append(f"{nombre}: indexCount no es múltiplo de 3")
        if p["vertexOffset"] != siguiente_v or p["indexOffset"] != siguiente_i:
            errores.append(f"{nombre}: las piezas no van seguidas en las zonas")
        siguiente_v = p["vertexOffset"] + p["vertexCount"] * stride
        siguiente_i = p["indexOffset"] + p["indexCount"] * 2
        if siguiente_v > cab["vertexBytes"] or siguiente_i > cab["indexBytes"]:
            errores.append(f"{nombre}: se sale de su zona")
            continue
        pos, nor, tri = decodificar(p, zona_v, zona_i, stride)
        triangulos += len(tri)
        if len(tri) and (tri.max() >= p["vertexCount"] or tri.min() < 0):
            errores.append(f"{nombre}: hay índices fuera de rango")
            continue
        cx = (p["min"][0] + p["max"][0]) / 2
        if (p["side"] == "L" and cx <= 0) or (p["side"] == "R" and cx >= 0) or (
                p["side"] == "C" and abs(cx) > TOLERANCIA_CENTRO):
            errores.append(f"{nombre}: side {p['side']} pero el centro está en x = {cx:.1f}")
        if not np.isfinite(pos).all() or (len(nor) and abs(np.linalg.norm(nor, axis=1) - 1).max() > 0.2):
            errores.append(f"{nombre}: posiciones o normales no válidas")
        if len(tri):
            q = pos[tri]
            ab = np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0])
            if (np.linalg.norm(ab, axis=1) < 1e-9).any():
                avisos.append(f"{nombre}: triángulos sin área")
            if p["generated"]:
                # las piezas generadas son láminas cerradas: cada arista dirigida una sola vez y
                # con su inversa (las de BodyParts3D, tras la agrupación de vértices, no lo cumplen
                # del todo y no se exige)
                dup, sueltas = aristas_incoherentes(tri)
                if dup or sueltas:
                    errores.append(f"{nombre}: malla generada no cerrada o con triángulos al revés "
                                   f"({dup} aristas dirigidas repetidas, {sueltas} sin su inversa)")
            vol = volumen_firmado(pos, tri)
            if vol < 0:
                avisos.append(f"{nombre}: orientación dudosa (volumen {vol:.0f} < 0)")
        if p["muscle"]:
            muscles_con_malla[p["muscle"]] += 1
    if triangulos > MAX_TRIANGULOS:
        errores.append(f"{triangulos:,} triángulos > {MAX_TRIANGULOS:,}")
    mus = sum(1 for p in cab["pieces"] if p["kind"] == "muscle")
    print(f"{ruta}: {total:,} B ({total / 1e6:.2f} MB), {triangulos:,} triángulos, "
          f"{sum(p['vertexCount'] for p in cab['pieces']):,} vértices, {len(cab['pieces'])} piezas "
          f"({mus} de músculo, {len(cab['pieces']) - mus} de hueso)")
    sin = [m for m in etiquetas if m not in muscles_con_malla]
    print(f"Músculos de la app con pieza: {len(etiquetas) - len(sin)}/{len(etiquetas)}"
          + (f"; sin pieza: {', '.join(sin)}" if sin else ""))
    if sin:
        errores.append(f"músculos de la app sin pieza: {', '.join(sin)}")
    for m in GENERADOS:
        ps = [p for p in cab["pieces"] if p["muscle"] == m]
        if sorted(p["side"] for p in ps) != ["L", "R"] or not all(p["generated"] for p in ps):
            errores.append(f"{m}: tiene que haber una pieza por lado (L y R) y las dos con generated = true")
    for a in avisos:
        print("AVISO:", a)
    return errores


def tabla_cobertura(piezas, etiquetas):
    """Imprime, para cada uno de los músculos de la app, sus piezas y triángulos por lado.
    Devuelve los que no tienen ninguna."""
    print(f"\n{'Músculo':<20}{'Etiqueta':<28}{'Izq (tris)':>12}{'Der (tris)':>12}")
    sin = []
    for m, etiqueta in etiquetas.items():
        info = {}
        for lado in "LR":
            ps = [p for p in piezas if p["muscle"] == m and p["side"] == lado]
            info[lado] = f"{len(ps)} ({sum(len(p['t']) for p in ps):,})" if ps else "-"
        if info["L"] == "-" and info["R"] == "-":
            sin.append(m)
        print(f"{m:<20}{etiqueta:<28}{info['L']:>12}{info['R']:>12}" + ("   <- SIN MALLA" if m in sin else ""))
    return sin


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8")
    ruta_kt = RUTA_MUSCLES_KT
    if "--muscles" in argv:
        i = argv.index("--muscles")
        ruta_kt = argv[i + 1]
        del argv[i:i + 2]
    if argv and argv[0] == "--check":
        if len(argv) != 2:
            raise SystemExit(__doc__)
        errores = comprobar(argv[1], ruta_kt)
        if errores:
            print(f"FALLA: {len(errores)} error(es)")
            for e in errores:
                print(" -", e)
            return 1
        print("CORRECTO: todas las comprobaciones pasan")
        return 0
    if len(argv) != 4:
        raise SystemExit(__doc__)
    etiquetas = leer_muscles_kt(ruta_kt)
    piezas = construir(*argv[:3], etiquetas)
    sin = tabla_cobertura(piezas, etiquetas)
    if sin:
        print(f"\nFALTAN músculos: {sin}. No se escribe nada.")
        return 2
    # primero las zonas: si fallan, no queda un .bin nuevo junto a un JSON viejo
    escribir_zonas(piezas, RUTA_ZONAS)
    escribir(piezas, argv[3])
    print(f"\nEscrito {argv[3]} y {RUTA_ZONAS.name}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
