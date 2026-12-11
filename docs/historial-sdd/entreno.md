# SDD ledger — plan: docs/superpowers/plans/2026-12-11-entreno.md
Spec: docs/superpowers/specs/2026-12-11-entreno-design.md
Workspace: rama feat/entreno en el checkout principal. Ruling: no se usa worktree aparte — la rama ya aísla de main y el SDK/local.properties están aquí — coste si está mal: ninguno.
Pre-flight:
- T2→T3/T4/T5 (Exercise, Measure, LoadType): coinciden
- T3→T5/T6/T7 (Routine, repScheme, estimateMinutes(day,catalog), UserProfile): coinciden
- T4→T5 (Performance, suggest, Effort renombrado LOW_RESERVE_NONE/SOME/PLENTY): coinciden
- T5→T8/T9/T10 (SessionDetail, TrainingRepository): coinciden
- T1→T6-T9 (rutas de AppNav): solo añaden
Task 1: EN CURSO (BASE 9847925, sin commit). Pruebas nuevas vistas en rojo; código de barra, StudiesScreen, SoonScreen, TrainScreen, Bars y AppNav ya escrito. Falta: ver testDebugUnitTest en verde, arreglar el fallo de installDebug en el emulador (causa sin mirar), comprobar en pantalla, commit y task-done.
Task 1: complete (commits 9847925..ea4ad70, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 2: complete (commits ea4ad70..716113b, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 3: Ruling: el algoritmo del plan daba rutinas malas (sin sentadilla ni peso muerto, ejercicios repetidos, sin brazos). Se mantiene (bloques por turnos, límites, determinismo) y se cambia la puntuación: solo cuentan los grupos del día; pesa más lo atrasado; penaliza repetidos en la semana, parecidos en el día y sin carga en gimnasio; campo nuevo `staple` en 28 ejercicios básicos; peso de prioridad 3,5. Pruebas de calidad añadidas — coste si está mal: rutinas mejorables, ajustable en Generator.kt.
Task 3: Ruling: puede quedar algún día sin ejercicios (peso corporal con muchas molestias); nextDayIndex (T5) los salta y la vista previa lo dice — coste: ninguno.
Task 3: complete (commits 716113b..8f8e328, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 4: Nota: pruebas y código escritos en la misma tanda; no se vio el rojo (habría sido error de compilación).
Task 4: Ruling: en ejercicios con ayuda el peso de trabajo es el MENOR (la serie más dura), no el mayor — coste: ninguno.
Task 4: Ruling: la primera vez con peso corporal se propone 0 kg y un texto sin «elige un peso» — coste: ninguno.
Task 4: complete (commits 8f8e328..4394ab6, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 5: Ruling: al cambiar un ejercicio con series ya hechas, esas series se quedan con el ejercicio original y el nuevo se añade detrás (el plan decía solo recalcular las no hechas y habría atribuido series al ejercicio equivocado) — coste: ninguno.
Task 5: Ruling: al terminar un entreno se borran las series no marcadas y los ejercicios sin ninguna — coste: no se ve en el historial lo que quedó sin hacer.
Task 5: pruebas instrumentadas 25/25 en el emulador.
Task 5: complete (commits 4394ab6..60ca68b, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 6: Ruling: la vista previa es el último paso de la pantalla del cuestionario (comparte ViewModel), no una ruta `preview` aparte — coste: ninguno visible.
Task 6: comprobado en el emulador: rutina de principio a fin, giro a mitad sin perder respuestas, aviso al sustituir.
Task 6: complete (commits 60ca68b..1f6f361, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 7: Ruling: el selector de ejercicios es una vista dentro de la pantalla del día (no una ruta), para reutilizarlo en el entreno — coste: ninguno.
Task 7: Ruling: la pantalla del día tiene «Empezar este día» para entrenar un día distinto del sugerido — coste: un botón de más.
Task 7: comprobado en el emulador: reordenar, series, quitar, cambiar, añadir, ficha, «Ver estudios», persistencia.
Task 7: complete (commits 1f6f361..b9788ca, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 8: Ruling: el resumen es una vista de la pantalla de entreno (no una ruta `summary`) — coste: ninguno.
Task 8: Ruling: la primera vez, el peso de la serie marcada se copia a las siguientes que no tengan peso — coste: hay que corregirlo si se quería otro.
Task 8: Ruling: si se acaba tecleando algo inválido, se recupera el valor anterior a la edición (si no, «999999» dejaba guardado «99») — coste: ninguno.
Task 8: Ruling: el buscador del selector va fijo arriba (el plan lo ponía bajo las alternativas y quedaba a dos pantallas) — coste: ninguno.
Task 8: arreglado de paso el margen inferior doble en las pantallas sin barra.
Task 8: comprobado en el emulador sin red: cierre forzado y «Continuar», números inválidos, plancha con giro, resumen, sugerencia al repetir, terminar sin series.
Task 8: complete (commits b9788ca..c4ecbf0, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 9: Ruling: quedarse sin series en un entreno terminado borra el ejercicio y, si no queda ninguno, el entreno — coste: ninguno.
Task 9: arreglado fallo de Task 6: «Cambiar mis respuestas» proponía el peso antiguo y habría pisado el último apuntado (prueba editingUsesTheLatestBodyWeight).
Task 9: instrumentadas 27/27; en el emulador: corregir serie, borrar sesión, apuntar peso.
Task 9: complete (commits c4ecbf0..5bd5326, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 10: pruebas de unidad e instrumentadas (31/31) en verde; en el emulador: exportar, borrar, rechazar un PDF, importar.
Task 10: complete (commits 5bd5326..0cc3e7c, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))
Task 11: actualización 1.0 → 2.0 en el emulador conserva el estudio guardado y Novedades; recorrido en oscuro con letra 1,3; docs escritos; 134 unidad y 31 instrumentadas en verde; assembleRelease correcto.
Task 11: complete (commits 0cc3e7c..745f6e8, tests: sh -c 'cd android && ./gradlew testDebugUnitTest --console=plain -q' → (no output))

## Revisión final (opus): 0 críticos, 3 importantes, 13 menores
Importante 1 (peso mal escrito): arreglado en 71752f7; mistypedWeight al pulsar «Terminar».
Importante 2 (zonas): arreglado en 71752f7. Ruling: remos, jalones y contractora siguen sin marcar el hombro, como opciones suaves — coste: alguien con molestia podría recibirlos; se avisa en la vista previa.
Importante 3 (recálculo): arreglado en 71752f7.
Ruling: el aviso de peso raro no cubre la corrección de entrenos ya terminados ni el caso de primera vez con todas las series iguales — coste: ese dato entraría en la sugerencia.
Menores aplazados: 1–13 del informe. «Declined to judge»: todos se dejan como dice la especificación.
139 unidad y 34 instrumentadas en verde; aviso comprobado en el emulador; assembleRelease correcto.
