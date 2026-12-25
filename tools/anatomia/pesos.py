"""Pesos de cada vértice sobre el esqueleto (`rig.py`) y comprobación de cómo se deforma el cuerpo.

Es un módulo de `cuerpo.py`. Cada vértice sigue como mucho a cuatro segmentos con pesos u8 que suman 255.

Cómo se calculan (`calcular_pesos`):

1. **Huesos**: 255 a su segmento. Dos excepciones, que son una sola malla con sus dedos: el pie se reparte entre `ankle_*` y
   `toes_*` en la línea de las cabezas de los metatarsianos, y la mano entre `wrist_*`, `fingers_*`, `fingertips_*` y `thumb_*`
   (`campo_mano`). Los tendones del antebrazo, que llegan hasta las puntas de los dedos, llevan ese mismo reparto.
2. **Reparto proximal** de los músculos (`_reparto_proximal`): qué parte de cada vértice es del tronco, de la escápula y del
   brazo, o de la pelvis y de la pierna. Se resuelve sobre la malla: los vértices pegados a un hueso tiran hacia su segmento
   y el resto se interpola suavemente (ecuación de Laplace con anclas). Cada pieza solo puede usar los segmentos de REPARTO y
   las piezas vecinas que se tocan se resuelven juntas, para que no se separen. Pectoral, dorsal y redondo mayor van aparte
   (`abanico`): del brazo a la escápula y de ella al tórax según lo lejos que quede la inserción.
3. **Campos** (`campo_*`): el tronco se reparte entre pelvis, zona lumbar, tórax y cuello, y cada miembro entre sus tramos, con
   transiciones que dependen solo de la posición. Así todas las piezas de un sitio se mueven igual, y en el centro del
   cuerpo las dos mitades llevan los mismos pesos.
4. **Cuerpo base**: la media de los pesos de los músculos y huesos que tiene pegados.
5. **Arreglo** (`arreglar`): en las posturas de POSTURAS y SUELTAS, donde una arista se pasa de los límites de §4.3.2 se
   igualan poco a poco los pesos de sus dos extremos.

**Mezcla** (el contrato con la app): cuaterniones duales, suma ponderada y normalizada. El signo se corrige **en la cadena**, no
en el vértice: el cuaternión de cada segmento es el de su padre por el de su articulación, producto de giros con parte real
cos(ángulo/2), sin cambiarle nunca el signo. Con el brazo arriba (180° de hombro y hasta 60° de escápula) el camino corto
entre el tórax y el brazo es el que no es, y elegirlo vértice a vértice doblaría el pectoral y el dorsal al revés.
"""

import json
import re
from pathlib import Path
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
    (r"chest_.*|lats", "TSB"),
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
PEGADO_MM = 4.0  # salvo lo que está pegado al hueso, que es una inserción
FUERZA_INSERCION = 5.0
# mm miembro abajo (desde el centro de la bola) entre los que los músculos del propio miembro pasan a ir enteros con él,
# aunque les quede lejos el hueso (la cabeza larga del tríceps no toca el húmero)
MIEMBRO_MM = {"B": (60.0, 125.0), "P": (110.0, 200.0)}
DEL_TRONCO = re.compile(r"chest_.*|lats|teres_major|rotator_cuff")  # estos no: bajan por el costado, no por el brazo
COSTADO_MM = (100.0, 165.0)
ESPINA_ESCAPULA_Z = 1283.0
PASA_POR_ENCIMA_MM = 8.0
TRAPECIO_BAJO_Z = (1175.0, 1215.0)  # las fibras de abajo van pegadas al dorsal: con el tórax
# Pectoral y dorsal (`abanico`): parte de la inserción que va entera con el brazo, ancho de la transición a la escápula, y en qué
# parte del camino de la inserción al origen se pasa de la escápula al tórax (el origen, en el esternón, las costillas o la columna, no se mueve)
ABANICO = {"chest_upper": (0.92, 1.35, 1.35, 0.35, 0.9), "chest_mid": (0.85, 1.3, 2.0, 0.0, 1.0), "lats": (0.55, 1.25, 1.25, 0.3, 0.85),
           "teres_major": (0.6, 1.2, 1.2, 0.35, 0.9)}
INSERCION_MM = 3.0
DORSAL_ESPINA_MM = (85.0, 175.0)  # |x| del dorsal: hasta el primero nada va con la escápula (lo apartaría de los erectores); desde el segundo, sin tocar
CLAVICULA_Z = 1300.0  # del pectoral, lo que toca el segmento de la escápula por encima de esto es la clavícula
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
    # Delante el giro se reparte por igual desde el pubis hasta las costillas: más junto, la pared se doblaría en S sobre sí misma
    lumbar = rampa((z - (900 - 92 * delante)) / (165 + 60 * delante))
    toracica = rampa((z - (1000 + 5 * delante)) / (125 + 25 * delante))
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


# Articulaciones de los dedos en la mano abierta del modelo: mm desde el centro de la muñeca (hacia el pulgar, hacia fuera de la palma, hacia
# los dedos); de la base a la punta. Son las de `rig.dedos_de_la_mano`, que las mide en los huesos sueltos de la v1; test_cuerpo.py las compara.
PULGAR = np.array(((23.0, 6.7, 18.3), (44.8, 13.3, 55.7), (48.9, 15.1, 85.3), (52.9, 21.0, 106.9)))
DEDOS = np.array((((-15.9, -1.0, 20.4), (-35.9, -0.5, 70.2), (-43.8, 5.6, 102.3), (-50.9, 12.3, 120.8)),   # meñique
                  ((-8.8, -4.6, 20.8), (-20.1, -5.4, 78.6), (-24.4, 2.4, 118.5), (-27.7, 14.9, 144.0)),
                  ((2.1, -7.3, 21.7), (-0.3, -6.2, 86.3), (-2.6, 0.7, 128.8), (-2.8, 12.1, 155.0)),
                  ((10.7, -2.3, 23.6), (19.6, -10.0, 90.7), (25.0, -4.5, 128.5), (28.4, 5.7, 148.7))))     # índice
NUDILLOS_GRADOS = (55.0, 60.0)     # alrededor de los nudillos: donde empieza y donde acaba la transición
FALANGE_MM = (-9.0, 21.0)          # de la segunda bisagra: la segunda falange se reparte, y el dedo se curva en vez de partirse
PULGAR_MM = (-8.0, 28.0)           # a lo largo del primer metacarpiano
PULGAR_LADO_MM = (-6.0, 8.0)       # cuánto más cerca del pulgar que de los demás dedos tiene que estar un punto para ir con él


def marco_mano(juntas):
    """(centro de la muñeca, filas del marco de PULGAR y DEDOS) de la mano derecha."""
    m = juntas["wrist_R"]
    pulgar, palma = np.array(m["axes"]["flex"]), -np.array(m["axes"]["abd"])
    dedos = np.cross(pulgar, palma)
    return np.array(m["center"]), np.array([pulgar, palma, dedos if dedos[2] < 0 else -dedos])


def _a_la_cadena(q, puntos):
    """Distancia de cada punto a una línea quebrada."""
    d = np.full(len(q), np.inf)
    for a, b in zip(puntos, puntos[1:]):
        t = np.clip((q - a) @ (b - a) / ((b - a) @ (b - a)), 0, 1)
        d = np.minimum(d, np.linalg.norm(q - a - t[:, None] * (b - a), axis=1))
    return d


def campo_mano(v, lado, marco):
    """{wrist, fingers, fingertips, thumb: parte de cada punto} de la mano. La izquierda se mide en el espejo de la derecha."""
    centro, filas = marco
    q = (v * ((1, 1, 1) if lado == "R" else (-1, 1, 1)) - centro) @ filas.T
    x, nudillo, falange = q[:, 0], DEDOS[:, 1], DEDOS[:, 2]
    delante = q[:, 2] - np.interp(x, nudillo[:, 0], nudillo[:, 2])
    lejos = np.clip(np.abs(q[:, 1] - np.interp(x, nudillo[:, 0], nudillo[:, 1])), 6.0, 25.0)
    a = rampa((np.degrees(np.arctan2(delante, lejos)) + NUDILLOS_GRADOS[0]) / sum(NUDILLOS_GRADOS))
    b = rampa((q[:, 2] - np.interp(x, falange[:, 0], falange[:, 2]) - FALANGE_MM[0]) / (FALANGE_MM[1] - FALANGE_MM[0])) * (a > 0)
    otros = np.min([_a_la_cadena(q, d) for d in DEDOS], axis=0)
    largo = (q - PULGAR[0]) @ ((PULGAR[1] - PULGAR[0]) / np.linalg.norm(PULGAR[1] - PULGAR[0]))
    t = suave(otros - _a_la_cadena(q, PULGAR), *PULGAR_LADO_MM) * rampa((largo - PULGAR_MM[0]) / (PULGAR_MM[1] - PULGAR_MM[0]))
    return {"wrist": (1 - a) * (1 - t), "fingers": a * (1 - b) * (1 - t), "fingertips": a * b * (1 - t), "thumb": t}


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
def abanico(v, insercion, parte, ancho, origen, ancho_origen):
    """Parte del brazo en cada punto del pectoral o del dorsal (coordenadas desde el centro del hombro): 1 en la inserción y 0
    a `ancho` de ella. La distancia se mide en partes del radio (ds = dx / r): un punto a r mm que gira dθ más que el de al lado
    se separa r·dθ, así que con ella el estirado sale igual en todas partes y el pliegue ocupa lo mínimo. El peso sale de deshacer
    el giro de la mezcla para 180°. De la inserción solo va entera la `parte` más cercana al hombro, y donde no caben los
    `ancho_origen` hasta el `origen` (la tira de abajo del pectoral) manda el origen, que no se mueve: la inserción cede lo que falta."""
    r, q = np.maximum(np.linalg.norm(v, axis=1), 20.0), np.linalg.norm(insercion, axis=1)
    dentro = q <= np.quantile(q, parte)
    insercion, q = insercion[dentro], q[dentro]

    def metros(puntos):
        q = np.linalg.norm(puntos, axis=1)
        coseno = np.clip((v @ puntos.T) / np.outer(r, q), -1, 1)
        return np.sqrt(np.log(r[:, None] / q) ** 2 + np.arccos(coseno) ** 2).min(axis=1)
    parte_brazo = 1 - metros(insercion) / ancho
    if len(origen):
        parte_brazo = np.minimum(parte_brazo, metros(origen) / ancho_origen)
    medio = np.clip(parte_brazo, 0, 1) * np.pi / 2
    return np.sin(medio) / (np.sin(medio) + np.cos(medio))


def reparto_de(pid):
    for patron, r in REPARTO:
        if patron.fullmatch(pid[:-2]):
            return r
    raise ValueError(f"{pid}: músculo sin fila en REPARTO")


HASTA_MM = 45.0  # más lejos de esto un hueso no cuenta


def _distancia_a_puntos(v, puntos, hasta=HASTA_MM):
    """Distancia de cada vértice al punto más cercano, como mucho `hasta`."""
    puntos = puntos[np.argsort(puntos[:, 2], kind="stable")]
    z, orden, d2 = puntos[:, 2], np.argsort(v[:, 2], kind="stable"), np.full(len(v), hasta ** 2)
    for m in range(0, len(v), 300):
        ii = orden[m:m + 300]
        q = v[ii]
        a, b = np.searchsorted(z, [q[0, 2] - hasta, q[-1, 2] + hasta])
        c = puntos[a:b]
        c = c[((c >= q.min(0) - hasta) & (c <= q.max(0) + hasta)).all(1)]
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
    """{id: ({columna: parte}, agarre)} de los músculos de un lado cuyo reparto usa `columnas` («TSB» o «TP»). Agarre: de 0 a
    1, lo pegado que está cada vértice a su hueso."""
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
    agarre = np.exp(-(cerca / PEGADO_MM) ** 2)
    fuerza += FUERZA_INSERCION * agarre + FUERZA_MINIMA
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
    if distal == "B":
        humero = _distancia_a_puntos(v, np.concatenate(huesos["B"]))
        for nombre, (parte, ancho, ancho_origen, g0, g1) in ABANICO.items():
            suyos = np.concatenate([np.full(len(soldadas[pid][0]), pid.startswith(nombre)) for pid in ids])
            g, origen = 1.0, np.zeros(len(v), bool)
            if "T" in reparto_de(nombre + "_R"):
                def hasta(cual):
                    return _distancia_a_puntos(v, v[cual], hasta=1e3) if cual.any() else np.full(len(v), 1e3)
                # el origen se mira en todo el pectoral a la vez: las dos piezas se tocan
                todo = np.concatenate([np.full(len(soldadas[pid][0]), pid.startswith(nombre.split("_")[0])) for pid in ids])
                origen = todo & (dist["T"] < INSERCION_MM)
                fijo, clavicula = hasta(origen), hasta(todo & (dist["S"] < INSERCION_MM) & (v[:, 2] > CLAVICULA_Z))
                camino = hasta(suyos & (humero < INSERCION_MM))
                camino = camino / np.maximum(camino + fijo, 1e-6)
                g = 1 - rampa((camino - g0) / (g1 - g0)) * clavicula ** 2 / np.maximum(clavicula ** 2 + fijo ** 2, 1e-6)
                if nombre == "lats":
                    junto_espina = 1 - suave(np.abs(v[:, 0]), *DORSAL_ESPINA_MM)
                    g = g * (1 - junto_espina)
            b = abanico(v - centro_bola, (v - centro_bola)[suyos & (humero < INSERCION_MM)], parte, ancho, (v - centro_bola)[origen], ancho_origen)
            for c, x in (("B", b), ("S", (1 - b) * g), ("T", (1 - b) * (1 - g))):
                u[c] = np.where(suyos, x, u[c])
            # el campo ya cuida la inserción, y atarla más haría saltos entre vecinos: solo se ata el origen
            agarre = np.where(suyos & (dist["T"] > cerca + 1), 0.0, agarre)
            if nombre == "lats":
                agarre = np.where(suyos, np.maximum(agarre, junto_espina), agarre)
    if distal == "B":  # en el centro del cuerpo, solo tronco: las dos mitades se tocan y no se pueden separar
        lejos = suave(np.abs(v[:, 0]), *CENTRO_MM)
        for c in columnas:
            u[c] = np.where(puede["T"], np.where(c == "T", u[c] * lejos + (1 - lejos), u[c] * lejos), u[c])
    suma = sum(u.values())
    return {pid: ({c: (u[c] / suma)[grupo == g] for c in reparto_de(pid)}, agarre[grupo == g]) for g, pid in enumerate(ids)}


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


def podar(w, saltos, minimo=PESO_MINIMO):
    """Pesos densos con a lo sumo INFLUENCIAS por fila, a dos articulaciones o menos del principal, que suman 1."""
    w = w * (saltos[w.argmax(1)] <= 2)
    tope = np.partition(w, -INFLUENCIAS, axis=1)[:, -INFLUENCIAS][:, None]
    w = np.where((w >= tope) & (w >= minimo), w, 0.0)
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
    mano = marco_mano(juntas)
    soldadas = {p["id"]: soldar(p["v"], p["t"]) for p in piezas}
    densos = {}

    def llenar(w, partes, lado, por=1.0):
        for nombre, x in partes.items():
            w[:, puesto[nombre if nombre in CENTRALES else f"{nombre}_{lado}"]] += x * por

    proximal, agarres = {}, {}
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
            elif pid.startswith("hand_bones"):
                w[:] = 0
                llenar(w, campo_mano(v, lado, mano), lado)
        elif p["kind"] == "muscle":
            parte, agarres[pid] = proximal.get(pid, ({"T": np.ones(len(v))}, None))
            if "T" in parte:
                tronco = campo_tronco(v)
                if "S" in parte and "B" in parte:  # pectoral y dorsal: de la cintura para abajo nada va con el brazo (tres articulaciones)
                    alto = suave(tronco["thoracic"] + tronco["neck"], 0.45, 0.95)
                    parte = dict(parte, B=parte["B"] * alto, S=parte["S"] * alto, T=parte["T"] + (parte["B"] + parte["S"]) * (1 - alto))
                llenar(w, tronco, lado, parte["T"])
            if "S" in parte:
                w[:, puesto[f"scapula_{lado}"]] += parte["S"]
            if "B" in parte:
                brazo = campo_brazo(v, centros[lado])
                muneca = brazo.pop("wrist")
                llenar(w, {**brazo, **{s: x * muneca for s, x in campo_mano(v, lado, mano).items()}}, lado, parte["B"])
            if "P" in parte:
                llenar(w, campo_pierna(v, centros[lado], pie[lado]), lado, parte["P"])
        else:
            continue
        densos[pid] = w
    for p in piezas:
        if p["kind"] == "base":
            densos[p["id"]] = _pesos_base(p, piezas, soldadas, densos, ids)
    densos = {pid: podar(w, saltos) for pid, w in densos.items()}
    fijos = {p["id"]: _fijos(p, soldadas[p["id"]][0]) for p in piezas if p["kind"] != "bone" or p["id"].startswith("hand_bones")}
    fijos = {pid: fijos[pid] for pid in sorted(fijos, key=lambda pid: (pid[:-2] not in ABANICO, -len(fijos[pid]), pid))}  # las lentas, primero
    with ProcessPoolExecutor() as procesos:
        tareas = [procesos.submit(arreglar, soldadas[pid], densos[pid], fijo, esqueleto, agarres.get(pid)) for pid, fijo in fijos.items()]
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


# Los huesos de una pieza que se reparten entre varios segmentos: el pie y la mano
SIGUEN_DENTRO = {"ankle": ("toes",), "wrist": ("fingers", "fingertips", "thumb")}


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
        permitidos = {suyo, *(suyo.replace(a, b) for a, bs in SIGUEN_DENTRO.items() for b in bs)}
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


# Mano cerrada alrededor de una barra de tantos mm de diámetro, con ella cruzada en la palma, en (0, 11 + radio, 66) del marco de la mano
AGARRE = {28: {"fingers": {"flex": 60}, "fingertips": {"flex": 50}, "thumb": {"flex": 42}},
          35: {"fingers": {"flex": 50}, "fingertips": {"flex": 55}, "thumb": {"flex": 48}}}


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
    # Cadera en combinaciones de verdad (sentadillas abiertas, zancadas, prensa, aductores) y variantes de los cuatro ejercicios
    # de muestra. test_cuerpo.py mide con otras posturas, que este módulo no conoce.
    for flex in (50, 90, 118):
        for abd, rot in ((0, 25), (0, -25), (22, 45), (22, -10), (45, 45), (45, 10), (-15, 0), (-10, 30)):
            p[f"cadera {flex}/{abd}/{rot}"] = {"hip": {"flex": flex, "abd": abd, "rot": rot}, "knee": {"flex": min(flex + 20, 130)}}
    # Peso muerto y sumo desde el suelo, con la espalda recta: la cadera más doblada de todos los ejercicios
    for abd, rot, rodilla in ((0, 0, 60), (0, -10, 70), (0, 30, 80), (20, -10, 65), (20, 30, 100), (40, 0, 75), (40, 30, 90), (40, -10, 60), (10, -15, 150)):
        p[f"peso muerto {abd}/{rot}"] = {"hip": {"flex": 135, "abd": abd, "rot": rot}, "knee": {"flex": rodilla}, "lumbar": {"flex": rodilla / 10}}
    # Y la cadera honda girada hacia dentro, que es donde el cuádriceps se pliega más
    p["cadera honda girada"] = {"hip": {"flex": 125, "abd": 8, "rot": -30}, "knee": {"flex": 100}}
    for abd, rot in ((0, 0), (25, 25), (40, 40), (10, -20)):
        p[f"sentadilla {abd}/{rot}"] = {**p["sentadilla"], "hip": {"flex": 122, "abd": abd, "rot": rot}, "lumbar": {"flex": 20}}
    for abd, flex, rot, codo in ((90, -20, 88, 85), (75, -30, 70, 100), (30, -40, 30, 130), (90, 0, 60, 60), (45, -35, 88, 120)):
        p[f"press de banca {abd}/{flex}"] = {"scapula": {"retr": 18, "elev": -8}, "elbow": {"flex": codo}, "forearm": {"pron": 100},
                                              "shoulder": {"flex": flex, "abd": abd, "rot": rot}}
    for abd, flex, retr in ((-20, 85, -20), (10, 95, -15), (30, 70, 0)):
        p[f"press de banca arriba {abd}/{flex}"] = {"scapula": {"retr": retr, "uprot": 25}, "forearm": {"pron": 90},
                                                     "shoulder": {"flex": flex, "abd": abd, "rot": 20}, "elbow": {"flex": 5}}
    for total, rot, codo in ((180, 70, 0), (180, -10, 10), (150, 80, 20), (120, 70, 70), (90, 80, 120)):
        p[f"dominada {total}/{rot}"] = {**elevar(abd=total, rot=rot), "elbow": {"flex": codo}, "forearm": {"pron": 120}}
        p[f"dominada cerrada {total}/{rot}"] = {**elevar(flex=total, rot=rot / 2), "elbow": {"flex": codo}, "forearm": {"pron": 20}}
    for abd, flex, rot, retr, codo in ((84, -10, 78, 10, 80), (68, -28, 80, 18, 100), (80, -26, 90, 12, 90)):  # agarre ancho
        p[f"press de banca ancho {abd}/{flex}"] = {"scapula": {"retr": retr}, "elbow": {"flex": codo}, "forearm": {"pron": 100},
                                                    "shoulder": {"flex": flex, "abd": abd, "rot": rot}}
    for abd, flex, rot, retr, codo in ((74, 22, 74, 6, 75), (64, 32, 62, 2, 65), (82, 12, 66, 8, 80)):  # y a media altura
        p[f"press de banca ancho a medias {abd}/{flex}"] = {"scapula": {"retr": retr, "uprot": 8}, "elbow": {"flex": codo},
                                                             "forearm": {"pron": 100}, "shoulder": {"flex": flex, "abd": abd, "rot": rot}}
    for flex, abd, rot, retr, sube in ((40, 88, 15, 0, 25), (70, -20, 10, -18, 10), (50, -35, 25, -22, 0), (95, -38, 0, -20, 30), (28, -40, 40, -15, 0)):
        p[f"cruce de poleas {flex}/{abd}"] = {"scapula": {"retr": retr, "uprot": sube}, "shoulder": {"flex": flex, "abd": abd, "rot": rot},
                                              "elbow": {"flex": 20}, "forearm": {"pron": 60}}
    for flex, abd, rot, elev in ((-58, 55, 20, 5), (-45, 75, 30, 10), (-60, 70, -15, 0), (-30, 88, 5, 12), (-48, 76, -8, 5), (-57, 45, -8, 5)):  # con el codo alto y separado
        p[f"remo alto {flex}/{abd}"] = {"scapula": {"retr": 18, "elev": elev}, "shoulder": {"flex": flex, "abd": abd, "rot": rot},
                                        "elbow": {"flex": 115}, "forearm": {"pron": 80}, "hip": {"flex": 80}, "knee": {"flex": 25}}
    # La mano cerrada en una barra o una mancuerna, con el antebrazo y la muñeca como en los ejercicios
    for grueso, cierre in AGARRE.items():
        p[f"mano cerrada en {grueso} mm"] = cierre
        for codo, pron, flex, abd in ((0, 80, 0, 0), (10, 100, -30, 0), (90, 0, 0, 0), (140, 0, 20, 0), (140, 80, -15, 0), (90, 90, 0, -20),
                                      (0, 0, 50, 0), (0, 160, -60, 0), (60, 40, 0, 15)):
            p[f"agarre {grueso}: {codo}/{pron}/{flex}/{abd}"] = {"elbow": {"flex": codo}, "forearm": {"pron": pron},
                                                                "wrist": {"flex": flex, "abd": abd}, **cierre}
    for grueso, (nudillos, falanges, pulgar) in {20: (68, 58, 32), 60: (36, 44, 60), 100: (22, 26, 60)}.items():  # como `HandGrip.kt`
        p[f"mano cerrada en {grueso} mm"] = {"fingers": {"flex": nudillos}, "fingertips": {"flex": falanges}, "thumb": {"flex": pulgar}}
    p["puño"] = {j: {"flex": LIMITES[j]["flex"][1]} for j in ("fingers", "fingertips", "thumb")}
    # La punta del pie hacia fuera o hacia dentro, para que la rodilla la siga
    for giro in LIMITES["ankle"]["rot"]:
        for flex, inv, rodilla in ((-20, 0, 125), (0, 10, 60), (40, 0, 10), (-10, -10, 90)):
            p[f"pie girado {giro}: {flex}/{inv}"] = {"ankle": {"rot": giro, "flex": flex, "inv": inv}, "knee": {"flex": rodilla}}
    for total, abd in ((170, 25), (130, 35), (90, 45)):
        p[f"brazos en V {total}"] = {"scapula": {"uprot": total / 3}, "shoulder": {"flex": total * 0.6, "abd": abd, "rot": 30}}
    for flex, abd, rot, retr in ((-60, 0, 0, 18), (-55, 35, 10, 18), (-35, 60, 0, 18), (90, 0, 0, -20), (75, 0, -20, -10)):
        p[f"remo {flex}/{abd}"] = {"scapula": {"retr": retr}, "shoulder": {"flex": flex, "abd": abd, "rot": rot},
                                   "elbow": {"flex": 110 if flex < 0 else 5}, "hip": {"flex": 90}, "knee": {"flex": 25}}
    return p


def _movimientos():
    """{nombre: ángulos} de lo que la app mueve de verdad: `movimientos.json`, con los movimientos de «Qué hace» (`Movements.kt`, 11
    instantes) y los clips de ejercicios (`exercise_clips.json`, 31 instantes, ya con los ángulos que da la IK), sin los repetidos. Si
    allí cambia algo hay que volver a sacarlos; `SkinStretchTest` y `ClipSamplesTest` lo comprueban."""
    return json.loads((Path(__file__).parent / "movimientos.json").read_text(encoding="utf-8"))


def _alrededor():
    """Lo que hay alrededor de los finales de «Qué hace» y de los ejercicios, para que cambiar una postura unos grados no rompa la
    malla: finales variados a mano y N_VARIADAS posturas repartidas al azar (semilla fija) por lo que recorren de verdad el hombro
    (la escápula acompaña un tercio), la cadera y el tronco. Las de la prueba aparte no salen de aquí."""
    p = {}
    for a in (-8, 0, 8):
        for b in (-10, 0, 10):
            for c in (-15, 15):
                for sube, baja in ((60, -15), (50, -5)):
                    eleva = {"uprot": sube, "elev": baja}
                    p[f"cerca de flexión {a}/{b}/{c}/{sube}"] = {"scapula": eleva, "shoulder": {"flex": 120 + a, "abd": 40 + b, "rot": -60 + c}}
                    p[f"cerca de abducción {a}/{b}/{c}/{sube}"] = {"scapula": eleva, "shoulder": {"abd": 135 + a, "flex": -55 + b, "rot": 40 + c}}
    for flex in (80, 90, 100):
        for abd in (-44, -30, 100, 120, 138):
            p[f"cerca de horizontal {flex}/{abd}"] = {"shoulder": {"flex": flex, "abd": abd}}
    for elev in (8, 16, 24):  # colgado de la barra con el omóplato subido
        for sube in (48, 60):
            for flex, abd, rot in ((-5, 73, 88), (40, 74, 40), (85, 76, -8), (70, 60, 10), (0, 85, 75)):
                p[f"cerca de colgado {elev}/{sube}/{flex}"] = {"scapula": {"elev": elev, "uprot": sube}, "shoulder": {"flex": flex, "abd": abd, "rot": rot}}
    for flex in (-15, 10, 25):
        for abd in (-30, -20, 45):
            p[f"cerca de cadera de lado {flex}/{abd}"] = {"hip": {"flex": flex, "abd": abd}}
    azar = np.random.default_rng(5)
    for k in range(N_VARIADAS):
        def entre(a, b):
            return float(azar.uniform(a, b))
        sube, plano = entre(0, 125), np.radians(entre(-10, 105))  # hombro: cuánto sube y hacia dónde (0 = delante, 90 = al lado)
        brazo = {"flex": sube * np.cos(plano), "abd": sube * np.sin(plano), "rot": entre(-40, 80)}
        if k % 5 == 0:  # codo atrás: remo, press de banca abajo, barra a la espalda
            brazo = {"flex": entre(-55, -5), "abd": entre(0, 85), "rot": entre(0, 90)}
            sube = brazo["abd"] / 2
        elif k % 5 == 1:  # brazos altos: colgado, press militar, tríceps tras la nuca
            sube, plano = entre(85, 125), np.radians(entre(-10, 105))
            brazo = {"flex": sube * np.cos(plano), "abd": sube * np.sin(plano), "rot": entre(0, 90)}
        # con el brazo delante el omóplato se adelanta y con el codo atrás se junta
        atras = float(np.clip(-brazo["flex"] / 5 + (4 if brazo["flex"] < 0 else 0), -12, 12))
        flex = entre(-25, 122)
        p[f"variada {k}"] = {
            "scapula": {"uprot": float(np.clip(sube / 2 + entre(-10, 10), 0, 60)), "retr": atras + entre(-8, 8), "elev": entre(-15, 12 - sube / 9)},
            "shoulder": brazo, "elbow": {"flex": entre(0, 145)}, "forearm": {"pron": entre(0, 140)}, "wrist": {"flex": entre(-85, 60)},
            "hip": {"flex": flex, "abd": entre(-10, 45), "rot": entre(-20, 42)}, "knee": {"flex": entre(max(flex - 60, 0), 135)},
            "ankle": {"flex": entre(-20, 40)}, "lumbar": {"flex": entre(-12, 50), "abd": entre(-15, 15), "rot": entre(-10, 10)},
            "thoracic": {"flex": entre(-12, 30), "abd": entre(-15, 15), "rot": entre(-35, 35)}, "neck": {"flex": entre(-20, 35)}}
    return p


N_VARIADAS = 450
POSTURAS = _posturas()
INSTANTES = (0.25, 0.5, 0.75, 1.0)  # partes del recorrido de cada postura que se comprueban
SUELTAS = {**_movimientos(), **_alrededor()}  # estas se comprueban tal cual, sin partes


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


# Se pide algo más que ESTIRADO para que aguanten también las posturas que no están aquí: (al encoger, al estirar). Al estirar, poco,
# porque ese margen sale de soltar las inserciones.
MARGEN_ARREGLO = (1.5, 1.08)
MARGEN_FINAL = (1.1, 1.02)
VUELTAS_ARREGLO = 1800    # tope: casi todas las piezas acaban mucho antes
VUELTAS_MARGEN = 700
PASO_FINAL = 0.35         # a pasos cortos: con los largos, dos aristas vecinas se deshacen el arreglo una a otra
VUELTAS_SUELTAS = 350     # desde aquí lo pegado al hueso cede como lo demás
VUELTAS_TIRANDO = 200   # vueltas en las que lo pegado al hueso tira hacia sus pesos de partida
TIRON_AGARRE = 0.1
CEDE_AGARRE = 0.1       # lo que cede un vértice pegado al hueso frente a uno libre
CORTA_MM = 0.4          # las aristas malas más cortas que esto se juntan en un grupo
CORTA_FINAL = 4         # al final, cuando ya quedan pocas, también las que miden hasta estas veces eso
JUNTOS_MM = 0.25         # vértices a menos de esto llevan los mismos pesos
VUELTAS_PULIR = 150
PULIR_HASTA = 0.995     # parte del límite a la que se dejan las últimas aristas
PASO_PULIR = 0.12
GRUPO_MAXIMO_MM = 1.5   # lo que puede medir un grupo de vértices con los mismos pesos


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


def _distintas(duales, usados, v):
    """Las posturas de `duales` que son distintas para una pieza: a la que solo toca la cadera le da igual el hombro. Se comparan las
    distancias entre puntos de sus segmentos (`usados`), que no cambian si se mueven todos juntos."""
    puntos = np.array([v.min(0), v.max(0), [v[:, 0].min(), v[:, 1].max(), v[:, 2].min()], [v[:, 0].max(), v[:, 1].min(), v[:, 2].min()]])
    vistas, salida = set(), []
    for d in duales:
        m = np.concatenate([aplicar(np.repeat(d[s][None], 4, 0), puntos) for s in usados])
        clave = np.round(np.linalg.norm(m[:, None] - m[None], axis=2) * 2).astype(int).tobytes()  # al medio milímetro
        if clave not in vistas:
            vistas.add(clave)
            salida.append(d)
    return salida


# Las cachés suponen que POSTURAS, SUELTAS e INSTANTES no cambian mientras dura el proceso (la clave solo mira el esqueleto).
_DUALES = {}    # esqueleto -> transformaciones de todas las posturas que se comprueban
_DISTINTAS = {}  # (esqueleto, segmentos, caja de la pieza) -> las de _DUALES distintas para esa pieza


def _distintas_una_vez(esqueleto, usados, v):
    """`_distintas` de todas las posturas. Calcularlas cuesta más de un minuto y cada pieza las pide varias veces (`_arreglar`,
    `_pulir` y otra vez si no basta): cada proceso las calcula una sola vez y las guarda."""
    clave = json.dumps(esqueleto, sort_keys=True)
    if clave not in _DUALES:
        _DUALES[clave] = [transformaciones(esqueleto, a_medias(ang, f)) for ang in POSTURAS.values() for f in INSTANTES]
        _DUALES[clave] += [transformaciones(esqueleto, ang) for ang in SUELTAS.values()]
    suya = (clave, tuple(usados), v.min(0).tobytes(), v.max(0).tobytes())
    if suya not in _DISTINTAS:
        _DISTINTAS[suya] = _distintas(_DUALES[clave], usados, v)
    return _DISTINTAS[suya]


def arreglar(soldada, w, fijo, esqueleto, agarre=None):
    """`_arreglar` y `_pulir`, que además lo repasa todo al final. Si aun así no basta, otra vez juntando aristas al final: lo que deje menos fuera."""
    mejor = None
    for junta in (False, True):
        hecho = _arreglar(soldada, w, fijo, esqueleto, agarre, junta)
        hecho = _pulir(soldada, hecho[0], fijo, esqueleto)
        if mejor is None or hecho[1] < mejor[1]:
            mejor = hecho
        if not mejor[1]:
            break
    return mejor


def _por_comprobar(soldada, w, esqueleto):
    """(posturas, aristas, largos, mínimos, máximos) que mira el arreglo en una pieza."""
    v, _, t = soldada
    duales = _distintas_una_vez(esqueleto, np.flatnonzero(w.any(0)), v)
    a = aristas(t)[0]
    largo = np.linalg.norm(v[a[:, 0]] - v[a[:, 1]], axis=1)
    a, largo = a[largo > 1e-3], largo[largo > 1e-3]
    cerca = cerca_de_bola(v, esqueleto)[a].any(1)
    return duales, a, largo, np.where(cerca, ESTIRADO_CERCA[0], ESTIRADO[0]), np.where(cerca, ESTIRADO_CERCA[1], ESTIRADO[1])


def _denso(i, q, n):
    w = np.zeros((len(i), n))
    np.add.at(w, (np.arange(len(i))[:, None], i), q.astype(float))
    return w


class _Medidor:
    """Lo mismo que `_estirado(v, aplicar(mezcla @ duales[k], v), a, largo)` en muchas posturas, vuelta tras vuelta. De una vuelta a
    otra cambian los pesos de pocos vértices: guarda cómo quedó cada postura y rehace solo esos vértices y sus aristas."""

    def __init__(self, v, a, largo, duales):
        self.v, self.a, self.largo, self.duales = v, a, largo, np.array(duales)
        self.mov = np.empty((len(duales), len(v), 3))
        self.r = np.empty((len(duales), len(a)))
        self.vista = np.full(len(duales), -1)  # vuelta en la que se midió cada postura
        self.cambio = np.zeros(len(v), int)    # y en la que cambió por última vez cada vértice
        self.mezcla, self.vuelta = None, 0

    def medir(self, mezcla, cuales):
        """Estirado de cada arista (posturas × aristas) con esos pesos; `cuales`, números de postura."""
        if self.mezcla is not None:
            self.vuelta += 1
            self.cambio[(mezcla != self.mezcla).any(1)] = self.vuelta
        self.mezcla, cuales = mezcla, np.asarray(cuales, int)
        for antes in np.unique(self.vista[cuales]):
            tocado = self.cambio > antes
            suyas = cuales[self.vista[cuales] == antes]
            ii, ee = np.flatnonzero(tocado), np.flatnonzero(tocado[self.a].any(1))
            if len(ii):
                de, hasta = self.a[ee].T
                lote = max(1, 400_000 // (len(ii) + len(ee)))
                for m in range(0, len(suyas), lote):
                    ks = suyas[m:m + lote]
                    mov = self.mov[ks]
                    mov[:, ii] = _aplicar_varias(np.matmul(mezcla[ii], self.duales[ks]), self.v[ii])
                    self.mov[ks[:, None], ii] = mov[:, ii]
                    d = mov[:, de] - mov[:, hasta]
                    self.r[ks[:, None], ee] = np.sqrt(d[..., 0] ** 2 + d[..., 1] ** 2 + d[..., 2] ** 2) / self.largo[ee]
        self.vista[cuales] = self.vuelta
        return self.r[cuales]


def _aplicar_varias(mezcla, v):
    """`aplicar` para muchas posturas a la vez (posturas × n × 8)."""
    def cruz(a, b):
        return tuple(a[i] * b[j] - a[j] * b[i] for i, j in ((1, 2), (2, 0), (0, 1)))
    m = np.moveaxis(mezcla, -1, 0)
    w, x, y, z, d0, dx, dy, dz = m / np.sqrt(m[0] ** 2 + m[1] ** 2 + m[2] ** 2 + m[3] ** 2)
    u, d, p = (x, y, z), (dx, dy, dz), v.T
    dentro = tuple(c + w * q for c, q in zip(cruz(u, p), p))
    giro, tras = cruz(u, dentro), cruz(u, d)
    return np.stack([p[k] + 2 * giro[k] + 2 * (w * d[k] - d0 * u[k] + tras[k]) for k in range(3)], axis=-1)


def _pulir(soldada, pesos, fijo, esqueleto):
    """Para las pocas aristas que `_arreglar` deja fuera: acerca un poco los pesos de los dos extremos de cada una, sin grupos ni
    márgenes, y repite. Mueve unos pocos vértices como mucho unos 255-avos. Devuelve lo mismo que `_arreglar`, con la cuenta hecha siempre
    en todas las posturas."""
    v, saltos = soldada[0], _saltos(esqueleto)
    w = _denso(*pesos, len(saltos)) / 255
    duales, a, largo, lo, hi = _por_comprobar(soldada, w, esqueleto)
    medidor, suelto, todas = _Medidor(v, a, largo, duales), ~fijo[:, None], np.arange(len(duales))
    cuales = todas
    for quedan in range(VUELTAS_PULIR, -1, -1):
        if not quedan:
            cuales = todas
        r = medidor.medir(_denso(*pesos, len(saltos)), cuales)
        m = (r < lo / PULIR_HASTA) | (r > hi * PULIR_HASTA)
        malas, repasadas = m.any(0), len(cuales) == len(todas)
        if repasadas and (not malas.any() or not quedan):
            break
        cuales = cuales[m.any(1)] if malas.any() else todas
        if not malas.any():
            continue
        i, j = a[malas].T
        cambio = np.zeros_like(w)
        # con menos de un 255-avo de diferencia se igualan de una vez: si no, el redondeo los puede seguir separando
        paso = np.where(np.abs(w[i] - w[j]).max(1) < 1 / 255, 0.5, PASO_PULIR)[:, None]
        np.add.at(cambio, i, (w[j] - w[i]) * paso)
        np.add.at(cambio, j, (w[i] - w[j]) * paso)
        w = podar(np.maximum(w + cambio * suelto, 0), saltos, 1e-6)  # sin mínimo: aquí se avanza de 255-avo en 255-avo
        pesos = cuantizar(w)
    return pesos, int(malas.sum())


def _arreglar(soldada, w, fijo, esqueleto, agarre, junta):
    """Iguala poco a poco los pesos de los extremos de las aristas de una pieza que se pasan (con MARGEN_ARREGLO) en alguna
    postura. Devuelve (`cuantizar` de los pesos, aristas que siguen fuera). Se mide ya con los pesos redondeados a u8: en las
    aristas de menos de 1 mm, 1/255 de un giro grande es más que la propia arista, así que sus extremos se juntan en grupos
    con los mismos pesos. Lo pegado al hueso (`agarre`) casi no cede hasta el final, y en las primeras vueltas vuelve además a los pesos que
    traía, de modo que la transición se busca sitio en la parte libre del músculo."""
    v = soldada[0]
    saltos, n = _saltos(esqueleto), len(v)
    duales, a, largo, lo, hi = _por_comprobar(soldada, w, esqueleto)
    juntas = a[largo < JUNTOS_MM]
    g = _grupos(n, juntas)

    manda = np.where(fijo, 1e6, 1.0)  # en un grupo con algún vértice fijo valen los pesos de ese

    def igualar(w):
        suma, cuantos = np.zeros_like(w), np.bincount(g, manda, n)[:, None]
        for c in np.flatnonzero(w.any(0)):
            suma[:, c] = np.bincount(g, w[:, c] * manda, n)
        return (suma / np.maximum(cuantos, 1))[g]

    w = podar(igualar(w), saltos)
    agarre = np.zeros(n) if agarre is None else agarre
    pedido = w
    activas, todas, medidor = [], True, _Medidor(v, a, largo, duales)
    for vuelta in range(VUELTAS_ARREGLO):
        suelta = CEDE_AGARRE + (1 - CEDE_AGARRE) * suave(vuelta, VUELTAS_TIRANDO, VUELTAS_SUELTAS)
        cede = np.where(fijo, 0.0, 1 - (1 - suelta) * agarre)
        margen = MARGEN_ARREGLO if vuelta < VUELTAS_MARGEN else MARGEN_FINAL
        mezcla = _denso(*cuantizar(w), len(saltos))
        cuales = np.arange(len(duales)) if todas else activas
        r = medidor.medir(mezcla, cuales)
        corta, larga = r < lo * margen[0], r > hi / margen[1]
        malas, siguen = corta.any(0) | larga.any(0), cuales[corta.any(1) | larga.any(1)]
        paso = np.where(corta.any(0), 0.6, 0.0)
        paso = np.maximum(paso, np.where(larga.any(0), 1 - hi / margen[1] / np.maximum(r.max(0), 1e-9), 0.0))
        if not malas.any():
            if todas:
                break
            todas = True
            continue
        activas, todas = siguen, vuelta % 60 == 59  # de vez en cuando se repasan todas: el arreglo puede estropear otra postura
        b = a[malas]
        cortas = b[largo[malas] < CORTA_MM * (CORTA_FINAL if junta and vuelta >= VUELTAS_MARGEN else 1)]
        if len(cortas):  # se juntan salvo que el grupo salga demasiado grande
            prueba = _grupos(n, np.concatenate([juntas, cortas]))
            cortas = cortas[_tamano(v, prueba)[cortas[:, 0]] <= GRUPO_MAXIMO_MM * (2 if junta and vuelta >= VUELTAS_MARGEN else 1)]
            juntas = np.concatenate([juntas, cortas])
            g = _grupos(n, juntas)
        ci, cj = cede[b[:, 0]], cede[b[:, 1]]
        f = np.clip(paso[malas] * 1.5, 0.15, 0.9) * (1 if vuelta < VUELTAS_MARGEN else PASO_FINAL if vuelta < VUELTAS_ARREGLO * 0.7 else PASO_FINAL / 2) / np.maximum(ci + cj, 1e-9)
        veces = np.sqrt(np.maximum(np.bincount(b[:, 0], minlength=n) + np.bincount(b[:, 1], minlength=n), 1))
        cambio = np.zeros_like(w)
        for c in np.flatnonzero(w.any(0)):
            salto = w[b[:, 1], c] - w[b[:, 0], c]
            cambio[:, c] = (np.bincount(b[:, 0], salto * f * ci, n) - np.bincount(b[:, 1], salto * f * cj, n)) / veces
        w = np.maximum(w + cambio, 0)
        if vuelta < VUELTAS_TIRANDO:
            w = w + (TIRON_AGARRE * agarre * ~fijo)[:, None] * (pedido - w)
        w = podar(igualar(w), saltos)
    return cuantizar(w), int(malas.sum())
