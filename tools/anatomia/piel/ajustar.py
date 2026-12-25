"""Retoca los pesos de la malla final para que estire y se arrugue lo mínimo en muchas posturas a la vez: descenso de gradiente sobre
los pesos, con el gradiente alisado por la malla para que sigan siendo suaves. Mano, pie, cabeza y línea central no se tocan."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comun import *  # noqa: E402,F403
import pesar  # noqa: E402


# La postura más exigente de unos cuantos ejercicios (ángulos de cada articulación), sacada de las animaciones de la app
CLIPS = Path(__file__).resolve().parent / "posturas.json"


def _posturas():
    """[(cuaterniones duales de cada segmento, peso)]"""
    e = pesos.elevar
    p = []
    for g, k in ((45, .6), (90, 1), (135, 1), (180, 1.4)):
        p += [(e(flex=g), k), (e(abd=g), k)]
    p += [({"scapula": {"uprot": 20}, "shoulder": {"flex": 60, "abd": 60}}, .7), ({"shoulder": {"flex": -40}}, .6), ({"shoulder": {"rot": 60}}, .4), ({"shoulder": {"rot": -60}}, .4),
          ({"shoulder": {"flex": 70, "abd": -25}}, .4), ({"scapula": {"retr": 20}}, .3), ({"scapula": {"retr": -20}}, .3), ({"scapula": {"elev": 20}}, .3)]
    p += [({"elbow": {"flex": g}, "forearm": {"pron": q}}, k) for g, q, k in ((60, 85, .5), (100, 0, .8), (140, 0, 1), (140, 120, .5), (0, 120, .5))]
    p += [({"hip": {"flex": 45}, "knee": {"flex": 45}}, .5), ({"hip": {"flex": 90}, "knee": {"flex": 90}}, 1), ({"hip": {"flex": 135, "abd": 15}, "knee": {"flex": 150}}, 1.3), ({"hip": {"flex": 120}}, .7),
          ({"hip": {"flex": -20}, "knee": {"flex": 100}}, .5), ({"hip": {"abd": 40}}, .5), ({"hip": {"flex": 100, "abd": 35, "rot": 15}, "knee": {"flex": 110}}, .5), ({"hip": {"rot": 30}}, .3), ({"hip": {"rot": -30}}, .3), ({"ankle": {"flex": -30}}, .6), ({"ankle": {"flex": 35}}, .5)]
    p += [({"lumbar": {"flex": 40}, "thoracic": {"flex": 25}}, .5), ({"lumbar": {"flex": -15}, "thoracic": {"flex": -15}}, .4)]
    p = [(pesos.transformaciones(ESQ, a), k) for a, k in p]
    return p + [(pesos.transformaciones(ESQ, a), .7) for a in json.loads(CLIPS.read_text(encoding="utf8")).values()]


def mover(m, v):
    """p y lo que hace falta para el gradiente."""
    r, u, d0, d = m[:, :1], m[:, 1:4], m[:, 4:5], m[:, 5:]
    s = (m[:, :4] ** 2).sum(1, keepdims=True)
    N = r * np.cross(u, v) + np.cross(u, np.cross(u, v)) + r * d - d0 * u + np.cross(u, d)
    return v + 2 * N / s, N, s


def atras(m, v, N, s, g):
    """dE/dm a partir de g = dE/dp."""
    r, u, d0, d = m[:, :1], m[:, 1:4], m[:, 4:5], m[:, 5:]
    p = lambda a, b: (a * b).sum(1, keepdims=True)
    dr = p(g, np.cross(u, v) + d)
    du = r * np.cross(v, g) + p(g, u) * v + p(u, v) * g - 2 * p(v, g) * u - d0 * g + np.cross(d, g)
    out = np.concatenate([dr, du, -p(u, g), r * g + np.cross(g, u)], 1) * 2 / s
    out[:, :4] -= 4 * p(N, g) / (s * s) * m[:, :4]
    return out


def girar(m, x):
    r, u = m[:, :1], m[:, 1:4]
    return x + 2 * np.cross(u, np.cross(u, x) + r * x) / (m[:, :4] ** 2).sum(1, keepdims=True)


CASTIGO = 0.4  # lo que cuesta de más una arista muy estirada. Más: menos aristas rotas, pero el costado se abre en alas con el brazo arriba


def ajustar(v, tri, W0, libre, vueltas, paso=0.02, beta=0.5, ancla=0.15, soporte=None):
    e, _ = malla.aristas(tri); a, b = e.T
    n = len(v); suma = lambda i, x: np.stack([np.bincount(i, x[:, c], n) for c in range(x.shape[1])], 1)
    grado = np.bincount(np.concatenate([a, b]), minlength=n)[:, None].astype(float)
    lap = lambda x: x - (suma(a, x[b]) + suma(b, x[a])) / grado
    L0 = np.maximum(np.linalg.norm(v[a] - v[b], axis=1), 0.8)
    area = np.minimum(L0, 12.0) ** 2; area /= area.mean()   # las aristas largas representan más piel
    h = suma(a, L0[:, None]) + suma(b, L0[:, None]); h = np.maximum(h / grado, 1.0); bv = np.minimum(h, 12) ** 2; bv /= bv.mean()
    d0 = lap(v); P = _posturas(); cols = np.flatnonzero(soporte.any(0)); total = sum(k for _, k in P)
    W, m1, m2 = W0.copy(), np.zeros((n, len(cols))), np.zeros((n, 1))
    for it in range(vueltas):
        G, E = np.zeros((n, len(cols))), 0.0
        for dq, k in P:
            m = W @ dq; p, N, s = mover(m, v)
            q = p[a] - p[b]; l = np.maximum(np.linalg.norm(q, axis=1), 1e-3); x = np.log(np.maximum(l / L0, 0.06))
            E += k * (area * x * x).sum() / total
            alto, bajo = np.maximum(x - 0.8, 0), np.maximum(-x - 1.0, 0)  # lo que pasa de 2,2 veces o baja de 0,37 cuesta mucho más
            E += k * (CASTIGO * (alto ** 2 + 0.4 * bajo ** 2)).sum() / total
            f = (2 * k * (area * x + CASTIGO * (alto - 0.4 * bajo)) / l / l)[:, None] * q
            g = suma(a, f) - suma(b, f)
            t = lap(p) - girar(m, d0); y = beta * k * bv * t / (h * h)
            E += (y * t).sum() / total; y = 2 * y
            g += y - suma(a, y[b] / grado[b]) - suma(b, y[a] / grado[a])
            G += atras(m, v, N, s, g) @ dq[cols].T
        G = G / total + 2 * ancla * (W - W0)[:, cols]
        G *= libre[:, None] * soporte[:, cols]
        G -= (G.sum(1, keepdims=True) / np.maximum(soporte[:, cols].sum(1, keepdims=True), 1)) * soporte[:, cols]
        media = lambda x: (suma(a, x[b]) + suma(b, x[a])) / grado
        for _ in range(6):  # gradiente suave = pesos suaves
            G = (G + 0.6 * (media(G) - G)) * libre[:, None]
        m1 = 0.9 * m1 + 0.1 * G; m2 = 0.98 * m2 + 0.02 * (G * G).max(1, keepdims=True)
        freno = np.sqrt(m2)
        for _ in range(12):  # cada vértice frena como sus vecinos: sin saltos entre uno y otro
            freno = np.maximum(freno, media(freno))
        D = m1 / (freno + 0.05 * np.sqrt(m2).mean() + 1e-12) * paso * min(1, 1.5 * (1 - it / vueltas) + 0.05)
        for _ in range(4):
            D = (D + 0.6 * (media(D) - D)) * libre[:, None]
        W[:, cols] += 0.25 * libre[:, None] * (media(W[:, cols]) - W[:, cols])
        X = np.maximum(W[:, cols] - D * soporte[:, cols], 0); X /= np.maximum(X.sum(1, keepdims=True), 1e-9)
        W[:, cols] = np.where(libre[:, None] > 0, X, W[:, cols])
        if it % 20 == 0 or it == vueltas - 1:
            print("  vuelta", it, "energía", round(E), flush=True)
    return W


def soportes(v, W0, tri):
    """Qué segmentos puede usar cada vértice: los suyos y, cerca de cada articulación, los dos vecinos."""
    s = W0 > 0.01
    e, _ = malla.aristas(tri)
    for _ in range(6):
        t = s.copy(); np.logical_or.at(t, e[:, 0], s[e[:, 1]]); np.logical_or.at(t, e[:, 1], s[e[:, 0]]); s = t
    return s


# Ancho (grados a cada lado) de la transición en los pliegues, más que el de los músculos: con la piel doblada del todo quedaba un
# hoyo al lado. En el codo, por el lado de la flexión y por el de fuera (sin ella, además, el brazo se hunde en los apoyos de los
# curls). En la rodilla solo detrás: por delante hacía joroba y valle en el muslo
CODO_GRADOS, RODILLA_GRADOS = (100.0, 80.0), 90.0
ALISAR_HOMBRO = 120  # pasadas que alisan los pesos del hombro y la axila al final: menos aristas estiradas y sin pellizcos
APOYO_BRAZO = 0.65   # lo que se le quita a la escápula por detrás del brazo (ver apoyos())


def _pliegue(v, W, segmentos, angulo, ancho, cerca):
    """Vuelve a repartir entre el primer segmento de `segmentos` y los demás, donde `cerca` es 1, con una rampa de `ancho` grados."""
    antes, despues, resto = NUM[segmentos[0]], NUM[segmentos[1]], [NUM[n] for n in segmentos[2:]]
    nuevo = pesos.rampa((angulo + ancho) / (2 * ancho), 0.25)
    mas = W[:, despues] + W[:, resto].sum(1)
    total = W[:, antes] + mas
    parte = mas / np.maximum(total, 1e-9) * (1 - cerca) + nuevo * cerca
    lejos = W[:, resto].sum(1) / np.maximum(mas, 1e-9)  # la parte de `mas` que ya iba con lo de más allá
    escala = total * parte * lejos / np.maximum(W[:, resto].sum(1), 1e-9)
    W[:, antes] = total * (1 - parte)
    W[:, despues] = total * parte * (1 - lejos)
    W[:, resto] *= escala[:, None]


def acabado(v, tri, W):
    """Lo que se corrige al final: los pliegues de codo y rodilla y la suavidad del hombro."""
    C = pesar.C
    codo, rodilla = C["elbow"], C["knee"]
    fuera = suave(v[:, 1] - codo[1], -5.0, 25.0)
    _pliegue(v, W, [n + "_L" for n in ("shoulder", "elbow", "forearm", "wrist", "fingers", "fingertips", "thumb")],
             pesos._angulo(v, C["shoulder"], C["wrist"], codo, 40.0), CODO_GRADOS[0] * (1 - fuera) + CODO_GRADOS[1] * fuera,
             1 - suave(np.linalg.norm(v - codo, axis=1), 90, 130))
    detras = 1 - suave(-(v[:, 1] - rodilla[1]), -25.0, 15.0)
    _pliegue(v, W, ["hip_L", "knee_L", "ankle_L", "toes_L"], pesos._angulo(v, C["hip"], C["ankle"], rodilla, 65.0), RODILLA_GRADOS,
             (1 - suave(np.linalg.norm(v - rodilla, axis=1), 100, 160)) * detras)
    x, z = v[:, 0], v[:, 2]
    hombro = suave(x, 60, 90) * (1 - suave(x, 210, 240)) * suave(z, 1100, 1150) * (1 - suave(z, 1370, 1400))
    return pesar.suavizar(W, tri, ALISAR_HOMBRO, hombro)


def apoyos(v, W, brazo):
    """La cara de atrás del brazo, cerca del codo, va más con los huesos del brazo: con la parte de escápula que le daba el ajuste se
    descolgaba 16 mm dentro del cojín del banco Scott. Solo en parte: quitársela toda estiraba la piel con el brazo arriba."""
    hombro, codo = np.array(JUNTAS["shoulder_L"]["center"]), np.array(JUNTAS["elbow_L"]["center"])
    s = (v - hombro) @ (codo - hombro) / np.linalg.norm(codo - hombro)
    f = APOYO_BRAZO * suave(v[:, 1], -60, -35) * suave(s, 90, 180) * suave(v[:, 2], 1040, 1070) * brazo
    otros = np.ones(W.shape[1], bool); otros[[NUM[n + "_L"] for n in ("shoulder", "elbow", "forearm", "wrist")]] = False
    quita = W[:, otros].sum(1) * f
    W[:, otros] *= (1 - f)[:, None]; W[:, NUM["shoulder_L"]] += quita
    return W


def retocar(m, vueltas):
    """Nuevos (índices, pesos) de la malla `m`, que ya trae los suyos en `idx` y `w`."""
    v, tri = m["pos"], m["tri"]; n = len(v)
    W = np.zeros((n, len(NOMBRES))); np.add.at(W, (np.arange(n)[:, None], m["idx"][:n]), m["w"][:n] / 255.0)
    x, z = v[:, 0], v[:, 2]
    c, f = pesos.marco_mano(JUNTAS); q = (v * (-1, 1, 1) - c) @ f.T
    brazo = pesar.es_brazo(v, m["lado"])
    libre = np.where(brazo, suave(-q[:, 2], 25, 60), 1.0) * (1 - suave(z, 1350, 1410)) * suave(z, 0, 60) * np.maximum(suave(x, 1, 25), 1 - suave(z, 728, 752))
    W1 = apoyos(v, acabado(v, tri, ajustar(v, tri, W, libre, vueltas, soporte=soportes(v, W, tri))), brazo)
    # solo cuatro segmentos por vértice
    o = np.argsort(-W1, 1)[:, :4]; X = np.zeros_like(W1); np.put_along_axis(X, o, np.take_along_axis(W1, o, 1), 1)
    i, w = pesar.dos_lados(X / X.sum(1, keepdims=True), v)
    quieto = np.concatenate([libre == 0, (libre == 0)[np.abs(x) >= 1e-6]])  # lo que no se toca, exactamente como estaba
    i[quieto], w[quieto] = m["idx"][quieto], m["w"][quieto]
    return i, w
