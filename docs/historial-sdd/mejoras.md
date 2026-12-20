# SDD ledger — plan: docs/superpowers/plans/2026-12-20-mejoras.md
Spec: docs/superpowers/specs/2026-12-20-mejoras-design.md (hecho por delegación del usuario mientras dormía: «busca errores, busca mejoras o incrementa cosas como las opciones de personalización»). Rama feat/mejoras (desde feat/entreno2 2f2d6c0 + historial).
Ruling: el diseño no lleva aprobación previa porque el usuario lo delegó; todo va en una rama aparte y en commits por bloque para que pueda quitar lo que no quiera — coste si mal: rehacer o revertir bloques.
Ruling: T1–T4 en orden (T2 y T3 tocan la copia de seguridad: T3 hace el formato 4 incluyendo los ajustes de T2) — coste si mal: ninguno.
Ruling: modelos sonnet para implementar y revisar; opus para la revisión final — regla del proyecto.

## Tareas
Task 1: implementada (d885311, 519a4d6, 5f8e3b1; BASE 88b69e8). 876 unitarias. Textos de percentil y cambiar la tabla ya estaban hechos. Perfiles existentes se sellan con el día de la primera lectura (edad hasta un año por detrás); edad por años completos desde la respuesta.
Task 1: complete (88b69e8..5f8e3b1, review clean)
Minor (T1): escritura de sellado de edad dentro de profile.onEach sin try/catch (un fallo de disco rompería la colección del perfil) → la T2 lo envuelve; currentAge sin tope a 90 al puntuar; orden de imports.
Task 2: implementada (4c09620 try/catch del sellado de edad; 98524cb ajustes de entreno). 903 unitarias; comprobado en emulador. Ajustes aún no en la copia (T3). Decisión dudosa: descanso por defecto 120 s significa «según el objetivo» (solo otro valor sustituye). Redondeo a discos sin contar la barra.
Task 2: revisión: 1 importante (descanso 120 s no elegible tal cual). Ronda de arreglos 1/5 en curso: restFollowsGoal explícito, redondeo nunca a ≤ 0, sonido con USAGE_NOTIFICATION, botón manual «Empezar descanso» si el automático está apagado, prueba del catch de la edad.
Minor (T2, para T4): el redondeo a discos no cuenta el peso de la barra (barras de 15 kg con disco de 1 kg o EZ) → redondear (peso − barra) cuando la T4 introduzca la barra. Cambiar cualquier ajuste recalcula el detalle de la sesión (con caché, trabajo menor). Lectura de preferencias en el arranque.
Task 2: fix round 1/5 implementada (b5a3c4d): restFollowsGoal con interruptor, redondeo que nunca baja de un paso, sonido USAGE_NOTIFICATION, «Empezar descanso» manual, prueba de ignoringFailures. 908 unitarias.
Ruling: re-revisión acotada hecha por el controlador con el informe (cambios dirigidos con pruebas) — coste si mal: algo se ve en la revisión final.
Task 2: complete (5f8e3b1..b5a3c4d)
Task 3: implementada (9172bca, BASE b5a3c4d). 923 unitarias; MigrationTest 8/8 (4→5 y 1→5), TrainingRepositoryTest 51/51 en emulador; perfil reimportado. Copia formato 4 con notas y ajustes. Arregló que restFollowsGoal no se guardaba (fallo de la T2). upgraded() convierte rutinas solo si formato ≤ 2. Notas editables también desde el historial.
Task 3: complete (b5a3c4d..9172bca, review clean)
Minor (T3, se pasan a la T4): la nota de un ejercicio sin series se borra al terminar (pérdida de texto del usuario sin aviso) → conservar la nota pasándola a la nota del entreno («Press banca: …»); el texto de «Importar copia» no menciona que también sustituye los ajustes de entreno. Otros: import(Backup) no limpia notas (solo decodeBackup, camino único); nota que se queda al cambiar de ejercicio sin series; take(500) puede partir un emoji en el contador.
Task 4: implementada (9b40d32, 6bfb6dd, a4c6794, 951caab; BASE 9172bca). 981 unitarias; comprobado en emulador. Algoritmo voraz de discos (con juegos raros puede no encontrar combinación exacta); el disco más pequeño marcado en la calculadora cambia el redondeo de sugerencias; récords sin retirados ni asistidos.
Task 4: revisión: 1 importante (algoritmo voraz de discos da «no se puede» con juegos plausibles: {20,15,10} y 45 kg por lado). Ronda de arreglos 1/5 en curso: búsqueda exacta en unidades de 0,25 kg, Porcentajes solo con ejercicios de barra, una sola fuente del disco más pequeño, sin fragmentos de nota de menos de ~20 caracteres.
Minor (T4): el 1RM de Récords se redondea a 0,5 (Progreso no); falta prueba de copia con barKg/availablePlates (cubierta por la serialización).
Task 4: fix round 1/5 implementada (be5901a): búsqueda exacta de discos (unidades de 0,25 kg, menos discos, desempate por menos tipos), Porcentajes solo con barra, una sola fuente del disco mínimo (availablePlates; se deriva de smallestPlateKg en ajustes viejos), sin fragmentos de nota < 20 caracteres. 989 unitarias; comprobado en emulador (110 kg con {20,15,10} → 3 × 15).
Ruling: re-revisión acotada hecha por el controlador con el informe y la captura — coste si mal: algo se ve en la revisión final.
Task 4: complete (9172bca..be5901a)
Task 5: implementada (9308156). 989 unitarias, 92 instrumentadas en emulador; actualización 2.4→2.5 con el perfil de prueba conserva todo; copia formato 4 de ida y vuelta con notas. APK release 79 300 859 B (+98 304 B). ESTADO.md con los commits para revertir cada bloque y el aviso de la DB 5.
Task 5: complete (9308156)
- Interrupción: límite de uso durante la revisión final; reanudada con SendMessage.
Revisión final (opus, efd0889..9308156; final-review.md): «con arreglos»; 0 críticos, 2 importantes (I1 bloques no revertibles por separado como dice ESTADO.md: el arreglo de restFollowsGoal va en el commit de C, D toca Notes.kt de C, 4c09620 es de A; I2 disco mínimo mostrado distinto del real y saltos de 10 kg sin aviso con disco mínimo ≥ 5), 9 menores. Datos seguros.
Ruling (final): tanda única: I1 → ESTADO.md con instrucciones exactas de reversión y dependencias entre bloques (sin reescribir la historia); I2 → Ajustes y Porcentajes muestran el disco mínimo real de availablePlates y avisan cuando el paso de redondeo es grande (≥ 10 kg entre cargas); más los menores baratos del informe — coste si mal: ninguno relevante.
Tanda de arreglos final: 9d6d757 (ESTADO.md con commits exactos por bloque, dependencias y pasos para quitar cada uno; disco mínimo real en Ajustes y Porcentajes con aviso de pasos ≥ 10 kg; menores M2 parcial, M3, M6). 991 unitarias.
Ruling: re-revisión acotada hecha por el controlador comprobando ESTADO.md 4d contra git log — coste si mal: ninguno apreciable.
Mejoras: COMPLETAS a nivel técnico (rama feat/mejoras, 9d6d757, v2.5).
