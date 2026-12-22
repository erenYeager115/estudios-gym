"""Cuerpo nuevo (anatomy.bin versión 2) a partir del anatomy.bin v1 actual.

Uso:  python -I cuerpo.py <entrada_v1.bin> <salida_v2.bin>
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
     También se rehacen con vóxeles el cráneo, la mandíbula y los oblicuos.
  5. Si no cabe en el presupuesto, simplifica primero los músculos de la capa 2, después vértebras
     y costillas, después los de la capa 1 y al final los de la capa 0.
  6. Escribe la v2 (formato en el README) e imprime el informe.
"""

import json
import re
import struct
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
import convertir  # noqa: E402

VERSION = 2
BYTES_VERTICE = 10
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
REMALLADAS = MANOS_PIES + CRANEO + OBLICUOS  # se rehacen enteras con vóxeles (no se suavizan vértice a vértice)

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
# Oblicuos: su malla v1 son láminas finas que se atraviesan (de ahí las manchas). Se rehacen con vóxeles
# de 3 mm (malla de 6 mm), 1 paso de grosor extra y ese grosor de vuelta hacia dentro.
OBLICUOS_VOXEL_MM = 3.0
OBLICUOS_SUB = 2
OBLICUOS_DENTRO_MM = 1.5
OBJETIVO_TRIANGULOS = 347_000  # se apunta algo por debajo del máximo (la agrupación no es exacta)


def grupo_de(pieza_id):
    """Grupo de un músculo (tabla GRUPOS) a partir de su id. ValueError si no encaja en ninguno."""
    clave = re.sub(r"_[LRC]$", "", pieza_id)
    for g, patron in _GRUPOS_RE:
        if patron.fullmatch(clave):
            return g
    raise ValueError(f"{pieza_id}: músculo sin grupo (no encaja en ninguna fila de GRUPOS)")


# ---------------------------------------------------------------------------------------------
# Mallas: soldar, vecinos, suavizado de Taubin
# ---------------------------------------------------------------------------------------------
def soldar(pos, tri, tol=0.05):
    """Junta los vértices que están en la misma posición (a `tol` mm). Devuelve (posiciones
    soldadas, índice soldado de cada vértice, triángulos con índices soldados)."""
    clave = np.round(pos / tol).astype(np.int64)
    _, primero, inv = np.unique(clave, axis=0, return_index=True, return_inverse=True)
    inv = inv.reshape(-1)
    return pos[primero].copy(), inv, inv[tri]


def aristas(tri):
    """(aristas únicas (a < b), cuántos triángulos tiene cada una)."""
    e = np.concatenate([tri[:, [0, 1]], tri[:, [1, 2]], tri[:, [2, 0]]])
    e = np.sort(e, axis=1)
    return np.unique(e, axis=0, return_counts=True)


def taubin(pos, tri, iteraciones, lam=0.5, mu=-0.53, fijos=None, solo_normal=True, tope=None):
    """Suavizado de Taubin (un paso λ y otro μ por iteración, pesos uniformes). Suelda antes los
    vértices que comparten posición; los vértices de bordes abiertos (aristas de un solo triángulo)
    no se mueven. Devuelve las posiciones nuevas, una por vértice de entrada."""
    pos = np.asarray(pos, np.float64)
    if iteraciones <= 0 or not len(tri):
        return pos.copy()
    P, inv, tw = soldar(pos, np.asarray(tri, np.int64))
    tw = tw[(tw[:, 0] != tw[:, 1]) & (tw[:, 1] != tw[:, 2]) & (tw[:, 0] != tw[:, 2])]
    e, cuenta = aristas(tw)
    m = len(P)
    quieto = np.zeros(m, bool)
    quieto[e[cuenta == 1].reshape(-1)] = True
    if fijos is not None:
        quieto[inv[np.asarray(fijos)]] = True
    a = np.concatenate([e[:, 0], e[:, 1]])
    b = np.concatenate([e[:, 1], e[:, 0]])
    grado = np.bincount(a, minlength=m).astype(np.float64)
    mueve = (~quieto) & (grado > 0)
    g = np.maximum(grado, 1)[:, None]
    P0 = P.copy()
    for _ in range(iteraciones):
        for f in (lam, mu):
            suma = np.zeros_like(P)
            for d in range(3):
                suma[:, d] = np.bincount(a, P[b, d], m)
            delta = suma / g - P
            if solo_normal:
                # Solo la componente normal: el vértice no resbala por la superficie (en mallas con
                # triángulos largos, p. ej. la diáfisis de la tibia, el Laplaciano uniforme lo
                # arrastraría decenas de mm a lo largo del hueso).
                nor = convertir.calcular_normales(P, tw)
                delta = nor * np.einsum("ij,ij->i", delta, nor)[:, None]
            P = P + f * delta * mueve[:, None]
            if tope is not None:  # ningún vértice se aleja más de `tope` mm de donde estaba
                desv = P - P0
                largo = np.linalg.norm(desv, axis=1, keepdims=True)
                P = P0 + desv * np.minimum(1.0, tope / np.maximum(largo, 1e-12))
    return P[inv]


# ---------------------------------------------------------------------------------------------
# Vóxeles
# ---------------------------------------------------------------------------------------------
# Una rejilla es (origen, lado, forma): el punto (i, j, k) está en origen + (i, j, k) · lado.
def rejilla(lo, hi, lado, margen):
    origen = np.asarray(lo, np.float64) - margen
    forma = tuple(int(x) for x in np.ceil((np.asarray(hi) + margen - origen) / lado) + 1)
    return origen, float(lado), forma


def rasterizar(rej, pos, tri, g=None):
    """Marca los puntos de la rejilla más cercanos a la superficie de los triángulos (muestreo con
    paso ≤ lado/2, así la superficie queda sin agujeros)."""
    origen, lado, forma = rej
    if g is None:
        g = np.zeros(forma, bool)
    p = np.asarray(pos, np.float64)[np.asarray(tri, np.int64)]
    if not len(p):
        return g
    largo = np.max(np.linalg.norm(p - np.roll(p, 1, axis=1), axis=2), axis=1)
    k = np.maximum(1, np.ceil(largo / (0.5 * lado))).astype(np.int64)
    for kk in np.unique(k):
        sel = p[k == kk]
        i, j = np.meshgrid(np.arange(kk + 1), np.arange(kk + 1), indexing="ij")
        ok = i + j <= kk
        u, w = i[ok] / kk, j[ok] / kk  # baricéntricas
        for ini in range(0, len(sel), max(1, 200_000 // len(u))):
            q = sel[ini:ini + max(1, 200_000 // len(u))]
            pts = (q[:, None, 0] * (1 - u - w)[None, :, None] + q[:, None, 1] * u[None, :, None]
                   + q[:, None, 2] * w[None, :, None]).reshape(-1, 3)
            idx = np.rint((pts - origen) / lado).astype(np.int64)
            dentro = np.all((idx >= 0) & (idx < np.array(forma)), axis=1)
            idx = idx[dentro]
            g[idx[:, 0], idx[:, 1], idx[:, 2]] = True
    return g


def _desplazar(g, eje, paso):
    """g desplazado `paso` puntos a lo largo de `eje` (lo que entra por el borde es False)."""
    out = np.zeros_like(g)
    a = [slice(None)] * 3
    b = [slice(None)] * 3
    if paso > 0:
        a[eje], b[eje] = slice(paso, None), slice(None, -paso)
    else:
        a[eje], b[eje] = slice(None, paso), slice(-paso, None)
    out[tuple(a)] = g[tuple(b)]
    return out


def dilatar(g, n):
    """n pasos de dilatación, alternando vecindad de 6 y de 18 (más redondo que solo una)."""
    for it in range(n):
        h = g.copy()
        for eje in range(3):
            for paso in (1, -1):
                h |= _desplazar(g, eje, paso)
        if it % 2:
            for e1 in range(3):
                e2 = (e1 + 1) % 3
                for p1 in (1, -1):
                    for p2 in (1, -1):
                        h |= _desplazar(_desplazar(g, e1, p1), e2, p2)
        g = h
    return g


def erosionar(g, n):
    return ~dilatar(~g, n)


def exterior(g):
    """Puntos libres conectados (vecindad de 6) con el borde de la rejilla."""
    libre = ~g
    fuera = np.zeros_like(g)
    for eje in range(3):  # semillas: las caras de la rejilla
        a = [slice(None)] * 3
        for borde in (0, -1):
            a[eje] = borde
            fuera[tuple(a)] = libre[tuple(a)]
    while True:
        antes = int(fuera.sum())
        for eje in range(3):
            for invertir in (False, True):
                f = np.flip(fuera, eje) if invertir else fuera
                s = np.flip(g, eje) if invertir else g
                forma = [1, 1, 1]
                forma[eje] = g.shape[eje]
                idx = np.arange(g.shape[eje]).reshape(forma)
                ult_fuera = np.maximum.accumulate(np.where(f, idx, -1), axis=eje)
                ult_solido = np.maximum.accumulate(np.where(s, idx, -1), axis=eje)
                nuevo = (ult_fuera > ult_solido) & ~s
                fuera |= np.flip(nuevo, eje) if invertir else nuevo
        if int(fuera.sum()) == antes:
            return fuera


def rellenar(g):
    """g con los huecos interiores rellenos (todo lo que no se alcanza desde fuera)."""
    return ~exterior(g)


def difuminar(g, pasos=1):
    """Campo en [0, 1]: media binomial 1-2-1 en los tres ejes (`pasos` veces)."""
    f = g.astype(np.float32)
    for _ in range(pasos):
        for eje in range(3):
            f = 0.5 * f + 0.25 * (np.roll(f, 1, eje) + np.roll(f, -1, eje))
    return f


# ---------------------------------------------------------------------------------------------
# Superficie: surface nets sin aristas raras
# ---------------------------------------------------------------------------------------------
def _esquina(d, dx, dy, dz):
    """Máscara de la esquina (dx, dy, dz) de cada celda: valor de d en p + (dx, dy, dz)."""
    for eje, desp in ((0, dx), (1, dy), (2, dz)):
        if desp:
            d = _desplazar(d, eje, -1)
    return d


def _a_esquina(m, dx, dy, dz):
    """Lleva una máscara de celdas a los puntos de su esquina (dx, dy, dz)."""
    for eje, desp in ((0, dx), (1, dy), (2, dz)):
        if desp:
            m = _desplazar(m, eje, 1)
    return m


def _quitar_ambiguos(dentro):
    """Añade puntos a `dentro` hasta que ninguna cara de celda tenga dos esquinas dentro en
    diagonal (y las otras dos fuera) y ninguna celda tenga solo dos esquinas opuestas por el centro
    dentro (o solo dos fuera). Así cada arista de la malla queda en exactamente dos triángulos y
    cada vértice en un solo abanico. Devuelve la máscara nueva."""
    d = dentro.copy()
    for _ in range(200):
        cambio = False
        for a in range(3):
            b = (a + 1) % 3
            off = [0, 0, 0]
            off[a] = 1
            c10 = _esquina(d, *off)
            off2 = [0, 0, 0]
            off2[b] = 1
            c01 = _esquina(d, *off2)
            off3 = [x + y for x, y in zip(off, off2)]
            c11 = _esquina(d, *off3)
            amb1 = d & c11 & ~c10 & ~c01
            amb2 = ~d & ~c11 & c10 & c01
            if amb1.any():
                d |= _a_esquina(amb1, *off)  # se mete dentro la esquina (1, 0) de la cara
                cambio = True
            if amb2.any():
                d |= amb2  # se mete dentro la esquina (0, 0)
                cambio = True
        offs = [((i >> 2) & 1, (i >> 1) & 1, i & 1) for i in range(8)]
        esq = [_esquina(d, *o) for o in offs]
        n = sum(e.astype(np.int8) for e in esq)
        for i in range(4):  # diagonales del cubo: esquinas i y 7 - i
            solas = (n == 2) & esq[i] & esq[7 - i]
            if solas.any():  # se mete dentro la vecina en x de la esquina i
                dx, dy, dz = offs[i]
                d |= _a_esquina(solas, 1 - dx, dy, dz)
                cambio = True
            huecos = (n == 6) & ~esq[i] & ~esq[7 - i]
            if huecos.any():  # se mete dentro la propia esquina i
                d |= _a_esquina(huecos, *offs[i])
                cambio = True
        if not cambio:
            return d
    raise RuntimeError("no se han podido quitar las configuraciones ambiguas")


def surface_nets(campo, origen, lado, nivel=0.5):
    """Malla cerrada de la superficie {campo = nivel} (dentro: campo > nivel). Un vértice por celda
    cortada, en la media de los cortes de sus aristas; un cuadrilátero (dos triángulos, por la
    diagonal más corta) por arista de la rejilla cortada. Triángulos antihorarios vistos desde fuera.
    Devuelve (pos, tri)."""
    f = np.pad(np.asarray(campo, np.float64), 1, constant_values=nivel - 1.0)
    origen = np.asarray(origen, np.float64) - lado
    d0 = f > nivel
    d = _quitar_ambiguos(d0)
    # los puntos añadidos quedan justo por encima del nivel
    f = np.where(d & ~d0, nivel + 1e-3, f)
    forma_c = tuple(x - 1 for x in f.shape)
    suma = np.zeros(forma_c + (3,))
    cuenta = np.zeros(forma_c)
    cortes = []
    for a in range(3):
        sl0 = [slice(None)] * 3
        sl1 = [slice(None)] * 3
        sl0[a], sl1[a] = slice(None, -1), slice(1, None)
        f0, f1 = f[tuple(sl0)], f[tuple(sl1)]
        corte = d[tuple(sl0)] != d[tuple(sl1)]
        idx = np.argwhere(corte)
        t = (nivel - f0[corte]) / (f1[corte] - f0[corte])
        p = idx.astype(np.float64)
        p[:, a] += np.clip(t, 0.0, 1.0)
        punto = origen + p * lado
        b, c = (a + 1) % 3, (a + 2) % 3
        for db in (0, -1):
            for dc in (0, -1):
                cel = idx.copy()
                cel[:, b] += db
                cel[:, c] += dc
                ok = np.all((cel >= 0) & (cel < np.array(forma_c)), axis=1)
                for k in range(3):
                    np.add.at(suma[..., k], tuple(cel[ok].T), punto[ok, k])
                np.add.at(cuenta, tuple(cel[ok].T), 1)
        cortes.append((a, idx, d[tuple(sl0)][corte]))
    activa = cuenta > 0
    num = np.full(forma_c, -1, np.int64)
    num[activa] = np.arange(int(activa.sum()))
    pos = suma[activa] / cuenta[activa][:, None]
    quads = []
    for a, idx, dentro_abajo in cortes:
        b, c = (a + 1) % 3, (a + 2) % 3
        q = []
        for db, dc in ((-1, -1), (0, -1), (0, 0), (-1, 0)):  # antihorario visto desde +a
            cel = idx.copy()
            cel[:, b] += db
            cel[:, c] += dc
            q.append(num[tuple(cel.T)])
        q = np.stack(q, axis=1)
        q[~dentro_abajo] = q[~dentro_abajo][:, ::-1]  # la normal apunta de dentro a fuera
        quads.append(q)
    q = np.concatenate(quads)
    if (q < 0).any():
        raise RuntimeError("surface nets: cuadrilátero con una celda sin vértice")
    d02 = np.linalg.norm(pos[q[:, 0]] - pos[q[:, 2]], axis=1)
    d13 = np.linalg.norm(pos[q[:, 1]] - pos[q[:, 3]], axis=1)
    corta02 = d02 <= d13
    tri = np.concatenate([
        np.where(corta02[:, None], q[:, [0, 1, 2]], q[:, [0, 1, 3]]),
        np.where(corta02[:, None], q[:, [0, 2, 3]], q[:, [1, 2, 3]]),
    ])
    return pos, tri


def rellenar_cortes(g, eje=2):
    """Rellena, corte a corte perpendicular a `eje`, lo que no se alcanza desde el borde del corte
    (en el tronco el corte horizontal es un anillo de músculos: se rellena aunque el volumen esté
    abierto por arriba o por abajo, p. ej. la salida de la pelvis)."""
    h = np.moveaxis(g, eje, 0)
    libre = ~h
    fuera = np.zeros_like(h)
    fuera[:, 0, :], fuera[:, -1, :] = libre[:, 0, :], libre[:, -1, :]
    fuera[:, :, 0], fuera[:, :, -1] = libre[:, :, 0], libre[:, :, -1]
    while True:
        antes = int(fuera.sum())
        for e in (1, 2):
            for invertir in (False, True):
                f = np.flip(fuera, e) if invertir else fuera
                s = np.flip(h, e) if invertir else h
                forma = [1, 1, 1]
                forma[e] = h.shape[e]
                idx = np.arange(h.shape[e]).reshape(forma)
                nuevo = (np.maximum.accumulate(np.where(f, idx, -1), axis=e)
                         > np.maximum.accumulate(np.where(s, idx, -1), axis=e)) & ~s
                fuera |= np.flip(nuevo, e) if invertir else nuevo
        if int(fuera.sum()) == antes:
            return np.moveaxis(~fuera, 0, eje)


def remallar(mallas, lado, cierre=2, carne=0, sub=1, recorte=None, rellenar_huecos=True, difuminado=2,
             suavizado=10, caja=None, cortes=(), cierre_cortes=4):
    """Malla cerrada nueva a partir de la unión de `mallas` [(pos, tri)]: vóxeles de `lado` mm,
    cierre de `cierre` pasos (tapa agujeros y rendijas de hasta ~2·cierre·lado), relleno del
    interior, `carne` pasos de dilatación, recorte opcional (`recorte(puntos) -> bool`, True = se
    queda), campo difuminado y muestreado cada `sub` puntos, surface nets y Taubin. `cortes`: ejes
    en los que además se rellena corte a corte lo que queda encerrado tras un cierre de
    `cierre_cortes` pasos (cráneo: la bóveda queda maciza aunque tenga el agujero occipital).
    Devuelve (pos, tri)."""
    if caja is None:
        todos = np.concatenate([m[0] for m in mallas])
        caja = (todos.min(axis=0), todos.max(axis=0))
    rej = rejilla(caja[0], caja[1], lado, (cierre + carne + 3) * lado)
    g = np.zeros(rej[2], bool)
    for pos, tri in mallas:
        rasterizar(rej, pos, tri, g)
    mascara = None
    if recorte is not None:
        puntos = rej[0] + np.indices(rej[2]).reshape(3, -1).T * lado
        mascara = recorte(puntos).reshape(rej[2])
        g &= mascara
    crudo = g
    if cierre:
        g = erosionar(dilatar(g, cierre), cierre)
    if rellenar_huecos:
        g = rellenar(g)
    if cortes:
        cerrado = erosionar(dilatar(crudo, cierre_cortes), cierre_cortes)
        for eje in cortes:
            g |= rellenar_cortes(cerrado, eje)
    if carne:
        g = dilatar(g, carne)
    if mascara is not None:
        g &= mascara
    f = difuminar(g, difuminado)[::sub, ::sub, ::sub]
    pos, tri = surface_nets(f, rej[0], lado * sub)
    pos = taubin(pos, tri, suavizado, solo_normal=False)
    return pos, tri


def colapsar_cortas(pos, tri, minimo):
    """Junta los extremos de las aristas de menos de `minimo` mm (en su punto medio) mientras la
    malla siga siendo una superficie cerrada: solo si los dos extremos comparten exactamente dos
    vecinos. Devuelve (pos, tri) compactados."""
    pos = pos.copy()
    tri = tri.copy()
    for _ in range(50):
        e, _ = aristas(tri)
        largo = np.linalg.norm(pos[e[:, 0]] - pos[e[:, 1]], axis=1)
        cortas = e[largo < minimo]
        if not len(cortas):
            break
        usados = set()
        hecho = False
        for a, b in cortas[np.argsort(largo[largo < minimo])]:
            if a in usados or b in usados:
                continue
            va = set(e[(e == a).any(axis=1)].reshape(-1).tolist()) - {a}
            vb = set(e[(e == b).any(axis=1)].reshape(-1).tolist()) - {b}
            if len(va & vb) != 2:
                continue
            pos[a] = (pos[a] + pos[b]) / 2
            tri[tri == b] = a
            usados.update(va | vb | {a, b})
            hecho = True
        tri = tri[(tri[:, 0] != tri[:, 1]) & (tri[:, 1] != tri[:, 2]) & (tri[:, 0] != tri[:, 2])]
        if not hecho:
            break
    pos, tri = convertir.compactar(pos, tri)
    # Las que no se pueden juntar sin romper la superficie (cuellos muy finos): se separan sus extremos.
    for _ in range(20):
        e, _ = aristas(tri)
        d = pos[e[:, 1]] - pos[e[:, 0]]
        largo = np.linalg.norm(d, axis=1)
        for i in np.flatnonzero(largo < minimo):
            u = d[i] / largo[i] if largo[i] > 1e-9 else np.array([1.0, 0.0, 0.0])
            falta = (1.2 * minimo - largo[i]) / 2
            pos[e[i, 0]] -= u * falta
            pos[e[i, 1]] += u * falta
        if not (largo < minimo).any():
            break
    return pos, tri


def quitar_trocitos(pos, tri, volumen_minimo):
    """Quita los trozos sueltos de una malla cerrada con menos de `volumen_minimo` mm³ (o al revés)."""
    etiqueta = np.arange(len(pos))
    e, _ = aristas(tri)
    while True:  # cada vértice toma la menor etiqueta de sus vecinos, saltando por punteros
        nueva = etiqueta.copy()
        np.minimum.at(nueva, e[:, 0], etiqueta[e[:, 1]])
        np.minimum.at(nueva, e[:, 1], etiqueta[e[:, 0]])
        nueva = nueva[nueva]
        if (nueva == etiqueta).all():
            break
        etiqueta = nueva
    q = pos[tri]
    vol = np.einsum("ij,ij->i", q[:, 0], np.cross(q[:, 1], q[:, 2])) / 6
    trozo = etiqueta[tri[:, 0]]
    bueno = np.bincount(trozo, vol, len(pos)) >= volumen_minimo
    return convertir.compactar(pos, tri[bueno[trozo]])


# ---------------------------------------------------------------------------------------------
# Dentro / fuera de una malla cerrada
# ---------------------------------------------------------------------------------------------
def dentro_de_malla(puntos, pos, tri, celda=10.0):
    """True para los puntos que están dentro de la malla cerrada (paridad de cortes de un rayo
    hacia +z, ligeramente desviado para no dar en aristas)."""
    puntos = np.asarray(puntos, np.float64) + np.array([1.3e-4, 0.7e-4, 0.0])
    p = pos[tri]
    lo = np.floor(p[:, :, :2].min(axis=1) / celda).astype(np.int64)
    hi = np.floor(p[:, :, :2].max(axis=1) / celda).astype(np.int64)
    nx = hi[:, 0] - lo[:, 0] + 1
    ny = hi[:, 1] - lo[:, 1] + 1
    n = nx * ny
    cual = np.repeat(np.arange(len(tri)), n)
    k = np.arange(n.sum()) - np.repeat(np.cumsum(n) - n, n)
    cx = lo[cual, 0] + k % nx[cual]
    cy = lo[cual, 1] + k // nx[cual]
    base = 1 << 20
    clave_t = (cx + base // 2) * base + (cy + base // 2)
    orden = np.argsort(clave_t, kind="stable")
    clave_t, cual = clave_t[orden], cual[orden]
    cp = np.floor(puntos[:, :2] / celda).astype(np.int64)
    clave_p = (cp[:, 0] + base // 2) * base + (cp[:, 1] + base // 2)
    ini = np.searchsorted(clave_t, clave_p, "left")
    fin = np.searchsorted(clave_t, clave_p, "right")
    cortes = np.zeros(len(puntos), np.int64)
    trozo = 20_000
    for a in range(0, len(puntos), trozo):
        cuantos = fin[a:a + trozo] - ini[a:a + trozo]
        ip = np.repeat(np.arange(a, a + len(cuantos)), cuantos)
        j = np.arange(cuantos.sum()) - np.repeat(np.cumsum(cuantos) - cuantos, cuantos)
        it = cual[np.repeat(ini[a:a + trozo], cuantos) + j]
        q = p[it]
        x, y = puntos[ip, 0], puntos[ip, 1]
        x0, y0 = q[:, 0, 0], q[:, 0, 1]
        x1, y1 = q[:, 1, 0] - x0, q[:, 1, 1] - y0
        x2, y2 = q[:, 2, 0] - x0, q[:, 2, 1] - y0
        det = x1 * y2 - x2 * y1
        ok = np.abs(det) > 1e-12
        det = np.where(ok, det, 1.0)
        u = ((x - x0) * y2 - (y - y0) * x2) / det
        w = ((y - y0) * x1 - (x - x0) * y1) / det
        dentro = ok & (u >= 0) & (w >= 0) & (u + w <= 1)
        z = q[:, 0, 2] + u * (q[:, 1, 2] - q[:, 0, 2]) + w * (q[:, 2, 2] - q[:, 0, 2])
        corta = dentro & (z > puntos[ip, 2])
        cortes += np.bincount(ip[corta], minlength=len(puntos))
    return cortes % 2 == 1


def _distancia_punto_triangulo(pt, a, b, c):
    """Distancia de cada punto pt[i] al triángulo (a[i], b[i], c[i]) (Ericson, vectorizado)."""
    ab, ac, ap = b - a, c - a, pt - a
    d1, d2 = np.einsum("ij,ij->i", ab, ap), np.einsum("ij,ij->i", ac, ap)
    bp = pt - b
    d3, d4 = np.einsum("ij,ij->i", ab, bp), np.einsum("ij,ij->i", ac, bp)
    cp = pt - c
    d5, d6 = np.einsum("ij,ij->i", ab, cp), np.einsum("ij,ij->i", ac, cp)
    va = d3 * d6 - d5 * d4
    vb = d5 * d2 - d1 * d6
    vc = d1 * d4 - d3 * d2
    den = np.where(np.abs(va + vb + vc) > 1e-30, va + vb + vc, 1e-30)
    v = vb / den
    w = vc / den
    res = a + ab * v[:, None] + ac * w[:, None]  # dentro de la cara
    casos = [
        ((d1 <= 0) & (d2 <= 0), a),
        ((d3 >= 0) & (d4 <= d3), b),
        ((d6 >= 0) & (d5 <= d6), c),
    ]
    t_ab = d1 / np.where(np.abs(d1 - d3) > 1e-30, d1 - d3, 1e-30)
    t_ac = d2 / np.where(np.abs(d2 - d6) > 1e-30, d2 - d6, 1e-30)
    t_bc = (d4 - d3) / np.where(np.abs((d4 - d3) + (d5 - d6)) > 1e-30, (d4 - d3) + (d5 - d6), 1e-30)
    en_ab = (vc <= 0) & (d1 >= 0) & (d3 <= 0)
    en_ac = (vb <= 0) & (d2 >= 0) & (d6 <= 0)
    en_bc = (va <= 0) & ((d4 - d3) >= 0) & ((d5 - d6) >= 0)
    res = np.where(en_bc[:, None], b + (c - b) * t_bc[:, None], res)
    res = np.where(en_ac[:, None], a + ac * t_ac[:, None], res)
    res = np.where(en_ab[:, None], a + ab * t_ab[:, None], res)
    for m, q in reversed(casos):
        res = np.where(m[:, None], q, res)
    return np.linalg.norm(pt - res, axis=1)


def distancia_a_malla(puntos, pos, tri, hasta):
    """Distancia de cada punto a la malla, exacta hasta `hasta` mm (más allá devuelve inf)."""
    puntos = np.asarray(puntos, np.float64)
    out = np.full(len(puntos), np.inf)
    p = pos[tri]
    lo, hi = p.min(axis=1) - hasta, p.max(axis=1) + hasta
    # Puntos vecinos juntos (celdas de 20 mm): cada tanda solo mira los triángulos de su caja.
    c = np.floor(puntos / 20.0).astype(np.int64)
    orden = np.lexsort((c[:, 1], c[:, 0], c[:, 2]))
    for i in range(0, len(puntos), 64):
        cuales = orden[i:i + 64]
        q = puntos[cuales]
        cand = np.flatnonzero(np.all((lo <= q.max(axis=0)) & (hi >= q.min(axis=0)), axis=1))
        ip, it = np.nonzero(np.all((q[:, None, :] >= lo[cand][None]) & (q[:, None, :] <= hi[cand][None]), axis=2))
        if not len(ip):
            continue
        it = cand[it]
        d = _distancia_punto_triangulo(q[ip], p[it, 0], p[it, 1], p[it, 2])
        np.minimum.at(out, cuales[ip], d)
    return out


# ---------------------------------------------------------------------------------------------
# Piezas
# ---------------------------------------------------------------------------------------------
def leer_piezas(ruta):
    """Piezas de un anatomy.bin (v1 o v2): los campos de la cabecera más `v` (posiciones en mm) y
    `t` (triángulos). En la v1 no hay `group`."""
    cab, zona_v, zona_i, _, _ = convertir.leer_bin(ruta)
    stride = cab.get("vertexStride", BYTES_VERTICE)
    piezas = []
    for p in cab["pieces"]:
        v, _, t = convertir.decodificar(p, zona_v, zona_i, stride)
        q = {k: x for k, x in p.items() if k not in ("vertexOffset", "indexOffset", "vertexCount", "indexCount",
                                                     "min", "max")}
        q.setdefault("group", None)
        q["v"], q["t"] = v, t
        piezas.append(q)
    return piezas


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


def suavizar_pieza(p):
    """Posiciones suavizadas de una pieza (Taubin normal; más en huesos, poco en las generadas, que
    ya son lisas)."""
    if p.get("generated"):
        it = ITERACIONES["generated"]
    else:
        it = ITERACIONES[p["kind"]]
    return taubin(p["v"], p["t"], it, tope=TOPE_SUAVIZADO_MM)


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
    pos, tri = remallar(mallas, MANO_VOXEL_MM, cierre=2 if pid.startswith("hand") else 4, carne=MANO_CARNE, sub=MANO_SUB,
                        recorte=lambda x: x @ eje > corte, caja=(lo, hi))
    pos, tri = colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)
    return pos, tri


def craneo(p):
    """Cráneo o mandíbula rehechos: vóxeles finos, cierre que tapa los agujeros pequeños (las órbitas
    y la nariz, más grandes, se quedan), bóveda maciza (relleno por cortes horizontales y sagitales) y
    Taubin. Devuelve (pos, tri)."""
    cortes = (2, 0) if p["id"] == "skull_C" else ()
    pos, tri = remallar([(p["v"], p["t"])], CRANEO_VOXEL_MM, cierre=2, sub=CRANEO_SUB, cortes=cortes)
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


def oblicuos(p):
    """Oblicuos rehechos como una sola lámina lisa y cerrada. Devuelve (pos, tri)."""
    pos, tri = remallar([(p["v"], p["t"])], OBLICUOS_VOXEL_MM, cierre=2, carne=1, sub=OBLICUOS_SUB)
    pos = pos - convertir.calcular_normales(pos, tri) * OBLICUOS_DENTRO_MM
    pos, tri = quitar_trocitos(pos, tri, 1_000.0)
    return colapsar_cortas(pos, tri, ARISTA_MINIMA_MM)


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


def _relleno_convexo(rej, piezas, patron, z0, z1):
    """Vóxeles dentro de la envolvente convexa de cada corte horizontal de las piezas de `patron`, entre las
    alturas z0 y z1, BASE_EROSION_CAVIDAD pasos hacia dentro."""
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
    return erosionar(lleno, BASE_EROSION_CAVIDAD)


def cavidades(rej, piezas):
    """Interior del tórax (solo a la altura del esternón: más abajo taparía el psoas y la columna, que en las
    capas de debajo se tienen que ver) y, si se ve la pared abdominal, del vientre bajo (del pubis a la cresta
    ilíaca)."""
    ids = _por_id(piezas)
    z = ids["sternum_C"]["v"][:, 2]
    g = _relleno_convexo(rej, piezas, _CAJA_TORACICA, z.min(), z.max())
    if "rectus_abdominis_R" in ids:
        g |= _relleno_convexo(rej, piezas, _VIENTRE, ids["rectus_abdominis_R"]["v"][:, 2].min(),
                              ids["hip_bone_R"]["v"][:, 2].max())
    return g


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
_VERTEBRA_COSTILLA = re.compile(r"(atlas|axis|c\d|t\d+|l\d|sacrum|sternum|rib_\d+|costal_cartilages)_[LRC]")


def triangulos_por_capa(piezas):
    """{capa: músculos con layer ≥ capa + huesos + cuerpo base de esa capa}."""
    huesos = sum(len(p["t"]) for p in piezas if p["kind"] == "bone")
    return {k: huesos
            + sum(len(p["t"]) for p in piezas if p["kind"] == "muscle" and p["layer"] >= k)
            + sum(len(p["t"]) for p in piezas if p["kind"] == "base" and p["layer"] == k)
            for k in CAPAS}


def _tandas_simplificar(piezas):
    """Grupos de piezas que se pueden simplificar, en orden: músculos de la capa 2, vértebras y
    costillas, músculos de la capa 1 y, si no queda otra, los de la capa 0."""
    return [
        [p for p in piezas if p["kind"] == "muscle" and p["layer"] == 2],
        [p for p in piezas if p["kind"] == "bone" and _VERTEBRA_COSTILLA.fullmatch(p["id"])],
        [p for p in piezas if p["kind"] == "muscle" and p["layer"] == 1],
        [p for p in piezas if p["kind"] == "muscle" and p["layer"] == 0 and not p.get("generated")
         and p["id"] not in REMALLADAS],
    ]


def ajustar_presupuesto(piezas, originales, objetivo=OBJETIVO_TRIANGULOS, minimo_fraccion=0.5):
    """Simplifica (convertir.simplificar, desde la malla v1 original) y vuelve a suavizar piezas por
    tandas hasta que la capa más cargada quede por debajo de `objetivo`. Cada pieza conserva al menos
    `minimo_fraccion` de sus triángulos. Devuelve {id: (triángulos antes, después)}."""
    cambios = {}
    for tanda in _tandas_simplificar(piezas):
        for _ in range(6):
            exceso = max(triangulos_por_capa(piezas).values()) - objetivo
            if exceso <= 0:
                return cambios
            total = sum(len(p["t"]) for p in tanda)
            if not total:
                break
            orig = {p["id"]: len(originales[p["id"]]["t"]) for p in tanda}
            suelo = sum(int(minimo_fraccion * orig[p["id"]]) for p in tanda)
            if total <= suelo + 1:
                break
            f = max((total - exceso * 1.05) / total, suelo / total)
            for p in tanda:
                o = originales[p["id"]]
                meta = max(int(len(p["t"]) * f), int(minimo_fraccion * len(o["t"])), 100)
                if meta >= len(p["t"]):
                    continue
                v, t = convertir.simplificar(o["v"], o["t"], np.zeros(len(o["v"]), np.int64), meta)
                p["v"], p["t"] = taubin(v, t, ITERACIONES[p["kind"]], tope=TOPE_SUAVIZADO_MM), t
                cambios[p["id"]] = (len(o["t"]), len(t))
    return cambios


# ---------------------------------------------------------------------------------------------
# Escritura y comprobación de la v2
# ---------------------------------------------------------------------------------------------
def escribir_v2(piezas, ruta):
    """Escribe anatomy.bin v2 (formato en el README; igual que la v1 más `group` y `kind` base)."""
    zona_v, zona_i, cabecera = bytearray(), bytearray(), []
    todos = np.concatenate([p["v"] for p in piezas])
    for p in piezas:
        v, t = np.asarray(p["v"], np.float64), np.asarray(p["t"], np.int64)
        if len(v) > MAX_VERTICES_PIEZA:
            raise SystemExit(f"{p['id']}: {len(v)} vértices, el máximo es {MAX_VERTICES_PIEZA}")
        lo, hi = np.floor(v.min(axis=0) * 1000) / 1000, np.ceil(v.max(axis=0) * 1000) / 1000
        rango = np.where(hi > lo, hi - lo, 1.0)
        q = np.clip(np.rint((v - lo) / rango * 65535) - 32768, -32768, 32767).astype("<i2")
        n = np.clip(np.rint(convertir.calcular_normales(v, t) * 127), -127, 127).astype("i1")
        reg = np.zeros(len(v), dtype=[("p", "<i2", 3), ("n", "i1", 3), ("r", "u1")])
        reg["p"], reg["n"] = q, n
        cabecera.append(dict(
            id=p["id"], nameEn=p["nameEn"], nameEs=p["nameEs"], kind=p["kind"], group=p["group"],
            muscle=p["muscle"], side=p["side"], layer=int(p["layer"]), generated=bool(p["generated"]),
            min=[float(x) for x in lo], max=[float(x) for x in hi],
            vertexOffset=len(zona_v), vertexCount=len(v), indexOffset=len(zona_i), indexCount=int(t.size)))
        zona_v += reg.tobytes()
        zona_i += t.astype("<u2").tobytes()
    cab = dict(version=VERSION, vertexStride=BYTES_VERTICE,
               min=[float(x) for x in np.floor(todos.min(axis=0))], max=[float(x) for x in np.ceil(todos.max(axis=0))],
               vertexBytes=len(zona_v), indexBytes=len(zona_i), pieces=cabecera)
    js = json.dumps(cab, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    relleno = b"\0" * (-len(js) % 4)
    Path(ruta).write_bytes(b"ANAT" + struct.pack("<I", len(js)) + js + relleno + bytes(zona_v) + bytes(zona_i))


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
    {desplazamiento, triangulos_capa, simplificadas, remalladas, bytes}. No escribe nada si no cabe
    en el presupuesto o la comprobación falla (SystemExit)."""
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
    desplazamiento = {}
    for p in piezas:
        if p["id"] in REMALLADAS:
            continue
        w = suavizar_pieza(p)
        d = np.linalg.norm(w - p["v"], axis=1)
        desplazamiento[p["id"]] = (float(d.mean()), float(d.max()), p["kind"])
        p["v"] = w
    say(f"Suavizado: {len(desplazamiento)} piezas")

    # 2. Cráneo, oblicuos, manos y pies (con las piezas ya suavizadas alrededor)
    remalladas = {}
    recortes = [recorte_mano_pie(piezas, pid) for pid in MANOS_PIES]
    nuevas = {pid: craneo(ids[pid]) for pid in CRANEO}
    nuevas.update({pid: oblicuos(ids[pid]) for pid in OBLICUOS})
    nuevas.update({pid: mano_y_pie(piezas, pid) for pid in MANOS_PIES})
    for pid, (pos, tri) in nuevas.items():
        remalladas[pid] = (len(ids[pid]["t"]), len(tri))
        ids[pid]["v"], ids[pid]["t"] = pos, tri
        say(f"  {pid}: {remalladas[pid][0]:,} -> {len(tri):,} triángulos")

    # 3. Cuerpos base
    for k in CAPAS:
        pos, tri = cuerpo_base(piezas, k, recortes=recortes)
        piezas.append(_pieza_base(k, pos, tri))
        say(f"  {ID_BASE.format(k)}: {len(tri):,} triángulos")

    # 4. Presupuesto
    simplificadas = ajustar_presupuesto(piezas, originales)
    # Las simplificadas ya no tienen los vértices de la v1: se mide la distancia de los nuevos a su malla.
    for pid in simplificadas:
        o = originales[pid]
        d = np.minimum(distancia_a_malla(ids[pid]["v"], o["v"], o["t"], hasta=10.0), 10.0)
        desplazamiento[pid] = (float(d.mean()), float(d.max()), o["kind"])
    por_capa = triangulos_por_capa(piezas)
    if max(por_capa.values()) > MAX_TRIANGULOS_CAPA:
        raise SystemExit(f"No cabe en el presupuesto: {por_capa}. No se escribe nada.")

    # 5. Escritura y comprobación (en un temporal: si falla, no se pisa la salida)
    salida = Path(salida)
    tmp = salida.with_name(salida.name + ".tmp")
    escribir_v2(piezas, tmp)
    errores = comprobar_v2(tmp)
    if errores:
        tmp.unlink()
        raise SystemExit("La v2 no pasa la comprobación:\n  " + "\n  ".join(errores))
    tmp.replace(salida)
    informe = dict(desplazamiento=desplazamiento, triangulos_capa=por_capa, simplificadas=simplificadas,
                   remalladas=remalladas, bytes=salida.stat().st_size)
    if imprimir:
        imprimir_informe(informe, piezas)
    return informe


def imprimir_informe(inf, piezas):
    print("\n== Informe ==")
    for kind in ("muscle", "bone"):
        d = [(pid, m) for pid, m in inf["desplazamiento"].items() if m[2] == kind]
        medio = np.array([m[0] for _, m in d])
        peor = max(d, key=lambda x: x[1][1])
        print(f"Suavizado y simplificación, {kind}: desplazamiento medio por pieza {medio.mean():.2f} mm (máx. de las medias "
              f"{medio.max():.2f} mm); máximo {peor[1][1]:.2f} mm ({peor[0]})")
    print("Rehechas con vóxeles: " + ", ".join(f"{pid} {a:,}->{b:,}" for pid, (a, b) in inf["remalladas"].items()))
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
    if len(argv) != 2:
        raise SystemExit(__doc__)
    convertir_v1(argv[0], argv[1])
    print(f"\nEscrito {argv[1]}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
