"""Volumen del brazo de la piel. Un solo número V: 0 = el brazo del prototipo (A), 1 = un poco más de brazo (B), 1.8 = bastante más (C).

A cada altura z el corte horizontal del brazo se ensancha alrededor de su centro: KX de lado a lado y KY de delante a atrás.
Bíceps, tríceps y deltoides crecen con V; en codo y antebrazo V satura en 1, que ahí solo se corrige la forma (el antebrazo
queda más redondo con el mismo contorno). Desde z = 850 (por encima de la muñeca) no cambia nada."""
import numpy as np

#        z:  780  850   917   990   1030  1049  1068  1108  1165  1200  1240  1280  1325
Z = np.array([780, 850, 917, 990, 1030, 1049, 1068, 1108, 1165, 1200, 1240, 1280, 1325.0])
KX = np.array([1, 1, 0.98, 0.92, 0.95, 1.03, 1.17, 1.26, 1.31, 1.29, 1.22, 1.10, 1.0])
KY = np.array([1, 1, 1.02, 1.09, 1.17, 1.27, 1.24, 1.15, 1.07, 1.06, 1.05, 1.03, 1.0])
# centro del corte del brazo A
ZC = np.array([790, 830, 870, 910, 950, 990, 1030, 1070, 1110, 1150, 1190, 1230, 1270, 1310, 1330.0])
CX = np.array([257, 252, 242, 235, 229, 224, 220, 214, 202, 196, 189, 181, 167, 162, 163.0])
CY = np.array([-120, -113, -104, -95, -86, -78, -72, -64, -63, -64, -64, -66, -71, -80, -77.0])
HACIA_FUERA = 0.26   # parte del aumento de ancho que se lleva el centro: crece más por fuera que hacia el costado
DELTOIDES_MM = 11.0  # cuánto crece el deltoides (es del campo del tronco) con V = 1


def _curva(z, zs, ys):
    """Interpolación por tramos, redondeada."""
    z = np.asarray(z, float)
    return sum(np.interp(z + d, zs, ys) for d in np.linspace(-14, 14, 9)) / 9


def _efecto(z, V):
    alto = np.clip((z - 1055) / 65, 0, 1); alto = alto * alto * (3 - 2 * alto)
    codo = min(V, 1) + 0.25 * max(V - 1, 0) * np.clip((z - 1010) / 40, 0, 1)
    return codo * (1 - alto) + V * alto


def ensanchar(B, caja, V):
    """El campo del brazo en su caja, ensanchado."""
    if not V:
        return B
    x, y, z = [a.ravel().astype(float) for a in caja.ejes()]
    out = np.empty_like(B)
    for k, h in enumerate(z):
        e = _efecto(h, V)
        kx, ky = 1 + (_curva(h, Z, KX) - 1) * e, 1 + (_curva(h, Z, KY) - 1) * e
        cx, cy = _curva(h, ZC, CX), _curva(h, ZC, CY)
        dx = HACIA_FUERA * max(kx - 1, 0) * 74
        u = np.clip((cx + (x - cx - dx) / kx - x[0]) / 2, 0, len(x) - 1.001); v = np.clip((cy + (y - cy) / ky - y[0]) / 2, 0, len(y) - 1.001)
        i, j = u.astype(int), v.astype(int); f, g = (u - i)[:, None], (v - j)[None]
        S = B[:, :, k]
        out[:, :, k] = (S[np.ix_(i, j)] * (1 - f) * (1 - g) + S[np.ix_(i + 1, j)] * f * (1 - g) + S[np.ix_(i, j + 1)] * (1 - f) * g + S[np.ix_(i + 1, j + 1)] * f * g) * np.sqrt(kx * ky)
    return out


def _s(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def deltoides(P, V):
    """mm que se suman al tronco por fuera del hombro."""
    x, y, z = P
    return DELTOIDES_MM * V * _s(np.abs(x), 160, 222) * _s(z, 1120, 1225) * (1 - _s(z, 1235, 1330))
