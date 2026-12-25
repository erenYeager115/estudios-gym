"""Campo de distancias de la piel y su superficie. Se construye la mitad izquierda (x > 0) y se refleja.

Cada parte (tronco, brazo, pierna, pie) sale de los vóxeles de músculos y huesos: unión, cierre de los huecos, distancia con
signo, difuminado y unos mm hacia fuera. Cabeza, cuello, mano y pantalón son formas sencillas. Todo se junta con uniones suaves.
"""
import re
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comun import *  # noqa: E402,F403
import brazos  # noqa: E402

H = 2.0  # lado del vóxel
LO = np.array([1.0 - 20 * H, -272.0, -92.0])  # la fila 19/20 queda a ±1 mm: x = 0 es el centro de una celda
HI = np.array([345.0, 60.0, 1672.0])
FORMA = tuple(int(x) for x in np.ceil((HI - LO) / H) + 1)

DESPEGUE = {"tronco": 3.4, "brazo": 4.5, "pierna": 4.0}
BAJO_ROPA_MM = 2.6      # lo que baja la piel (tronco y muslo) donde va el pantalón
PANTALON_MM = 2.2       # y lo que sobresale el pantalón de esa piel
# Lo que se rebaja donde el cuerpo se apoya en el material, para que la piel no entre en él más que los músculos
REBAJE_NUCA_MM, REBAJE_PECHO_MM, REBAJE_MUSLO_MM = 6.0, 2.2, 1.6  # espalda alta en el suelo; máquina de press; apoyo de las hiperextensiones
REDONDO_MM, REDONDO_Z = 4.0, 1250.0  # tripa del deltoides por fuera: sin ella el contorno del hombro bajaba recto


# ------------------------------------------------------------------------------------------- distancia y difuminado
def _min_mas(f, eje, r):
    """Mínimo de f(x + k) + k² por un eje, |k| ≤ r (distancia al cuadrado en vóxeles)."""
    f = np.moveaxis(f, eje, 0)
    out = f.copy()
    for k in range(1, r + 1):
        np.minimum(out[k:], f[:-k] + k * k, out=out[k:])
        np.minimum(out[:-k], f[k:] + k * k, out=out[:-k])
    return np.moveaxis(out, 0, eje)


def distancia(g, r=18):
    """Distancia con signo (mm, negativa dentro) a la frontera de una máscara, hasta r vóxeles."""
    def fuera(m):
        f = np.where(m, 0.0, 1e6).astype(np.float32)
        for eje in range(3):
            f = _min_mas(f, eje, r)
        return np.minimum(np.sqrt(f), r)
    return ((np.maximum(fuera(g) - 0.5, 0) - np.maximum(fuera(~g) - 0.5, 0)) * H).astype(np.float32)


def gauss(f, sigma):
    """Difuminado gaussiano; sigma en mm (número o por ejes), con el borde repetido."""
    s = np.broadcast_to(sigma, 3) / H
    for eje in range(3):
        if s[eje] < 0.2:
            continue
        r = int(np.ceil(3 * s[eje]))
        k = np.exp(-0.5 * (np.arange(-r, r + 1) / s[eje]) ** 2); k /= k.sum()
        g = np.moveaxis(np.pad(f, [(r, r) if e == eje else (0, 0) for e in range(3)], mode="edge"), eje, 0)
        n = f.shape[eje]
        out = np.zeros((n,) + g.shape[1:], np.float32)
        for i, p in enumerate(k):
            out += np.float32(p) * g[i:i + n]
        f = np.moveaxis(out, 0, eje)
    return f


def cerrar(g, mm):
    """Cierre redondo de radio `mm` con distancias (tapa surcos y agujeros de hasta 2·mm)."""
    d = distancia(g, int(mm / H) + 2)
    return distancia(~(d <= mm), int(mm / H) + 2) >= mm  # queda lo que está a mm o más de lo de fuera


def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return (b * (1 - h) + a * h - k * h * (1 - h)).astype(np.float32)


# ------------------------------------------------------------------------------------------- trozos de rejilla
class Caja:
    """Trozo de la rejilla global que cubre [lo, hi] (mm). Con `sim`, x va de −hi a hi (para el tronco)."""
    def __init__(self, lo, hi):
        self.i0 = np.floor((np.asarray(lo, float) - LO) / H).astype(int)
        self.i1 = np.ceil((np.asarray(hi, float) - LO) / H).astype(int) + 1
        self.lo = LO + self.i0 * H
        self.forma = tuple(self.i1 - self.i0)
        self.rej = (self.lo, H, self.forma)

    def ejes(self):
        return [(self.lo[k] + np.arange(self.forma[k]) * H).astype(np.float32).reshape([-1 if e == k else 1 for e in range(3)]) for k in range(3)]

    def puntos(self):
        return np.stack(np.broadcast_arrays(*self.ejes()), -1).reshape(-1, 3)


def poner(F, caja, f, k):
    """Une `f` (en `caja`) al campo global con unión suave de k mm."""
    a, b = np.maximum(caja.i0, 0), np.minimum(caja.i1, FORMA)
    g = tuple(slice(x, y) for x, y in zip(a, b))
    l = tuple(slice(x - o, y - o) for x, y, o in zip(a, b, caja.i0))
    kk = k if np.isscalar(k) else k[l]
    F[g] = smin(F[g], f[l], kk)


def voxeles(mallas, caja):
    g = np.zeros(caja.forma, bool)
    for v, t in mallas:
        malla.rasterizar(caja.rej, v, t, g)
    return g


# ------------------------------------------------------------------------------------------- formas sencillas
def elipsoide(P, c, r):
    """Distancia aproximada a un elipsoide."""
    q = [(P[k] - c[k]) / r[k] for k in range(3)]
    k0 = np.sqrt(sum(x * x for x in q))
    k1 = np.sqrt(sum((x / r[i]) ** 2 for i, x in enumerate(q)))
    return (k0 * (k0 - 1) / np.maximum(k1, 1e-6)).astype(np.float32)


def capsula(q, a, b, ra, rb):
    """Distancia a un cono de puntas redondas; q: n × 3."""
    ab = b - a
    t = np.clip((q - a) @ ab / (ab @ ab), 0, 1)
    return np.linalg.norm(q - a - t[:, None] * ab, axis=1) - (ra + (rb - ra) * t)


def smin1(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b * (1 - h) + a * h - k * h * (1 - h)


CENTRO_MANO, FILAS_MANO = pesos.marco_mano(JUNTAS)


def a_la_mano(p):
    """Puntos de la mitad izquierda en el marco de la mano: hacia el pulgar, hacia fuera de la palma, hacia los dedos."""
    return (p * (-1, 1, 1) - CENTRO_MANO) @ FILAS_MANO.T


HUECO_MM, RENDIJA, HUECO_BARRA_MM = 3.4, 17.0, 6.5


def mano(q):
    """Mano de dibujo: cuatro dedos y pulgar sueltos sobre una palma blanda. `q` en el marco de la mano."""
    dedos = pesos.DEDOS.copy()
    pul = pesos.PULGAR.copy()
    # muñeca
    f = np.minimum(capsula(q, np.array([-8.0, -2, -60]), np.array([-7.0, -1, 18]), 14, 18), capsula(q, np.array([9.0, -2, -60]), np.array([8.0, -1, 18]), 14, 18))
    # palma: metacarpianos gordos unidos entre sí
    for k, d in enumerate(dedos):
        a, b = d[0] + (0, 0.0, -2), d[1] + (0, 1.0, -6)
        c = capsula(q, a, b, 11.5, 11.5)
        f = smin1(f, c, 14)
    f = smin1(f, capsula(q, np.array([19.0, 4, 20]), np.array([32.0, 6, 40]), 12, 10), 14)   # almohadilla del pulgar
    f = smin1(f, capsula(q, np.array([-20.0, 4, 22]), np.array([-31.0, 3, 52]), 11, 9), 14)  # la del meñique
    # por la palma pasa la barra (centro a 11 mm + su radio de la muñeca): nada sobresale de ahí
    f = -smin1(-f, np.maximum(11.0 - q[:, 1], (34.0 - q[:, 2]) * -1.0 - 60.0), 4)
    libre = []
    for k, d in enumerate(dedos):
        punta = d[3] + (d[2] - d[3]) / np.linalg.norm(d[2] - d[3]) * 2.0
        g = np.minimum(capsula(q, d[1] + (0, 1.5, -4), d[2], 9.2, 8.4), capsula(q, d[2], punta, 8.4 if k else 7.6, 7.6 if k else 6.0))  # el meñique, más fino
        libre.append(g)
    # entre dedo y dedo, una rendija limpia desde la membrana (RENDIJA mm por delante de los nudillos) hasta la punta
    z = q[:, 2] - np.interp(q[:, 0], dedos[:, 1, 0], dedos[:, 1, 2])
    hueco = -8 + (8 + HUECO_MM / 2) * suave(z, RENDIJA - 7, RENDIJA + 3)
    sueltos = []
    for i, g in enumerate(libre):
        for j in (i - 1, i + 1):
            if 0 <= j < len(libre):
                g = -smin1(-g, -((g - libre[j]) / 2 + hueco), 2.5)
        sueltos.append(g)
    f = smin1(f, np.minimum.reduce(sueltos), 6)
    t = np.minimum(capsula(q, pul[0] + (-3, 1, 8), pul[1], 12.0, 12.0), capsula(q, pul[1], pul[2], 12.0, 10.8))
    t = np.minimum(t, capsula(q, pul[2], pul[3], 10.8, 9.2))
    # la membrana entre pulgar e índice se aparta del sitio de la barra (cruzada como en la sentadilla), que al cerrar la mano se metía en ella
    u = np.array([-0.956, 0.169, 0.241]); d = q - (0, 25.0, 66.0)
    lejos = np.linalg.norm(d - (d @ u)[:, None] * u, axis=1)
    f = -smin1(-f, lejos - 14.0 - HUECO_BARRA_MM * suave(q[:, 0], 16, 30) * (1 - suave(q[:, 2], 72, 90)), 4)
    return smin1(f, t, 8)


EJE_PIE = np.array([0.31, -0.95]) / np.hypot(0.31, 0.95)


def pie(P):
    """Pie de calcetín: secciones ovaladas a lo largo del pie, medidas en los huesos."""
    x, y, z = P
    s = (x - 75) * EJE_PIE[0] + (y + 71) * EJE_PIE[1]
    l = -(x - 75) * EJE_PIE[1] + (y + 71) * EJE_PIE[0]
    s1 = s + 0.30 * l * suave(s, 50, 130)  # la punta cae hacia el dedo pequeño
    est = [-56, -25, 0, 30, 60, 90, 115, 140, 160, 178]
    lo = np.interp(s, est, [-29, -33, -34, -33, -30, -30, -33, -34, -33, -30])
    hi = np.interp(s, est, [27, 32, 36, 39, 42, 48, 54, 56, 54, 48])
    arriba = np.interp(s1, [-56, 0, 36, 60, 84, 108, 132, 156, 183], [-2, 4, 12, -2, -17, -29, -38, -45, -50])
    remate = np.sqrt(np.clip(1 - np.clip((s1 - 116) / 60, 0, 1) ** 2.0, 1e-4, 1)) * np.sqrt(np.clip(1 - np.clip((-22 - s) / 34, 0, 1) ** 2.2, 1e-4, 1))
    w, c = (hi - lo) / 2 * remate, (hi + lo) / 2
    h = (arriba + 84) / 2 * (0.6 + 0.4 * remate)
    zc = -84 + h
    n = (np.abs((l - c) / w) ** 2.5 + np.abs((z - zc) / h) ** 2.5) ** (1 / 2.5)
    return ((n - 1) * np.minimum(w, h)).astype(np.float32)


def planta(x, y):
    """Altura de la planta: plana, y desde la bola del pie sube un poco hacia la punta, como los huesos."""
    s = (x - 75) * EJE_PIE[0] + (y + 71) * EJE_PIE[1]
    return -73.0 + 8.0 * np.clip((s - 112) / 55, 0, 1.2) ** 2 + 1.5 * np.exp(-((s - 72) / 18) ** 2)  # lo último: el canto del escalón de gemelos


def cabeza(P):
    """Huevo con mandíbula marcada; mm del modelo (y hacia la espalda)."""
    x, y, z = P
    crane = elipsoide(P, (0, -78, 1548), (81, 104, 95))
    cara = elipsoide(P, (0, -118, 1488), (62, 71, 70))
    f = smin(crane, cara, 45)
    menton = elipsoide(P, (0, -152, 1441), (30, 26, 20))
    return smin(f, menton, 34)


def orejas(P):
    x, y, z = P
    c, s = np.cos(0.25), np.sin(0.25)
    yy, zz = y + 74, z - 1512
    Q = (x - 79, yy * c + zz * s, -yy * s + zz * c)
    return elipsoide(Q, (0, 0, 0), (8.5, 14, 22))  # una lenteja lisa: con menos triángulos el hueco de dentro salía sucio


# ------------------------------------------------------------------------------------------- pantalón
CADERA, RODILLA = np.array(JUNTAS["hip_L"]["center"]), np.array(JUNTAS["knee_L"]["center"])
CODO = np.array(JUNTAS["elbow_L"]["center"])
EJE_MUSLO = (RODILLA - CADERA) / np.linalg.norm(RODILLA - CADERA)
BAJO_MM = 205.0        # del centro de la cadera al bajo, a lo largo del fémur
CINTURA_Z = 936.0
AXILA_Z = 1240.0
ENTREPIERNA_Z = 742.0


def bajo_pantalon(P):
    """Negativo por encima del bajo."""
    return sum((P[k] - CADERA[k]) * EJE_MUSLO[k] for k in range(3)) - BAJO_MM


def cintura(P):
    """Negativo por debajo de la cintura (un poco más alta por detrás)."""
    return P[2] - (CINTURA_Z + 0.10 * (P[1] + 90))


def rellenar_hoyos(F):
    """Delante, en la base del cuello y junto a las clavículas, quedaban hoyos que marcaban mucho la garganta. Ahí se difumina
    el campo y solo se añade lo que ese difuminado rellena."""
    h = Caja((-39, -215, 1240), (80, -60, 1440))
    g = tuple(slice(a, b) for a, b in zip(h.i0, h.i1))
    x, y, z = h.ejes()
    m = suave(-y, 85, 110) * suave(z, 1255, 1285) * (1 - suave(z, 1395, 1420)) * (1 - suave(x, 50, 75))
    F[g] += (m * (np.minimum(gauss(F[g], 16.0), F[g]) - F[g])).astype(np.float32)


def campo(piezas, V=1.0):
    """(campo de distancias de la piel, de qué lado queda cada punto) con el volumen de brazo V."""
    F = np.full(FORMA, 60.0, np.float32)
    t0 = time.time()

    # --- tronco (simétrico: se juntan las dos mitades antes de rellenar)
    quita = ("skull_C", "mandible_C")
    tron = [p for p in piezas if (p["kind"] != "base" or p["layer"] == 0) and p["id"] not in quita
            and not re.match(r"(hand|foot)_", p["id"]) and not cuerpo._BRAZO.fullmatch(p["id"]) and not cuerpo._PIERNA.fullmatch(p["id"])]
    c = Caja((-290, -262, 640), (290, 50, 1540))

    def f_tronco():
        g = voxeles([(p["v"], p["t"]) for p in tron], c)
        g |= g[::-1]
        return distancia(malla.rellenar_cortes(cerrar(g, 13), 2))
    d = f_tronco()
    x, y, z = c.ejes()
    fino, T, ancho = gauss(d, 5.0), gauss(d, 10.0), gauss(d, 16)
    # pecho y abdominales: se deja parte del dibujo del músculo
    m = suave(-y, 120, 150) * suave(z, 960, 1000) * (1 - suave(z, 1250, 1300)) * (1 - suave(np.abs(x), 95, 140))
    T = T + 0.45 * m * (fino - T)
    # espalda y cuello: solo una insinuación
    m = np.maximum(0.65 * suave(y, -75, -45), suave(z, 1350, 1390))
    T = T + m * (ancho - T)
    # vientre un poco más plano
    T = T + 8.0 * suave(-y, 130, 180) * suave(z, 800, 890) * (1 - suave(z, 950, 1060))
    # la cresta ilíaca y el costado se alisan más, que ahí el músculo se corta en seco
    m = suave(z, 860, 900) * (1 - suave(z, 985, 1040))
    T = T * (1 - m) + ancho * m
    T = T + REBAJE_NUCA_MM * suave(y, -45, -20) * suave(z, 1225, 1325) * (1 - suave(z, 1390, 1440)) * (1 - suave(np.abs(x), 45, 125))
    T = T + REBAJE_PECHO_MM * suave(-y, 170, 200) * suave(z, 1070, 1110) * (1 - suave(z, 1150, 1190)) * (1 - suave(np.abs(x), 70, 110))
    ropa = 1 - suave(z, 925, 985)
    T = T - DESPEGUE["tronco"] + BAJO_ROPA_MM * ropa - brazos.deltoides((x, y, z), V).astype(np.float32)
    print("  tronco", round(time.time() - t0), "s", flush=True)

    # --- brazo
    b = Caja((110, -215, 770), (335, 30, 1360))
    br = []
    for p in piezas:
        if cuerpo._BRAZO.fullmatch(p["id"]) and p["side"] == "L" and not p["id"].startswith("hand"):
            q = a_la_mano(p["v"])[:, 2]
            br.append((p["v"], p["t"][(q[p["t"]] < 6).all(1)]))
    d = distancia(malla.rellenar(cerrar(voxeles(br, b), 9)))
    B = gauss(d, 7.5)
    if V:  # codo sin escalón: ahí se alisa más a lo largo
        zb = b.ejes()[2]
        m = min(V, 1) * suave(zb, 990, 1050) * (1 - suave(zb, 1105, 1160))
        B = B + m * (gauss(d, (9, 9, 26)) - B)
    B = brazos.ensanchar(B - DESPEGUE["brazo"], b, V)

    # --- pierna
    l = Caja((-20, -190, -70), (180, 45, 960))
    pi = [(p["v"], p["t"]) for p in piezas if cuerpo._PIERNA.fullmatch(p["id"]) and p["side"] == "L" and not p["id"].startswith("foot")]
    pi = [(v, t[(v[t][:, :, 2] > -25).all(1)]) for v, t in pi]
    L = gauss(distancia(malla.rellenar(cerrar(voxeles(pi, l), 10))), 9.5) - DESPEGUE["pierna"]
    L = L + (BAJO_ROPA_MM * suave(l.ejes()[2], 560, 640)).astype(np.float32)

    # --- pie
    f = Caja((10, -266, -90), (205, 20, 60))
    G = gauss(distancia(pie(f.ejes()) < 0), 5.0)
    G = -smin(-G, np.broadcast_to(f.ejes()[2] - planta(*f.ejes()[:2]), G.shape).astype(np.float32), 6)
    print("  miembros", round(time.time() - t0), "s", flush=True)

    poner(F, c, T, 1e-3)
    gb = tuple(slice(p, q) for p, q in zip(np.maximum(b.i0, 0), np.minimum(b.i1, FORMA)))
    bb = tuple(slice(q.start - o, q.stop - o) for q, o in zip(gb, b.i0))
    poner(F, b, B, 14)
    if V:  # por fuera del hombro se alisa la unión, para que el deltoides caiga sobre el brazo sin muesca
        xb, _, zb = b.ejes()
        m = np.broadcast_to(min(V, 1) * suave(xb, 172, 200) * suave(zb, 1085, 1150) * (1 - suave(zb, 1245, 1300)), b.forma)[bb]
        F[gb] += (m * (gauss(F[gb], (9, 9, 24)) - F[gb])).astype(np.float32)
        tripa = suave(xb, 200, 232) * np.exp(-((zb - REDONDO_Z) / 42.0) ** 2)  # más arriba, los dedos se hundían en la frontal
        F[gb] -= (min(V, 1) * REDONDO_MM * np.broadcast_to(tripa, b.forma)[bb]).astype(np.float32)
    # axila: rendija entre brazo y costado hasta AXILA_Z, para que con el brazo arriba la piel no haga una capa
    Tb = np.full(FORMA, 60.0, np.float32); poner(Tb, c, T, 1e-3)
    raja = np.maximum(np.abs(Tb[gb] - B[bb]) * 0.6 - 3.0, np.broadcast_to(b.ejes()[2], b.forma)[bb] - AXILA_Z)
    raja = np.maximum(raja, np.broadcast_to(b.ejes()[0], b.forma)[bb] - 171.0)  # solo por dentro del húmero
    raja = gauss(raja.astype(np.float32), 3.0)
    F[gb] = -smin(-F[gb], raja, 7)
    del Tb
    poner(F, l, L, 14)
    lm = L[::-1]  # la otra pierna, para que la entrepierna quede redonda
    cm = Caja((0, 0, 0), (1, 1, 1)); cm.forma = l.forma
    cm.i1 = np.array([40 - l.i0[0], l.i1[1], l.i1[2]]); cm.i0 = cm.i1 - np.array(l.forma)
    poner(F, cm, lm, 14)
    poner(F, f, G, 26)

    # --- mano
    h = Caja((190, -225, 625), (345, -40, 905))
    M = gauss(mano(a_la_mano(h.puntos())).reshape(h.forma).astype(np.float32), 1.2)
    poner(F, h, M, 24)

    # --- cuello y cabeza
    e = Caja((-39, -215, 1262), (110, 45, 1665))
    P = e.ejes()
    pp = e.puntos()
    cu = capsula(pp * (1, 1, 1), np.array([0, -74.0, 1340]), np.array([0, -86.0, 1475]), 54, 51).reshape(e.forma).astype(np.float32)
    # por delante la unión es corta: una curva amplia llenaba el hueco de la garganta, donde va la barra de la sentadilla frontal
    poner(F, e, cu, np.broadcast_to(34 - 24 * suave(-P[1], 85, 115), e.forma).astype(np.float32))
    C = cabeza(P)
    detras = suave(P[1], -120, -40)
    poner(F, e, C, np.broadcast_to(8 + 14 * detras, e.forma).astype(np.float32))
    poner(F, e, orejas(P), 5)
    rellenar_hoyos(F)

    # --- pantalón: el cuerpo más liso y unos mm más gordo, entre la cintura y el bajo
    s = Caja((-39, -250, 560), (230, 45, 975))
    sl = tuple(slice(a, b_) for a, b_ in zip(np.maximum(s.i0, 0), np.minimum(s.i1, FORMA)))
    s = Caja(LO + np.array([q.start for q in sl]) * H, LO + (np.array([q.stop for q in sl]) - 1) * H)
    P = s.ejes()
    # sin las manos, que en reposo quedan al lado del muslo
    S = np.full(FORMA, 60.0, np.float32)
    poner(S, c, T, 1e-3); poner(S, l, L, np.broadcast_to(18 + 17 * suave(l.ejes()[0], 105, 140), l.forma).astype(np.float32)); poner(S, cm, lm, 18)
    S = gauss(S[sl], (12, 11, 16))
    S = S - PANTALON_MM
    # que la piel de debajo no asome por donde el pantalón es más liso que ella
    D = np.full(FORMA, 60.0, np.float32); poner(D, c, T, 1e-3); poner(D, l, L, 14); poner(D, cm, lm, 14)
    S = smin(S, D[sl] - 1.0, 3); del D
    S = S + (REBAJE_MUSLO_MM * suave(-P[1], 115, 145) * suave(P[2], 565, 600) * (1 - suave(P[2], 690, 740))).astype(np.float32)
    # perneras separadas por debajo de la entrepierna
    S = -smin(-S, np.broadcast_to(np.maximum(np.abs(P[0]) - 4.0, P[2] - ENTREPIERNA_Z), S.shape).astype(np.float32), 6)
    S = -smin(-S, -np.broadcast_to(bajo_pantalon(P), S.shape).astype(np.float32), 3)
    S = -smin(-S, -np.broadcast_to(cintura(P), S.shape).astype(np.float32), 4)
    poner(F, s, S, 1.5)
    # de qué lado queda cada punto: negativo en brazo y mano, positivo en tronco, piernas y pantalón (lo usa pesar.py)
    lado = np.full(FORMA, 60.0, np.float32); poner(lado, b, B, 1e-3); poner(lado, h, M, 1e-3)
    Tb = np.full(FORMA, 60.0, np.float32); poner(Tb, c, T, 1e-3); poner(Tb, l, L, 1e-3); poner(Tb, s, S, 1e-3)
    lado -= Tb; del Tb
    # simetría exacta en la franja central
    F[:20] = F[39:19:-1]
    print("  campo", round(time.time() - t0), "s", flush=True)
    return F, lado


def trilineal(F, p):
    q = np.clip((p - LO) / H, 0, np.array(FORMA) - 1.001)
    i = q.astype(int); f = (q - i).astype(np.float64)
    out = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[:, 0] if dx else 1 - f[:, 0]) * (f[:, 1] if dy else 1 - f[:, 1]) * (f[:, 2] if dz else 1 - f[:, 2])
                out = out + w * F[i[:, 0] + dx, i[:, 1] + dy, i[:, 2] + dz]
    return out


def gradiente(F, p, e=2.0):
    return np.stack([(trilineal(F, p + d) - trilineal(F, p - d)) / (2 * e) for d in np.eye(3) * e], 1)


def superficie(F, h):
    """Mitad x ≥ 0 de la superficie, con el borde en x = 0, muestreando el campo cada `h` mm."""
    def reja(a, b, fino):
        x = [a]
        while x[-1] < b:
            x.append(x[-1] + (min(h, 1.8) if fino[0] < x[-1] < fino[1] else h))
        return np.array(x)
    xs = reja(-3.5 * h, HI[0], (195, 330))  # más fina en la mano
    ys, zs = reja(LO[1], HI[1], (0, 0)), reja(LO[2], HI[2], (625, 795))
    G = np.zeros((len(xs), len(ys), len(zs)), np.float32)
    for k, x in enumerate(xs):
        P = np.stack(np.meshgrid([abs(x)], ys, zs, indexing="ij"), -1).reshape(-1, 3)
        G[k] = trilineal(F, P).reshape(len(ys), len(zs))
    pos, tri = malla.surface_nets(-G, np.zeros(3), 1.0, 0.0)
    pos = np.stack([np.interp(pos[:, k], np.arange(len(a)), a) for k, a in enumerate((xs, ys, zs))], 1)
    ok = (pos[tri][:, :, 0] > -0.2).all(1)
    pos, tri = convertir.compactar(pos, tri[ok])
    return afinar(F, pos), tri


def afinar(F, pos, veces=3):
    centro = np.abs(pos[:, 0]) < 0.3
    for _ in range(veces):
        g = gradiente(F, pos)
        d = trilineal(F, pos)
        m = d / np.maximum((g * g).sum(1), 0.25)
        pos = pos - np.clip(m, -1.5, 1.5)[:, None] * g
        pos[centro, 0] = 0
    return pos


def importancia(p):
    """Cuánto cuesta quitar un vértice cerca de `p`: más en dedos, orejas, axila y bordes del pantalón."""
    x, y, z = p
    P = (x, y, z)
    if x < 176 + (936 - z) * 0.15 and 560 < z < 975 and (abs(bajo_pantalon(P)) < 7 or abs(cintura(P)) < 7):
        return 8.0
    if z < 800 and x > 195:
        return 12.0 if z < 745 else 5.0
    if z > 1415:
        return 14.0 if x > 70 and abs(z - 1512) < 30 and abs(y + 74) < 24 else 3.0
    if 130 < x < 200 and 1100 < z < 1265:
        return 4.0
    if min(np.linalg.norm(np.subtract(p, c)) for c in (CODO, RODILLA)) < 75:  # los pliegues: con triángulos grandes el borde salía mellado
        return 2.0
    return 1.0


ALISAR_ARRIBA = 100


def alisar(pos, tri, vueltas=25):
    """Quita los bultos de 1 o 2 mm de la malla donde luego se pliega (hombro y axila, codo, cadera y muslo, rodilla), sin encoger
    (Taubin): al comprimirse la piel se juntaban y salían dientes en el contorno."""
    e, _ = malla.aristas(tri)
    a, b = np.concatenate([e[:, 0], e[:, 1]]), np.concatenate([e[:, 1], e[:, 0]])
    g = np.maximum(np.bincount(a, minlength=len(pos)), 1)[:, None]
    x, _, z = pos.T
    hombro = suave(x, 45, 70) * (1 - suave(x, 200, 225)) * suave(z, 1160, 1200) * (1 - suave(z, 1385, 1410))
    pierna = (1 - suave(x, 175, 200)) * suave(z, 300, 360) * (1 - suave(z, 900, 950))
    codo = 1 - suave(np.linalg.norm(pos - CODO, axis=1), 80, 130)
    f = np.maximum.reduce([hombro, pierna, codo])[:, None]
    centro = np.abs(pos[:, 0]) < 1e-6
    for _ in range(vueltas):
        for k in (0.5, -0.53):
            media = np.stack([np.bincount(a, pos[b, c], len(pos)) for c in range(3)], 1) / g
            pos = pos + k * f * (media - pos)
            pos[centro, 0] = 0
    # encima del hombro, muchas más: con el brazo arriba esa franja se comprime y los bultos se ven como dientes en el contorno
    f = (suave(x, 40, 70) * (1 - suave(x, 250, 280)) * suave(z, 1220, 1260) * (1 - suave(z, 1430, 1460)))[:, None]
    for _ in range(ALISAR_ARRIBA):
        for k in (0.5, -0.53):
            media = np.stack([np.bincount(a, pos[b, c], len(pos)) for c in range(3)], 1) / g
            pos = pos + k * f * (media - pos)
            pos[centro, 0] = 0
    return pos


# Retoques de unos mm donde la piel (o los dedos en ella) pasaba del tope de las pruebas de los clips:
# (centro, radio, desplazamiento, solo la piel del brazo). En los del brazo no se toca el costado, que está al otro lado de la rendija,
# a 6 mm, y se atravesaban.
RETOQUES = (
    ((146.0, -30.0, 1195.0), 30.0, (3.0, 0.0, 0.0), True),    # cara interior junto a la axila: entraba 7 mm en el banco (press cerrado)
    ((158.0, -17.0, 1155.0), 30.0, (0.0, -1.5, 0.0), True),   # cara de atrás: 10,3 mm en el banco inclinado (curl), con 10 de tope
    ((72.0, -140.0, 681.0), 40.0, (0.0, 3.0, 0.0), False),    # delante del muslo: los dedos, 65 mm al final del sumo, con 60 de tope
    ((146.0, -48.0, 1358.0), 75.0, (0.0, 0.0, -4.0), False),  # encima del hombro: los dedos, 45 mm en la frontal, con 40 de tope; ancho, para que no haga muesca
)


def retoques(pos, lado):
    """Aplica los RETOQUES (`lado` < 0 es brazo). Los vértices del plano de simetría no se mueven."""
    for centro, radio, mm, brazo in RETOQUES:
        f = np.exp(-(np.linalg.norm(pos - centro, axis=1) / radio) ** 2) * (np.abs(pos[:, 0]) > 1e-6) * (lado < 0 if brazo else 1)
        pos = pos + f[:, None] * mm
    return pos


def reflejar(pos, tri):
    """Cuerpo entero a partir de la mitad; los vértices de x = 0 se comparten."""
    centro = np.abs(pos[:, 0]) < 1e-6
    otro = np.where(centro, np.arange(len(pos)), len(pos) + np.cumsum(~centro) - 1)
    v = np.concatenate([pos, pos[~centro] * (-1, 1, 1)])
    return v, np.concatenate([tri, otro[tri][:, ::-1]])


def hacer(F, lado, paso, triangulos=0):
    """La mitad izquierda: vértices, triángulos, normales y lado de cada vértice. `triangulos`, los del cuerpo entero."""
    pos, tri = superficie(F, paso)
    if triangulos and len(tri) * 2 > triangulos:
        pos, tri = malla.simplificar_aristas(pos, tri, triangulos // 2, importancia=importancia)
        e, k = malla.aristas(tri)
        pos[np.unique(e[k == 1]), 0] = 0
        pos = alisar(afinar(F, pos, 2), tri)
        pos = retoques(pos, trilineal(lado, pos))
    n = unit(gradiente(F, pos))
    P = pos.T  # en el bajo y la cintura, normales de un campo más liso: sin rayas en el escalón del pantalón
    m = np.maximum(1 - suave(np.abs(bajo_pantalon(P)), 5, 14), 1 - suave(np.abs(cintura(P)), 5, 14)) * (P[0] < 176 + (936 - P[2]) * 0.15)
    n = unit(n + m[:, None] * (unit(gradiente(F, pos, 7.0)) - n))
    n[np.abs(pos[:, 0]) < 1e-6, 0] = 0
    return {"pos": pos, "tri": tri, "nor": unit(n), "lado": trilineal(lado, pos)}
