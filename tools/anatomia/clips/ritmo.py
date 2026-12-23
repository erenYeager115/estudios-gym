"""Tiempos de los fotogramas de un clip para que el cuerpo se mueva sin tirones. Las posturas no cambian.

La app interpola en línea recta entre fotogramas: la velocidad solo es continua si el tiempo de cada uno sale de lo que se ha
recorrido. Aquí se calcula; a mano, redondeando a décimas, salen tirones (la prueba del catálogo los caza).

Uso:  python -I ritmo.py ARCHIVO.json ID... [--salida OTRO.json] [--cortes 3,8] [--suavizar]

ARCHIVO es `exercise_clips.json`, una lista de clips o un clip suelto; sin `--salida` se reescribe en el sitio (solo los clips
pedidos). Cada clip trae sus posturas en orden y, en sus `t`, cuánto dura cada tramo y cada pausa:

- Una FASE es lo que va de una parada a otra. Hay parada donde dos posturas seguidas son iguales (una pausa, que conserva su
  duración), donde se vuelve por donde se vino (la de antes y la de después son iguales), al principio y al final de un
  `pingpong`, y en los fotogramas que diga `--cortes` (por su número, desde 0). Cada fase conserva su duración.
- Dentro de la fase, arranca, va a velocidad constante y frena (trapecio: una quinta parte del tiempo, entre 0,38 y 0,4 de
  la fase como mucho, en cada rampa). Lo recorrido es, tramo a tramo, lo que más se mueve: hombros, cadera, manos (o la pieza que
  llevan) y pies.
- `--suavizar`: para clips con muchas posturas (zancadas, pasos), que ya tienen su ritmo. No impone el trapecio: parte los
  tramos en trozos cortos y reparte los saltos de velocidad entre los vecinos, sin mover las paradas.

Un clip con 4 o 5 posturas de subida, su pausa, las mismas de bajada y otra pausa es la forma normal de escribirlo: los `t` de
dentro de cada fase dan igual (basta que crezcan), porque se recalculan.
"""

import argparse
import copy
import json
import math
import re
from pathlib import Path

HOMBRO = (3.0, 502.0)  # del punto medio de las caderas al de los hombros, en reposo (y, z)
QUIETO_MM = 2.0
TROZO_S = 0.08  # en las rampas, un fotograma cada tanto como mucho


def numeros(texto):
    return [float(v) for v in texto.split(":", 1)[1].split(",")]


def mezclar(a, b, f):
    """Entre `a` y `b` como lo hace la app: los números en línea recta; los objetivos `world:` por sus coordenadas."""
    if isinstance(a, (int, float)) and isinstance(b, (int, float)) and not isinstance(a, bool):
        return round(a + (b - a) * f, 2)
    if isinstance(a, list) and isinstance(b, list) and len(a) == len(b):
        return [mezclar(x, y, f) for x, y in zip(a, b)]
    if isinstance(a, dict) and isinstance(b, dict):
        return {k: mezclar(a[k], b.get(k, a[k]), f) for k in a}
    if isinstance(a, str) and isinstance(b, str) and a.startswith("world:") and b.startswith("world:"):
        return "world:" + ",".join("%g" % v for v in mezclar(numeros(a), numeros(b), f))
    if a != b:
        raise ValueError("no se puede poner un fotograma entre «%s» y «%s»" % (a, b))
    return a


def completar(clip, claves):
    """Cada fotograma con todo lo que alguno nombra, con el mismo valor que le daría la app: cada campo es una pista que se
    interpola en el tiempo entre los fotogramas que lo dicen; sin nombrar en el primero, ahí vale el reposo (ángulo 0, sin giro,
    la pieza donde la pone `equipment`); en un miembro, `pole`, `dir`, `fingers` y `toes` siguen hasta que se cambian."""
    pistas = {}
    sigue = {}  # lo que cada miembro arrastra de un fotograma al siguiente
    for i, k in enumerate(claves):
        for miembro in k.get("ik", []):
            arrastra = sigue.setdefault(miembro["limb"], {})
            arrastra.update({c: miembro[c] for c in ("pole", "dir", "fingers", "toes") if miembro.get(c)})
            pistas.setdefault(("ik", miembro["limb"]), []).append((i, {**miembro, **arrastra}))
        for nombre, v in k.get("angles", {}).items():
            pistas.setdefault(("angles", nombre), []).append((i, v))
        for campo, v in k.get("root", {}).items():
            pistas.setdefault(("root", campo), []).append((i, v))
        for pieza, movida in k.get("move", {}).items():
            for campo, v in movida.items():
                pistas.setdefault(("move", pieza, campo), []).append((i, v))
    material = {e["id"]: e for e in clip.get("equipment", [])}
    llenas = [{"t": float(k["t"]), "ease": k.get("ease", "smooth")} for k in claves]
    for clave, dichas in pistas.items():
        if dichas[0][0] > 0:
            if clave[0] == "angles":
                reposo = 0.0
            elif clave[-1] == "rotationDeg":
                reposo = material.get(clave[1], {}).get("rotationDeg", [0, 0, 0]) if clave[0] == "move" else [0, 0, 0]
            elif clave[0] == "move" and clave[-1] == "position":
                reposo = material[clave[1]].get("position", [0, 0, 0])
            else:
                raise ValueError("el primer fotograma tiene que decir %s" % " ".join(clave))
            dichas.insert(0, (0, reposo))
        for i, llena in enumerate(llenas):
            a = [d for d in dichas if d[0] <= i][-1]
            despues = [d for d in dichas if d[0] >= i]
            b = despues[0] if despues else a
            if a[0] == b[0]:
                v = copy.deepcopy(a[1])
            else:
                f = (llena["t"] - llenas[a[0]]["t"]) / (llenas[b[0]]["t"] - llenas[a[0]]["t"])
                v = mezclar(a[1], {**a[1], **b[1]} if isinstance(a[1], dict) else b[1], f)
            if clave[0] == "ik":
                llena.setdefault("ik", []).append(v)
            elif clave[0] == "move":
                llena.setdefault("move", {}).setdefault(clave[1], {})[clave[2]] = v
            else:
                llena.setdefault(clave[0], {})[clave[1]] = v
    return llenas


def puntos(k):
    """Los puntos que mandan en el ritmo, sacados de la propia postura."""
    out = {}
    raiz = k.get("root", {})
    if "position" in raiz:
        x, y, z = raiz["position"]
        a = math.radians(raiz.get("rotationDeg", [0, 0, 0])[0])
        out["cadera"] = (x, y, z)
        out["hombro"] = (x, y + HOMBRO[0] * math.cos(a) - HOMBRO[1] * math.sin(a), z + HOMBRO[0] * math.sin(a) + HOMBRO[1] * math.cos(a))
    for nombre, pieza in k.get("move", {}).items():
        if "position" in pieza:
            out["pieza " + nombre] = tuple(pieza["position"])
    for miembro in k.get("ik", []):
        if miembro.get("target", "").startswith("world:"):
            out[miembro["limb"]] = tuple(numeros(miembro["target"]))
    # Una pierna suelta (la mueven sus ángulos): su tobillo, de lado, con muslo y pierna medidos.
    angulos, fijos = k.get("angles", {}), {m["limb"] for m in k.get("ik", []) if m.get("target") != "free"}
    for lado, x in (("R", -87), ("L", 87)):
        flex = angulos.get("hip_%s.flex" % lado, angulos.get("hip_R.flex", 0))
        rodilla = angulos.get("knee_%s.flex" % lado, angulos.get("knee_R.flex", 0))
        if "cadera" in out and "foot_" + lado not in fijos and (flex or rodilla):
            _, y, z = out["cadera"]
            a = math.radians(flex - raiz.get("rotationDeg", [0, 0, 0])[0])
            b = a - math.radians(rodilla)
            out["foot_" + lado] = (x, y - 416 * math.sin(a) - 397 * math.sin(b), z - 416 * math.cos(a) - 397 * math.cos(b))
    return out


def recorrido(a, b):
    pa, pb = puntos(a), puntos(b)
    return max((math.dist(pa[n], pb[n]) for n in pa if n in pb), default=0.0)


def sin_tiempo(k):
    return {p: v for p, v in k.items() if p not in ("t", "ease")}


def iguales(a, b, margen=0.15):
    if isinstance(a, dict):
        return isinstance(b, dict) and a.keys() == b.keys() and all(iguales(a[k], b[k], margen) for k in a)
    if isinstance(a, list):
        a_, b_ = a, b
        if a_ and isinstance(a_[0], dict) and "limb" in a_[0]:
            a_, b_ = (sorted(v, key=lambda m: m["limb"]) for v in (a, b))
        return isinstance(b_, list) and len(a_) == len(b_) and all(iguales(x, y, margen) for x, y in zip(a_, b_))
    if isinstance(a, (int, float)):
        return isinstance(b, (int, float)) and abs(a - b) <= margen
    return a == b


def paradas(claves, cortes):
    """Los índices en los que la velocidad es cero."""
    n = len(claves)
    quieto = {0, n - 1, *cortes}
    for i in range(n - 1):
        if iguales(sin_tiempo(claves[i]), sin_tiempo(claves[i + 1])):
            quieto |= {i, i + 1}
    for i in range(1, n - 1):
        if iguales(sin_tiempo(claves[i - 1]), sin_tiempo(claves[i + 1])):
            quieto.add(i)
    return sorted(quieto)


def entre(a, b, f):
    k = mezclar(sin_tiempo(a), {**sin_tiempo(a), **sin_tiempo(b)}, f) if f else copy.deepcopy(sin_tiempo(a))
    if "ik" in k:
        otros = {m["limb"]: m for m in b.get("ik", [])}
        k["ik"] = [mezclar(m, {**m, **otros.get(m["limb"], m)}, f) for m in a["ik"]]
    return k


def trapecio(fase):
    """La fase (claves completas) con sus tiempos nuevos, del principio al final; las dos puntas conservan el suyo."""
    t0, total = fase[0]["t"], fase[-1]["t"] - fase[0]["t"]
    s = [0.0]
    for a, b in zip(fase, fase[1:]):
        s.append(s[-1] + recorrido(a, b))
    largo = s[-1]
    if largo <= QUIETO_MM:
        return fase
    rampa = min(max(0.22 * total, 0.38), 0.4 * total)
    v = largo / (total - rampa)
    d = v * rampa / 2  # lo que se recorre en cada rampa

    def cuando(x):
        if x < d:
            return rampa * math.sqrt(max(x, 0) / d)
        if x > largo - d:
            return total - rampa * math.sqrt(max(largo - x, 0) / d)
        return rampa + (x - d) / v

    def donde(t):
        if t < rampa:
            return d * (t / rampa) ** 2
        if t > total - rampa:
            return largo - d * ((total - t) / rampa) ** 2
        return d + v * (t - rampa)

    def postura(x):
        i = max(j for j in range(len(s) - 1) if s[j] <= x + 1e-9)
        tramo = s[i + 1] - s[i]
        return entre(fase[i], fase[i + 1], min(max((x - s[i]) / tramo, 0), 1) if tramo else 0)

    nuevas = []  # (instante desde el principio de la fase, postura, ease)
    for i, k in enumerate(fase):
        nuevas.append((cuando(s[i]), sin_tiempo(k), "linear", True))
    for entrada, (desde, hasta) in enumerate(((0.0, rampa), (total - rampa, total))):
        lleno = d - 1e-6
        dentro = [x for x in s[1:-1] if (x < lleno if entrada == 0 else x > largo - lleno)]
        borde = rampa if entrada == 0 else total - rampa
        nuevas.append((borde, postura(donde(borde)), "linear", False))
        if not dentro:  # un solo tramo: el suavizado de la app da la rampa exacta
            nuevas.append((desde, None, "in" if entrada == 0 else "out", False))
        else:
            trozos = math.ceil((hasta - desde) / TROZO_S)
            for j in range(1, trozos):
                t = desde + (hasta - desde) * j / trozos
                nuevas.append((t, postura(donde(t)), "linear", False))
    eases = {round(t, 3): e for t, p, e, _ in nuevas if p is None}
    salida = []  # (instante, postura, es una de las del autor)
    for t, p, _, propia in sorted((n for n in nuevas if n[1] is not None), key=lambda n: n[0]):
        if salida and t - salida[-1][0] < 0.002:  # dos a la vez: se queda la del autor
            if propia:
                salida[-1] = (salida[-1][0], p, True)
            continue
        salida.append((t, p, propia))
    salida[-1] = (total, sin_tiempo(fase[-1]), True)
    return [{"t": round(t0 + t, 3), "ease": eases.get(round(t, 3), "linear"), **p} for t, p, _ in salida]


def trocear(fase):
    """Parte cada tramo en trozos iguales en el tiempo (≈ [TROZO_S]), con la postura que la app pondría ahí."""

    def avance(ease, x):
        return {"linear": x, "in": x * x, "out": x * (2 - x)}.get(ease, x * x * (3 - 2 * x))

    salida = []
    for a, b in zip(fase, fase[1:]):
        dur = b["t"] - a["t"]
        n = max(1, math.ceil(dur / TROZO_S - 0.25))
        for j in range(n):
            p = sin_tiempo(a) if j == 0 else entre(a, b, avance(a["ease"], j / n))
            salida.append({"t": a["t"] + dur * j / n, "ease": "linear" if n > 1 else a["ease"], **p})
    return salida + [fase[-1]]


def afinar(fase, vueltas=4000):
    """Mueve los instantes de los fotogramas (no las posturas ni las puntas) hasta que la velocidad de cada punto cambie lo menos
    posible de un trozo al siguiente, contando que antes del primero y después del último está parado."""
    fase = trocear(fase)
    t0, total = fase[0]["t"], fase[-1]["t"] - fase[0]["t"]
    pp = [puntos(k) for k in fase]
    nombres = [n for n in pp[0] if all(n in p for p in pp)]
    ds = [[[y - x for x, y in zip(a[n], b[n])] for a, b in zip(pp, pp[1:])] for n in nombres]
    dt = [b["t"] - a["t"] for a, b in zip(fase, fase[1:])]
    n = len(dt)
    largos = [[math.hypot(*s) for s in fila] for fila in ds]
    topes = [max(s / d for s, d in zip(fila, dt)) for fila in largos]
    pesan = [(fila, max(tope, 150.0)) for fila, largo, tope in zip(ds, largos, topes) if sum(largo) > 20]
    if not pesan or n < 3:
        return fase
    u0 = [math.log(d / total) for d in dt]
    u = list(u0)
    m1, m2 = [0.0] * n, [0.0] * n  # Adam: cada duración avanza a su paso
    for vuelta in range(1, vueltas + 1):
        e = [math.exp(x) for x in u]
        suma = sum(e)
        dt = [total * x / suma for x in e]
        g = [0.0] * n  # derivada de la pérdida respecto al logaritmo de cada duración
        for fila, tope in pesan:
            v = [[x / d for x in s] for s, d in zip(fila, dt)]
            quieto = [0.0, 0.0, 0.0]
            margen = 0.3 * tope  # un salto así en 0,1 s pesa 1; crece tanto que mandan los peores
            for a in range(-1, n):  # entre el trozo a y el a + 1; fuera de la fase está parado
                b = a + 1
                va, vb = v[a] if a >= 0 else quieto, v[b] if b < n else quieto
                lado_a, lado_b = dt[a] if a >= 0 else dt[b], dt[b] if b < n else dt[a]
                h = (lado_a + lado_b) / 2  # tiempo entre los centros: sin él, muchos trozos cortos colarían un tirón
                na, nb = math.hypot(*va), math.hypot(*vb)
                # Dar la vuelta sin frenar también es un tirón, pero cuenta lo que se vuelve atrás (0 hasta 90°, entera a 180°):
                # si una esquina de 95° contase como media vuelta, un pie suelto que apenas se mueve pararía todo el cuerpo.
                vuelve = max(0.0, -sum(x * y for x, y in zip(va, vb)) / (na * nb)) if na * nb > 1e-9 else 0.0
                ca, cb = (2 * vuelve - 1, 1.0) if nb >= na else (1.0, 2 * vuelve - 1)  # cuánto pesa cada velocidad en el salto
                salto = (ca * na + cb * nb) * 0.1 / h / margen
                peso = abs(salto) ** 5 * (1 if salto >= 0 else -1)
                k = peso * 0.1 / h / margen
                if a >= 0:
                    g[a] += -k * ca * na - peso * salto * dt[a] / h / 2 * (1 if b < n else 2)
                if b < n:
                    g[b] += -k * cb * nb - peso * salto * dt[b] / h / 2 * (1 if a >= 0 else 2)
        medio = sum(g)
        paso = 0.02 * (1 - vuelta / vueltas) + 0.001
        for i in range(n):
            grad = g[i] - dt[i] / total * medio + 0.01 * (u[i] - u0[i])
            m1[i] = 0.9 * m1[i] + 0.1 * grad
            m2[i] = 0.99 * m2[i] + 0.01 * grad * grad
            u[i] -= paso * m1[i] / (1 - 0.9 ** vuelta) / (math.sqrt(m2[i] / (1 - 0.99 ** vuelta)) + 1e-9)
    e = [math.exp(x) for x in u]
    dt = [total * x / sum(e) for x in e]
    t = t0
    for k, d in zip(fase, dt):
        k["t"] = t
        k["ease"] = "linear"
        t += d
    return fase


def podar(fase, propias, margen=1.5):
    """Quita los fotogramas intermedios que la app reproduce igual (a menos de `margen` mm o grados) con sus dos vecinos. Los
    del autor (`propias`) se quedan."""
    fija = [any(iguales(sin_tiempo(k), p, 0.05) for p in propias) for k in fase]
    quedan = list(range(len(fase)))
    n = 1
    while n < len(quedan) - 1:
        a, i, b = quedan[n - 1], quedan[n], quedan[n + 1]
        cabe = not fija[i]
        for j in range(a + 1, b) if cabe else ():
            f = (fase[j]["t"] - fase[a]["t"]) / (fase[b]["t"] - fase[a]["t"])
            if not iguales(entre(fase[a], fase[b], f), sin_tiempo(fase[j]), margen):
                cabe = False
                break
        if cabe:
            del quedan[n]
        else:
            n += 1
    return [fase[i] for i in quedan]


def adelgazar(claves):
    """Quita de cada fotograma lo que no cambia respecto al anterior que lo dice y al siguiente: la app lo da igual sin decirlo."""
    pistas = {}
    for i, k in enumerate(claves):
        for parte in [p for p in k if p not in ("t", "ease")]:
            entradas = ((m["limb"], m) for m in k[parte]) if parte == "ik" else k[parte].items()
            for nombre, v in entradas:
                pistas.setdefault((parte, nombre), []).append((i, v))
    fuera = set()
    for (parte, nombre), dichas in pistas.items():
        guardado = dichas[0][1]
        for n in range(1, len(dichas)):
            i, v = dichas[n]
            sigue = dichas[n + 1][1] if n + 1 < len(dichas) else dichas[0][1]
            if v == guardado and v == sigue:
                fuera.add((i, parte, nombre))
            else:
                guardado = v
    for i, k in enumerate(claves):
        for parte in [p for p in k if p not in ("t", "ease")]:
            if parte == "ik":
                k[parte] = [m for m in k[parte] if (i, parte, m["limb"]) not in fuera]
            else:
                k[parte] = {n: v for n, v in k[parte].items() if (i, parte, n) not in fuera}
            if not k[parte]:
                del k[parte]
    return claves


def retimar(clip, cortes=(), suave=False):
    claves = copy.deepcopy(clip["keys"])
    vuelta = clip.get("loop") == "loop" and abs(claves[-1]["t"] - clip["durationS"]) > 1e-6
    if vuelta:  # el último tramo va del último fotograma al primero
        claves.append({**copy.deepcopy(claves[0]), "t": clip["durationS"]})
    claves = completar(clip, claves)
    quietos = paradas(claves, cortes)
    salida = []
    for a, b in zip(quietos, quietos[1:]):
        fase = claves[a:b + 1]
        pausa = len(fase) == 2 and iguales(sin_tiempo(fase[0]), sin_tiempo(fase[1]))
        quieta = sum(recorrido(x, y) for x, y in zip(fase, fase[1:])) <= QUIETO_MM
        nueva = [dict(k) for k in fase]
        if not (pausa or quieta):
            nueva = podar(afinar(fase if suave else trapecio(fase)), [sin_tiempo(k) for k in fase])
        if pausa:
            nueva[0]["ease"] = "linear"
        salida += nueva[:-1]
    salida.append(claves[-1])
    if vuelta:
        salida.pop()
    salida[-1].pop("ease", None)
    for k in salida:
        k["t"] = round(k["t"], 3)
    clip["keys"] = adelgazar(salida)
    return clip


def compacto(v):
    return json.dumps(v, ensure_ascii=False, separators=(", ", ": "))


def escribir(ruta, texto, datos, cambiados):
    """Reescribe solo los clips cambiados si el archivo tiene el formato de `exercise_clips.json`; si no, entero."""
    nuevo = texto
    for clip in cambiados:
        inicio = re.search(r'\{\s*"id":\s*"%s",' % re.escape(clip["id"]), nuevo)
        if inicio is None:
            nuevo = None
            break
        _, fin = json.JSONDecoder().raw_decode(nuevo, inicio.start())
        sangria = re.match(r"[ \t]*", nuevo[nuevo.rfind("\n", 0, inicio.start()) + 1:inicio.start()]).group()
        lineas = []
        for nombre, valor in clip.items():
            if nombre == "keys":
                dentro = ",\n".join(sangria + "    " + compacto(k) for k in valor)
                lineas.append('%s  "keys": [\n%s\n%s  ]' % (sangria, dentro, sangria))
            else:
                lineas.append("%s  %s: %s" % (sangria, compacto(nombre), compacto(valor)))
        nuevo = nuevo[:inicio.start()] + "{\n" + ",\n".join(lineas) + "\n" + sangria + "}" + nuevo[fin:]
    if nuevo is None:
        nuevo = json.dumps(datos, ensure_ascii=False)
    with open(ruta, "w", encoding="utf-8", newline="") as f:
        f.write(nuevo)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("archivo", type=Path)
    ap.add_argument("ids", nargs="+")
    ap.add_argument("--salida", type=Path)
    ap.add_argument("--cortes", default="")
    ap.add_argument("--suavizar", action="store_true")
    args = ap.parse_args()
    with open(args.archivo, encoding="utf-8", newline="") as f:
        texto = f.read()
    datos = json.loads(texto)
    clips = datos["clips"] if isinstance(datos, dict) and "clips" in datos else datos if isinstance(datos, list) else [datos]
    pedidos = [c for c in clips if c["id"] in args.ids]
    if len(pedidos) != len(set(args.ids)):
        ap.error("no están: %s" % sorted(set(args.ids) - {c["id"] for c in pedidos}))
    cortes = [int(c) for c in args.cortes.split(",") if c]
    for clip in pedidos:
        antes = len(clip["keys"])
        retimar(clip, cortes, args.suavizar)
        print("%s: %d -> %d fotogramas" % (clip["id"], antes, len(clip["keys"])))
    escribir(args.salida or args.archivo, texto, datos, pedidos)


if __name__ == "__main__":
    main()
