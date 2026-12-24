# Estado del proyecto y cómo continuarlo

Escrito el 2026-12-11 y puesto al día el 2026-12-22 para que otro Claude (otra cuenta, otra sesión) pueda seguir sin perder nada. Si algo de aquí no coincide con `git log` o con los archivos, manda el repositorio.

## 1. Qué se quiere (palabras del usuario, resumidas)

Convertir la app «Estudios Gym» en una **app de gimnasio completa**:

1. Cuestionario cerrado (sin texto libre) que configura una **rutina** (experiencia, objetivo, días, tiempo, peso objetivo, peso, músculos a desarrollar…). → hecho (fase 1).
2. **Anatomía:** cuerpo humano sin piel, solo músculos, que **gira** (frente y espalda), con **todos los músculos tocables** y sus **inserciones**. Al tocar uno: pantalla con el músculo solo, **animación** de qué hace (p. ej. las dos funciones del dorsal), músculos con los que interactúa, y ejercicios recomendados. → **fase 3, en construcción**.
3. **Gestión de la rutina y registro** de pesos/repeticiones, **gráficas**, un sistema de **rangos tipo League of Legends** según lo rara que es tu marca en el mundo, y **mapa del cuerpo por músculos con colores**. → hecho (fases 1 y 2).
4. **Análisis de la técnica por vídeo** (el usuario sube un vídeo, la app evalúa y da consejos), como otras apps. → **fase 4, hecha a nivel técnico** (ver más abajo).
5. Sección **Social**: solo reservada, sin desarrollar.
6. El usuario acepta sugerencias; quiere que se le pida opinión.

Decisiones del usuario: se **publicará en Google Play**; **gratis y sin costes de funcionamiento** (todo en el móvil); la app **sugiere pesos y repeticiones**; **catálogo de ejercicios propio**; incluye **ejercicios por tiempo**; los cambios estéticos al final.

La app tiene la barra inferior: **Entreno · Anatomía · Técnica · Estudios · Social**. «Estudios» es la antigua app de estudios científicos. «Social» muestra «Próximamente»; «Técnica» ya funciona en `feat/tecnica`.

## 2. Fases y estado

| Fase | Contenido | Estado | Rama |
|---|---|---|---|
| 1 | Barra inferior, catálogo, cuestionario, rutina, registro del entreno | Hecha y revisada (v2.0) | `feat/entreno` |
| 2 | Rangos, mapa del cuerpo, gráficas, v2.1 | Hecha y revisada | `feat/progreso` (sale de `feat/entreno`) |
| 3 | Anatomía 3D (cuerpo, fichas, animaciones), v2.2 | **Hecha a nivel técnico** (12 tareas, revisión final con opus y tanda de arreglos; versión 2.2). Falta la revisión del usuario | `feat/anatomia` (sale de `feat/progreso`) |
| 4 | Análisis de técnica por vídeo en el móvil, v2.3 | **Hecha a nivel técnico** (13 tareas, revisión final con opus y tanda de arreglos; reglas versión 5). Falta la prueba y las decisiones del usuario | `feat/tecnica` (sale de `feat/anatomia`) |
| 5 | **Revisión del usuario, bloque 1: entreno** (rutinas editables por id, entreno libre, cronómetro con pausa, burbuja flotante y notificación, resumen con comparación, estadísticas por semana/mes/trimestre), v2.4 | **Hecha a nivel técnico** (11 tareas en `feat/entreno2`, versión 2.4, versionCode 6, Room 4). Falta la prueba del usuario en su móvil | `feat/entreno2` (sale de `feat/tecnica`) |
| 5b | Revisión, bloques 2 y 3: **biblioteca de ejercicios** y **Anatomía** | Base común **hecha** (v2.6, §4e y §4f; el usuario ve bien el aspecto). Biblioteca en marcha: ficha, buscador y nota hechos; las 145 animaciones terminadas y revisadas (2026-12-24); faltan la piel, el botón y el cierre de la v2.7. Después, el resto de Anatomía (v2.8) | `feat/cuerpo` → `feat/biblioteca` |
| Final | Cambios estéticos del usuario, detalles menores aplazados, preparar Google Play (firma, política de privacidad, ficha, capturas), comprobar actualizar de 2.0 a 2.1/2.2 sin perder datos | Pendiente | — |

**Ramas (a 2026-12-22):** `feat/tecnica` = ver `git log` (sale de `feat/anatomia`). `main` = 1f87845 (igual que `origin/main`); `feat/entreno` = 71752f7; `feat/progreso` = 42838f6; `feat/anatomia` = ver `git log` (las 12 tareas guardadas). **Ninguna rama está fusionada ni subida; no lo hagas sin preguntar** (usa la habilidad `superpowers:finishing-a-development-branch` cuando toque). Después vienen, encadenadas, `feat/entreno2` → `feat/mejoras` → `feat/cuerpo`.

## 3. Dónde está cada cosa

- **Diseños:** `docs/superpowers/specs/` — `2026-12-11-entreno-design.md` (fase 1), `…-progreso-design.md` (fase 2), `…-anatomia-design.md` (fase 3), `2026-12-18-tecnica-design.md`, `2026-12-19-entreno2-design.md`, `2026-12-20-mejoras-design.md`, `2026-12-20-cuerpo-design.md`. La petición del usuario para la revisión 1: `docs/revision-1-peticion.md`.
- **Planes:** `docs/superpowers/plans/` — uno por fase. El de la fase 3 es `2026-12-11-anatomia.md` (12 tareas, con formato del archivo binario, restricciones y «Review Focus»).
- **Historial de decisiones:** `docs/historial-sdd/{entreno,progreso,anatomia,tecnica,cuerpo}.md`: cada línea `Ruling:` es una decisión tomada por Claude por su cuenta (con su coste si estaba mal) y cada `Minor` es un detalle aplazado. El de `anatomia.md` es una **copia**; la viva está en `.superpowers/sdd/2026-12-11-anatomia/progress.md` (no versionada, puede perderse). Si trabajas en la fase 3, mantén ambas al día o vuelve a copiarla.
- **Catálogo de ejercicios:** `docs/catalogo-ejercicios.md` y `android/app/src/main/assets/exercises.json`.
- **Herramientas de datos:** `tools/rangos/` (tabla de fuerza desde OpenPowerlifting), `tools/cuerpo/` (figura plana del cuerpo), `tools/anatomia/` (modelo 3D desde BodyParts3D; `cuerpo.py` genera el `anatomy.bin` v2, `test_cuerpo.py` lo prueba y `visor.html` lo enseña en el navegador), `tools/emulador/ui.py` (manejar el emulador).
- **Código de la app:** `android/app/src/main/java/com/estudiosgym/app/` — `domain/` (lógica pura: `training`, `progress`, `anatomy`), `data/`, `ui/`. Navegación en `ui/AppNav.kt`; cableado manual en `App.kt` (sin librería de inyección).
- **Informes de cada tarea de la fase 3** (briefs, informes, diffs de revisión): `.superpowers/sdd/2026-12-11-anatomia/` (no versionado).

## 4. Fase 3 (anatomía 3D): lo que hay que saber

Lee el diseño y el plan. Resumen de decisiones: cuerpo 3D real con **dibujador propio de OpenGL ES 3.0** (sin librerías); modelo **BodyParts3D** (licencia CC BY 4.0: la atribución «BodyParts3D, © The Database Center for Life Science licensed under CC Attribution 4.0 International» más «Modificado: mallas simplificadas y suavizadas, un cuerpo base generado y dos músculos (dorsal ancho y recto abdominal) añadidos por el autor de la app» debe verse en Ajustes › Fuentes y licencias y en la pantalla de Anatomía); el modelo es de un hombre; **faltan en BodyParts3D el dorsal ancho y el recto abdominal**, así que los **genera** `tools/anatomia/faltantes.py` (aproximados, etiquetados «forma aproximada»); animaciones esquemáticas (esqueleto articulado y músculo deformado entre origen e inserción); presupuesto: `anatomy.bin` ≤ 12 MB (hoy 3,9 MB, formato v2), ≤ 350 000 triángulos a la vez (hoy 342 865 en la capa superficial), cada pieza ≤ 65 535 vértices; APK de release crece < 15 MB sobre la v2.1 (14 173 520 bytes).

**Hecho:** T1–T11 (modelo, cuerpo 3D que se gira y se toca, pantalla Anatomía, textos de los 27 músculos, orígenes e inserciones, ficha, esqueleto articulado, deformación y «Qué hace» con animaciones). La fuga de memoria nativa de las vistas 3D (~3,8 MB por vista que salía) se arregló el 2026-12-18 con `CleanupContextFactory` (ver el final de `docs/historial-sdd/anatomia.md`).
T12 (versión 2.2, `AnatomyNavigationTest`, APK de release 17 170 532 B, +3,0 MB) hecha el 2026-12-18.
**Revisión final** (opus) y tanda de arreglos hechas el 2026-12-18 (informe en `.superpowers/sdd/2026-12-11-anatomia/final-review.md`, no versionado; resumen en el historial). 430 pruebas; APK de release 17 170 580 B.
**Siguiente:** la **gran revisión del usuario** de todo lo pendiente de gusto: textos de `anatomy_es.json`; estética; nota «Modificado…» con el paréntesis (dorsal ancho y recto abdominal) frente al texto del diseño; atenuar o no el resto del cuerpo al elegir un músculo (el diseño decía atenuar, la tarea 5 no lo hizo); etiquetas de capa en horizontal; zonas de varios huesos que se pintan en uno solo. Después, decidir con él la fusión de `feat/entreno` → `feat/progreso` → `feat/anatomia` en `main` (no subir ni fusionar sin preguntar) y pasar a la fase 4.
**Limitaciones aceptadas por ahora (2026-12-18):** cinco movimientos animados con menos del 60 % del recorrido real (flexión y abducción de hombro, flexión de rodilla, flexión de tronco, aducción horizontal); en «Qué hace» cada tarjeta lleva su propio 3D (máx. 2 vivos).

**Cómo ejecutar una tarea (patrón usado hasta ahora):**
1. `bash <skill>/scripts/task-brief <plan> N` crea `.superpowers/sdd/…/task-N-brief.md`; el contexto común está en `context.md` de esa carpeta (extraído del plan: restricciones globales y formato binario).
2. Subagente implementador (`sonnet`; `opus` para la geometría difícil) con el brief, el contexto, las reglas de seguridad de arriba y el archivo de informe `task-N-report.md`.
3. `bash <skill>/scripts/review-package <plan> BASE HEAD` y un revisor (`sonnet`) con brief, informe y diff. Si hay hallazgos críticos o importantes: ronda de arreglos con el mismo implementador (máx. 5 rondas) y una re-revisión acotada. Los menores se anotan en el historial.
4. Línea `Task N: complete (commits a..b, …)` en el historial.
`<skill>` es `~/.claude/plugins/cache/claude-plugins-official/superpowers/<versión>/skills/subagent-driven-development`. Si esa extensión no está, haz lo mismo a mano.

## 4b. Fase 4 (técnica por vídeo): lo que hay que saber

- **Historial de decisiones:** `docs/historial-sdd/tecnica.md` (copia del registro vivo `.superpowers/sdd/2026-12-18-tecnica/progress.md`). Revisión final y arreglos hechos el 2026-12-18; con más de la mitad de las repeticiones sin ver no hay nota («sin nota»); si no se sabe hacia dónde mira la persona, las reglas que dependen del sentido no se evalúan; en vista de tres cuartos no se dan aciertos.
- **Para el usuario:** probar en su móvil (fluidez y tiempo del análisis, vídeo vertical y HDR de su cámara) y, sobre todo, **grabarse de lado** haciendo bien y mal (a propósito, con poco peso) los ejercicios: los 11 vídeos de prueba no tenían ninguno lateral con fallos, así que la sensibilidad a fallos reales está sin comprobar.

- **Rama** `feat/tecnica` (sale de `feat/anatomia`), versión **2.3** (versionCode 5). Diseño y plan en `docs/superpowers/specs/` y `plans/` (`2026-12-18-tecnica`); informes de cada tarea en `.superpowers/sdd/2026-12-18-tecnica/` (no versionado).
- Todo ocurre en el móvil: el usuario elige un vídeo (hasta 90 s), la app extrae los puntos del cuerpo con MediaPipe Pose Landmarker (modelo heavy como asset), aplica reglas por ejercicio (10 ejercicios) y muestra la revisión con el vídeo, el esqueleto, marcas de aciertos y fallos y una nota. Análisis guardados en Room (migración 2 → 3 sin perder datos) y vídeos en la carpeta de la app.
- **Privacidad:** MediaPipe tasks-core 1.2.3 trae un cliente de estadísticas de uso hacia Google (datatransport, `firebaselogging.googleapis.com`). Está **neutralizado por el manifiesto** (`tools:node="remove"` de `TransportBackendDiscovery`; sin backend «cct», los eventos se descartan en el móvil) y lo vigila `NoTelemetryTest`. Medido en el emulador: 0 bytes de red del UID de la app al analizar y repasar un vídeo. Media3 y tasks-vision no tienen telemetría. Si se actualiza MediaPipe, repetir la comprobación.
- **APK de release 79 053 983 B** (+61,9 MB sobre la 2.2: modelo heavy 30,7 MB y bibliotecas nativas de arm64 y armeabi-v7a; solo arm64 ahorraría ~11 MB). Análisis de un vídeo de 14 s en el emulador: ~32 s.
- **Qué debe probar el usuario en su móvil:** grabar de lado, a la altura de la cadera, una serie de cada ejercicio y ver si las marcas y la nota le parecen razonables; vídeos desde la galería, girados y en horizontal; la velocidad del análisis en su móvil; que «Ajustes › Borrar análisis de técnica» y borrar uno solo funcionan; actualizar desde la 2.2 conservando sus entrenos.
- **Limitación de la calibración:** los 11 vídeos de prueba (Wikimedia Commons, solo uso interno, no versionados; en el repo solo van los puntos) no incluyen ninguno de lado con fallos evidentes, así que la **sensibilidad a fallos reales no está comprobada**. Lo ideal es que el usuario grabe sus propios vídeos (con y sin fallos) para ajustar umbrales. Las reglas son conservadoras: en vista oblicua no se dan aciertos y la nota sale «poco fiable».

## 4c. Revisión del usuario, bloque 1 (entreno) — rama `feat/entreno2`, v2.4

- Diseño `docs/superpowers/specs/2026-12-19-entreno2-design.md`, plan `docs/superpowers/plans/2026-12-19-entreno2.md`; registro de decisiones y `Minor` aplazados de las 11 tareas en `.superpowers/sdd/2026-12-19-entreno2/progress.md` (no versionado; conviene copiarlo a `docs/historial-sdd/entreno2.md`).
- **Cerrado el 2026-12-20:** 851 pruebas unitarias en verde; 78 instrumentadas en verde en el emulador (suite completa); APK de release 79 202 555 B (+148 552 B sobre la 2.3, 79 054 003 B).
- **Actualizar de la 2.3 a la 2.4 comprobado en el emulador** con el perfil de prueba (42 entrenos): las 4 rutinas (Torso A, Pierna A, Torso B, Pierna B) se convierten con sus nombres y ejercicios, el historial sigue enlazado (el resumen de un entreno antiguo sale con su rutina), el rango sigue en Platino IV, Técnica funciona, un entreno con pausa (el tiempo total supera al activo) y la burbuja (congelada en pausa), el resumen con comparación y las estadísticas por semana, mes y trimestre. Capturas en `.superpowers/sdd/2026-12-19-entreno2/t11/`.
- **Qué debe probar el usuario en su móvil:** (1) el flujo del **permiso de superposición** (aceptar, denegar y retirarlo a mitad de un entreno: no debe cerrarse nada; queda la notificación y el botón dentro de la app); (2) las **notificaciones** (permiso, cronómetro, pausar desde ella); (3) la **coma decimal con su teclado** (en el emulador, en inglés, no se pudo teclear la coma; `parseWeight` acepta «,» y «.»); (4) actualizar desde la 2.3 conservando sus entrenos y rutinas; (5) «Cambiar mis respuestas» (guardar solo respuestas o añadir rutinas).
- **Pendiente de la revisión:** **bloque 2, biblioteca de ejercicios** y **bloque 3, Anatomía**. Ninguna rama está fusionada ni subida.

## 4d. Mejoras nocturnas — rama `feat/mejoras` (sale de `feat/entreno2`), v2.5

Hechas el 2026-12-20 por delegación del usuario («busca errores, busca mejoras o incrementa cosas como las opciones de personalización») mientras dormía. Diseño `docs/superpowers/specs/2026-12-20-mejoras-design.md`, plan `docs/superpowers/plans/2026-12-20-mejoras.md`; registro de decisiones en `.superpowers/sdd/2026-12-20-mejoras/progress.md` (no versionado). **versionCode 7, versión 2.5; Room 5; copia de seguridad formato 4.** El diseño no tuvo aprobación previa: todo va en commits por bloque para poder quitar lo que no guste.

| Bloque | Contenido | Commits (orden cronológico, `git log --oneline efd0889..HEAD`) |
|---|---|---|
| A. Arreglos | «Atrás» no cancela terminar un entreno; fallo del rango ≠ «sin clasificar»; la edad del perfil avanza sola (y un fallo al sellarla no rompe el perfil); retirados fuera de «Por ejercicio»; «Faltan N entrenos» con todo el historial; aviso de peso corporal en Progreso | `d885311`, `519a4d6`, `5f8e3b1`, `4c09620` (try/catch del sellado de la edad: arregla `519a4d6`, es de A) |
| B. Ajustes de entreno | Ajustes › Entreno: descanso según objetivo o fijo, descanso automático o botón manual, vibración y sonido, pantalla encendida, sugerencias de peso, disco más pequeño, aviso de entreno olvidado, primer día de la semana | `98524cb`, `b5a3c4d` |
| C. Notas + DB 5 + copia 4 | Notas del entreno y de cada ejercicio (editables también desde el historial y visibles en el resumen); Room 4 → 5; copia de seguridad formato 4 con notas y ajustes de entreno (los formatos 1–3 siguen importando) | `9172bca`, `9b40d32` (el aviso de importar menciona los ajustes), `6bfb6dd` (la nota de un ejercicio sin series se conserva) |
| D. Herramientas | Calculadora de discos (búsqueda exacta, barra y discos propios), Porcentajes del 1RM estimado y Mis récords; el redondeo de sugerencias cuenta la barra | `a4c6794`, `951caab`, `be5901a` |
| Arreglos de la revisión final | Disco mínimo real en Ajustes y Porcentajes + aviso de pasos grandes (≥ 10 kg), sin recalcular discos en cada pintado, remo en barra T sin redondeo de discos, el aviso de terminar sin series menciona las notas, este texto | el commit posterior a `9308156` |
| (sin bloque) | Diseño, plan y versión 2.5 | `e9bd9a2`, `88b69e8`, `9308156` |

**Dependencias entre bloques (comprobadas en `git show --stat` de cada commit):**
- `9172bca` (C) contiene, además de las notas, el arreglo de B «`restFollowsGoal` no se guardaba»: las dos líneas `restFollowsGoal = bool("restFollowsGoal", d.restFollowsGoal)` (lectura) y `.putBoolean("restFollowsGoal", s.restFollowsGoal)` (escritura) en `SharedPrefsSettingsStore` (`SettingsStore.kt`). También añade ahí el parámetro `name` del constructor (solo lo usan pruebas).
- `Notes.kt` nace en `9172bca` (C) y lo modifican `6bfb6dd` (C) y `be5901a` (D, `MIN_ORPHAN_FRAGMENT`); `be5901a` también toca `TrainingRepository.kt`.
- D depende de B: `a4c6794`, `951caab` y `be5901a` tocan `TrainingSettings.kt`, `SettingsStore.kt` y `TrainingSettingsViewModel.kt` (B).
- C guarda los ajustes de B en la copia 4 (`Backup.kt`), y `9b40d32` habla de ellos.
- `Records.kt`/`ToolsText.kt` y compañía solo existen en D.

**Cómo quitar un bloque (sin reescribir la historia).** Siempre `git revert --no-commit` de los commits del bloque, **del más reciente al más antiguo**, empezando por los bloques que dependen de él, y luego `./gradlew testDebugUnitTest assembleDebug` antes de confirmar. Los commits de «Arreglos de la revisión final» tocan archivos de B, C y D: revertirlos primero (o resolver a mano sus conflictos).
1. **Quitar D** (la más fácil): `be5901a`, `951caab`, `a4c6794`. Conflictos esperables en `Notes.kt` (se queda el de C sin `MIN_ORPHAN_FRAGMENT` de `be5901a`: aceptar la versión de C) y en `TrainingSettings*`/`SettingsStore.kt` (se quitan `barKg` y `availablePlates`).
2. **Quitar C:** antes de instalar la 2.5 en el móvil (ver el aviso de abajo). Revertir `6bfb6dd`, `9b40d32`, `9172bca` (y D si no se ha quitado, o resolver el conflicto de `Notes.kt`/`TrainingRepository.kt` de `be5901a`). **Al revertir `9172bca`, conservar a mano las dos líneas de `restFollowsGoal` en `SharedPrefsSettingsStore`**; si no, «Descanso según mi objetivo» vuelve a no guardarse. Borrar también el esquema `5.json` y volver a `version = 4` en `AppDatabase`; la copia vuelve a formato 3/4 sin notas (rehacer a mano `Backup.kt` si se mantiene B: los ajustes de entreno van en la copia 4).
3. **Quitar B:** revertir `b5a3c4d`, `98524cb` (después de D y, si C se queda, rehaciendo a mano la parte de ajustes de la copia 4). Quitar B **sin** quitar A deja A intacto (`4c09620` es de A y se queda).
4. **Quitar A:** `4c09620`, `5f8e3b1`, `519a4d6`, `d885311`. `4c09620` debe revertirse **junto con** `519a4d6` (si no, quedaría un try/catch sin nada que proteger; y si se queda `519a4d6` sin `4c09620`, un fallo de lectura rompe el perfil).

**Decisión del usuario (2026-12-20): se queda con los cuatro bloques (A, B, C y D).** Las instrucciones para quitarlos se conservan solo como referencia.

**Aviso importante sobre C (base de datos 5):** C cambia el esquema de Room (4 → 5, columnas de notas). Una vez el usuario instale la 2.5 en su móvil, **quitar C ya no es posible sin una migración hacia abajo** (Room no baja de versión: la app 2.4 se cerraría o tendría que borrar la base). **El usuario debe decidir si quiere C antes de instalar la 2.5 en su móvil.** Si no lo quiere, quitar C (paso 2) antes de instalar, o seguir en la 2.4. Las copias de formato 4 tampoco las lee la 2.4.

**Comprobado el 2026-12-20:** 989 pruebas unitarias en verde (991 tras los arreglos de la revisión final); 92 instrumentadas en verde en el emulador (suite completa; incluye `MigrationTest` 4→5 y 1→5); APK de release 79 300 859 B (+98 304 B sobre la 2.4, 79 202 555 B). **Actualizar de la 2.4 a la 2.5 comprobado en el emulador** con el perfil de prueba: rutinas, historial (42 entrenos) y rango (Platino IV) intactos; Ajustes › Entreno; un entreno con nota de ejercicio y un ejercicio saltado con nota (la nota se conserva y sale en el resumen); las tres herramientas; exportar e importar una copia de formato 4 con notas. Capturas en `.superpowers/sdd/2026-12-20-mejoras/t5/` (no versionado).

**Qué debe probar el usuario:** que le gusten los ajustes y su valor por defecto (el descanso «según objetivo» es el defecto), la calculadora con sus discos reales, y actualizar desde la 2.4 conservando sus datos. Siguen pendientes: bloques 2 y 3 de la revisión (biblioteca de ejercicios, Anatomía) y la ronda estética final. La rama no está fusionada ni subida.

## 4e. Cuerpo nuevo y esqueleto (base común de los bloques 2 y 3) — rama `feat/cuerpo`

Sale de `feat/mejoras`. Diseño `docs/superpowers/specs/2026-12-20-cuerpo-design.md` (aprobado por el usuario), plan `docs/superpowers/plans/2026-12-20-cuerpo.md`, historial de decisiones `docs/historial-sdd/cuerpo.md` (copia del registro vivo `.superpowers/sdd/2026-12-20-cuerpo/progress.md`). Lo que pidió el usuario, con sus palabras, está en [`revision-1-peticion.md`](revision-1-peticion.md).

Son dos entregas. **Entrega 1 (aspecto): hecha. El usuario todavía NO ha visto ni aprobado el aspecto.** El plan paraba aquí; el usuario pidió antes de irse a dormir (2026-12-22) que se siguiera con los bloques siguientes, así que la Entrega 1 se cierra con commit y APK propios para poder revisarla (o quedarse en ella) aparte.

**Hecho en la Entrega 1:**
- `anatomy.bin` v2, generado por `tools/anatomia/cuerpo.py` desde la v1 del commit `aacc621` (sin descargar nada): mallas suavizadas, grupo de cada pieza, un cuerpo base por capa (tapa huecos; no se puede tocar), cráneo, manos (cinco dedos), pies, oblicuos y láminas finas de espalda, cuello y antebrazo rehechos.
- Estilo «cálido con grupos»: coral en tres tonos, línea gruesa entre grupos, media contra hueso, fina entre músculos del mismo grupo, sin línea en el centro. Se dibuja en dos pasadas (`OutlinePass.kt`; los retoques de vértices, en `PieceShaping.kt`).
- Sin interruptor «Esqueleto» en Anatomía (el de Técnica sigue: es otra función). Atribución ampliada (§4).
- «Qué hace» sigue con la animación antigua sobre las mallas nuevas.

**Versión 2.6-prueba (versionCode 8).** APK de release **79 503 323 B** (+202 464 B sobre la 2.5; límite +3 MB), en `.superpowers/sdd/2026-12-20-cuerpo/apk/EstudiosGym-2.6-prueba.apk` (no versionado). `anatomy.bin` 3 897 656 B (máx. 12 MB). Triángulos por capa: 342 865 / 151 101 / 87 218 (máx. 350 000; margen del 2 % en la superficial).

**Comprobado el 2026-12-22:** 1024 pruebas unitarias en verde; 21 pruebas de Python de `tools/anatomia` en verde; 95 instrumentadas en el emulador (suite completa, recién arrancado en frío): 0 fallos, 1 saltada (`ExtractFixturesDebugTest`). **Actualizar de la 2.5 a la 2.6-prueba comprobado en el emulador** (instalada encima, con el perfil de prueba): entrenos, series, rutinas, pesos, perfil, ajustes y rango (Platino IV) intactos; la base de datos se comparó tabla a tabla y solo cambió `meta` (la sincronización del catálogo al abrir). Capturas del APK de release en `.superpowers/sdd/2026-12-20-cuerpo/t4/` (frente, espalda, músculo elegido, ficha, «Qué hace», horizontal); las de las tres capas, en `t3/final/` (no versionadas).

**Decisiones de Claude, a revisar (y qué cuestan si están mal):**
- El músculo elegido se pinta en **ámbar**, como la leyenda de las fichas (una constante).
- El cuerpo base es el interior del cuerpo sin lo que ocupan las piezas, no una envoltura metida hacia dentro (rehacerlo). Sus mallas y las rehechas, con vóxeles.
- Se rehicieron oblicuos y láminas finas, que no estaban en el encargo (volver a las mallas v1 de esas piezas).
- Se quita la línea central uniendo las dos mitades de 13 músculos en el sombreador y alisando allí las normales (constantes en dos archivos; el centro del abdomen pierde algo de relieve). **La Entrega 2 debe conservarlo.**
- Pasada de «limpieza» de motas antes de las líneas (borrar un sombreador y un FBO; volverían las motas). Líneas calculadas solo alrededor del cuerpo.
- Paso entre tonos de 0,12 (más bajo marca más los tonos, y las manchas).
- Tocar el cuerpo base no elige nada, tampoco lo que tiene detrás (una línea).
- El parche claro de la nuca en la capa 1 se queda: es hueso real (C2–C3); taparlo exige inventar tejido.
- La escápula y los músculos remallados pierden detalle fino (romboides mayor y menor ya no se distinguen; eran una sola pieza al tocar).

**Límites conocidos:**
- **La fluidez (30 fps) no está medida en un móvil real**; el emulador solo comprueba que no se cuelga. Si va justo, bajar la resolución de la primera pasada antes que quitar líneas.
- En horizontal el cuerpo sale pequeño y el contorno queda grueso (casi tapa los dedos).
- En la capa 1 asoma hueso en la nuca; quedan sombras sueltas en el trapecio y vetas finas en el dorsal; en las capas 1 y 2 se ve fondo oscuro tras las costillas bajas.
- En «Qué hace», con la muñeca doblada del todo, los extremos de los flexores se separan de la mano: lo debe arreglar el esqueleto de la Entrega 2 (comprobarlo).
- El pellizco para acercar no se ha probado a mano (no se puede con `ui.py`).
- **El emulador se ha colgado dos veces y la causa no se conoce** (nada apunta a la app; detalle en `.superpowers/sdd/2026-12-20-cuerpo/task-3-report.md`). Se vuelve lento con el uso: **arrancarlo en frío antes de cada pasada instrumentada completa**, y restaurar antes el perfil de prueba (`perfil-prueba/README.md` en la carpeta de registro; sin él fallan dos pruebas de `RoutinesFlowTest` en instalación limpia).

**Qué debe comprobar el usuario en su móvil:** (1) si le gusta el aspecto: color, grosor de las líneas, oblicuos, glúteos, cráneo, manos y pies; (2) que girar y tocar va fluido y el móvil no se calienta más; (3) tocar varios músculos y ver sus fichas; (4) el pellizco para acercar y la pantalla en horizontal; (5) que al instalar encima se conservan sus entrenos y rutinas (antes, exportar una copia). Ojo: la 2.6-prueba incluye la 2.5 (Room 5; ver el aviso de §4d).

**Lo que viene:** Entrega 2 (esqueleto completo con pesos y cuaterniones duales, «Qué hace» con recorrido de libro, animaciones, cinemática inversa, material y pantalla de prueba; versión 2.6); después, la **biblioteca de ejercicios** (bloque 2) y el **resto de Anatomía** (zoom localizado, origen e inserción, girar dentro de las animaciones). Los diseños de esos bloques se escriben sin aprobación previa, marcando cada decisión como propuesta, en ramas propias encadenadas. Sin push ni fusiones.

## 4f. Versión 2.6 (versionCode 9), hecha el 2026-12-23, y por dónde seguir

**Qué trae sobre la 2.6-prueba** (Entrega 2 de §4e): esqueleto de 28 articulaciones con dedos, pulgar y giro del pie; el cuerpo se dobla en la GPU; «Qué hace» con el recorrido de libro; material de gimnasio; manos que se cierran solas según el grosor del mango; Ajustes › Animaciones de prueba (sentadilla, press de banca, dominada y remo). Room sigue en 5: no hay migración.

**Comprobado:** unitarias en verde (1149 en 8aa4a94 con los pesos finales, y otra vez al compilar la 2.6); 43 de Python; 103 instrumentadas en el emulador arrancado en frío, 0 fallos; abrir la 2.6 con el perfil de prueba de la 2.5 deja iguales todas las tablas de entreno (solo cambian `meta` y `studies`, porque se descarga el catálogo publicado). Revisión final con opus: 0 fallos graves o importantes. APK de release **79 963 938 B** en `.superpowers/sdd/2026-12-20-cuerpo/apk/EstudiosGym-2.6.apk` (no versionado); `anatomy.bin` 5 288 844 B. Rehacer el modelo: ~13 min.

**Defectos conocidos y aceptados:** pecho abombado con los brazos en alto; dorsal algo ancho al colgarse; romboides y redondo mayor asoman un poco; en horizontal el contorno casi se come los dedos; el índice y el meñique se cierran algo abiertos.

**Qué debe comprobar el usuario en su móvil:** fluidez de una animación (nunca medida en un móvil real; el emulador da 4–9 cuadros por segundo), calor y batería tras unos 5 minutos, girar el móvil o salir a mitad de animación, tema oscuro, y que siguen sus entrenos.

**Para seguir:** ver «Corte del 2026-12-24», más abajo.

Antes de publicar, el usuario debe leer los textos de los ejercicios (14 puntos dudosos en `.superpowers/sdd/2026-12-22-biblioteca/review.md`). El detalle está en los `progress.md` de `.superpowers/sdd/` (no versionados: no los borres). Nada está subido ni fusionado.

### Corte del 2026-12-24: animaciones terminadas; se sigue en una conversación nueva

El usuario pidió cerrar la conversación anterior al acabar las animaciones, para gastar menos. **Todo lo de abajo se hace en la nueva.**

**Hecho en `feat/biblioteca`** (copia de trabajo `.superpowers/wt-biblioteca`, commit d2e978f): **145 ejercicios con animación, todas revisadas** (tareas 1–10 del plan `docs/superpowers/plans/2026-12-22-biblioteca.md`). Sin animación, a propósito: `contractora-pecho`, `contractora-inversa` y `flexiones-diamante`. Unitarias: 1232, 0 fallos, 1 saltada. Tamaño de `exercise_clips.json` + `exercise_info.json`: 1 462 366 B (tope 1,5 MB; escribir el JSON sin espacios ahorra unos 160 KB). **Las últimas tandas no se han visto moverse en la app**, solo en láminas y con medidas.

**Decidido por el usuario:**
- Dos aspectos que se alternan, «Piel» y «Músculos». Piel color `#F3712B` o parecido, lisa y estética; cabeza de dibujo animado con ojos ovalados, blancos, sin pupila, algo redondeados; **brazos C** (`--brazos 1.8`). Quiere que se le avise de cualquier novedad sobre esto (con imágenes).
- Retiró el tope de uso semanal: lo vigila él. El uso de pago sigue prohibido.

**Lo que falta para la 2.7 (versionCode 10), por orden:**
1. **Rematar la piel**, sin cambiar la forma C: hoyo en la axila (press de banca), pliegue interior del codo mellado y pico del codo muy doblado, dientes entre cuello y brazo con los brazos arriba, bajo del pantalón dentado en sentadilla, hoyito junto a la rodilla, punta del pie muy afilada, garganta marcada, hombro algo recto. Se hace con `python -I piel/hacer_piel.py` desde `tools/anatomia` (10–12 min). Al acabar, bajar los permisos de `SKIN_ALLOWED` que sobren.
2. **Botón «Piel / Músculos» y cabeza** (P2 de `docs/superpowers/plans/2026-12-23-piel.md`; diseño en `specs/2026-12-23-piel-design.md`, los dos en la rama `feat/biblioteca`). Enseñar imágenes al usuario.
3. **Un solo recálculo final de pesos** con las posturas de todos los clips (`FIT_ALL=1`, `STRETCH_ALLOWED` vacío, `solo_pesos`).
4. **Tarea 11, cierre de la 2.7:** quitar «Animaciones de prueba»; traer de `feat/cuerpo` los commits de documentación (01fefa8 en adelante); menores aplazados; ver los clips en movimiento en el emulador, sobre todo donde la columna de la polea o el cojín tapan el cuerpo; todas las pruebas, también las instrumentadas en el **emulador** arrancado en frío (borran los datos de la app: reponer el perfil con `.superpowers/sdd/2026-12-20-cuerpo/perfil-prueba/README.md`); probar la actualización 2.6 → 2.7; revisión final con opus; estado, historial y APK.
5. **Mensaje final de la 2.7:** textos que el usuario debe leer (14 puntos dudosos en `review.md`), ejercicios sin animación y todas las decisiones tomadas por Claude con su coste.

**Después, versión 2.8:** escribir el plan del resto de Anatomía (diseño aprobado el 2026-12-22) y ejecutarlo.

**Dónde está el detalle** (carpeta `.superpowers/sdd/2026-12-22-biblioteca/`, no versionada: **no borrarla**):
- `progress.md`: registro completo. Las líneas `Ruling:` son las decisiones de Claude con su coste; las `minor (deferred)`, los detalles aplazados. **Leer las dos listas antes de cerrar la 2.7** (`grep -n "Ruling\|deferred"`).
- `task-N-report.md`: decisiones de cada implementador con su coste. `task-N-review*.md`: revisiones con medidas.
- `encargo-clips.md`: requisitos comunes por si hay que rehacer un clip. `clips/`: láminas. `piel/`: prototipos e imágenes de la piel. `sin-animacion.md`.

**Menores aplazados que conviene mirar en movimiento:**
- Polea y máquinas: la columna o el cojín tapan el cuerpo de frente (quizá girar la cámara inicial); el travesaño de la máquina de hombro tapa la cara; `colgarse-barra` abre de espaldas.
- Dedos dentro del hombro en la sentadilla frontal (40 mm) y del muslo en el peso muerto sumo (60 mm); manos 11 mm dentro de la cabeza en `crunch-polea`.
- `invertido`, `remo-t`, `remo-maquina`, `gemelos-prensa` (recorrido corto), `maquina-triceps` (brazo en el aire junto al hombro), máquinas de abductores y aductores (esquemáticas).
- La ficha de `crunch-maquina` habla de «asas» que el dibujo no tiene.
- De la 2.6: pecho abombado con brazos arriba, créditos del modelo rehecho, botón «Reintentar» si falla el 3D, indicador de carga en «Qué hace», comentarios viejos en `AnatomyRenderer`, `Skeleton` y `pesos.py`.
- Nunca se ha medido la fluidez en un móvil real.

## 5. Entorno (Windows)

- Android SDK en `%LOCALAPPDATA%\Android\Sdk`; emulador: `emulator.exe -avd Medium_Phone_API_37.0` (1080×2400). **Móvil real conectado: no tocar.** `adb -s emulator-5554 …` siempre.
- `tools/emulador/ui.py` (necesita `ANDROID_SERIAL=emulator-5554` y `PYTHONIOENCODING=utf-8`): pasos `show`, `"Texto"`, `back`, `type:abc`, `sleep:2`, `clear`, `shot`.
- Python de las herramientas de la fase 3: entorno virtual con `numpy` y `Pillow` (`tools/anatomia/requirements.txt`); siempre `python -I`. El que se usó vive en la carpeta temporal de la sesión anterior y **puede no existir**: recréalo con `python -m venv .venv` (ya está en `.gitignore`).
- **Datos descargados** (no versionados, en una carpeta temporal que puede desaparecer): `isa_BP3D_4.0_obj_99.zip` (136 MB), `isa_element_parts.txt` e `isa_parts_list_e.txt` de `https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/`; y `openipf-latest.zip` (66 MB) de `https://openpowerlifting.gitlab.io/opl-csv/files/openipf-latest.zip`. Solo hacen falta si hay que **regenerar** `anatomy.bin` o `rank_standards.json`; los resultados ya están versionados. Volver a descargarlos requiere permiso del usuario.
- Los subagentes `fable` fallan por créditos. En esta sesión hubo un límite de uso de 5 horas: el trabajo de los subagentes queda guardado y se puede reanudar con `SendMessage` al mismo agente.

## 6. Cosas pendientes que conviene recordarle al usuario

- **Decidió** suavizar sentadilla y peso muerto en los rangos (multiplicadores 0,84 y 0,85 en `tools/rangos/generar.py`); hecho y guardado en `feat/progreso`.
- Tiene que **leer los textos de anatomía** (`android/app/src/main/assets/anatomy_es.json`, escritos por Claude) antes de publicar, y **probar en su móvil** que el 3D va fluido (el emulador solo comprueba que no se cuelga).
- Quiere **cambios estéticos** que aún no ha descrito.
- La **prueba de actualizar de la 2.0 a la 2.1** conservando los datos no se llegó a ver en el emulador; la revisión del código no ve riesgo (Room sigue en versión 2, sin migración).
- Detalles menores aplazados de las fases 1 y 2 (ver `docs/historial-sdd/entreno.md` y `progreso.md`), entre ellos: pulsar «atrás» justo al terminar un entreno puede dejarlo abierto (envolver el guardado en `NonCancellable`); los grises de «Sin datos», Hierro y Plata se parecen (otros de esa lista los arregló la 2.5, §4d).
- Google Play: sin diseñar (firma, política de privacidad, ficha, capturas).
