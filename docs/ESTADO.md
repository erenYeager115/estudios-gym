# Estado del proyecto y cómo continuarlo

Escrito el 2026-12-11 y puesto al día el 2026-12-30 (versión 2.9 cerrada, ver §4i) para que otro Claude (otra cuenta, otra sesión) pueda seguir sin perder nada. Si algo de aquí no coincide con `git log` o con los archivos, manda el repositorio.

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
| 5b | Revisión, bloques 2 y 3: **biblioteca de ejercicios** y **Anatomía** | Base común hecha (v2.6, §4e y §4f). **Biblioteca, piel y animaciones hechas: v2.7 (§4g), falta la prueba del usuario.** **Resto de Anatomía hecho: v2.8 (§4h).** | `feat/cuerpo` → `feat/biblioteca` → `feat/anatomia2` |
| 5c | **Entrenamiento adaptado a molestias**, v2.9 | **Hecho y revisado (§4i).** Falta la prueba del usuario | `feat/molestias` (sale de `feat/anatomia2`) |
| Final | Cambios estéticos del usuario, detalles menores aplazados, preparar Google Play (firma, política de privacidad, ficha, capturas), comprobar actualizar de 2.0 a 2.1/2.2 sin perder datos | Pendiente | — |

**Ramas (a 2026-12-22):** `feat/tecnica` = ver `git log` (sale de `feat/anatomia`). `main` = 1f87845 (igual que `origin/main`); `feat/entreno` = 71752f7; `feat/progreso` = 42838f6; `feat/anatomia` = ver `git log` (las 12 tareas guardadas). **Desde el 2026-12-30 las ramas están subidas a GitHub (repositorio público, con el historial reescrito) y sin fusionar. No subas ni fusiones nada sin preguntar, y no escribas datos personales ni números de serie en archivos versionados** (usa la habilidad `superpowers:finishing-a-development-branch` cuando toque). Después vienen, encadenadas, `feat/entreno2` → `feat/mejoras` → `feat/cuerpo` → `feat/biblioteca` → `feat/anatomia2` → `feat/molestias`.

## 3. Dónde está cada cosa

- **Diseños:** `docs/superpowers/specs/` — `2026-12-11-entreno-design.md` (fase 1), `…-progreso-design.md` (fase 2), `…-anatomia-design.md` (fase 3), `2026-12-18-tecnica-design.md`, `2026-12-19-entreno2-design.md`, `2026-12-20-mejoras-design.md`, `2026-12-20-cuerpo-design.md`. La petición del usuario para la revisión 1: `docs/revision-1-peticion.md`.
- **Planes:** `docs/superpowers/plans/` — uno por fase. El de la fase 3 es `2026-12-11-anatomia.md` (12 tareas, con formato del archivo binario, restricciones y «Review Focus»).
- **Historial de decisiones:** `docs/historial-sdd/{entreno,progreso,anatomia,tecnica,cuerpo,biblioteca}.md`: cada línea `Ruling:` es una decisión tomada por Claude por su cuenta (con su coste si estaba mal) y cada `Minor` es un detalle aplazado. El de `anatomia.md` es una **copia**; la viva está en `.superpowers/sdd/2026-12-11-anatomia/progress.md` (no versionada, puede perderse). Si trabajas en la fase 3, mantén ambas al día o vuelve a copiarla.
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
- **Pendiente de la revisión:** **bloque 2, biblioteca de ejercicios** y **bloque 3, Anatomía**. Ninguna rama está fusionada.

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

**Para seguir:** ver §4g.

Nada está fusionado (subidas a GitHub el 2026-12-30, ver §2).

## 4g. Versión 2.7 (versionCode 10), cerrada el 2026-12-25 — rama `feat/biblioteca`

Se trabaja en la copia `.superpowers/wt-biblioteca`. Diseños `specs/2026-12-22-biblioteca-design.md` y `2026-12-23-piel-design.md`; decisiones en `docs/historial-sdd/biblioteca.md`.

**Qué trae sobre la 2.6:**
- Lista de ejercicios con buscador y filtros; ficha de cada ejercicio (músculos, cómo se hace, alternativas), nota de una a cinco estrellas. Room 6; copia de seguridad formato 5 (la 2.6 la rechaza pidiendo actualizar).
- 145 ejercicios con animación. Sin ella: `contractora-pecho`, `contractora-inversa` y `flexiones-diamante`.
- Piel y cabeza de dibujo, con el botón **«Animación / Anatomía»** en la ficha del ejercicio y en la pantalla Anatomía (un solo ajuste).
- Se quita Ajustes › Animaciones de prueba. «Reintentar» si falla el 3D.

**Comprobado:** 1246 unitarias (0 fallos, 1 saltada); 135 instrumentadas en el emulador arrancado en frío (0 fallos, 1 saltada); actualizar encima de la 2.6 con sus datos (43 entrenos, rutinas, ajustes, notas, estudio guardado, análisis y entreno en curso): la copia exportada antes y después es igual salvo lo nuevo de la 2.7. APK de release **80 898 638 B** en `.superpowers/sdd/2026-12-22-biblioteca/apk/EstudiosGym-2.7.apk` (no versionado), misma firma que la 2.6. Las pruebas de Python de `tools/anatomia` no se repitieron: desde ce8c788 (última pasada) allí solo cambiaron comentarios y `anatomy.bin` es el mismo. Revisión final con opus y tanda de arreglos hechas.

**Pendiente del usuario:**
1. Probar la 2.7 en su móvil (instalada el 2026-12-25 encima de la 2.6-prueba, a petición suya y solo esa vez; una animación medida: 25–27 fotogramas por segundo, con tope de 30): calor, el análisis de un vídeo en Técnica, y que siguen sus datos.
2. Leer los 14 textos dudosos (`.superpowers/sdd/2026-12-22-biblioteca/review.md`).
3. Decidir si el botón «Animación / Anatomía» de la pantalla Anatomía se queda en fila propia, y qué hacer con el corte recto bajo la cabeza.
4. Decidir la fusión de las ramas (sin hacer: no se hace sin preguntar).

**Lista completa de fallos y detalles por corregir: [`docs/pendientes.md`](pendientes.md)** (petición del usuario; marca allí lo que se corrija). Resumen: créditos de Anatomía con tope justo de 80 dp; espaciado de letra en «Capas» a 320 dp y 200 %; etiquetas de la barra inferior cortadas a 200 %. En horizontal, la ficha solo deja ver la primera línea de los créditos; el resto se lee desplazando la página. En el emulador (x86_64), el APK de release se cierra al analizar un vídeo de Técnica (fallo nativo de MediaPipe con las bibliotecas ARM traducidas; pasa igual en la 2.6 y la depurable no falla): **comprobar en el móvil que el análisis funciona**. La lista completa, en el historial. El posible cierre al actualizar con «Animaciones de prueba» abierta no se reprodujo en API 37; queda una ruta puente.

**Cómo seguir:** ver §4h. Carpeta de registro `.superpowers/sdd/2026-12-22-biblioteca/`: no versionada, **no borrarla**.

## 4h. Versión 2.8 (versionCode 11), cerrada el 2026-12-29 — rama `feat/anatomia2` (sale de `feat/biblioteca`)

Se trabaja en la copia `.superpowers/wt-biblioteca`. Diseño `specs/2026-12-22-anatomia2-design.md`, plan `plans/2026-12-25-anatomia2.md`; decisiones y su coste en `docs/historial-sdd/anatomia2.md`. Carpeta de registro `.superpowers/sdd/2026-12-25-anatomia2/`: no versionada, **no borrarla**.

**Qué trae sobre la 2.7:**
- Anatomía: pellizcar acerca donde están los dedos, dos dedos mueven la vista, y botones «Acercar» y «Ver entero» para el músculo elegido.
- Ficha del músculo: origen e inserción en dos bloques, con hueso, parte y porción; al tocar una fila el 3D va a esa zona, y al tocar la zona se marca su fila.
- «Qué hace» a pantalla completa: girar, acercar, pausar, cámara lenta y barra de tiempo.
- Letra grande: barra inferior, Capas, pestañas y Anatomía ya no se cortan.
- Catálogo: zonas de molestia, músculos y avisos de silla, banco o escalón que faltaban. Las rutinas guardadas no cambian.

**Comprobado:** 1330 unitarias (0 fallos, 1 saltada). Instrumentadas en el emulador arrancado en frío: 149, con 147 bien, 1 saltada (`ExtractFixturesDebugTest`) y 1 fallo, `RoutinesFlowTest`, porque en una instalación limpia salen los avisos de primera vez; atendidos, pasa (ver `pendientes.md` §7). Actualizar de la 2.7 con un perfil de 43 entrenos, una nota con estrellas y un entreno a medias: la copia exportada antes y después es igual salvo la hora. APK de release **80 948 126 B** en `.superpowers/sdd/2026-12-25-anatomia2/apk/EstudiosGym-2.8.apk` (en la carpeta principal, no versionado), misma firma que la 2.7. Revisión final con opus y tanda de arreglos hechas.

**En el móvil del usuario:** instalada el 2026-12-25 encima de la 2.7, a petición suya y solo esa vez.

**Pendiente del usuario:** confirmar que siguen sus datos; decir si la pantalla completa tarda en aparecer; analizar un vídeo en Técnica; si el botón «Animación / Anatomía» de la pantalla Anatomía se queda en fila propia; fusión de las ramas (no se hace sin preguntar).

**Cómo seguir:** ver §4i.

## 4i. Versión 2.9 (versionCode 12), cerrada el 2026-12-29 — rama `feat/molestias` (sale de `feat/anatomia2`)

Se trabaja en la copia `.superpowers/wt-biblioteca`. Diseño `specs/2026-12-29-molestias-design.md`, plan `plans/2026-12-29-molestias.md`; decisiones y su coste en `docs/historial-sdd/molestias.md`. Registro en `.superpowers/wt-biblioteca/.superpowers/sdd/2026-12-29-molestias/`: no versionado, **no borrarlo**.

**Qué trae sobre la 2.8:**
- El cuestionario pregunta cuánto molesta cada zona. «Bastante» quita lo que la carga, como antes; «Un poco» pone variantes suaves con menos series, menos peso y una indicación.
- Solo afecta a las rutinas nuevas. Las molestias ya guardadas cuentan como «Bastante».
- Etiqueta «Adaptado: hombro» en la propuesta, la rutina y el entreno; al completar las series, el peso solo se sube si no molesta.
- Con molestia de rodilla tampoco salen el peso muerto ni el sumo.
- Textos de los ejercicios decididos por el usuario (`pendientes.md` §5): los fondos entre bancos pasan a intermedio y el remo al mentón queda solo en la biblioteca.
- Room sigue en 6 y la copia de seguridad en formato 5.

**Comprobado (2026-12-30, con todo lo anterior):** 1385 unitarias (0 fallos, 1 saltada) y 156 instrumentadas en el emulador, todas bien. En una pasada anterior, con la batería unitaria corriendo a la vez, falló `ZoneRowsTest.turningThePhoneWithAChosenRowKeepsItAndTheCameraOnIt` (ver `pendientes.md` §7). Actualizar de la 2.8 con molestia de rodilla, 42 entrenos y uno a medias: la copia de antes y la de después son iguales salvo la hora y los campos nuevos vacíos (`mildPains`, `adaptedFor`), el entreno a medias sigue con su serie marcada y las rutinas guardadas conservan el peso muerto. Con la rodilla en «Bastante», la rutina nueva sale sin él. APK de release **80 964 994 B** en `.superpowers/sdd/2026-12-29-molestias/apk/EstudiosGym-2.9.apk` (carpeta principal, no versionado), misma firma y permisos que la 2.8.

**Cuidado al compilar la release:** el primer APK de la 2.9 se cerraba al abrir porque le faltaba `AppDatabase_Impl`: `kspReleaseKotlin` salía «UP-TO-DATE» sin haber dejado sus archivos. Compilar con `./gradlew :app:kspReleaseKotlin --rerun assembleRelease` y **abrir siempre el APK final en el emulador**; las pruebas usan la versión debug y no lo detectan.

**En el móvil del usuario:** no instalada.

**Pendiente del usuario:** probarla; repasar la lista de variantes suaves (diseño §4.4); lo que quedaba de la 2.8 (§4h); fusión de las ramas (no se hace sin preguntar).

**Cómo seguir:** (1) ronda estética, cuando la describa; (2) animaciones y piel (`pendientes.md` §3 y §4); (3) preparar Google Play.

## 5. Entorno (Windows)

- Android SDK en `%LOCALAPPDATA%\Android\Sdk`; emulador: `emulator.exe -avd Medium_Phone_API_37.0` (1080×2400). **Móvil real conectado: no tocar.** `adb -s emulator-5554 …` siempre.
- `tools/emulador/ui.py` (necesita `ANDROID_SERIAL=emulator-5554` y `PYTHONIOENCODING=utf-8`): pasos `show`, `"Texto"`, `back`, `type:abc`, `sleep:2`, `clear`, `shot`.
- Python de las herramientas de la fase 3: entorno virtual con `numpy` y `Pillow` (`tools/anatomia/requirements.txt`); siempre `python -I`. El que se usó vive en la carpeta temporal de la sesión anterior y **puede no existir**: recréalo con `python -m venv .venv` (ya está en `.gitignore`).
- **Datos descargados** (no versionados, en una carpeta temporal que puede desaparecer): `isa_BP3D_4.0_obj_99.zip` (136 MB), `isa_element_parts.txt` e `isa_parts_list_e.txt` de `https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/`; y `openipf-latest.zip` (66 MB) de `https://openpowerlifting.gitlab.io/opl-csv/files/openipf-latest.zip`. Solo hacen falta si hay que **regenerar** `anatomy.bin` o `rank_standards.json`; los resultados ya están versionados. Volver a descargarlos requiere permiso del usuario.
- Los subagentes `fable` fallan por créditos. En esta sesión hubo un límite de uso de 5 horas: el trabajo de los subagentes queda guardado y se puede reanudar con `SendMessage` al mismo agente.

## 6. Cosas pendientes que conviene recordarle al usuario

- Los fallos, los textos por decidir y lo siguiente que hacer están en [`docs/pendientes.md`](pendientes.md).
- **Decidió** suavizar sentadilla y peso muerto en los rangos (multiplicadores 0,84 y 0,85 en `tools/rangos/generar.py`); hecho y guardado en `feat/progreso`.
- Tiene que **leer los textos de anatomía** (`android/app/src/main/assets/anatomy_es.json`, escritos por Claude) antes de publicar, y **probar en su móvil** que el 3D va fluido (el emulador solo comprueba que no se cuelga).
- Quiere **cambios estéticos** que aún no ha descrito.
- La **prueba de actualizar de la 2.0 a la 2.1** conservando los datos no se llegó a ver en el emulador; la revisión del código no ve riesgo (Room sigue en versión 2, sin migración).
- Detalles menores aplazados de las fases 1 y 2 (ver `docs/historial-sdd/entreno.md` y `progreso.md`), entre ellos: pulsar «atrás» justo al terminar un entreno puede dejarlo abierto (envolver el guardado en `NonCancellable`); los grises de «Sin datos», Hierro y Plata se parecen (otros de esa lista los arregló la 2.5, §4d).
- Google Play: sin diseñar (firma, política de privacidad, ficha, capturas).
