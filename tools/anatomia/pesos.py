"""Pesos de cada vértice sobre el esqueleto (`rig.py`) y comprobación de cómo se deforma el cuerpo.

Es un módulo de `cuerpo.py`. Cada vértice sigue como mucho a cuatro segmentos con pesos u8 que suman 255.

Cómo se calculan (`calcular_pesos`):

1. **Huesos**: 255 a su segmento. Única excepción, el pie (una sola malla con los dedos): se reparte entre `ankle_*` y
   `toes_*` en la línea de las cabezas de los metatarsianos.
2. **Reparto proximal** de los músculos (`_reparto_proximal`): qué parte de cada vértice es del tronco, de la escápula y del
   brazo, o de la pelvis y de la pierna. Se resuelve sobre la malla: los vértices pegados a un hueso tiran hacia su segmento
   y el resto se interpola suavemente (ecuación de Laplace con anclas). Cada pieza solo puede usar los segmentos de REPARTO y
   las piezas vecinas que se tocan se resuelven juntas, para que no se separen.
3. **Campos** (`campo_*`): el tronco se reparte entre pelvis, zona lumbar, tórax y cuello, y cada miembro entre sus tramos, con
   transiciones que dependen solo de la posición. Así todas las piezas de un sitio se mueven igual, y en el centro del
   cuerpo las dos mitades llevan los mismos pesos.
4. **Cuerpo base**: la media de los pesos de los músculos y huesos que tiene pegados.
5. **Arreglo** (`arreglar`): en las posturas de POSTURAS, donde una arista se pasa de los límites de §4.3.2 se
   igualan poco a poco los pesos de sus dos extremos.

**Mezcla** (el contrato con la app): cuaterniones duales, suma ponderada y normalizada. El signo se corrige **en la cadena**, no
en el vértice: el cuaternión de cada segmento es el de su padre por el de su articulación, producto de giros con parte real
cos(ángulo/2), sin cambiarle nunca el signo. Con el brazo arriba (180° de hombro y hasta 60° de escápula) el camino corto
entre el tórax y el brazo es el que no es, y elegirlo vértice a vértice doblaría el pectoral y el dorsal al revés.
"""

import re
from concurrent.futures import ProcessPoolExecutor

import numpy as np

from malla import aristas, soldar
from rig import CENTRALES, LIMITES, por_id, segmento_de, sin_lado

INFLUENCIAS = 4
BYTES_PESOS = 2 * INFLUENCIAS
# Límites de estirado de una arista (§4.3.2): normales, y cerca del centro del hombro o de la cadera
ESTIRADO = (0.2, 3.0)
ESTIRADO_CERCA = (0.1, 5.0)
CERCA_MM = 40.0

# Reparto proximal de cada músculo: T = tronco, S = escápula, B = brazo, P = pierna. El primero que encaja.
REPARTO = [(re.compile(p), r) for p, r in (
    (r"chest_.*", "TSB"), (r"lats", "TB"),
    (r"delt_.*|rotator_cuff|teres_major|coracobrachialis|biceps_brachii|triceps_brachii", "SB"),
    (r"brachialis|forearm_.*", "B"),
    (r"traps_.*|rhomboids|levator_scapulae|serratus|pectoralis_minor|subclavius|sternocleidomastoid", "TS"),
    (r"erectors|splenius_.*|semispinalis_.*|serratus_posterior_.*|scalenus_.*|rectus_abdominis|obliques", "T"),
    (r"glute_.*|piriformis|gemelli|obturator_.*|quadratus_femoris|tensor_fasciae_latae|quadriceps|sartorius|iliacus|"
     r"psoas_major|hamstring_muscles|adductors|pectineus", "TP"),
    (r"tibialis_.*|extensor_.*|flexor_.*|fibularis_.*|gastrocnemius|soleus|plantaris|popliteus", "P"),
)]
# Piezas que se tocan y se resuelven juntas (un vértice tira de los de las otras a menos de CONTACTO_MM)
CONTACTO = re.compile(r"chest_.*|delt_.*|quadriceps|sartorius|adductors|pectineus|tensor_fasciae_latae|"
                      r"hamstring_muscles|glute_max|traps_.*")
CONTACTO_MM = 5.0
FUERZA_CONTACTO = 0.3
# Anclas: fuerza de un vértice pegado al hueso y mm a los que se va perdiendo
FUERZA_ANCLA = 0.1
ALCANCE_ANCLA_MM = 22.0
FUERZA_MINIMA = 3e-4
# Junto a una articulación de bola el brazo o la pierna no anclan (mm al centro: nada, del todo)
BOLA_MM = {"B": (45.0, 115.0), "P": (50.0, 170.0)}
PEGADO_MM = 6.0  # salvo lo que está pegado al hueso, que es una inserción
FUERZA_INSERCION = 0.6
# mm miembro abajo (desde el centro de la bola) entre los que los músculos del propio miembro pasan a ir enteros con él,
# aunque les quede lejos el hueso (la cabeza larga del tríceps no toca el húmero)
MIEMBRO_MM = {"B": (60.0, 125.0), "P": (110.0, 200.0)}
DEL_TRONCO = re.compile(r"chest_.*|lats|teres_major|rotator_cuff")  # estos no: bajan por el costado, no por el brazo
COSTADO_MM = (100.0, 165.0)
ESPINA_ESCAPULA_Z = 1283.0
PASA_POR_ENCIMA_MM = 8.0
TRAPECIO_BAJO_Z = (1175.0, 1215.0)  # las fibras de abajo van pegadas al dorsal: con el tórax
CENTRO_MM = (6.0, 34.0)  # |x| de los músculos del tronco: hasta el primero, solo tronco; desde el segundo, sin tocar

CENTRO_BASE_MM = (5.0, 30.0)  # |x| en el que el cuerpo base deja de mezclar los dos lados
PESO_MINIMO = 0.012  # los más pequeños no se ven y ocupan una de las cuatro plazas


# ---------------------------------------------------------------------------------------------
# Cuaterniones duales
# ---------------------------------------------------------------------------------------------
def _por(a, b):
    """Producto de cuaterniones (w, x, y, z), por filas."""
    aw, av, bw, bv = a[..., :1], a[..., 1:], b[..., :1], b[..., 1:]
    return np.concatenate([aw * bw - (av * bv).sum(-1, keepdims=True), aw * bv + bw * av + np.cross(av, bv)], axis=-1)


def _dual_por(a, b):
    return np.concatenate([_por(a[:4], b[:4]), _por(a[:4], b[4:]) + _por(a[4:], b[:4])])


def dual_giro(eje, grados, centro):
    """Cuaternión dual del giro de `grados` alrededor de la recta (centro, eje)."""
    t = np.radians(grados) / 2
    r = np.concatenate([[np.cos(t)], np.sin(t) * np.asarray(eje, float)])
    c = np.concatenate([[0.0], np.asarray(centro, float)])
    d = (_por(c, r) - _por(r, c)) / 2  # traslación c − R c
    return np.concatenate([r, d])


def transformaciones(esqueleto, angulos):
    """Cuaternión dual (8 números) de cada segmento, en el orden de la cabecera, para {articulación: {eje: grados}}. Una
    articulación sin lado vale para los dos."""
    salida, puesto = [], {}
    conocidas = {j["id"] for j in esqueleto["joints"]} | {sin_lado(j["id"]) for j in esqueleto["joints"]}
    if set(angulos) - conocidas:
        raise ValueError(f"articulaciones desconocidas: {sorted(set(angulos) - conocidas)}")
    for j in esqueleto["joints"]:
        q = salida[puesto[j["parent"]]] if j["parent"] else np.array([1.0, 0, 0, 0, 0, 0, 0, 0])
        a = {**angulos.get(sin_lado(j["id"]), {}), **angulos.get(j["id"], {})}
        if set(a) - set(j["axes"]):
            raise ValueError(f"{j['id']}: ejes desconocidos {sorted(set(a) - set(j['axes']))}")
        for eje, k in j["axes"].items():  # el orden de la cabecera es el de encadenar
            if a.get(eje):
                q = _dual_por(q, dual_giro(k, a[eje], j["center"]))
        puesto[j["id"]] = len(salida)
        salida.append(q)
    return np.array(salida)


def aplicar(mezcla, v):
    """Puntos `v` movidos por cuaterniones duales sin normalizar (n × 8)."""
    q = mezcla / np.linalg.norm(mezcla[:, :4], axis=1, keepdims=True)
    r, d = q[:, :4], q[:, 4:]
    w, u = r[:, :1], r[:, 1:]
    giro = v + 2 * np.cross(u, np.cross(u, v) + w * v)
    return giro + 2 * (w * d[:, 1:] - d[:, :1] * u + np.cross(u, d[:, 1:]))


def deformar(v, idx, w, duales, signo_por_vertice=False):
    """Posiciones deformadas de una pieza: `idx` y `w` (n × 4) como en el archivo. `signo_por_vertice` mezcla con el
    signo corregido respecto a la primera influencia (solo para comparar; ver la cabecera del módulo)."""
    q = duales[idx]
    p = w[..., None].astype(float)
    if signo_por_vertice:
        p = p * np.where((q[:, :, :4] * q[:, :1, :4]).sum(-1, keepdims=True) < 0, -1.0, 1.0)
    return aplicar((q * p).sum(axis=1), v)


# ---------------------------------------------------------------------------------------------
# Campos: transiciones que solo dependen de la posición
# ---------------------------------------------------------------------------------------------
def rampa(t, redondeo=0.2):
    """De 0 a 1 para t de 0 a 1: recta, con las esquinas redondeadas."""
    t, r = np.clip(t, 0.0, 1.0), redondeo
    k = 1 / (1 - r)
    return np.where(t < r, k * t * t / (2 * r), np.where(t > 1 - r, 1 - k * (1 - t) ** 2 / (2 * r), k * (t - r / 2)))


def suave(x, a, b):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def _unir(partes, nombres, ts):
    """Reparte 1 entre los tramos de una cadena: ts[k] es la parte que pasa de la articulación k a las siguientes."""
    queda = np.ones(len(ts[0]))
    for nombre, t in zip(nombres, ts):
        partes[nombre] = queda * (1 - t)
        queda = queda * t
    partes[nombres[-1]] = queda
    return partes


def campo_tronco(v):
    """{root, lumbar, thoracic, neck: parte de cada punto} de la columna. Simétrico: no depende del signo de x."""
    y, z = v[:, 1], v[:, 2]
    delante = suave(-y, 70.0, 170.0)  # la pared del vientre está lejos del eje: necesita más recorrido para doblarse
    lumbar = rampa((z - (900 - 75 * delante)) / (165 - 5 * delante))
    toracica = rampa((z - (1000 - 15 * delante)) / (125 + 5 * delante))
    cuello = rampa((z - 1330) / 115)
    return _unir({}, CENTRALES, [lumbar, toracica, cuello])


def _a_lo_largo(v, desde, hasta, centro):
    u = np.asarray(hasta, float) - desde
    u = u / np.linalg.norm(u)
    return (v - centro) @ u


def _angulo(v, desde, hasta, centro, grueso):
    """Grados de cada punto alrededor de una bisagra: −90 hacia `desde`, 0 a su altura, 90 hacia `hasta`. Con el
    ángulo en vez de los mm, la transición se abre lejos del eje, que es donde un giro grande más estira y más pliega. `grueso`: mm al eje a partir de los que ya no se abre más."""
    s = _a_lo_largo(v, desde, hasta, centro)
    lejos = np.sqrt(np.maximum(((v - centro) ** 2).sum(1) - s * s, 0.0))
    return np.degrees(np.arctan2(s, np.clip(lejos, EJE_MINIMO_MM, grueso)))


EJE_MINIMO_MM = 22.0


def campo_brazo(v, c):
    """{shoulder, elbow, forearm, wrist} a lo largo del brazo. `c`: {articulación sin lado: centro} de ese lado."""
    grados = _angulo(v, c["shoulder"], c["wrist"], c["elbow"], 40.0)
    detras = suave(v[:, 1] - c["elbow"][1], -5.0, 25.0)  # el tríceps acaba en el olécranon, que es del cúbito
    codo = rampa((grados + 70 + 7 * detras) / (140 - 43 * detras), 0.1)
    s = _a_lo_largo(v, c["elbow"], c["wrist"], c["wrist"])
    largo = float(np.linalg.norm(np.subtract(c["wrist"], c["elbow"])))
    giro = rampa((s + 0.88 * largo) / (0.8 * largo))
    muneca = rampa((s + 50) / 44)
    return _unir({}, ("shoulder", "elbow", "forearm", "wrist"), [codo, giro, muneca])


# Línea de las cabezas de los metatarsianos: (mm hacia fuera, mm hacia delante) desde el centro de `toes`, del 1.º al 5.º
NUDILLOS_PIE = ((-31.0, -10.7, 3.9, 14.9, 29.0), (4.7, 10.0, 7.5, -0.5, -11.6))
NUDILLOS_ANCHO_MM = 14.0


def campo_dedos(v, c, eje_pie):
    """Parte de cada punto del pie que va con los dedos: transición a los dos lados de la línea de los nudillos."""
    d = np.asarray(eje_pie, float)
    fuera = np.array([-d[1], d[0], 0.0]) * np.sign(c["toes"][0])
    q = v - c["toes"]
    delante = q @ d - np.interp(q @ fuera, *NUDILLOS_PIE)
    return rampa((delante / NUDILLOS_ANCHO_MM + 1) / 2)


def campo_pierna(v, c, eje_pie):
    """{hip, knee, ankle, toes} a lo largo de la pierna."""
    grados = _angulo(v, c["hip"], c["ankle"], c["knee"], 65.0)
    delante = suave(-(v[:, 1] - c["knee"][1]), -10.0, 35.0)  # el cuádriceps acaba en la rótula, que es de la tibia
    rodilla = rampa((grados + 70 + 7 * delante) / (140 - 38 * delante), 0.1)
    s = _a_lo_largo(v, c["knee"], c["ankle"], c["ankle"])
    tobillo = rampa((s + 105) / 75)
    return _unir({}, ("hip", "knee", "ankle", "toes"), [rodilla, tobillo, campo_dedos(v, c, eje_pie)])


# ---------------------------------------------------------------------------------------------
# Reparto proximal
# ---------------------------------------------------------------------------------------------
def reparto_de(pid):
    for patron, r in REPARTO:
        if patron.fullmatch(pid[:-2]):
            return r
    raise ValueError(f"{pid}: músculo sin fila en REPARTO")


HASTA_MM = 45.0  # más lejos de esto un hueso no cuenta


def _distancia_a_puntos(v, puntos):
    """Distancia de cada vértice al punto más cercano, como mucho HASTA_MM."""
    puntos = puntos[np.argsort(puntos[:, 2], kind="stable")]
    z, orden, d2 = puntos[:, 2], np.argsort(v[:, 2], kind="stable"), np.full(len(v), HASTA_MM ** 2)
    for m in range(0, len(v), 300):
        ii = orden[m:m + 300]
        q = v[ii]
        a, b = np.searchsorted(z, [q[0, 2] - HASTA_MM, q[-1, 2] + HASTA_MM])
        c = puntos[a:b]
        c = c[((c >= q.min(0) - HASTA_MM) & (c <= q.max(0) + HASTA_MM)).all(1)]
        if len(c):
            d2[ii] = np.minimum(d2[ii], sum((q[:, e][:, None] - c[:, e][None]) ** 2 for e in range(3)).min(1))
    return np.sqrt(d2)


def _muestra(p):
    """Puntos de la superficie de un hueso: vértices, centros de cara y puntos medios de las aristas."""
    q, a = p["v"][p["t"]], aristas(p["t"])[0]
    return np.concatenate([p["v"], q.mean(1), (p["v"][a[:, 0]] + p["v"][a[:, 1]]) / 2])


def _resolver(n, a, k, fuerza, meta, fijo_cero):
    """Mínimo de Σ k (u_i − u_j)² + Σ fuerza (u − meta)², con u = 0 donde `fijo_cero`. Gradiente conjugado con
    precondicionador diagonal."""
    i, j = a.T
    diag = fuerza + np.bincount(i, k, n) + np.bincount(j, k, n)
    libre = ~fijo_cero

    def por_matriz(x):
        return (diag * x - np.bincount(i, k * x[j], n) - np.bincount(j, k * x[i], n)) * libre
    b = fuerza * meta * libre
    x = np.zeros(n)
    r = b - por_matriz(x)
    z = r / diag
    p, rz, tope = z.copy(), float((r * z).sum()), 1e-16 * max(float((b * b / diag).sum()), 1e-30)
    for _ in range(1500):
        if rz <= tope:
            break
        ap = por_matriz(p)
        alfa = rz / float((p * ap).sum())
        x += alfa * p
        r -= alfa * ap
        z = r / diag
        nuevo = float((r * z).sum())
        p = z + nuevo / rz * p
        rz = nuevo
    return x


def _pares_cercanos(v, grupo, radio):
    """Pares (i < j) de vértices de distinto `grupo` a menos de `radio` mm."""
    pares = []
    orden = np.argsort(v[:, 2], kind="stable")
    z = v[orden, 2]
    for m in range(0, len(v), 1000):
        ii = orden[m:m + 1000]
        jj = orden[m:np.searchsorted(z, z[min(m + 999, len(v) - 1)] + radio, side="right")]
        d2 = sum((v[ii, e][:, None] - v[jj, e][None]) ** 2 for e in range(3))
        x, y = np.nonzero((d2 < radio * radio) & (grupo[ii][:, None] != grupo[jj][None]))
        pares.append(np.column_stack([ii[x], jj[y]]))
    pares = np.sort(np.concatenate(pares), axis=1)
    return np.unique(pares, axis=0)


def _reparto_proximal(soldadas, piezas, lado, columnas, centro_bola, centro_siguiente):
    """{id: {columna: parte}} de los músculos de un lado cuyo reparto usa `columnas` («TSB» o «TP»)."""
    distal = columnas[-1]
    ids = [p["id"] for p in piezas if p["kind"] == "muscle" and p["side"] == lado and set(reparto_de(p["id"])) <= set(columnas)
           and reparto_de(p["id"]) != "T"]
    huesos = {c: [] for c in columnas}
    for p in piezas:
        if p["kind"] != "bone" or p["side"] not in (lado, "C"):
            continue
        s = sin_lado(segmento_de(p["id"]))
        c = "T" if s in CENTRALES else {"scapula": "S", "shoulder": "B", "hip": "P"}.get(s)
        if c in huesos:
            huesos[c].append(_muestra(p))
    v = np.concatenate([soldadas[pid][0] for pid in ids])
    grupo = np.concatenate([np.full(len(soldadas[pid][0]), k) for k, pid in enumerate(ids)])
    puede = {c: np.concatenate([np.full(len(soldadas[pid][0]), c in reparto_de(pid)) for pid in ids]) for c in columnas}
    if "S" in huesos:  # el trapecio se une a la espina y al acromion: por encima del resto del omóplato solo pasa
        espina = np.concatenate(huesos["S"])
        espina = espina[espina[:, 2] > ESPINA_ESCAPULA_Z]
        trapecio = np.concatenate([np.full(len(soldadas[pid][0]), pid.startswith("traps_")) for pid in ids])
    dist = {c: np.where(puede[c], _distancia_a_puntos(v, np.concatenate(huesos[c])), 1e3) for c in columnas}
    if "S" in huesos:
        dist["S"][trapecio] = np.minimum(_distancia_a_puntos(v[trapecio], espina), dist["S"][trapecio] + PASA_POR_ENCIMA_MM
                                         + HASTA_MM * (1 - suave(v[trapecio, 2], *TRAPECIO_BAJO_Z)))
    cerca = np.min([dist[c] for c in columnas], axis=0)
    meta = {c: np.exp(-(dist[c] ** 2 - cerca ** 2) / (2 * 6.0 ** 2)) * puede[c] for c in columnas}
    suma = sum(meta.values())
    meta = {c: m / suma for c, m in meta.items()}
    fuerza = FUERZA_ANCLA * np.exp(-(cerca / ALCANCE_ANCLA_MM) ** 2)
    a0, a1 = BOLA_MM[distal]
    junto = 1 - suave(np.linalg.norm(v - centro_bola, axis=1), a0, a1)
    fuerza *= 1 - junto * meta[distal]
    fuerza += FUERZA_INSERCION * meta[distal] * np.exp(-(cerca / PEGADO_MM) ** 2)
    fuerza += FUERZA_MINIMA
    abajo = suave(_a_lo_largo(v, centro_bola, centro_siguiente, centro_bola), *MIEMBRO_MM[distal])
    ajenas = np.concatenate([np.full(len(soldadas[pid][0]), bool(DEL_TRONCO.fullmatch(pid[:-2]))) for pid in ids])
    abajo = abajo * puede[distal] * ~ajenas
    meta = {c: m * (1 - abajo) + abajo * (c == distal) for c, m in meta.items()}
    fuerza = np.maximum(fuerza, FUERZA_ANCLA * 5 * abajo)
    if ajenas.any():  # y lejos del hombro, estos van con lo que tienen debajo
        lejos = suave(np.linalg.norm(v - centro_bola, axis=1), *COSTADO_MM) * ajenas
        propia = {"T": puede["T"], "S": ~puede["T"], "B": np.zeros(len(v), bool)}
        meta = {c: m * (1 - lejos) + lejos * propia[c] for c, m in meta.items()}
        fuerza = np.maximum(fuerza, FUERZA_ANCLA * 3 * lejos)
    a, n = [], 0
    for pid in ids:
        a.append(aristas(soldadas[pid][2])[0] + n)
        n += len(soldadas[pid][0])
    a = np.concatenate(a)
    k = np.ones(len(a))
    toca = np.concatenate([np.full(len(soldadas[pid][0]), bool(CONTACTO.fullmatch(pid[:-2]))) for pid in ids])
    donde = np.flatnonzero(toca)
    c = donde[_pares_cercanos(v[donde], grupo[donde], CONTACTO_MM)]
    a, k = np.concatenate([a, c]), np.concatenate([k, np.full(len(c), FUERZA_CONTACTO)])
    # lejos de la bola un mismo cambio de peso mueve más: ahí la malla se resiste más a cambiar
    k = k * np.maximum(np.linalg.norm((v[a[:, 0]] + v[a[:, 1]]) / 2 - centro_bola, axis=1), 30.0) / 100
    u = {c: np.maximum(_resolver(n, a, k, fuerza, meta[c], ~puede[c]), 0) for c in columnas}
    if distal == "B":  # en el centro del cuerpo, solo tronco: las dos mitades se tocan y no se pueden separar
        lejos = suave(np.abs(v[:, 0]), *CENTRO_MM)
        for c in columnas:
            u[c] = np.where(puede["T"], np.where(c == "T", u[c] * lejos + (1 - lejos), u[c] * lejos), u[c])
    suma = sum(u.values())
    return {pid: {c: (u[c] / suma)[grupo == g] for c in reparto_de(pid)} for g, pid in enumerate(ids)}


# ---------------------------------------------------------------------------------------------
# Todo junto
# ---------------------------------------------------------------------------------------------
def _saltos(esqueleto):
    """Matriz con cuántas articulaciones hay entre cada dos segmentos."""
    ids = [j["id"] for j in esqueleto["joints"]]
    padre = {j["id"]: j["parent"] for j in esqueleto["joints"]}

    def subida(x):
        r = [x]
        while padre[r[-1]]:
            r.append(padre[r[-1]])
        return r
    d = np.zeros((len(ids), len(ids)), int)
    for i, a in enumerate(ids):
        for j, b in enumerate(ids):
            x, y = subida(a), subida(b)
            comun = next(s for s in x if s in y)
            d[i, j] = x.index(comun) + y.index(comun)
    return d


def podar(w, saltos):
    """Pesos densos con a lo sumo INFLUENCIAS por fila, a dos articulaciones o menos del principal, que suman 1."""
    w = w * (saltos[w.argmax(1)] <= 2)
    tope = np.partition(w, -INFLUENCIAS, axis=1)[:, -INFLUENCIAS][:, None]
    w = np.where((w >= tope) & (w >= PESO_MINIMO), w, 0.0)
    return w / w.sum(1, keepdims=True)


def cuantizar(w):
    """(índices u8, pesos u8), n × 4: de mayor a menor peso, suman 255 (los restos, a las partes mayores)."""
    orden = np.argsort(-w, axis=1, kind="stable")[:, :INFLUENCIAS]
    x = np.take_along_axis(w, orden, 1) * 255
    q = np.floor(x + 1e-9).astype(int)
    falta = 255 - q.sum(1)
    puesto = np.argsort(np.argsort(-(x - q), axis=1, kind="stable"), axis=1, kind="stable")
    q += puesto < falta[:, None]
    if (q.sum(1) != 255).any():
        raise ValueError("los pesos no suman 255")
    return np.where(q > 0, orden, 0).astype(np.uint8), q.astype(np.uint8)


def _suavizar(w, a, pasadas, fijo=None):
    """Media de cada vértice con sus vecinos, varias veces."""
    n = len(w)
    grado = np.maximum(np.bincount(a[:, 0], minlength=n) + np.bincount(a[:, 1], minlength=n), 1)[:, None]
    for _ in range(pasadas):
        suma = np.zeros_like(w)
        for c in np.flatnonzero(w.any(0)):
            suma[:, c] = np.bincount(a[:, 0], w[a[:, 1], c], n) + np.bincount(a[:, 1], w[a[:, 0], c], n)
        nuevo = (w + suma / grado) / 2
        w = nuevo if fijo is None else np.where(fijo[:, None], w, nuevo)
    return w


def calcular_pesos(piezas, esqueleto, aviso=None):
    """{id: (índices, pesos)} de todas las piezas ({id, kind, side, v, t}) con el esqueleto de `rig.calcular`."""
    ids = [j["id"] for j in esqueleto["joints"]]
    puesto = {s: k for k, s in enumerate(ids)}
    saltos = _saltos(esqueleto)
    juntas = por_id(esqueleto)
    centros = {lado: {sin_lado(j): np.array(d["center"]) for j, d in juntas.items() if j[-2:] == "_" + lado} for lado in "LR"}
    pie = {lado: np.array(juntas[f"ankle_{lado}"]["axes"]["inv"]) * (1 if lado == "R" else -1) for lado in "LR"}  # adelante
    soldadas = {p["id"]: soldar(p["v"], p["t"]) for p in piezas}
    densos = {}

    def llenar(w, partes, lado, por=1.0):
        for nombre, x in partes.items():
            w[:, puesto[nombre if nombre in CENTRALES else f"{nombre}_{lado}"]] += x * por

    proximal = {}
    with ProcessPoolExecutor(4) as procesos:
        tareas = [procesos.submit(_reparto_proximal, soldadas, piezas, lado, columnas, centros[lado][bola], centros[lado][sig])
                  for lado in "LR" for columnas, bola, sig in (("TSB", "shoulder", "elbow"), ("TP", "hip", "knee"))]
        for t in tareas:
            proximal.update(t.result())
    for p in piezas:
        pid, lado = p["id"], p["side"]
        v = soldadas[pid][0]
        w = np.zeros((len(v), len(ids)))
        if p["kind"] == "bone":
            w[:, puesto[segmento_de(pid)]] = 1
            if pid.startswith("foot_bones"):
                t = campo_dedos(v, centros[lado], pie[lado])
                w[:, puesto[f"ankle_{lado}"]], w[:, puesto[f"toes_{lado}"]] = 1 - t, t
        elif p["kind"] == "muscle":
            parte = proximal.get(pid, {"T": np.ones(len(v))})
            if "T" in parte:
                tronco = campo_tronco(v)
                if "B" in parte:  # el dorsal: de la cintura para abajo nada va con el brazo (tres articulaciones)
                    alto = suave(tronco["thoracic"] + tronco["neck"], 0.45, 0.95)
                    parte = dict(parte, B=parte["B"] * alto, T=parte["T"] + parte["B"] * (1 - alto))
                llenar(w, tronco, lado, parte["T"])
            if "S" in parte:
                w[:, puesto[f"scapula_{lado}"]] += parte["S"]
            if "B" in parte:
                llenar(w, campo_brazo(v, centros[lado]), lado, parte["B"])
            if "P" in parte:
                llenar(w, campo_pierna(v, centros[lado], pie[lado]), lado, parte["P"])
        else:
            continue
        densos[pid] = w
    for p in piezas:
        if p["kind"] == "base":
            densos[p["id"]] = _pesos_base(p, piezas, soldadas, densos, ids)
    densos = {pid: podar(w, saltos) for pid, w in densos.items()}
    fijos = {p["id"]: _fijos(p, soldadas[p["id"]][0]) for p in piezas if p["kind"] != "bone"}
    with ProcessPoolExecutor() as procesos:
        tareas = [procesos.submit(arreglar, soldadas[pid], densos[pid], fijo, esqueleto) for pid, fijo in fijos.items()]
        hechas = {pid: t.result() for pid, t in zip(fijos, tareas)}
    if aviso:
        aviso("Aristas que siguen fuera (con margen) tras el arreglo: "
              + (", ".join(f"{pid} {n}" for pid, (_, n) in hechas.items() if n) or "ninguna"))
    salida = {}
    for p in piezas:
        i, q = hechas[p["id"]][0] if p["id"] in hechas else cuantizar(densos[p["id"]])
        vuelta = soldadas[p["id"]][1]
        salida[p["id"]] = (i[vuelta], q[vuelta])
    return salida


def _fijos(p, v):
    """Vértices que el arreglo no toca: la unión de las dos mitades en el centro del cuerpo."""
    if p["kind"] == "muscle" and "T" in reparto_de(p["id"]) and "P" not in reparto_de(p["id"]):
        return np.abs(v[:, 0]) < CENTRO_MM[0]
    return np.zeros(len(v), bool)


def _pesos_base(p, piezas, soldadas, densos, ids):
    """Pesos del cuerpo base: los de los vértices de músculo y hueso más cercanos, con media gaussiana y suavizado."""
    ven = [q["id"] for q in piezas if q["kind"] == "bone" or (q["kind"] == "muscle" and q["layer"] >= p["layer"])]
    pv, pw = np.concatenate([soldadas[i][0] for i in ven]), np.concatenate([densos[i] for i in ven])
    v = soldadas[p["id"]][0]
    w = np.empty((len(v), pw.shape[1]))
    for i in range(0, len(v), 500):
        q = v[i:i + 500]
        d2 = sum((q[:, e][:, None] - pv[:, e][None]) ** 2 for e in range(3))
        k = np.argpartition(d2, 40, axis=1)[:, :40]
        k = np.sort(k, axis=1)
        d = np.take_along_axis(d2, k, 1)
        g = np.exp(-(d - d.min(1, keepdims=True)) / (2 * 8.0 ** 2))
        g /= g.sum(1, keepdims=True)
        w[i:i + 500] = (pw[k] * g[..., None]).sum(1)
    w = _suavizar(w, aristas(soldadas[p["id"]][2])[0], 6)
    for lado, signo in (("_L", -1), ("_R", 1)):  # fuera del centro, nada del otro lado
        w[:, [i.endswith(lado) for i in ids]] *= 1 - suave(v[:, 0] * signo, *CENTRO_BASE_MM)[:, None]
    return w / w.sum(1, keepdims=True)


def errores_pesos(p, idx, w, esqueleto):
    """Errores de los pesos de una pieza de la cabecera ({id, kind, side})."""
    e, pid = [], p["id"]
    ids = np.array([s["id"] for s in esqueleto["segments"]])
    if idx.max() >= len(ids):
        return [f"{pid}: segmento {idx.max()} de {len(ids)}"]
    if (w.astype(int).sum(1) != 255).any():
        e.append(f"{pid}: hay pesos que no suman 255")
    if (np.diff(w.astype(int), axis=1) > 0).any() or idx[w == 0].any():
        e.append(f"{pid}: pesos sin ordenar de mayor a menor, o un hueco que no apunta al segmento 0")
    usados = set(ids[np.unique(idx[w > 0])])
    if p["kind"] == "bone":
        suyo = segmento_de(pid)
        permitidos = {suyo, suyo.replace("ankle", "toes")}
        if usados - permitidos or (len(permitidos) == 1 and (w[:, 0] != 255).any()):
            e.append(f"{pid}: un hueso tiene que ir entero con {suyo}, y va con {sorted(usados)}")
        return e
    otro = {"L": "_R", "R": "_L"}.get(p["side"])
    if otro and any(s.endswith(otro) for s in usados):
        e.append(f"{pid}: lleva pesos del otro lado")
    if (np.where(w > 0, _saltos(esqueleto)[idx[:, :1], idx], 0) > 2).any():
        e.append(f"{pid}: pesos a más de dos articulaciones del segmento principal")
    return e


# ---------------------------------------------------------------------------------------------
# Posturas de prueba y estirado
# ---------------------------------------------------------------------------------------------
def elevar(flex=0.0, abd=0.0, **mas):
    """Brazo levantado `flex` o `abd` grados en total: un tercio lo pone la escápula (`uprot`), que además baja un poco
    (`elev` negativo) para que el hombro no suba hasta la oreja."""
    total = max(flex, abd)
    return {"scapula": {"uprot": total / 3, "elev": -total / 12},
            "shoulder": {k: x for k, x in (("flex", flex * 2 / 3), ("abd", abd * 2 / 3), *mas.items()) if x}}


def _posturas():
    p = {}
    for j, ejes in LIMITES.items():  # cada articulación a sus dos límites, a los dos lados a la vez
        for eje, (a, b) in ejes.items():
            for x in (a, b):
                if x:
                    p[f"{j}.{eje} {x}"] = {j: {eje: x}}
    p["brazos arriba, flexión"] = elevar(flex=180)
    p["brazos arriba, abducción"] = elevar(abd=180)
    p["brazos en cruz"] = elevar(abd=90)
    p["brazos al frente"] = elevar(flex=90)
    p["tronco flexionado"] = {"lumbar": {"flex": 50}, "thoracic": {"flex": 30}}
    p["tronco extendido"] = {"lumbar": {"flex": -15}, "thoracic": {"flex": -15}}
    p["tronco girado"] = {"lumbar": {"rot": 10}, "thoracic": {"rot": 35}}
    p["tronco de lado"] = {"lumbar": {"abd": 20}, "thoracic": {"abd": 20}}
    p["sentadilla"] = {"hip": {"flex": 115, "abd": 25}, "knee": {"flex": 125}, "ankle": {"flex": -20},
                       "lumbar": {"flex": 5}, "thoracic": {"flex": -5}, "neck": {"flex": -20},
                       "scapula": {"retr": 15}, "shoulder": {"flex": -30, "abd": 40, "rot": 70}, "elbow": {"flex": 130}}
    p["press militar"] = {**elevar(abd=165, rot=40), "elbow": {"flex": 10}, "forearm": {"pron": 80}}
    p["press de banca, abajo"] = {"scapula": {"retr": 15}, "shoulder": {"flex": -15, "abd": 60, "rot": 75},
                                  "elbow": {"flex": 105}, "forearm": {"pron": 90}, "hip": {"flex": 70, "abd": 20},
                                  "knee": {"flex": 90}}
    p["press de banca, arriba"] = {"scapula": {"retr": 10}, "shoulder": {"flex": 80, "abd": 10}, "elbow": {"flex": 5},
                                   "forearm": {"pron": 90}, "hip": {"flex": 70, "abd": 20}, "knee": {"flex": 90}}
    p["colgado"] = {**elevar(abd=170, rot=30), "forearm": {"pron": 80}, "knee": {"flex": 60}}
    p["dominada, arriba"] = {"scapula": {"uprot": 10, "elev": -10, "retr": 15}, "shoulder": {"abd": 45, "rot": 60},
                             "elbow": {"flex": 140}, "forearm": {"pron": 80}, "knee": {"flex": 60}}
    p["remo a una mano"] = {"hip": {"flex": 80}, "knee": {"flex": 20}, "hip_L": {"flex": 95}, "knee_L": {"flex": 95},
                            "scapula_R": {"retr": 15}, "shoulder_R": {"flex": -45, "abd": 10}, "elbow_R": {"flex": 100},
                            "forearm_R": {"pron": 80}, "scapula_L": {"uprot": 20}, "shoulder_L": {"flex": 70},
                            "wrist_L": {"flex": -70}, "forearm_L": {"pron": 100}, "neck": {"flex": -20}}
    return p


POSTURAS = _posturas()
INSTANTES = (0.25, 0.5, 0.75, 1.0)  # partes del recorrido de cada postura que se comprueban


def a_medias(angulos, f):
    return {j: {e: x * f for e, x in ejes.items()} for j, ejes in angulos.items()}


def cerca_de_bola(v, esqueleto):
    """Vértices a menos de CERCA_MM del centro de un hombro o una cadera."""
    centros = [j["center"] for j in esqueleto["joints"] if sin_lado(j["id"]) in ("shoulder", "hip")]
    return np.min([np.linalg.norm(v - c, axis=1) for c in centros], axis=0) < CERCA_MM


def _estirado(v, mov, a, largo):
    return np.linalg.norm(mov[a[:, 0]] - mov[a[:, 1]], axis=1) / largo


def medir_estirado(piezas, pesos, esqueleto, posturas=None, instantes=INSTANTES, **opciones):
    """[(postura, instante, pieza, nº de aristas fuera, mínimo, máximo, nº de excepciones)] de las piezas con alguna arista
    fuera de ESTIRADO. «Excepción»: arista cerca del hombro o la cadera que solo cumple ESTIRADO_CERCA."""
    preparadas = []
    for p in piezas:
        a = aristas(p["t"])[0]
        largo = np.linalg.norm(p["v"][a[:, 0]] - p["v"][a[:, 1]], axis=1)
        a, largo = a[largo > 1e-3], largo[largo > 1e-3]
        i, w = pesos[p["id"]]
        if (w[:, 0] == 255).all() and (i[:, 0] == i[0, 0]).all():
            continue  # rígida: no puede estirarse
        preparadas.append((p, a, largo, i, w, cerca_de_bola(p["v"], esqueleto)[a].any(1)))
    filas = []
    for nombre, angulos in (posturas or POSTURAS).items():
        for f in instantes:
            duales = transformaciones(esqueleto, a_medias(angulos, f))
            for p, a, largo, i, w, cerca in preparadas:
                r = _estirado(p["v"], deformar(p["v"], i, w, duales, **opciones), a, largo)
                fuera = (r < ESTIRADO[0]) | (r > ESTIRADO[1])
                if fuera.any():
                    mal = np.where(cerca, (r < ESTIRADO_CERCA[0]) | (r > ESTIRADO_CERCA[1]), fuera)
                    filas.append((nombre, f, p["id"], int(mal.sum()), float(r.min()), float(r.max()), int((fuera & ~mal).sum())))
    return filas


MARGEN_ARREGLO = 1.06
VUELTAS_ARREGLO = 300
JUNTOS_MM = 0.5         # vértices a menos de esto llevan los mismos pesos
GRUPO_MAXIMO_MM = 6.0   # lo que puede medir un grupo de vértices con los mismos pesos


def _grupos(n, a):
    """Número de grupo de cada vértice: los unidos por las aristas `a` van juntos (el número es el del más bajo)."""
    g = np.arange(n)
    while len(a):
        m = np.minimum(g[a[:, 0]], g[a[:, 1]])
        antes = g.copy()
        np.minimum.at(g, a[:, 0], m)
        np.minimum.at(g, a[:, 1], m)
        g = g[g]
        if (g == antes).all():
            break
    return g


def _tamano(v, g):
    """Lado mayor de la caja del grupo de cada vértice."""
    lado = np.zeros(len(v))
    for e in range(3):
        lo, hi = np.full(len(v), np.inf), np.full(len(v), -np.inf)
        np.minimum.at(lo, g, v[:, e])
        np.maximum.at(hi, g, v[:, e])
        lado = np.maximum(lado, (hi - lo)[g])
    return lado


def arreglar(soldada, w, fijo, esqueleto):
    """Iguala poco a poco los pesos de los extremos de las aristas de una pieza que se pasan (con MARGEN_ARREGLO) en alguna
    postura. Devuelve (`cuantizar` de los pesos, aristas que siguen fuera). Se mide ya con los pesos redondeados a u8: en las
    aristas de menos de 1 mm, 1/255 de un giro grande es más que la propia arista, así que sus extremos se juntan en grupos
    con los mismos pesos."""
    v, _, t = soldada
    saltos, n = _saltos(esqueleto), len(v)
    duales = [transformaciones(esqueleto, a_medias(ang, f)) for ang in POSTURAS.values() for f in INSTANTES]
    a = aristas(t)[0]
    largo = np.linalg.norm(v[a[:, 0]] - v[a[:, 1]], axis=1)
    a, largo = a[largo > 1e-3], largo[largo > 1e-3]
    cerca = cerca_de_bola(v, esqueleto)[a].any(1)
    lo = np.where(cerca, ESTIRADO_CERCA[0], ESTIRADO[0])
    hi = np.where(cerca, ESTIRADO_CERCA[1], ESTIRADO[1])
    juntas = a[largo < JUNTOS_MM]
    g = _grupos(n, juntas)

    manda = np.where(fijo, 1e6, 1.0)  # en un grupo con algún vértice fijo valen los pesos de ese

    def igualar(w):
        suma, cuantos = np.zeros_like(w), np.bincount(g, manda, n)[:, None]
        for c in np.flatnonzero(w.any(0)):
            suma[:, c] = np.bincount(g, w[:, c] * manda, n)
        return (suma / np.maximum(cuantos, 1))[g]

    w = podar(igualar(w), saltos)
    activas, todas = [], True
    for vuelta in range(VUELTAS_ARREGLO):
        margen = MARGEN_ARREGLO if vuelta < VUELTAS_ARREGLO // 2 else 1.01
        i, q = cuantizar(w)
        malas, siguen = np.zeros(len(a), bool), []
        for k in range(len(duales)) if todas else activas:
            r = _estirado(v, deformar(v, i, q, duales[k]), a, largo)
            m = (r < lo * margen) | (r > hi / margen)
            if m.any():
                malas |= m
                siguen.append(k)
        if not malas.any():
            if todas:
                break
            todas = True
            continue
        activas, todas = siguen, False
        b = a[malas]
        cortas = b[largo[malas] < 2.0]
        if len(cortas):  # se juntan salvo que el grupo salga demasiado grande
            prueba = _grupos(n, np.concatenate([juntas, cortas]))
            cortas = cortas[_tamano(v, prueba)[cortas[:, 0]] <= GRUPO_MAXIMO_MM]
            juntas = np.concatenate([juntas, cortas])
            g = _grupos(n, juntas)
        veces = np.maximum(np.bincount(b[:, 0], minlength=n) + np.bincount(b[:, 1], minlength=n), 1)
        media, cambio = (w[b[:, 0]] + w[b[:, 1]]) / 2, np.zeros_like(w)
        for c in np.flatnonzero(w.any(0)):
            cambio[:, c] = (np.bincount(b[:, 0], media[:, c] - w[b[:, 0], c], n)
                            + np.bincount(b[:, 1], media[:, c] - w[b[:, 1], c], n)) / veces
        cambio[fijo] = 0
        w = podar(igualar(w + 0.7 * cambio), saltos)
    return cuantizar(w), int(malas.sum())
