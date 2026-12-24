"""Mallas y vóxeles para cuerpo.py (solo numpy): suavizado de Taubin, rejillas, surface nets,
simplificación por colapso de aristas, dentro/fuera y distancia a una malla."""

import heapq
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
import convertir  # noqa: E402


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
             suavizado=10, caja=None, cortes=(), cierre_cortes=4, cierre_en=None):
    """Malla cerrada nueva a partir de la unión de `mallas` [(pos, tri)]: vóxeles de `lado` mm,
    cierre de `cierre` pasos (tapa agujeros y rendijas de hasta ~2·cierre·lado), relleno del
    interior, `carne` pasos de dilatación, recorte opcional (`recorte(puntos) -> bool`, True = se
    queda), campo difuminado y muestreado cada `sub` puntos, surface nets y Taubin. `cortes`: ejes
    en los que además se rellena corte a corte lo que queda encerrado tras un cierre de
    `cierre_cortes` pasos (cráneo: la bóveda queda maciza aunque tenga el agujero occipital).
    `cierre_en`: (pasos, zona(puntos) -> bool), un cierre mayor solo en esa zona.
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
    if cierre_en is not None:
        pasos, zona = cierre_en
        puntos = rej[0] + np.indices(rej[2]).reshape(3, -1).T * lado
        g |= erosionar(dilatar(crudo, pasos), pasos) & zona(puntos).reshape(rej[2])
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


def trozos(pos, tri):
    """Número de trozo (parte conexa) de cada triángulo: el menor índice de vértice del trozo."""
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
    return etiqueta[tri[:, 0]]


def quitar_trocitos(pos, tri, volumen_minimo):
    """Quita los trozos sueltos de una malla cerrada con menos de `volumen_minimo` mm³ (o al revés)."""
    q = pos[tri]
    vol = np.einsum("ij,ij->i", q[:, 0], np.cross(q[:, 1], q[:, 2])) / 6
    trozo = trozos(pos, tri)
    bueno = np.bincount(trozo, vol, len(pos)) >= volumen_minimo
    return convertir.compactar(pos, tri[bueno[trozo]])


# ---------------------------------------------------------------------------------------------
# Simplificación por colapso de aristas (cuádricas de error)
# ---------------------------------------------------------------------------------------------
_PESO_BORDE = 10.0       # cuánto pesa no mover un borde abierto frente a no mover la superficie
_GIRO_MINIMO = 0.35      # coseno mínimo entre la normal de un triángulo antes y después de un colapso
_CALIDAD_MINIMA = 0.08   # 4·√3·área / suma de lados²: 1 = equilátero, 0 = astilla


def _cuadrica(n, d, w):
    a, b, c = n
    return [w * a * a, w * a * b, w * a * c, w * a * d, w * b * b, w * b * c, w * b * d, w * c * c, w * c * d, w * d * d]


def _error(q, p):
    x, y, z = p
    return (q[0] * x * x + q[4] * y * y + q[7] * z * z + q[9]
            + 2 * (q[1] * x * y + q[2] * x * z + q[5] * y * z + q[3] * x + q[6] * y + q[8] * z))


def _punto_optimo(q):
    """Punto de error mínimo de una cuádrica, o None si no está bien definido (zona plana o recta)."""
    a, b, c, d, e, f, g, h, i, _ = q
    c0, c1, c2 = e * h - f * f, c * f - b * h, b * f - c * e
    det = a * c0 + b * c1 + c * c2
    if abs(det) <= 1e-3 * ((a + e + h) / 3) ** 3 + 1e-30:
        return None
    return (-(c0 * d + c1 * g + c2 * i) / det,
            -(c1 * d + (a * h - c * c) * g + (b * c - a * f) * i) / det,
            -(c2 * d + (b * c - a * f) * g + (a * e - b * b) * i) / det)


def _normal(p, q, r):
    ux, uy, uz = q[0] - p[0], q[1] - p[1], q[2] - p[2]
    vx, vy, vz = r[0] - p[0], r[1] - p[1], r[2] - p[2]
    return uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx


def _dist2(p, q):
    return (p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2 + (p[2] - q[2]) ** 2


def simplificar_aristas(pos, tri, objetivo, arista_minima=0.0, importancia=None):
    """Reduce la malla a unos `objetivo` triángulos juntando cada vez los extremos de la arista que
    menos cambia la superficie (cuádricas de Garland y Heckbert, ponderadas por el área). Así ninguna
    parte desaparece por ser fina, como pasa al agrupar vértices por celdas. No hace un colapso si:
      - rompería la superficie (los extremos comparten vecinos que no son de sus triángulos) o
        borraría una punta o un trozo suelto,
      - da la vuelta a un triángulo o deja una astilla,
      - junta dos bordes abiertos por dentro, o mueve un vértice de una arista con más de dos
        triángulos (en la v1 hay muchas),
      - deja una arista de menos de `arista_minima` mm.
    `importancia(p)`, si se da, multiplica el coste de lo que se junta en el punto p: más donde hay que gastar triángulos.
    Puede quedarse por encima de `objetivo` si ya no hay colapsos posibles. Devuelve (pos, tri)."""
    P0, _, T = soldar(np.asarray(pos, np.float64), np.asarray(tri, np.int64), tol=1e-3)
    T = T[(T[:, 0] != T[:, 1]) & (T[:, 1] != T[:, 2]) & (T[:, 0] != T[:, 2])]
    if len(T) <= objetivo:
        return convertir.compactar(P0, T)
    P = [tuple(p) for p in P0.tolist()]
    caras = [tuple(t) for t in T.tolist()]
    de = [set() for _ in P]  # triángulos de cada vértice
    Q = [[0.0] * 10 for _ in P]
    for k, (a, b, c) in enumerate(caras):
        n = _normal(P[a], P[b], P[c])
        doble = math.sqrt(n[0] ** 2 + n[1] ** 2 + n[2] ** 2)
        for x in (a, b, c):
            de[x].add(k)
        if doble > 1e-12:
            n = (n[0] / doble, n[1] / doble, n[2] / doble)
            q = _cuadrica(n, -(n[0] * P[a][0] + n[1] * P[a][1] + n[2] * P[a][2]), doble / 6)
            for x in (a, b, c):
                Q[x] = [u + v for u, v in zip(Q[x], q)]
    e, cuenta = aristas(T)
    fijo = [False] * len(P)
    borde = [False] * len(P)
    for (a, b), n in zip(e.tolist(), cuenta.tolist()):
        if n > 2:
            fijo[a] = fijo[b] = True
        elif n == 1:  # plano perpendicular al triángulo por la arista: sujeta el borde
            borde[a] = borde[b] = True
            c = caras[next(iter(de[a] & de[b]))]
            nt = _normal(P[c[0]], P[c[1]], P[c[2]])
            u = tuple(P[b][i] - P[a][i] for i in range(3))
            m = _normal((0, 0, 0), u, nt)
            largo = math.sqrt(m[0] ** 2 + m[1] ** 2 + m[2] ** 2)
            if largo > 1e-12:
                m = (m[0] / largo, m[1] / largo, m[2] / largo)
                q = _cuadrica(m, -(m[0] * P[a][0] + m[1] * P[a][1] + m[2] * P[a][2]),
                              _PESO_BORDE * (u[0] ** 2 + u[1] ** 2 + u[2] ** 2))
                for x in (a, b):
                    Q[x] = [s + v for s, v in zip(Q[x], q)]

    def candidato(a, b):
        """(coste, punto) de juntar a y b, o None si no se permite."""
        if fijo[a] and fijo[b]:
            return None
        en_borde = len(de[a] & de[b]) == 1
        if borde[a] and borde[b] and not en_borde:
            return None
        q = [u + v for u, v in zip(Q[a], Q[b])]
        L2 = _dist2(P[a], P[b])
        if fijo[a] or fijo[b]:
            p = P[a] if fijo[a] else P[b]
            if (borde[a] or borde[b]) and not en_borde and not (borde[a] if fijo[a] else borde[b]):
                return None  # arrancaría el borde de su sitio
        elif borde[a] != borde[b]:
            p = P[a] if borde[a] else P[b]
        else:
            medio = tuple((P[a][i] + P[b][i]) / 2 for i in range(3))
            p = _punto_optimo(q)
            if p is None or _dist2(p, medio) > L2:
                p = min((medio, P[a], P[b]), key=lambda x: _error(q, x))
        # el segundo término reparte los triángulos donde la superficie es plana y no decide
        coste = max(_error(q, p), 0.0) + 1e-3 * L2 * L2
        return coste if importancia is None else coste * importancia(p), p

    version = [0] * len(P)
    monton = []

    def apuntar(a, b):
        c = candidato(a, b)
        if c is not None:
            a, b = min(a, b), max(a, b)
            heapq.heappush(monton, (c[0], a, b, version[a], version[b], c[1]))

    def cabe(a, b, p, comunes):
        va = {x for k in de[a] for x in caras[k]} - {a, b}
        vb = {x for k in de[b] for x in caras[k]} - {a, b}
        if len(va & vb) != len(comunes) or len(va | vb) < 3:
            return False
        if any(de[x] <= comunes for x in va & vb):
            return False  # un vecino se quedaría sin triángulos: así desaparecían puntas y tiras sueltas
        if arista_minima and any(_dist2(p, P[x]) < arista_minima ** 2 for x in va | vb):
            return False
        for v in (a, b):
            for k in de[v] - comunes:
                c = caras[k]
                antes = [P[x] for x in c]
                desp = [p if x == v else P[x] for x in c]
                n0, n1 = _normal(*antes), _normal(*desp)
                l0 = math.sqrt(n0[0] ** 2 + n0[1] ** 2 + n0[2] ** 2)
                l1 = math.sqrt(n1[0] ** 2 + n1[1] ** 2 + n1[2] ** 2)
                if l0 > 1e-9 and n0[0] * n1[0] + n0[1] * n1[1] + n0[2] * n1[2] < _GIRO_MINIMO * l0 * l1:
                    return False
                s0 = _dist2(antes[0], antes[1]) + _dist2(antes[1], antes[2]) + _dist2(antes[2], antes[0])
                s1 = _dist2(desp[0], desp[1]) + _dist2(desp[1], desp[2]) + _dist2(desp[2], desp[0])
                calidad = 2 * math.sqrt(3) * l1 / max(s1, 1e-12)
                if calidad < min(_CALIDAD_MINIMA, 2 * math.sqrt(3) * l0 / max(s0, 1e-12)):
                    return False
        return True

    for a, b in e.tolist():
        apuntar(a, b)
    quedan = len(caras)
    while quedan > objetivo and monton:
        _, a, b, na, nb, p = heapq.heappop(monton)
        if version[a] != na or version[b] != nb:
            continue
        comunes = de[a] & de[b]
        if not comunes or not cabe(a, b, p, comunes):
            continue  # vuelve a apuntarse si cambia algún vecino que mueva a o b
        for k in comunes:
            for x in caras[k]:
                de[x].discard(k)
        quedan -= len(comunes)
        for k in de[b]:
            caras[k] = tuple(a if x == b else x for x in caras[k])
        de[a] |= de[b]
        de[b] = set()
        P[a] = p
        Q[a] = [u + v for u, v in zip(Q[a], Q[b])]
        fijo[a] = fijo[a] or fijo[b]
        borde[a] = borde[a] or borde[b]
        version[a] += 1
        version[b] += 1
        for x in sorted({x for k in de[a] for x in caras[k]} - {a}):
            apuntar(a, x)
    vivos = sorted({k for s in de for k in s})
    return convertir.compactar(np.array(P), np.array([caras[k] for k in vivos], np.int64))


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
