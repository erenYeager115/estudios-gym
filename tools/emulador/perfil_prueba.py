# Genera una copia de seguridad de PRUEBA (formato 1 de la app) con perfil, rutina, ~10 semanas de entrenos
# con progresión y peso corporal semanal, para importarla en el EMULADOR desde Ajustes › Mis datos › Importar.
# Importar sustituye todos los datos: no usar en un móvil con datos reales.
# Uso: python -I tools/emulador/perfil_prueba.py salida.json
import json, random, sys
from datetime import date, datetime, timedelta, timezone

random.seed(7)
HOY = date(2026, 12, 18)
SEMANAS = 10

perfil = {
    "sex": "MALE", "age": 22, "heightCm": 178, "weightKg": 77.0, "goal": "MUSCLE", "targetWeightKg": 80.0,
    "level": "INTERMEDIATE", "daysPerWeek": 4, "minutesPerSession": 75, "gear": "FULL_GYM", "pullupBar": False,
    "priorities": ["CHEST", "BACK"], "pains": [], "compareAs": None,
}

# (id, series, repMin, repMax, descanso, peso inicial, incremento, calentamiento)
DIAS = [
    ("Torso A", [
        ("press-banca-barra", 4, 6, 10, 180, 65.0, 2.5, True),
        ("remo-barra", 4, 6, 10, 150, 55.0, 2.5, True),
        ("press-militar-barra", 3, 6, 10, 150, 40.0, 2.5, False),
        ("jalon-pecho", 3, 8, 12, 120, 50.0, 5.0, False),
        ("curl-barra", 3, 8, 12, 90, 27.5, 2.5, False),
        ("extension-polea-cuerda", 3, 10, 15, 75, 20.0, 2.5, False),
    ]),
    ("Pierna A", [
        ("sentadilla-barra", 4, 5, 8, 180, 85.0, 5.0, True),
        ("peso-muerto-rumano", 3, 6, 10, 150, 75.0, 5.0, False),
        ("prensa", 3, 10, 15, 120, 140.0, 10.0, False),
        ("curl-femoral-tumbado", 3, 10, 15, 90, 35.0, 5.0, False),
        ("gemelos-pie-maquina", 4, 10, 15, 75, 60.0, 5.0, False),
    ]),
    ("Torso B", [
        ("press-inclinado-mancuernas", 4, 8, 12, 150, 22.0, 2.0, False),
        ("jalon-pecho", 4, 8, 12, 120, 50.0, 5.0, False),
        ("elevaciones-laterales", 4, 12, 15, 60, 8.0, 2.0, False),
        ("remo-banco-inclinado", 3, 8, 12, 120, 20.0, 2.0, False),
        ("curl-barra", 3, 8, 12, 90, 27.5, 2.5, False),
        ("extension-polea-cuerda", 3, 10, 15, 75, 20.0, 2.5, False),
    ]),
    ("Pierna B", [
        ("peso-muerto", 3, 3, 6, 240, 120.0, 5.0, True),
        ("prensa", 3, 8, 12, 120, 150.0, 10.0, False),
        ("curl-femoral-tumbado", 3, 10, 15, 90, 35.0, 5.0, False),
        ("gemelos-pie-maquina", 4, 10, 15, 75, 60.0, 5.0, False),
    ]),
]
DIA_SEMANA = [0, 1, 3, 4]  # lunes, martes, jueves y viernes

rutina = {"days": [{"name": n, "exercises": [
    {"exerciseId": e[0], "sets": e[1], "repMin": e[2], "repMax": e[3], "restSeconds": e[4]} for e in ej]} for n, ej in DIAS]}

# Estado de la doble progresión por (día, ejercicio): peso y repeticiones de la primera serie.
estado = {}
for d, (_, ej) in enumerate(DIAS):
    for e in ej:
        estado[(d, e[0])] = [e[5], e[2]]

def iso(dt):
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

inicio = HOY - timedelta(days=HOY.weekday()) - timedelta(weeks=SEMANAS)
sesiones, pesos = [], []
peso_corporal = 75.5
for semana in range(SEMANAS + 1):  # incluye la semana actual hasta ayer
    lunes = inicio + timedelta(weeks=semana)
    descarga = semana == 6
    peso_corporal += random.uniform(0.0, 0.35)
    pesos.append({"at": iso(datetime(lunes.year, lunes.month, lunes.day, 8, 0, tzinfo=timezone.utc)), "kg": round(peso_corporal, 1)})
    for d, (nombre, ej) in enumerate(DIAS):
        dia = lunes + timedelta(days=DIA_SEMANA[d])
        if dia >= HOY or (semana == 3 and d == 3):  # un día saltado
            continue
        empieza = datetime(dia.year, dia.month, dia.day, 17, random.randint(0, 40), tzinfo=timezone.utc)
        ejercicios, minutos = [], 0
        for e in ej:
            eid, series, rmin, rmax, desc, _, inc, calent = e
            st = estado[(d, eid)]
            peso = round(st[0] * (0.85 if descarga else 1.0) / inc) * inc
            sets = []
            if calent:
                sets.append({"weightKg": round(peso * 0.5 / inc) * inc, "reps": 8, "warmup": True})
                sets.append({"weightKg": round(peso * 0.75 / inc) * inc, "reps": 4, "warmup": True})
            for s in range(series):
                reps = max(rmin - 1, st[1] - (1 if s >= 2 and random.random() < 0.6 else 0) - (1 if s == series - 1 and random.random() < 0.3 else 0))
                sets.append({"weightKg": float(peso), "reps": int(reps), "warmup": False})
            if not descarga:
                if st[1] >= rmax:
                    st[0] += inc; st[1] = rmin
                elif random.random() < 0.9:
                    st[1] += 1
            effort = random.choice(["SOME", "SOME", "LOW_RESERVE_NONE", "PLENTY"]) if not descarga else "PLENTY"
            ejercicios.append({"exerciseId": eid, "measure": "REPS", "repMin": rmin, "repMax": rmax, "plannedSets": series,
                               "restSeconds": desc, "effort": effort, "skipped": False, "sets": sets})
            minutos += len(sets) * (desc + 45) // 60
        termina = empieza + timedelta(minutes=minutos)
        sesiones.append({"startedAt": iso(empieza), "endedAt": iso(termina), "dayIndex": d, "dayName": nombre,
                         "bodyWeightKg": round(peso_corporal, 1), "exercises": ejercicios})

perfil["weightKg"] = round(peso_corporal * 2) / 2
copia = {"app": "estudios-gym", "format": 1, "exportedAt": iso(datetime.now(timezone.utc)), "profile": perfil,
         "routine": rutina, "sessions": sesiones, "bodyWeights": pesos, "increments": {}, "savedStudies": []}
with open(sys.argv[1], "w", encoding="utf-8") as f:
    json.dump(copia, f, ensure_ascii=False, indent=1)
print(f"{len(sesiones)} entrenos, {len(pesos)} pesos, último peso {peso_corporal:.1f} kg")
