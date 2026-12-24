"""Pesos de la piel: los repartos tronco/escápula/brazo/pierna se copian de los músculos más cercanos y se alisan; a lo largo de cada
miembro mandan los mismos campos que usan los músculos (pesos.campo_*), así codos, rodillas, muñecas y dedos doblan igual."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comun import *  # noqa: E402,F403
import brazos  # noqa: E402

C = {pesos.sin_lado(i): np.array(j["center"]) for i, j in JUNTAS.items() if i.endswith("_L")}
PIE = -np.array(JUNTAS["ankle_L"]["axes"]["inv"])
MARCO = pesos.marco_mano(JUNTAS)
COL = {"T": [NUM[k] for k in ("root", "lumbar", "thoracic", "neck")], "S": [NUM["scapula_L"]],
       "B": [NUM[k + "_L"] for k in ("shoulder", "elbow", "forearm", "wrist", "fingers", "fingertips", "thumb")],
       "P": [NUM[k + "_L"] for k in ("hip", "knee", "ankle", "toes")]}


def vecinos(v, puntos, k=12):
    """(distancia², índice) de los k puntos más cercanos."""
    o = np.argsort(puntos[:, 2]); z = puntos[o, 2]
    D, I = np.full((len(v), k), 1e9), np.zeros((len(v), k), np.int64)
    ov = np.argsort(v[:, 2])
    for a in range(0, len(v), 200):
        ii = ov[a:a + 200]; q = v[ii]
        for hasta in (30, 80, 300):
            i0, i1 = np.searchsorted(z, [q[0, 2] - hasta, q[-1, 2] + hasta])
            c = puntos[o[i0:i1]]
            d = ((q[:, None] - c[None]) ** 2).sum(2)
            if d.shape[1] > k:
                j = np.argpartition(d, k, 1)[:, :k]
                dd = np.take_along_axis(d, j, 1)
                if dd.max() < hasta ** 2:
                    break
        D[ii], I[ii] = dd, o[i0:i1][j]
    return D, I


def repartos():
    """Puntos de los músculos y huesos superficiales del lado izquierdo y su parte T, S, B, P."""
    vs, ws = [], []
    for p in cuerpo.leer_piezas(BIN):
        if p["side"] == "R" or p["kind"] == "base" or (p["kind"] == "muscle" and p["layer"] > 1) or p["id"].startswith(("rib", "costal")):
            continue
        w = np.zeros((len(p["v"]), len(NOMBRES)))
        for k in range(4):
            np.add.at(w, (np.arange(len(w)), p["pesos"][0][:, k]), p["pesos"][1][:, k] / 255)
        otros = [NUM[n] for n in NOMBRES if n.endswith("_R")]
        w[:, COL["T"][0]] += w[:, otros].sum(1)
        vs.append(p["v"]); ws.append(np.stack([w[:, c].sum(1) for c in COL.values()], 1))
    return np.concatenate(vs), np.concatenate(ws)


def suavizar(w, tri, pasadas, fuerza):
    e, _ = malla.aristas(tri)
    a, b = np.concatenate([e[:, 0], e[:, 1]]), np.concatenate([e[:, 1], e[:, 0]])
    g = np.bincount(a, minlength=len(w))[:, None]
    for _ in range(pasadas):
        s = np.stack([np.bincount(a, w[b, c], len(w)) for c in range(w.shape[1])], 1) / g
        w = w + 0.5 * fuerza[:, None] * (s - w)
    return w


def densos(v, r):
    """Pesos en los 28 segmentos a partir de los repartos."""
    W = np.zeros((len(v), len(NOMBRES)))
    for n, x in pesos.campo_tronco(v).items():
        W[:, NUM[n]] += r[:, 0] * x
    W[:, NUM["scapula_L"]] = r[:, 1]
    b = pesos.campo_brazo(v, C); m = b.pop("wrist")
    for n, x in {**b, **{k: y * m for k, y in pesos.campo_mano(v, "L", MARCO).items()}}.items():
        W[:, NUM[n + "_L"]] += r[:, 2] * x
    for n, x in pesos.campo_pierna(v, C, PIE).items():
        W[:, NUM[n + "_L"]] += r[:, 3] * x
    # en el centro del cuerpo los dos lados pesan igual
    ancho = 1e-3 + 45 * suave(v[:, 2], 735, 850)  # por debajo de la entrepierna cada muslo va por su cuenta
    c = v[:, 0] < ancho
    t = (0.5 * (1 - suave(v[:, 0], 0, ancho)))[:, None]
    W[c] = (W * (1 - t) + W[:, ESPEJO] * t)[c]
    return W


def cuatro(W):
    o = np.argsort(-W, 1)[:, :4]
    x = np.take_along_axis(W, o, 1)
    x /= x.sum(1, keepdims=True)
    B = np.zeros_like(W); np.put_along_axis(B, o, x, 1)
    return pesos.cuantizar(B)


def repartir(v, tri, lado):
    pts, rep = repartos()
    d, i = vecinos(v, pts)
    k = np.exp(-d / (2 * (np.sqrt(d[:, :1]) + 5) ** 2)); k /= k.sum(1, keepdims=True)
    r = (rep[i] * k[..., None]).sum(1)
    x, z = v[:, 0], v[:, 2]
    brazo = es_brazo(v, lado)
    # la mano queda junto al muslo: cada cosa con lo suyo
    fuera = ~brazo & (z < 1010)
    r[fuera, 0] += (r[fuera, 1] + r[fuera, 2]) * (z[fuera] >= 830); r[fuera, 3] += (r[fuera, 1] + r[fuera, 2]) * (z[fuera] < 830); r[fuera, 1:3] = 0
    r[~brazo & (z < 640)] = (0, 0, 0, 1.0)
    r[brazo & (z < 1150)] = (0, 0, 1.0, 0)
    r /= np.maximum(r.sum(1, keepdims=True), 1e-9)
    # hombro: una sola medida u, 0 = tronco, 0,5 = escápula, 1 = brazo. Pasar siempre por la escápula evita las «alas» con el
    # brazo arriba (mezclar tronco y brazo a 170° manda la axila hacia fuera en arco).
    u = r[:, 1] * 0.5 + r[:, 2]
    s = (v - C["shoulder"]) @ unit(C["elbow"] - C["shoulder"])
    fijo0 = ~brazo & ((x < 26) | (z < BAJO_T) | (z > 1395) | ((x < 62) & (z > 1350)))
    lado = suave(x, 160, 215)  # por fuera del hombro el paso es más largo que en la axila
    fijo1 = brazo & (s > DESDE_B + FUERA_B * lado)
    u = np.where(fijo0, 0.0, np.where(fijo1, 1.0, u))
    u = armonico(u, tri, ~(fijo0 | fijo1), u.copy(), LAMBDA, 1200)
    p = suavizar(r[:, 3:4], tri, 90, np.ones(len(v)))[:, 0]
    q = np.stack([np.maximum(0, 1 - 2 * u), 1 - np.abs(2 * u - 1), np.maximum(0, 2 * u - 1)], 1)
    return np.concatenate([q * (1 - p[:, None]), p[:, None]], 1)


BAJO_T, LAMBDA = 1030.0, 0.004
# Desde aquí (mm a lo largo del húmero desde el hombro) la piel va entera con el brazo. Por dentro, donde está la axila, más abajo: con
# 100 la pared del brazo se quedaba fija y todo el paso al tronco caía en las aristas cortas del techo de la rendija, que se pellizcaban
DESDE_B, FUERA_B = 170.0, -25.0  # FUERA_B: lo que se corre por fuera del hombro


def es_brazo(v, lado):
    """Lo que está más cerca del brazo que del tronco (`lado` < 0, de construir.py) o por fuera del eje del húmero, bajo la axila."""
    eje = np.interp(v[:, 2], brazos.ZC, brazos.CX)
    return ((lado < 0) | (v[:, 0] > eje)) & (v[:, 2] < 1235)


def armonico(u, tri, libre, dato, lam, pasadas):
    """Interpolación suave sobre la malla entre lo fijo, tirando un poco (`lam`) hacia `dato`."""
    e, _ = malla.aristas(tri)
    a, b = np.concatenate([e[:, 0], e[:, 1]]), np.concatenate([e[:, 1], e[:, 0]])
    m = libre[a]; a, b = a[m], b[m]
    g = np.maximum(np.bincount(a, minlength=len(u)), 1)
    ant = u.copy()
    for k in range(pasadas):  # con inercia, para que llegue lejos en pocas pasadas
        n = (np.bincount(a, u[b], len(u)) / g + lam * dato) / (1 + lam)
        n = np.where(libre, n, u)
        nuevo = n + (0.9 if k > 5 else 0) * (u - ant) * libre
        ant, u = u, np.clip(nuevo, 0, 1)
    return u


def pesar(densa, final):
    """(índices, pesos) de los vértices de `final`, de los dos lados. Los repartos se calculan en la malla `densa` y se copian."""
    r = repartir(densa["pos"], densa["tri"], densa["lado"])
    p = final["pos"]
    d, i = vecinos(p, densa["pos"], 6)
    k = 1 / (d + 0.5); k /= k.sum(1, keepdims=True)
    W = densos(p, (r[i] * k[..., None]).sum(1))
    W[W < 0.012] = 0
    return dos_lados(W, p)


def dos_lados(W, p):
    """Los pesos de la mitad `p` y, detrás, los de su espejo (sin repetir los vértices de x = 0), ya en cuatro y en bytes."""
    return cuatro(np.concatenate([W, W[np.abs(p[:, 0]) >= 1e-6][:, ESPEJO]]))
