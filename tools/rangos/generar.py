"""Genera la tabla de referencia de fuerza (rank_standards.json) a partir del zip de OpenPowerlifting.

Uso: python -I generar.py <ruta-zip> <salida-json>

Lee el CSV desde dentro del zip, sin extraerlo. Solo usa la biblioteca estándar.
"""

import csv
import io
import json
import math
import statistics
import sys
import zipfile

LIFTS = {"SQUAT": "Best3SquatKg", "BENCH": "Best3BenchKg", "DEADLIFT": "Best3DeadliftKg"}
SEXES = ("M", "F")

# Edad máxima (parte entera) de cada tramo: <24, 24-39, 40-49, 50 o más.
AGE_BANDS = (23, 39, 49, 999)
# Orden de relleno: cada tramo con pocos datos copia al vecino en dirección a 24-39 (índice 1).
FILL_ORDER = ((2, 1), (0, 1), (3, 2))

ANCHORS = {
    "M": (53, 60, 67, 75, 80, 90, 100, 115, 135),
    "F": (44, 49, 54, 60, 67, 75, 85, 100),
}
EDGE_MARGIN_KG = 15  # cuánto recogen de más las anclas de los extremos
MIN_MARKS = 200
MIN_ANCHORS = 3

# El supuesto del ajuste: la mediana de los competidores es el percentil 95 de quien entrena,
# y el percentil 95 de los competidores, el 99,7.
Z_COMPETITOR_MEDIAN = statistics.NormalDist().inv_cdf(0.95)
Z_COMPETITOR_P95 = statistics.NormalDist().inv_cdf(0.997)

# Quien entrena trabaja mucho menos la sentadilla y el peso muerto que un competidor de
# powerlifting, así que sus medianas se rebajan. Es una estimación, no un dato medido.
GYM_SCALE = {"SQUAT": 0.84, "BENCH": 1.0, "DEADLIFT": 0.85}


def number(text):
    try:
        value = float(text)
    except ValueError:
        return None
    return value if math.isfinite(value) else None


def best_marks(archive, name):
    """La mejor marca de cada (nombre, sexo, levantamiento), con el peso y la edad de ese día."""
    best = {}
    with archive.open(name) as raw:
        for row in csv.DictReader(io.TextIOWrapper(raw, "utf-8", newline="")):
            if row["Equipment"] != "Raw" or row["Tested"] != "Yes":
                continue
            if row["Sex"] not in SEXES or row["Place"] == "DD":
                continue
            body = number(row["BodyweightKg"])
            age = number(row["Age"])
            if body is None or body <= 0 or age is None or age <= 0:
                continue
            for lift, column in LIFTS.items():
                kg = number(row[column])
                if kg is None or kg <= 0:
                    continue
                key = (row["Name"], row["Sex"], lift)
                if key not in best or kg > best[key][0]:
                    best[key] = (kg, body, int(age))
    return best


def anchor_ranges(anchors):
    """Intervalo [desde, hasta) de peso corporal que recoge cada ancla."""
    middles = [(a + b) / 2 for a, b in zip(anchors, anchors[1:])]
    lows = [anchors[0] - EDGE_MARGIN_KG] + middles
    highs = middles + [anchors[-1] + EDGE_MARGIN_KG]
    return list(zip(lows, highs))


def quantile(ordered, p):
    """Cuantil con interpolación lineal sobre una lista ya ordenada."""
    position = p * (len(ordered) - 1)
    below = int(position)
    above = min(below + 1, len(ordered) - 1)
    return ordered[below] + (ordered[above] - ordered[below]) * (position - below)


def fit(marks, anchors, scale):
    """Filas [peso, mediana, sigma] de quien entrena para las anclas con datos suficientes."""
    rows = []
    for anchor, (low, high) in zip(anchors, anchor_ranges(anchors)):
        lifted = sorted(kg for kg, body in marks if low <= body < high)
        if len(lifted) < MIN_MARKS:
            continue
        m = quantile(lifted, 0.5)
        q = quantile(lifted, 0.95)
        sigma = math.log(q / m) / (Z_COMPETITOR_P95 - Z_COMPETITOR_MEDIAN)
        median = scale * m / math.exp(Z_COMPETITOR_MEDIAN * sigma)
        rows.append([anchor, median, sigma])
    return rows


def monotonic(rows):
    """La mediana no baja al subir el ancla de peso (máximo acumulado)."""
    highest = 0.0
    result = []
    for anchor, median, sigma in rows:
        highest = max(highest, median)
        result.append([anchor, round(highest, 1), round(sigma, 4)])
    return result


def build(best):
    bands = [{"maxAge": max_age, "M": {}, "F": {}} for max_age in AGE_BANDS]
    for sex in SEXES:
        for lift in LIFTS:
            by_band = [[] for _ in AGE_BANDS]
            for (_, mark_sex, mark_lift), (kg, body, age) in best.items():
                if mark_sex == sex and mark_lift == lift:
                    index = next(i for i, max_age in enumerate(AGE_BANDS) if age <= max_age)
                    by_band[index].append((kg, body))
            tables = [fit(marks, ANCHORS[sex], GYM_SCALE[lift]) for marks in by_band]
            if len(tables[1]) < MIN_ANCHORS:
                sys.exit(f"Sin datos suficientes en 24-39 para {sex} {lift}")
            for index, neighbour in FILL_ORDER:
                if len(tables[index]) < MIN_ANCHORS:
                    print(f"{sex} {lift}: el tramo hasta {AGE_BANDS[index]} copia al de hasta {AGE_BANDS[neighbour]}")
                    tables[index] = tables[neighbour]
            for band, marks, table in zip(bands, by_band, tables):
                band[sex][lift] = monotonic(table)
                print(f"{sex} {lift} hasta {band['maxAge']}: {len(marks)} marcas, {len(table)} anclas")
    return bands


def main(zip_path, output_path):
    with zipfile.ZipFile(zip_path) as archive:
        entry = next(i for i in archive.infolist() if i.filename.endswith(".csv"))
        date = "{:04d}-{:02d}-{:02d}".format(*entry.date_time[:3])
        best = best_marks(archive, entry.filename)
    table = {"source": f"OpenPowerlifting (openipf, {date})", "ageBands": build(best)}
    with open(output_path, "w", encoding="utf-8", newline="\n") as out:
        json.dump(table, out, separators=(",", ":"))
        out.write("\n")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
