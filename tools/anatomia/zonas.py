"""Calcula dónde se une cada músculo al hueso (origen e inserción) y escribe `anatomy_zones.json`.

Uso:  python -I zonas.py [anatomy.bin] [anatomy_zones.json] [--muscles Muscles.kt]

Sin argumentos usa los archivos de `android/app/src/main/assets/`. Solo mira las piezas del lado
derecho (`R`) y del centro (`C`); la app refleja las zonas al lado izquierdo (x del centro con signo
cambiado y `_R` -> `_L` en el id; `_C` se queda).

Para cada zona de la tabla `ORIGEN_INSERCION` (escrita a mano, con hueso, parte y porción en español) toma los
vértices del músculo que están a 8 mm o menos de la superficie del hueso, opcionalmente solo un tramo
de ellos (`tramo`), y calcula:

- `pieceId`: el hueso con más vértices de contacto (si la zona agrupa varios, p. ej. varias costillas);
- `center`: el vértice de contacto de ese hueso más cercano al centro de todos (así cae sobre el
  músculo, pegado al hueso);
- `radius`: el percentil 90 de la distancia de los vértices de contacto al centro, entre 8 y 40 mm.

Lo que no esté en la tabla se descarta. Cuando la unión es ancha (aponeurosis, línea de inserción
larga, varias costillas o vértebras) la zona es una **muestra representativa** en el hueso con más
contacto y los textos nombran toda la unión. El tendón de Aquiles no está modelado: para esas
inserciones (`tendon`) el centro se coloca sobre el hueso (calcáneo) y queda lejos del músculo.
El dorsal ancho y el recto abdominal salen de `generated_zones.json` (los escribe `convertir.py`).

Falla (código 1) si algún `Muscle` no queda con al menos un origen y una inserción, si un hueso de la
tabla no existe o no toca al músculo, o si la tabla nombra un músculo que no existe. La salida es
determinista (misma entrada, mismo archivo).
"""

import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))  # -I no añade la carpeta del script
from convertir import GENERADOS, RUTA_MUSCLES_KT, RUTA_ZONAS, decodificar, leer_bin, leer_muscles_kt  # noqa: E402

RAIZ = Path(__file__).resolve().parents[2]
ASSETS = RAIZ / "android" / "app" / "src" / "main" / "assets"
UMBRAL = 8.0                  # mm: distancia máxima del vértice del músculo a la superficie del hueso
RADIO_MIN, RADIO_MAX = 8.0, 40.0
RADIO_TENDON = 12.0           # zona puesta sobre el hueso porque el tendón no está modelado
PASO_MUESTRA = 2.0            # mm entre puntos con que se muestrea la superficie del hueso
MAX_PUNTOS_TRIANGULO = 2000
EJES = {"x": 0, "y": 1, "z": 2}


def textos(hueso, parte, porcion=None):
    """Los textos de una zona en el JSON; `headEs` solo si la zona es de una porción concreta."""
    return {"boneEs": hueso, "partEs": parte, **({"headEs": porcion} if porcion else {})}


def etiqueta(z):
    """Texto de una línea para los mensajes y el resumen."""
    porcion = f" ({z['headEs']})" if "headEs" in z else ""
    return f"{z['boneEs']}: {z['partEs']}{porcion}"


def _zona(tipo, hueso, parte, huesos, opciones):
    porcion = opciones.pop("porcion", None)
    return {"kind": tipo, **textos(hueso, parte, porcion), "huesos": tuple(huesos), **opciones}


def origen(hueso, parte, *huesos, **opciones):
    """Zona de origen. `hueso` y `parte` son los textos en español y `porcion=` la porción del
    músculo, si la zona es solo de una. `opciones`: tramo=(eje, desde, hasta) = fracciones del recorrido de los
    vértices de contacto a lo largo de ese eje; tendon=(eje, ±1) = poner el centro en el extremo del
    hueso en ese sentido (tendón no modelado)."""
    return _zona("ORIGIN", hueso, parte, huesos, opciones)


def insercion(hueso, parte, *huesos, **opciones):
    """Zona de inserción (mismas opciones que `origen`)."""
    return _zona("INSERTION", hueso, parte, huesos, opciones)


COSTILLAS = tuple(f"rib_{i}_R" for i in range(1, 13))
CERVICALES = ("atlas_C", "axis_C") + tuple(f"c{i}_C" for i in range(3, 8))
D = lambda a, b: tuple(f"t{i}_C" for i in range(a, b + 1))  # noqa: E731  vértebras dorsales a..b
LUMBARES = tuple(f"l{i}_C" for i in range(1, 6))
TUBEROSIDAD_DELTOIDEA = ("z", 0.0, 0.35)  # el húmero está de pie: la parte baja de la zona de contacto

# Origen e inserción de cada músculo, del lado derecho. Anatomía de manual (Gray, Netter, Kapandji).
ORIGEN_INSERCION = {
    "CHEST_UPPER": [
        origen("Clavícula", "Mitad medial", "clavicle_R"),
        insercion("Húmero", "Labio lateral del surco intertubercular", "humerus_R"),
    ],
    "CHEST_MID": [
        origen("Esternón", "Manubrio y cuerpo", "sternum_C"),
        origen("Cartílagos costales", "2.º a 6.º", "costal_cartilages_R"),
        insercion("Húmero", "Labio lateral del surco intertubercular", "humerus_R"),
    ],
    "SERRATUS": [
        origen("Costillas", "1.ª a 9.ª: cara externa", *COSTILLAS[:9]),
        insercion("Escápula", "Borde medial (cara costal)", "scapula_R"),
    ],
    "TERES_MAJOR": [
        origen("Escápula", "Ángulo inferior (cara posterior)", "scapula_R", tramo=("z", 0.0, 0.4)),
        insercion("Húmero", "Labio medial del surco intertubercular", "humerus_R"),
    ],
    "TRAPS_UPPER": [
        origen("Occipital", "Línea nucal superior", "skull_C"),
        origen("Vértebras cervicales", "Ligamento nucal y apófisis espinosas", *CERVICALES),
        insercion("Clavícula", "Tercio lateral", "clavicle_R", tramo=("x", 0.0, 0.5)),
    ],
    "TRAPS_MID": [
        origen("Vértebras", "Apófisis espinosas de C7 a D3", "c7_C", *D(1, 3), porcion="Fibras medias"),
        origen("Vértebras", "Apófisis espinosas de D4 a D12", *D(4, 12), porcion="Fibras inferiores"),
        insercion("Escápula", "Acromion y espina", "scapula_R"),
    ],
    "RHOMBOIDS": [
        origen("Vértebras", "Apófisis espinosas de C7 a D5", "c7_C", *D(1, 5)),
        insercion("Escápula", "Borde medial", "scapula_R"),
    ],
    "ERECTORS": [
        origen("Sacro", "Cara posterior y cresta sacra", "sacrum_C"),
        origen("Ilion", "Cresta ilíaca: parte posterior", "hip_bone_R"),
        origen("Vértebras lumbares", "Apófisis espinosas", *LUMBARES),
        insercion("Costillas y vértebras", "Ángulos de las costillas y vértebras, hasta el cráneo", *COSTILLAS),
    ],
    "DELT_FRONT": [
        origen("Clavícula", "Tercio lateral", "clavicle_R", tramo=("x", 0.0, 0.5)),
        insercion("Húmero", "Tuberosidad deltoidea", "humerus_R", tramo=TUBEROSIDAD_DELTOIDEA),
    ],
    "DELT_SIDE": [
        origen("Escápula", "Acromion", "scapula_R"),
        insercion("Húmero", "Tuberosidad deltoidea", "humerus_R", tramo=TUBEROSIDAD_DELTOIDEA),
    ],
    "DELT_REAR": [
        origen("Escápula", "Espina (borde inferior)", "scapula_R"),
        insercion("Húmero", "Tuberosidad deltoidea", "humerus_R", tramo=TUBEROSIDAD_DELTOIDEA),
    ],
    "ROTATOR_CUFF": [
        origen("Escápula", "Fosas supraespinosa, infraespinosa y subescapular", "scapula_R"),
        insercion("Húmero", "Tubérculos mayor y menor", "humerus_R"),
    ],
    "BICEPS_BRACHII": [
        origen("Escápula", "Apófisis coracoides y tubérculo supraglenoideo", "scapula_R"),
        insercion("Radio", "Tuberosidad bicipital", "radius_R"),
    ],
    "BRACHIALIS": [
        origen("Húmero", "Mitad distal de la cara anterior", "humerus_R"),
        insercion("Cúbito", "Apófisis coronoides y tuberosidad cubital", "ulna_R"),
    ],
    "TRICEPS_BRACHII": [
        origen("Escápula", "Tubérculo infraglenoideo", "scapula_R", porcion="Cabeza larga"),
        origen("Húmero", "Cara posterior", "humerus_R", porcion="Cabezas lateral y medial"),
        insercion("Cúbito", "Olécranon", "ulna_R"),
    ],
    "FOREARM_FLEXORS": [
        origen("Húmero", "Epicóndilo medial (tendón flexor común)", "humerus_R"),
        origen("Cúbito", "Cara anterior", "ulna_R", porcion="Flexores profundos"),
        insercion("Mano", "Carpo, metacarpianos y falanges (por tendones)", "hand_bones_R"),
    ],
    "FOREARM_EXTENSORS": [
        origen("Húmero", "Epicóndilo lateral (tendón extensor común)", "humerus_R", tramo=("z", 0.0, 0.45)),
        origen("Cúbito", "Cara posterior", "ulna_R", porcion="Extensores profundos"),
        insercion("Mano", "Metacarpianos y falanges, cara dorsal (por tendones)", "hand_bones_R"),
    ],
    "OBLIQUES": [
        origen("Costillas", "5.ª a 12.ª: cara externa", *COSTILLAS[4:]),
        insercion("Ilion", "Cresta ilíaca: labio externo (mitad anterior)", "hip_bone_R", tramo=("z", 0.5, 1.0)),
    ],
    "GLUTE_MAX": [
        origen("Sacro y cóccix", "Cara posterior", "sacrum_C"),
        origen("Ilion", "Cara glútea posterior a la línea glútea posterior", "hip_bone_R"),
        insercion("Fémur", "Tuberosidad glútea y tracto iliotibial", "femur_R"),
    ],
    "GLUTE_MED": [
        origen("Ilion", "Cara glútea entre las líneas glúteas anterior y posterior", "hip_bone_R"),
        insercion("Fémur", "Trocánter mayor (cara lateral)", "femur_R"),
    ],
    "QUADRICEPS": [
        origen("Ilion", "Espina ilíaca anteroinferior", "hip_bone_R", porcion="Recto femoral"),
        origen("Fémur", "Cara anterior y laterales de la diáfisis", "femur_R", porcion="Vastos"),
        insercion("Rótula", "Base y bordes (tendón del cuádriceps)", "patella_R"),
        insercion("Tibia", "Tuberosidad tibial (por el tendón rotuliano)", "tibia_R"),
    ],
    "ADDUCTORS": [
        origen("Pubis e isquion", "Cuerpo y rama inferior del pubis, rama del isquion y tuberosidad isquiática", "hip_bone_R"),
        insercion("Fémur", "Línea áspera (labio medial)", "femur_R"),
        insercion("Tibia", "Cara medial proximal (pata de ganso)", "tibia_R", porcion="Grácil"),
    ],
    "HAMSTRING_MUSCLES": [
        origen("Isquion", "Tuberosidad isquiática", "hip_bone_R"),
        origen("Fémur", "Línea áspera", "femur_R", porcion="Cabeza corta del bíceps femoral"),
        insercion("Tibia", "Cóndilo medial y cara medial", "tibia_R", porcion="Semitendinoso y semimembranoso"),
        insercion("Peroné", "Cabeza", "fibula_R", porcion="Bíceps femoral"),
    ],
    "GASTROCNEMIUS": [
        origen("Fémur", "Cóndilos medial y lateral (cara posterior)", "femur_R"),
        insercion("Calcáneo", "Tuberosidad posterior (tendón de Aquiles)", "foot_bones_R", tendon=("y", 1)),
    ],
    "SOLEUS": [
        origen("Tibia", "Línea del sóleo y tercio medio del borde medial", "tibia_R", tramo=("z", 0.5, 1.0)),
        origen("Peroné", "Cabeza y cuarto superior de la diáfisis", "fibula_R", tramo=("z", 0.5, 1.0)),
        insercion("Calcáneo", "Tuberosidad posterior (tendón de Aquiles)", "foot_bones_R", tendon=("y", 1)),
    ],
    # LATS y RECTUS_ABDOMINIS: no están aquí, salen de generated_zones.json.
}


class ErrorZonas(Exception):
    pass


# ---------------------------------------------------------------------------------------------
# Geometría
# ---------------------------------------------------------------------------------------------
def muestrear_superficie(pos, tri, paso=PASO_MUESTRA, semilla=0):
    """Vértices y puntos repartidos por los triángulos (uno cada ~paso mm), con semilla fija."""
    rng = np.random.default_rng(semilla)
    p = pos[tri]
    area = np.linalg.norm(np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0]), axis=1) / 2
    k = np.clip(np.ceil(area / (paso * paso)).astype(int), 1, MAX_PUNTOS_TRIANGULO)
    idx = np.repeat(np.arange(len(p)), k)
    r1, r2 = rng.random(len(idx)), rng.random(len(idx))
    f = r1 + r2 > 1
    r1[f], r2[f] = 1 - r1[f], 1 - r2[f]
    q = p[idx, 0] + (p[idx, 1] - p[idx, 0]) * r1[:, None] + (p[idx, 2] - p[idx, 0]) * r2[:, None]
    return np.vstack([pos, q])


def distancia_minima(puntos, superficie, tope):
    """Distancia de cada punto al punto más cercano de `superficie`; los que están a más de `tope`
    del cuadro del hueso no se calculan (valen inf)."""
    lo, hi = superficie.min(0) - tope, superficie.max(0) + tope
    cerca = np.where(((puntos >= lo) & (puntos <= hi)).all(1))[0]
    salida = np.full(len(puntos), np.inf)
    centro = superficie.mean(0)
    b = superficie - centro
    b2 = (b * b).sum(1)
    for i in range(0, len(cerca), 256):
        a = puntos[cerca[i:i + 256]] - centro
        d2 = (a * a).sum(1)[:, None] + b2[None, :] - 2 * a @ b.T
        salida[cerca[i:i + 256]] = np.sqrt(np.maximum(d2.min(1), 0))
    return salida


# ---------------------------------------------------------------------------------------------
# Cálculo de una zona
# ---------------------------------------------------------------------------------------------
def redondear(x):
    return [round(float(v), 1) for v in x]


def calcular_zona(muscle, zona, pos, superficies):
    """Devuelve el diccionario de la zona (kind, pieceId, center, radius, boneEs, partEs[, headEs])."""
    opc_tendon, tramo = zona.get("tendon"), zona.get("tramo")
    for hueso in zona["huesos"]:
        if hueso not in superficies:
            raise ErrorZonas(f"{muscle} «{etiqueta(zona)}»: el hueso {hueso} no existe en el modelo (solo R y C)")
    if opc_tendon:
        return zona_en_hueso(muscle, zona, superficies[zona["huesos"][0]], opc_tendon)

    grupos = []  # (hueso, vértices de contacto)
    for hueso in zona["huesos"]:
        d = distancia_minima(pos, superficies[hueso], UMBRAL)
        grupos.append((hueso, pos[d <= UMBRAL]))
    todos = np.vstack([g for _, g in grupos])
    if tramo:
        eje, desde, hasta = tramo
        c = todos[:, EJES[eje]]
        lo, hi = c.min(), c.max()
        a, b = lo + desde * (hi - lo), lo + hasta * (hi - lo)
        grupos = [(h, g[(g[:, EJES[eje]] >= a - 1e-9) & (g[:, EJES[eje]] <= b + 1e-9)]) for h, g in grupos]
        todos = np.vstack([g for _, g in grupos])
    if len(todos) < 3:
        raise ErrorZonas(
            f"{muscle} «{etiqueta(zona)}»: solo {len(todos)} vértices del músculo a ≤ {UMBRAL:g} mm de "
            f"{', '.join(zona['huesos'][:3])}; el hueso de la tabla no toca al músculo"
        )
    # el hueso con más contacto (a igualdad, el primero de la tabla) da el pieceId
    mejor = max(range(len(grupos)), key=lambda i: (len(grupos[i][1]), -i))
    hueso, propios = grupos[mejor]
    media = todos.mean(0)
    centro = propios[np.argmin(((propios - media) ** 2).sum(1))]
    radio = float(np.clip(np.percentile(np.linalg.norm(todos - centro, axis=1), 90), RADIO_MIN, RADIO_MAX))
    return {"kind": zona["kind"], "pieceId": hueso, "center": redondear(centro), "radius": round(radio, 1),
            **textos(zona["boneEs"], zona["partEs"], zona.get("headEs"))}


def zona_en_hueso(muscle, zona, superficie, tendon):
    """Tendón no modelado: el centro es el punto del hueso más extremo en el eje dado (el 3 % más
    extremo, promediado y llevado al punto de la superficie más cercano)."""
    eje, signo = tendon
    c = superficie[:, EJES[eje]] * signo
    extremos = superficie[c >= np.percentile(c, 97)]
    media = extremos.mean(0)
    centro = superficie[np.argmin(((superficie - media) ** 2).sum(1))]
    return {"kind": zona["kind"], "pieceId": zona["huesos"][0], "center": redondear(centro),
            "radius": RADIO_TENDON, **textos(zona["boneEs"], zona["partEs"], zona.get("headEs"))}


def zonas_generadas(ruta, muscle, huesos_validos):
    datos = json.loads(Path(ruta).read_text(encoding="utf-8"))
    if muscle not in datos:
        raise ErrorZonas(f"{ruta}: no tiene zonas de {muscle}")
    salida = []
    for z in datos[muscle]:
        if z["kind"] not in ("origin", "insertion"):
            raise ErrorZonas(f"{ruta}: {muscle}: tipo «{z['kind']}» desconocido")
        if z["pieceId"] not in huesos_validos:
            raise ErrorZonas(f"{ruta}: {muscle}: {z['pieceId']} no es un hueso R o C del modelo")
        salida.append({"kind": z["kind"].upper(), "pieceId": z["pieceId"], "center": redondear(z["center"]),
                       "radius": round(float(z["radius"]), 1),
                       **textos(z["boneEs"], z["partEs"], z.get("headEs"))})
    return salida


# ---------------------------------------------------------------------------------------------
# Programa
# ---------------------------------------------------------------------------------------------
def calcular(ruta_bin, ruta_muscles=RUTA_MUSCLES_KT, ruta_generadas=RUTA_ZONAS):
    """{músculo: [zonas]} en el orden del enum `Muscle`. Lanza ErrorZonas si algo no cuadra."""
    cab, zona_v, zona_i, _, _ = leer_bin(ruta_bin)
    stride = cab["vertexStride"]
    muscles = list(leer_muscles_kt(ruta_muscles))
    desconocidos = [m for m in ORIGEN_INSERCION if m not in muscles]
    if desconocidos or set(GENERADOS) & set(ORIGEN_INSERCION):
        raise ErrorZonas(f"la tabla ORIGEN_INSERCION nombra músculos que no existen o que son generados: "
                         f"{desconocidos or sorted(set(GENERADOS) & set(ORIGEN_INSERCION))}")
    piezas = {p["id"]: p for p in cab["pieces"]}
    superficies = {}
    for pid, p in piezas.items():
        if p["kind"] == "bone" and p["side"] in ("R", "C"):
            pos, _, tri = decodificar(p, zona_v, zona_i, stride)
            superficies[pid] = muestrear_superficie(pos, tri)
    resultado, faltan = {}, []
    for muscle in muscles:
        if muscle in GENERADOS:
            zonas = zonas_generadas(ruta_generadas, muscle, superficies)
        else:
            if muscle not in ORIGEN_INSERCION:
                faltan.append(f"{muscle}: no está en la tabla")
                continue
            pieza = [p for p in cab["pieces"] if p["muscle"] == muscle and p["side"] == "R"]
            if len(pieza) != 1:
                raise ErrorZonas(f"{muscle}: debería haber una pieza del lado derecho y hay {len(pieza)}")
            pos, _, _ = decodificar(pieza[0], zona_v, zona_i, stride)
            zonas = [calcular_zona(muscle, z, pos, superficies) for z in ORIGEN_INSERCION[muscle]]
        for tipo, nombre in (("ORIGIN", "origen"), ("INSERTION", "inserción")):
            if not any(z["kind"] == tipo for z in zonas):
                faltan.append(f"{muscle}: sin zona de {nombre}")
        resultado[muscle] = zonas
    if faltan:
        raise ErrorZonas("faltan zonas:\n  " + "\n  ".join(faltan))
    return resultado


def escribir(zonas, ruta):
    texto = json.dumps(zonas, ensure_ascii=False, indent=1) + "\n"
    with open(ruta, "w", encoding="utf-8", newline="\n") as f:
        f.write(texto)


def resumen(zonas):
    print(f"{'músculo':20s} {'tipo':10s} {'hueso':22s} {'radio':>6s}  hueso: parte (porción)")
    for muscle, lista in zonas.items():
        for z in lista:
            tipo = "origen" if z["kind"] == "ORIGIN" else "inserción"
            print(f"{muscle:20s} {tipo:10s} {z['pieceId']:22s} {z['radius']:6.1f}  {etiqueta(z)}")


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8")  # la consola de Windows no es UTF-8 por defecto
    ruta_muscles = RUTA_MUSCLES_KT
    if "--muscles" in argv:
        i = argv.index("--muscles")
        if i + 1 >= len(argv):
            raise SystemExit(__doc__)
        ruta_muscles = argv[i + 1]
        del argv[i:i + 2]
    if len(argv) > 2:
        raise SystemExit(__doc__)
    ruta_bin = argv[0] if argv else ASSETS / "anatomy.bin"
    ruta_json = argv[1] if len(argv) > 1 else ASSETS / "anatomy_zones.json"
    try:
        zonas = calcular(ruta_bin, ruta_muscles)
    except ErrorZonas as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1
    escribir(zonas, ruta_json)
    resumen(zonas)
    print(f"\n{sum(len(v) for v in zonas.values())} zonas de {len(zonas)} músculos -> {ruta_json}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
