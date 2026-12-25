"""Dorsal ancho y recto abdominal generados (BodyParts3D no los trae).

Son mallas de forma aproximada: una lámina cerrada que une una curva de origen con una línea de
inserción, apoyada sobre lo que hay debajo. Se construyen con numpy sobre las mallas ya
simplificadas de convertir.py (huesos y músculos por id) y se usan desde `piezas_generadas`.

Se trabaja siempre en el marco del lado derecho (x < 0): para el lado izquierdo se reflejan las
mallas de entrada (x -> -x), se construye igual y se refleja el resultado. Así cada lado se apoya
sobre sus propios huesos y músculos.

Ejes del modelo (mm): +x izquierda del cuerpo, +y espalda, +z arriba; el cuerpo mira hacia -y.
"""

import numpy as np

# ---------------------------------------------------------------------------------------------
# Parámetros
# ---------------------------------------------------------------------------------------------
MAX_TRIANGULOS = 4_500          # por pieza generada

# Dorsal ancho
LATS_NU, LATS_NV = 44, 24       # puntos a lo largo del origen y del origen a la inserción
LATS_EJE_Y = -95.0              # eje vertical (x = 0, y = esto) desde el que se proyecta hacia fuera
LATS_HOLGURA = 6.5              # mm entre lo de debajo y la superficie media de la lámina
LATS_GROSOR = (4.0, 6.0)        # mm en los bordes y en el vientre
LATS_V_LIBRE = 0.55             # desde aquí la lámina se despega del tronco hacia el húmero
LATS_SOPORTE_MUSCULOS = ("erectors", "serratus_posterior_inferior", "obliques", "serratus", "teres_major",
                         "rhomboids", "rotator_cuff", "glute_med", "glute_max")
LATS_SOPORTE_HUESOS = ("rib_", "t", "l", "sacrum", "hip_bone", "scapula")
LATS_CUBIERTA = ("traps_mid",)  # el trapecio inferior tapa la parte alta y medial del dorsal

# Recto abdominal
RA_NX, RA_NZ = 13, 76
RA_LINEA_ALBA = 0.4             # mm de la línea media al borde medial (el surco de la línea alba sale del perfil)
RA_GROSOR = 12.0                # mm en el centro de la banda
RA_HOLGURA = 1.0                # mm entre el oblicuo externo y la cara profunda
RA_TRAMO_PUBIS = 0.22           # fracción de la longitud (desde abajo) que va bajando hasta el pubis
RA_SURCO = 2.6                  # profundidad (mm) de las intersecciones tendinosas
RA_SOPORTE_MUSCULOS = ("obliques",)
RA_SOPORTE_HUESOS = ("costal_cartilages", "rib_", "sternum", "hip_bone")
RA_CUBIERTA = ("chest_mid",)    # el recto acaba donde empieza a taparlo el pectoral


# ---------------------------------------------------------------------------------------------
# Utilidades
# ---------------------------------------------------------------------------------------------
def _reflejar(v):
    return v * np.array([-1.0, 1.0, 1.0])


def _marco_derecho(piezas, side):
    """{clave sin lado: (v, t)} del lado pedido, llevado al marco derecho (x < 0)."""
    out = {}
    for pid, (v, t) in piezas.items():
        clave, lado = pid.rsplit("_", 1)
        if lado == side:
            out[clave] = (_reflejar(v) if side == "L" else v, t[:, [0, 2, 1]] if side == "L" else t)
        elif lado == "C":
            out[clave] = (_reflejar(v) if side == "L" else v, t[:, [0, 2, 1]] if side == "L" else t)
    return out


def _juntar(mallas):
    vs, ts, off = [], [], 0
    for v, t in mallas:
        vs.append(v); ts.append(t + off); off += len(v)
    if not vs:
        return np.zeros((0, 3)), np.zeros((0, 3), np.int64)
    return np.concatenate(vs), np.concatenate(ts)


def _elegir(piezas, prefijos, huesos=False):
    """Mallas cuyas claves empiezan por alguno de los prefijos (huesos: t1..t12, l1..l5 con dígito)."""
    sel = []
    for clave, vt in piezas.items():
        for p in prefijos:
            if p in ("t", "l"):
                if len(clave) > 1 and clave[0] == p and clave[1:].isdigit():
                    sel.append(vt)
                    break
            elif clave == p or (p.endswith("_") and clave.startswith(p)):
                sel.append(vt)
                break
    return _juntar(sel)


def impactos(o, d, v, t, largo=500.0, bloque=24):
    """Para cada rayo (origen o, dirección unitaria d) la distancia del primer y del último corte
    con la malla (v, t) dentro de [0, largo]; NaN si no corta. Möller-Trumbore por bloques, con
    los triángulos filtrados por la caja del bloque de rayos."""
    n = len(o)
    tmin = np.full(n, np.nan)
    tmax = np.full(n, np.nan)
    if len(t) == 0:
        return tmin, tmax
    a = v[t[:, 0]]
    e1 = v[t[:, 1]] - a
    e2 = v[t[:, 2]] - a
    tlo = np.minimum(np.minimum(a, a + e1), a + e2)
    thi = np.maximum(np.maximum(a, a + e1), a + e2)
    orden = np.lexsort((o[:, 0], o[:, 2]))
    for i in range(0, n, bloque):
        idx = orden[i:i + bloque]
        oo, dd = o[idx], d[idx]
        fin = oo + dd * largo
        lo = np.minimum(oo, fin).min(0) - 1e-6
        hi = np.maximum(oo, fin).max(0) + 1e-6
        sel = np.all((thi >= lo) & (tlo <= hi), axis=1)
        if not sel.any():
            continue
        A, E1, E2 = a[sel][None], e1[sel][None], e2[sel][None]
        D = dd[:, None]
        p = np.cross(D, E2)
        det = np.einsum("rtk,rtk->rt", np.broadcast_to(E1, p.shape), p)
        ok = np.abs(det) > 1e-12
        inv = np.where(ok, 1.0 / np.where(ok, det, 1.0), 0.0)
        s = oo[:, None] - A
        uu = np.einsum("rtk,rtk->rt", s, p) * inv
        q = np.cross(s, np.broadcast_to(E1, s.shape))
        vv = np.einsum("rtk,rtk->rt", np.broadcast_to(D, q.shape), q) * inv
        tt = np.einsum("rtk,rtk->rt", np.broadcast_to(E2, q.shape), q) * inv
        hit = ok & (uu >= 0) & (vv >= 0) & (uu + vv <= 1) & (tt > 0) & (tt < largo)
        cualquiera = hit.any(1)
        tmin[idx] = np.where(cualquiera, np.where(hit, tt, np.inf).min(1), np.nan)
        tmax[idx] = np.where(cualquiera, np.where(hit, tt, -np.inf).max(1), np.nan)
    return tmin, tmax


def _rellenar(h):
    """Rellena los NaN de una rejilla con la media de los vecinos válidos (repetido hasta acabar)."""
    h = h.copy()
    for _ in range(200):
        malo = np.isnan(h)
        if not malo.any():
            break
        p = np.pad(h, 1, mode="edge")
        vec = np.stack([p[:-2, 1:-1], p[2:, 1:-1], p[1:-1, :-2], p[1:-1, 2:]])
        cuenta = (~np.isnan(vec)).sum(0)
        media = np.nansum(vec, 0) / np.maximum(cuenta, 1)
        h[malo & (cuenta > 0)] = media[malo & (cuenta > 0)]
    return h


def _filtro(h, f, r=1):
    p = np.pad(h, r, mode="edge")
    n0, n1 = h.shape
    vec = np.stack([p[i:i + n0, j:j + n1] for i in range(2 * r + 1) for j in range(2 * r + 1)])
    return f(vec, 0)


def _suavizar(h, veces=2):
    for _ in range(veces):
        p = np.pad(h, 1, mode="edge")
        h = (4 * h + 2 * (p[:-2, 1:-1] + p[2:, 1:-1] + p[1:-1, :-2] + p[1:-1, 2:])
             + p[:-2, :-2] + p[:-2, 2:] + p[2:, :-2] + p[2:, 2:]) / 16.0
    return h


def _sin_pozos(h, tol, r=2, veces=2):
    """Quita los puntos mucho más hondos que lo más alto de su entorno (rayos que se cuelan por
    un agujero o una rendija de la malla de apoyo) y los rellena con sus vecinos."""
    for _ in range(veces):
        alto = _filtro(np.where(np.isnan(h), -np.inf, h), np.max, r)
        h = np.where(h < alto - tol, np.nan, h)
        h = _rellenar(h)
    return h


def _envolvente(h, r=1, veces=2):
    """Cierre morfológico (máximo y luego mínimo) y suavizado: tapa huecos y surcos estrechos
    (entre costillas, agujeros de la malla) como una tela tensa por encima."""
    h = _filtro(_filtro(h, np.max, r), np.min, r)
    return _suavizar(h, veces)


def _normales_rejilla(M):
    du = np.gradient(M, axis=0)
    dv = np.gradient(M, axis=1)
    n = np.cross(du, dv)
    return n / np.maximum(np.linalg.norm(n, axis=2, keepdims=True), 1e-9)


def _lamina(M, N, grosor):
    """Lámina cerrada a partir de una superficie media M (nu, nv, 3), su normal hacia fuera N y
    el grosor (nu, nv). Devuelve (v, t) con los triángulos antihorarios vistos desde fuera."""
    nu, nv, _ = M.shape
    fuera = M + N * (grosor / 2)[..., None]
    dentro = M - N * (grosor / 2)[..., None]
    v = np.concatenate([fuera.reshape(-1, 3), dentro.reshape(-1, 3)])
    k = nu * nv
    idx = np.arange(k).reshape(nu, nv)
    a, b, c, d = idx[:-1, :-1].ravel(), idx[1:, :-1].ravel(), idx[1:, 1:].ravel(), idx[:-1, 1:].ravel()
    cara = np.concatenate([np.stack([a, b, c], 1), np.stack([a, c, d], 1)])
    t = [cara, cara[:, [0, 2, 1]] + k]
    # bordes: une el contorno de fuera con el de dentro. El contorno va en el mismo sentido que
    # las aristas de borde de `cara`, así que los muros las recorren al revés (e -> s) y cada
    # arista dirigida queda con su inversa: la pieza es cerrada y coherente
    contorno = np.concatenate([idx[:, 0], idx[-1, 1:], idx[-2::-1, -1], idx[0, -2:0:-1]])
    s, e = contorno, np.roll(contorno, -1)
    t.append(np.stack([e, s, e + k], 1))
    t.append(np.stack([s + k, e + k, s], 1))
    t = np.concatenate(t)
    # orientación: con la normal N hacia fuera, la cara de fuera tiene que mirar como N
    p = v[t[0]]
    nf = np.cross(p[1] - p[0], p[2] - p[0])
    if nf @ N.reshape(-1, 3)[t[0, 0]] < 0:
        t = t[:, [0, 2, 1]]
    return v, t


def _normales_vertice(v, t):
    p = v[t]
    n = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    out = np.zeros_like(v)
    for j in range(3):
        for dd in range(3):
            out[:, dd] += np.bincount(t[:, j], n[:, dd], len(v))
    return out / np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-12)


def _remuestrear(puntos, n):
    """n puntos repartidos por longitud de arco a lo largo de una polilínea."""
    seg = np.linalg.norm(np.diff(puntos, axis=0), axis=1)
    s = np.concatenate([[0], np.cumsum(seg)])
    q = np.linspace(0, s[-1], n)
    return np.stack([np.interp(q, s, puntos[:, k]) for k in range(3)], 1)


def _suavizar_curva(p, veces=3):
    p = p.copy()
    for _ in range(veces):
        p[1:-1] = 0.25 * p[:-2] + 0.5 * p[1:-1] + 0.25 * p[2:]
    return p


def _salida(v, t, side):
    """Al lado pedido; devuelve (vértices, normales, triángulos)."""
    if side == "L":
        v = _reflejar(v)
        t = t[:, [0, 2, 1]]
    return v, _normales_vertice(v, t), t


# ---------------------------------------------------------------------------------------------
# Puntos de referencia (marco derecho)
# ---------------------------------------------------------------------------------------------
def _punta_espinosa(v):
    """Punto más posterior de la vértebra cerca de la línea media (vértice de la apófisis espinosa)."""
    m = v[np.abs(v[:, 0]) < 8]
    return m[m[:, 1].argmax()]


def referencias_dorsal(huesos, musculos):
    """Curva de origen (polilínea de atrás-arriba a lateral-arriba) e inserción del dorsal ancho."""
    origen = []
    for nombre in [f"t{i}" for i in range(7, 13)] + [f"l{i}" for i in range(1, 6)]:
        p = _punta_espinosa(huesos[nombre][0]).copy()
        p[0] = -1.5  # el borde medial queda en la línea media, sin cruzarla
        origen.append(p)
    sac = huesos["sacrum"][0]
    s = sac[(np.abs(sac[:, 0]) < 8) & (sac[:, 2] > 888) & (sac[:, 2] < 912)]
    p = s[s[:, 1].argmax()].copy(); p[0] = -1.5
    origen.append(p)
    # cresta ilíaca: lo más alto de cada franja de x, solo la parte de atrás
    hb = huesos["hip_bone"][0]
    cresta = []
    for x in np.arange(-36, -100, -8.0):
        f = hb[(hb[:, 0] <= x) & (hb[:, 0] > x - 8) & (hb[:, 1] > -60)]
        if len(f):
            cresta.append(f[f[:, 2].argmax()])
    cresta = np.array(cresta)
    cresta = cresta[cresta[:, 1] > cresta[0, 1] - 50]  # tercio posterior
    origen += list(cresta)
    # costillas 11 y 10: su punto más lateral en la franja posterolateral
    for r in (11, 10):
        v = huesos[f"rib_{r}"][0]
        f = v[(v[:, 1] > -90) & (v[:, 1] < -55)]
        origen.append(f[f[:, 0].argmin()])
    origen = np.array(origen)
    # inserción: cara anteromedial del húmero, justo por delante de la del redondo mayor
    hu = huesos["humerus"][0]
    tm = musculos["teres_major"][0]
    cerca = np.linalg.norm(tm[:, None] - hu[None], axis=2).min(1) < 4
    z0, z1 = tm[cerca, 2].min() + 4, tm[cerca, 2].max() + 6
    insercion = []
    for z in np.linspace(z0, z1, 6):
        f = hu[np.abs(hu[:, 2] - z) < 5]
        c = f.mean(0)
        dirr = np.array([0.55, -1.0, 0.0]); dirr /= np.linalg.norm(dirr)
        insercion.append(f[((f - c) @ dirr).argmax()] + dirr * 1.5)
    insercion = np.array(insercion)
    return dict(origen=origen, cresta=cresta, insercion=insercion, costillas=origen[-2:])


# ---------------------------------------------------------------------------------------------
# Dorsal ancho
# ---------------------------------------------------------------------------------------------
def make_lats(bones, muscles, side):
    """Malla del dorsal ancho (vértices, normales, triángulos) del lado `side` ('L' o 'R').
    `bones` y `muscles`: {id de pieza: (v, t)} con los ids del binario (p. ej. 'rib_10_R')."""
    hu = _marco_derecho(bones, side)
    mu = _marco_derecho(muscles, side)
    ref = referencias_dorsal(hu, mu)
    O = _suavizar_curva(_remuestrear(ref["origen"], LATS_NU), 2)
    # las fibras de arriba (D7) llegan a la parte baja de la inserción y las laterales a la alta
    I = _remuestrear(ref["insercion"], LATS_NU)
    u = np.linspace(0, 1, LATS_NU)[:, None, None]
    v = np.linspace(0, 1, LATS_NV)[None, :, None]
    P0 = O[:, None] + v * (I[:, None] - O[:, None])
    # proyección radial desde el eje del tronco
    eje = np.stack([np.zeros_like(P0[..., 0]), np.full_like(P0[..., 0], LATS_EJE_Y), P0[..., 2]], -1)
    rad = P0 - eje
    r0 = np.linalg.norm(rad, axis=2)
    d = rad / r0[..., None]
    sv, st = _juntar([_elegir(mu, LATS_SOPORTE_MUSCULOS), _elegir(hu, LATS_SOPORTE_HUESOS, True)])
    cv, ct = _elegir(mu, LATS_CUBIERTA)
    o = eje.reshape(-1, 3); dd = d.reshape(-1, 3)
    _, rs = impactos(o, dd, sv, st)
    rc, _ = impactos(o, dd, cv, ct)
    rs = rs.reshape(r0.shape); rc = rc.reshape(r0.shape)
    vv = np.broadcast_to(v[..., 0], r0.shape)
    libre = vv > 0.85  # cerca de la inserción el rayo ya no toca el tronco: no se proyecta
    rs = np.where(libre, np.nan, rs)
    rs = np.where(np.isnan(rs) & ~libre, r0, rs)
    rs = _sin_pozos(_rellenar(rs), 15.0, 1)
    h = np.maximum(_envolvente(rs, 1, 2), rs) + LATS_HOLGURA  # el suavizado no baja de lo de debajo
    # grosor: más fino en los bordes y en la parte aponeurótica (medial e inferior)
    uu = np.broadcast_to(u[..., 0], r0.shape)
    borde = np.minimum(np.minimum(uu, 1 - uu) * 6, np.minimum(vv, 1 - vv) * 5).clip(0, 1)
    gro = LATS_GROSOR[0] + (LATS_GROSOR[1] - LATS_GROSOR[0]) * borde
    # bajo el trapecio: la cara de fuera queda 1 mm por debajo de su cara profunda
    rc = np.where(np.isnan(rc), np.inf, rc)
    rc = _filtro(rc, np.min, 1)
    h = np.minimum(h, rc - gro / 2 - 1.0)
    M = eje + d * h[..., None]
    # tramo final (axila e inserción): de LATS_V_LIBRE en adelante la lámina se despega poco a poco
    # del tronco y acaba en línea recta hacia la inserción
    j0 = int(round(LATS_V_LIBRE * (LATS_NV - 1)))
    base = M[:, j0].copy()
    for j in range(j0 + 1, LATS_NV):
        f = (j - j0) / (LATS_NV - 1 - j0)
        w = f * f * (3 - 2 * f)
        M[:, j] = (1 - w) * M[:, j] + w * (base + f * (I - base))
    M[:, 0] = O  # el borde de origen, sobre el hueso
    N = _normales_rejilla(M)
    fuera = np.einsum("ijk,ijk->ij", N, d) < 0
    if fuera.mean() > 0.5:
        N = -N
    vtx, tri = _lamina(M, N, gro)
    assert len(tri) <= MAX_TRIANGULOS, len(tri)
    return _salida(vtx, tri, side)


# ---------------------------------------------------------------------------------------------
# Recto abdominal
# ---------------------------------------------------------------------------------------------
def referencias_recto(huesos):
    """Pubis (z de la cresta del pubis), apófisis xifoides y altura del ombligo (disco L3-L4)."""
    hb = huesos["hip_bone"][0]
    pub = hb[(hb[:, 0] > -35) & (hb[:, 1] < -90)]
    pubis = pub[pub[:, 2].argmax()]
    st = huesos["sternum"][0]
    xifoides = st[st[:, 2].argmin()]
    l3, l4 = huesos["l3"][0], huesos["l4"][0]
    ombligo = (l3[:, 2].min() + l4[:, 2].max()) / 2
    return dict(pubis=pubis, xifoides=xifoides, ombligo=ombligo)


def _rejilla_recto(z_bajo, z_xif, zo, z_alto):
    """(X, Z, A, B) de la rejilla del recto: A de 0 (borde medial) a 1 (lateral), B de 0 (pubis)
    a 1 (arriba). `z_alto` es la altura del borde superior en cada columna."""
    a = np.linspace(0, 1, RA_NX)
    b = np.linspace(0, 1, RA_NZ)
    A, B = np.meshgrid(a, b, indexing="ij")
    Z = z_bajo + B * (z_alto[:, None] - z_bajo)
    # ancho: estrecho en el pubis, ~70 mm desde el ombligo hacia arriba
    t_omb = np.clip((Z - z_bajo) / (zo - z_bajo), 0, 1)
    ancho = 32 + 38 * np.sin(t_omb * np.pi / 2) ** 0.8 + 6 * np.clip((Z - zo) / (z_xif - zo), 0, 1)
    X = -(RA_LINEA_ALBA + A * ancho)
    return X, Z, A, B


def _rayos_delante(X, Z, v, t):
    """Primer corte (de delante hacia atrás) de cada punto (X, Z): cuánto sale hacia delante (-y)."""
    o = np.stack([X, np.full_like(X, -400.0), Z], -1).reshape(-1, 3)
    d = np.tile([0.0, 1.0, 0.0], (len(o), 1))
    t0, _ = impactos(o, d, v, t, 600)
    return 400.0 - t0.reshape(X.shape)


def make_rectus_abdominis(bones, muscles, side):
    """Malla del recto abdominal (vértices, normales, triángulos) del lado `side` ('L' o 'R')."""
    hu = _marco_derecho(bones, side)
    mu = _marco_derecho(muscles, side)
    ref = referencias_recto(hu)
    z_bajo = ref["pubis"][2] + 4
    z_xif = ref["xifoides"][2]
    zo = ref["ombligo"]
    sv, st = _juntar([_elegir(mu, RA_SOPORTE_MUSCULOS), _elegir(hu, RA_SOPORTE_HUESOS)])
    cv, ct = _elegir(mu, RA_CUBIERTA)
    # borde de arriba: de la xifoides (medial) a los cartílagos 5.º-7.º (lateral), pero sin asomar
    # por encima del borde inferior del pectoral: allí donde el pectoral está por fuera del apoyo
    # el recto se acaba (queda debajo, como en el cuerpo)
    a = np.linspace(0, 1, RA_NX)
    z_alto = z_xif + 5 + 30 * a
    X, _, _, _ = _rejilla_recto(z_bajo, z_xif, zo, z_alto)
    zs = np.arange(z_xif - 40, z_alto.max() + 1, 2.0)
    Xc = np.repeat(X[:, -1:], len(zs), 1)
    Zc = np.broadcast_to(zs, Xc.shape)
    tapa = _rayos_delante(Xc, Zc, cv, ct) > _rayos_delante(Xc, Zc, sv, st) + 1.0
    for i in range(RA_NX):
        if tapa[i].any():
            z_alto[i] = min(z_alto[i], zs[tapa[i].argmax()] + 3.0)
    z_alto = np.maximum(_suavizar_curva(z_alto[:, None].repeat(3, 1), 2)[:, 0], z_xif)
    X, Z, A, B = _rejilla_recto(z_bajo, z_xif, zo, z_alto)
    # apoyo: la cara de delante del oblicuo externo (y de cartílagos y pubis donde no lo hay)
    s = _sin_pozos(_rellenar(_rayos_delante(X, Z, sv, st)), 10.0)
    s = np.maximum(_envolvente(s, 1, 3), s)  # el suavizado no baja de lo de debajo
    # grosor: lente a lo ancho y más fino en los extremos (tendón en el pubis)
    perfil = np.sin(np.clip(A, 0.02, 0.98) * np.pi) ** 0.45
    extremo = np.clip(B / 0.12, 0, 1) ** 0.7 * np.clip((1 - B) / 0.06, 0, 1) ** 0.5
    gro = np.maximum(RA_GROSOR * perfil * (0.45 + 0.55 * extremo), 2.5)
    # intersecciones tendinosas: una a la altura del ombligo y dos por encima, como surcos suaves
    surcos = np.linspace(zo, z_xif - 28, 3)
    hund = sum(RA_SURCO * np.exp(-((Z - zs_ - 4 * (A - 0.5)) / 4.5) ** 2) for zs_ in surcos)
    hund = hund * (0.4 + 0.6 * perfil)
    # cara profunda sobre el apoyo; la de fuera, el grosor encima menos el surco
    dentro = s + RA_HOLGURA
    fuera = dentro + gro - hund
    # abajo, la cara profunda baja hasta la cresta del pubis (el tendón se fija en el hueso y no
    # queda flotando delante); la de fuera sigue sobre la pared, así que por delante no cambia
    f = np.clip(1 - B / RA_TRAMO_PUBIS, 0, 1)
    w = f * f * (3 - 2 * f) * perfil ** 2  # más hondo en el centro de la banda: como una quilla
    dentro = np.minimum((1 - w) * dentro + w * (-ref["pubis"][1] + 1.0), fuera - 2.0)
    Mi = np.stack([X, -dentro, Z], -1)
    Mo = np.stack([X, -fuera, Z], -1)
    M = (Mi + Mo) / 2
    g = np.linalg.norm(Mo - Mi, axis=2)
    N = np.zeros_like(M); N[..., 1] = -1.0  # la cara de fuera mira hacia delante
    vtx, tri = _lamina(M, N, g)
    assert len(tri) <= MAX_TRIANGULOS, len(tri)
    return _salida(vtx, tri, side)


# ---------------------------------------------------------------------------------------------
# Piezas y zonas
# ---------------------------------------------------------------------------------------------
def piezas(bones, muscles, etiquetas):
    """Las cuatro piezas generadas, como dicts para `convertir.escribir`."""
    out = []
    for clave, muscle, en, fabrica in (("lats", "LATS", "latissimus dorsi (approximate shape)", make_lats),
                                       ("rectus_abdominis", "RECTUS_ABDOMINIS",
                                        "rectus abdominis (approximate shape)", make_rectus_abdominis)):
        for side in ("L", "R"):
            v, _, t = fabrica(bones, muscles, side)
            out.append(dict(id=f"{clave}_{side}", nameEn=("left " if side == "L" else "right ") + en,
                            nameEs=etiquetas[muscle], kind="muscle", muscle=muscle, side=side, layer=0,
                            generated=True, v=v, t=t, clave=clave, crudos=len(t)))
    return out


def _zona(kind, pieza, puntos, hueso, parte, minimo=8.0, maximo=60.0):
    puntos = np.atleast_2d(puntos)
    c = puntos.mean(0)
    r = float(np.clip(np.linalg.norm(puntos - c, axis=1).max() + 6, minimo, maximo))
    return {"kind": kind, "pieceId": pieza, "center": [round(float(x), 1) for x in c],
            "radius": round(r, 1), "boneEs": hueso, "partEs": parte}


def zonas(bones, muscles):
    """Zonas de origen e inserción (lado derecho) de LATS y RECTUS_ABDOMINIS, sobre los huesos
    donde se fija cada borde de las mallas generadas."""
    hu = _marco_derecho(bones, "R")
    mu = _marco_derecho(muscles, "R")
    ref = referencias_dorsal(hu, mu)
    org = ref["origen"]
    dorsal = [
        _zona("origin", "t9_C", org[:6], "Vértebras", "Apófisis espinosas de D7 a D12"),
        _zona("origin", "l3_C", org[6:12], "Vértebras lumbares y sacro", "Apófisis espinosas (fascia toracolumbar)"),
        _zona("origin", "hip_bone_R", ref["cresta"], "Ilion", "Cresta ilíaca: tercio posterior"),
        _zona("origin", "rib_11_R", ref["costillas"], "Costillas", "10.ª a 12.ª"),
        _zona("insertion", "humerus_R", ref["insercion"], "Húmero", "Surco intertubercular"),
    ]
    # recto: borde de abajo (cara profunda) y borde de arriba, partido en xifoides y cartílagos
    v, _, _ = make_rectus_abdominis(bones, muscles, "R")
    k = len(v) // 2
    profunda = v[k:].reshape(RA_NX, RA_NZ, 3)
    abajo, arriba = profunda[:, 0], profunda[:, -1]
    medial = arriba[:, 0] > -15
    recto = [
        _zona("origin", "hip_bone_R", abajo, "Pubis", "Cresta del pubis y sínfisis", 8, 30),
        _zona("insertion", "costal_cartilages_R", arriba[~medial], "Cartílagos costales", "5.º a 7.º", 10, 45),
        _zona("insertion", "sternum_C", arriba[medial], "Esternón", "Apófisis xifoides", 8, 20),
    ]
    return {"LATS": dorsal, "RECTUS_ABDOMINIS": recto}
