# SDD ledger — plan: docs/superpowers/plans/2026-12-11-progreso.md
Spec: docs/superpowers/specs/2026-12-11-progreso-design.md. Rama feat/progreso (desde feat/entreno, 71752f7).
Ruling: no se usa worktree aparte — la rama aísla y SDK/local.properties están aquí — coste: ninguno.
Ruling: no se espera a que el usuario lea el plan — aprobó el diseño sabiendo que se planificaba y construía a continuación — coste: rehacer lo que no le encaje.
Ruling: fable no disponible (pide créditos); implementadores y revisores en sonnet, revisión final en opus — coste: revisión final algo menos fina.

## Pre-flight
| Par/tarea | Produce vs consume | Hallazgo |
|---|---|---|
| 1→2 | Standards.percentile/weightAt, Lift | coincide |
| 2→3 | LoggedExercise, RANKED_EXERCISES | T3 repetiría el 1RM de peso corporal. Ruling: T2 expone bodyweightOneRm(bodyKg, set) y T3 lo usa |
| 2→4 | Rating, rankUps | la barra de avance necesita el inicio del escalón. Ruling: T2 expone stepStart(percentile) |
| 3→4 | TrainingLog, tableSex, setCompareAs | coincide |
| 4→5 | ProgressState, ProgressScreen | sin elección de tabla rating es null. Ruling: la pestaña Cuerpo dice que se elige en Rango |
| 4→6 | ProgressScreen, TrainingLog | coincide |
| 5→6 | asset de licencia | misma ruta |
| T1 | pruebas vs código | coherente; control de cordura comprobado en el reconocimiento (83 kg) |
| T2 | pruebas vs valores | coherente (divisiones y umbrales revisados) |
| T3 | pruebas vs reglas | coherente |
| T4 | ficheros vs cambios | coherente |
| T5 | 11 grupos presentes en las dos figuras | coherente |
| T6 | pruebas vs AxisRange | coherente |

Task 1: complete (commits 2fc413c..ce7e3b7, review clean)
Ruling: los umbrales distintos de la mediana pueden bajar algo al subir el peso corporal (datos reales; hasta ~3 kg entre p40 y p92) — el diseño solo exige la mediana — coste: a alguien más pesado se le pide a veces un poco menos.
Ruling: la banda «hasta 23» incluye juveniles, como dice el diseño — coste: rango generoso para jóvenes muy ligeros.
Minor (T1): faltan pruebas de bordes de edad e interpolación entre anclas.
Minor (T1): URL de descarga del README sin comprobar → se corrige junto a Task 2.
Task 2: complete (commits ce7e3b7..9d3b7a2, review clean)
Ruling: «levantar lo que falta sube» vale con el mismo peso corporal; la marca es el mayor 1RM, puntuado con el peso de aquel día — como dice el diseño — coste: engordar puede no subir el rango aunque suba el peso levantado.
Minor (T2): la prueba de «faltan kilos» solo usa ratio 1.0; empate de marca el mismo día se resuelve por orden.
Nota para T4: rate lanza con Sex.UNSPECIFIED; missingKg es 1RM estimado (por mancuerna; peso total en dominadas/fondos).
Task 3: complete (commits 9d3b7a2..e60a5b5, review clean)
Minor (T3): la primera semana de un periodo puede salir incompleta → se encarga a Task 6.
Minor (T3): trainingLog se recarga con cada serie mientras se observe → Task 4 solo lo observa con la pantalla visible.
Task 4: complete (commits e60a5b5..99d2bcf, review clean)
Minor (T4): finish() puntúa antes de guardar (atrás en esa ventana cancela el guardado); guardar primero y calcular «antes» excluyendo la sesión.
Minor (T4): «unas 1 de cada 10» (percentil 10–19,9) y Élite dice «unas 9 de cada 10».
Minor (T4): Entreno espera al cálculo del rango y un fallo en rate lo rompería.
Minor (T4): quien elige tabla no puede cambiarla después.
Minor (T4): sin prueba del camino de terminar.
Task 5: complete (commits 99d2bcf..ff58673, review clean)
Minor (T5): la hoja de un músculo lista ejercicios con principal sin volumen (aunque diga 0 series).
Minor (T5): Fuerza/Trabajo y Hombre/Mujer se reinician al cambiar de pestaña.
Minor (T5): las rutas de la figura se preparan en el hilo de la interfaz.
Minor (T5): grises de «Sin datos», Hierro y Plata muy parecidos.
Task 6: complete (commits ff58673..5fbf61e, review clean)
Minor (T6): «Faltan N entrenos» aunque haya historial fuera del periodo; ejercicio retirado observa el historial sin usarlo; la descripción accesible de las barras no dice «semana del»; sin selector si el ejercicio nunca se ha hecho.
Minor (T6, previo): la ficha de ejercicios de peso corporal muestra «Tus marcas» vacío.

## Revisión final (opus): 0 críticos, 3 importantes, 5 menores; lista para fusionar con arreglos
Se arregla ahora (una sola tanda): guardar antes de puntuar al terminar; poder cambiar de tabla; frases «de cada 10/100»; tarjeta de Entreno (catch y textos cuando falta perfil o tabla).
Ruling: la dureza de sentadilla y peso muerto no se cambia sin el usuario — es el modelo del diseño aprobado — coste: hasta que decida, las piernas salen bajas para casi todos.
Ruling: se dejan para la ronda final: ejercicios retirados en «Por ejercicio», edad que no avanza sola, y el resto de menores marcados «pueden esperar».
Ruling: «Declined to judge» de la revisión final: todos se dejan como están (diseño o ronda estética).
Tanda de arreglos final: commit 2b29e66, re-revisión limpia (215 unidad, 39 instrumentadas, debug y release correctos).
Minor (final): atrás justo durante el guardado aún puede dejar el entreno abierto (withContext(NonCancellable)); si falla el cálculo la tarjeta dice «sin clasificar»; sin prueba del fallo en finish().
