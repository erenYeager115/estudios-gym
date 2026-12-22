# Biblioteca de ejercicios: plan de trabajo

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** una biblioteca para informarse de los 148 ejercicios: lista con buscador y filtros, ficha propia sin pesos, animación 3D y nota del usuario.

**Architecture:** los textos viven en un asset nuevo (`exercise_info.json`), la nota en una tabla nueva de Room y las animaciones en `exercise_clips.json`, con el motor de la base común. Dos pantallas nuevas (`library`, `library/{id}`); la ficha de entreno solo gana un enlace.

**Tech Stack:** Kotlin, Compose, Room, kotlinx.serialization, OpenGL ES 3.0 (ya en la app).

**Spec:** `docs/superpowers/specs/2026-12-22-biblioteca-design.md` (PROPUESTA sin aprobar; el usuario autorizó el 2026-12-22 seguir con los bloques siguientes mientras dormía).

**Rama:** `feat/biblioteca`, desde `feat/cuerpo` con la versión 2.6 cerrada.

## Global Constraints

- Nada de red, servicios, permisos ni dependencias nuevas.
- Interfaz y comentarios en español; identificadores en inglés. Solo kg, decimales con coma.
- Ningún texto anima a probar el máximo, promete resultados ni da consejo médico. Aviso fijo en la ficha: «Si notas dolor, para. Esto no sustituye a un profesional.»
- La ficha de la biblioteca no enseña pesos, incremento ni historial.
- `exercise_info.json` + `exercise_clips.json` ≤ 1,5 MB. Un solo 3D vivo por ficha. Cuerpo + material ≤ 350 000 triángulos.
- Pruebas instrumentadas solo con `ANDROID_SERIAL=emulator-5554`; restaurar antes y después el perfil de prueba.
- Un ejercicio cuyo clip no quede bien va **sin animación** y a la lista `sin-animacion.md`.
- Sin `git push`, sin fusionar, sin descargas.

## Review Focus

- Buscar con acentos, mayúsculas, espacios de más o por músculo («biceps ») → encuentra lo mismo que «bíceps».
- Un id de ejercicio que no existe (enlace viejo) → aviso y botón de volver, sin cerrarse.
- Copia de seguridad antigua (formatos 1–4) importada → no borra las notas actuales.
- El 3D falla o el móvil no puede → la ficha entera sigue siendo legible.
- Girar el móvil a mitad de una búsqueda o de una animación → conserva texto, filtros, instante y cámara.

---

### Task 1: Textos y nota (datos)

**Files:**
- Create: `assets/exercise_info.json` (copiado de `.superpowers/sdd/2026-12-22-biblioteca/exercise_info.json`), `domain/training/ExerciseInfo.kt`, `domain/training/ExerciseRating.kt`
- Modify: `data/training/ExerciseCatalog.kt`, `data/db/{AppDatabase,TrainingDao,TrainingEntities}.kt`, `data/training/{Backup,TrainingRepository}.kt`, `ui/settings/MyData.kt` si el borrado lo necesita
- Test: `ExerciseInfoTest.kt`, `BackupTest.kt` (ampliada), prueba instrumentada de migración 5→6

**Interfaces:**
- Produces: `data class ExerciseInfo(val summary: String, val steps: List<String>, val tips: List<String>, val mistakes: List<String>, val cautions: List<String>)`; `fun parseExerciseInfo(json: String, knownIds: Set<String>): Map<String, ExerciseInfo>`; `ExerciseCatalog.info(id: String): ExerciseInfo?`; entidad `ExerciseRatingEntity(exerciseId PK, stars: Int, updatedAt: Long)` en `exercise_rating`; `TrainingRepository.ratings: Flow<Map<String, Int>>`, `suspend fun setRating(exerciseId: String, stars: Int?)` (null la quita; fuera de 1..5 lanza `IllegalArgumentException`); `Backup.exerciseRatings: Map<String, Int>? = null`, `FORMAT = 5`.

- [ ] **Step 1: Pruebas que fallan**
  - Los 148 ids del catálogo tienen textos, sin ids de más; pasos 3–6, consejos 2–4, errores 2–4, precauciones 1–3; ningún texto vacío.
  - Cada articulación de `stresses` se nombra en `cautions` (hombro, lumbar, rodilla, muñeca, codo, cadera).
  - Migración 5→6 con entrenos, rutinas y pesos: todo sigue igual y `exercise_rating` está vacía.
  - `setRating("press-banca-barra", 4)` → `ratings` lo trae; `null` lo quita; 0 y 6 fallan.
  - Copia formato 5 ida y vuelta conserva las notas; importar un formato 4 deja las actuales; una nota de 9 o de un id desconocido se ignora sin romper la importación.
  - «Borrar mis datos» vacía `exercise_rating`.
- [ ] **Step 2: Ejecutarlas** — `./gradlew testDebugUnitTest` → fallan por símbolos que no existen.
- [ ] **Step 3: Implementar.** Una lectura fallida de `exercise_info.json` no impide abrir el catálogo: `info()` devuelve null y la ficha avisa.
- [ ] **Step 4: Verde**, incluida la migración en el emulador.
- [ ] **Step 5: Commit** — `feat(biblioteca): textos de los 148 ejercicios y nota del usuario`

### Task 2: Lista con buscador y filtros

**Files:**
- Create: `domain/training/ExerciseSearch.kt`, `ui/library/{LibraryScreen,LibraryViewModel}.kt`
- Modify: `ui/AppNav.kt` (ruta `library`), `ui/train/TrainScreen.kt` (tarjeta «Biblioteca de ejercicios»), `ui/anatomy/AnatomyScreen.kt` (botón «Ejercicios» junto a «Lista»), `ui/routine/ExercisePickerScreen.kt` (usa la misma búsqueda)
- Test: `ExerciseSearchTest.kt`, `LibraryFlowTest.kt` (instrumentada)

**Interfaces:**
- Consumes: `TrainingRepository.ratings`.
- Produces: `data class LibraryFilter(val query: String = "", val groups: Set<MuscleGroup> = emptySet(), val equipment: Set<Equipment> = emptySet(), val levels: Set<Level> = emptySet(), val ratedOnly: Boolean = false, val order: LibraryOrder = LibraryOrder.NAME)`; `enum class LibraryOrder { NAME, RATING }`; `fun searchExercises(all: List<Exercise>, filter: LibraryFilter, ratings: Map<String, Int>): List<Exercise>`. Los tipos `Equipment` y `Level` son los que ya usa `Exercise`.

- [ ] **Step 1: Pruebas que fallan**
  - «  BÍCEPS » y «biceps» dan lo mismo e incluyen `curl-inclinado`; «press banca» encuentra `press-banca-barra`; todas las palabras deben estar en el nombre o en los músculos principales.
  - Dentro de un filtro vale cualquiera de los elegidos; entre filtros se cumplen todos. Sin material = ejercicios de peso corporal, con su propia opción «Sin material».
  - `RATING`: de 5 a 1, empates por nombre sin acentos, sin nota al final.
  - El selector de la rutina encuentra lo mismo que antes al buscar por nombre.
  - Instrumentada: Entreno → Biblioteca → buscar → abrir → atrás conserva búsqueda y filtros; igual al girar; sin resultados aparece «Quitar filtros» y funciona.
- [ ] **Step 2: Ejecutarlas** → fallan.
- [ ] **Step 3: Implementar** según §4.2: contador de resultados, filtros en una hoja inferior con sus activos visibles como etiquetas, estrellas solo si hay nota. Sin 3D en la lista.
- [ ] **Step 4: Verde.**
- [ ] **Step 5: Commit** — `feat(biblioteca): lista con buscador y filtros`

### Task 3: Ficha del ejercicio

**Files:**
- Create: `ui/library/{ExerciseInfoScreen,StarRating,ExerciseClipView}.kt`
- Modify: `ui/AppNav.kt` (ruta `library/{id}`), `ui/routine/ExerciseScreen.kt` («Ver cómo se hace»), `ui/anatomy/MuscleScreen.kt` (pestaña Ejercicios: buscador, los del músculo primero y luego el resto; abre `library/{id}`)
- Test: `ExerciseInfoFlowTest.kt` (instrumentada), `MuscleExercisesTest.kt` (JVM)

**Interfaces:**
- Consumes: `ExerciseCatalog.info`, `setRating`, `searchExercises`; de la base común, el reproductor de `ClipPreviewScreen` (tarea 10 de `2026-12-20-cuerpo.md`), del que se extrae la parte reutilizable a `ExerciseClipView`.
- Produces: `@Composable fun ExerciseClipView(clip: Clip, exercise: Exercise, modifier: Modifier)`; `fun clipFor(exerciseId: String): Clip?`.

- [ ] **Step 1: Pruebas que fallan**
  - La ficha muestra, en orden: animación, nota, descripción, pasos, consejos, errores, precauciones, músculos, material, nivel y alternativas; no contiene «kg», «Historial» ni «Incremento».
  - Tocar 4 estrellas, salir y volver → 4; tocar la cuarta otra vez → sin nota. Cada estrella se lee en voz alta como «4 de 5 estrellas».
  - Con `debug_anatomy_unavailable` (la opción de depuración que ya existe) la ficha se ve entera sin 3D y con un aviso corto; igual con un ejercicio sin clip.
  - `library/no-existe` → «No encuentro este ejercicio» y volver.
  - Tocar un músculo abre su ficha de Anatomía; tocar una alternativa abre la suya.
  - En la ficha del bíceps, buscar «sentadilla» la encuentra; sin buscar, primero salen los del bíceps.
- [ ] **Step 2: Ejecutarlas** → fallan.
- [ ] **Step 3: Implementar** según §4.3. El 3D se detiene al salir de la vista o de la pantalla; con las animaciones del sistema desactivadas empieza en pausa. Músculos principales resaltados y secundarios en tono suave.
- [ ] **Step 4: Verde** y capturas en vertical, horizontal y letra grande.
- [ ] **Step 5: Commit** — `feat(biblioteca): ficha de cada ejercicio con animación y nota`

### Task 4: Reparto de animaciones y herramienta de revisión

**Files:**
- Create: `tools/anatomia/clips/` (hoja de contactos: tres instantes, frente y lado, por clip), `docs/clips-ejercicios.md` (reparto y guía de autor, a partir de la guía de `task-8-report.md`)
- Modify: `domain/anatomy/Clip.kt` (`exercises`: tabla ejercicio → clip y parámetros), `assets/exercise_clips.json`
- Test: `ClipCatalogTest.kt`

**Interfaces:**
- Produces: en `exercise_clips.json`, `{ "clips": [...], "exercises": { "<id>": { "clip": "<id>", "equipment"?: [...], "params"?: {...} } } }`; `ClipLibrary.forExercise(id: String): Clip?`; clasificación de los 148 en clip propio o variante, en `docs/clips-ejercicios.md`.

- [ ] **Step 1: Pruebas que fallan:** todo id de `exercises` existe en el catálogo y todo clip al que apunta existe; todos los clips pasan `Clip.check` con lista vacía y `edgeStretch` en 31 instantes; los ejercicios sin clip coinciden exactamente con la lista `WITHOUT_CLIP` de la prueba (al principio, todos menos los cuatro de muestra).
- [ ] **Step 2–4:** fallan → implementar → verde. La hoja de contactos se genera sin móvil, con las cuentas de la app o las de `pesos.py`.
- [ ] **Step 5: Commit** — `feat(biblioteca): reparto de animaciones y hoja de revisión`

### Tasks 5–10: Animaciones por familias

Una tarea por familia, en este orden, cada una con su revisor:

| Tarea | Familia (`pattern`) | Ejercicios |
|---|---|---|
| 5 | SQUAT + LUNGE | 15 |
| 6 | HINGE | 13 |
| 7 | HORIZONTAL_PUSH + VERTICAL_PUSH | 25 |
| 8 | HORIZONTAL_PULL + VERTICAL_PULL | 16 |
| 9 | ISOLATION | 57 |
| 10 | CORE | 22 |

**Files:** Modify `assets/exercise_clips.json`, `WITHOUT_CLIP` en `ClipCatalogTest.kt`, `sin-animacion.md` en el espacio de trabajo.

**Interfaces:** Consumes: formato y hoja de contactos de la tarea 4; los pasos de cada ejercicio en `exercise_info.json`, que fijan agarre, postura y ángulos.

- [ ] **Step 1:** quitar los ejercicios de la familia de `WITHOUT_CLIP` y ver fallar `ClipCatalogTest`.
- [ ] **Step 2:** escribir los clips. Cada uno coincide con sus pasos; los pasos finales de «dejar la barra» quedan fuera del bucle. Hombro arriba: total 180 con la escápula; retracción ≤ 15.
- [ ] **Step 3:** `ClipCatalogTest` en verde.
- [ ] **Step 4:** hoja de contactos de todos en `clips/<familia>/` y mirarla: el cuerpo no atraviesa banco, barra ni suelo (la prueba no lo detecta), la barra sigue una trayectoria razonable, la postura es la correcta. Lo que no quede bien vuelve a `WITHOUT_CLIP` y a `sin-animacion.md` con el motivo.
- [ ] **Step 5: Commit** — `feat(biblioteca): animaciones de <familia>`

El revisor de cada familia mira **todas** las hojas de contactos con ojos de entrenador, además del JSON.

### Task 11: Cierre 2.7

**Files:** `android/app/build.gradle.kts` (versionCode 10, versionName "2.7"), `docs/ESTADO.md`, `docs/historial-sdd/biblioteca.md`; quitar «Animaciones de prueba» de Ajustes.

- [ ] **Step 1:** suites completas (JVM, instrumentadas tras arrancar el emulador en frío, Python).
- [ ] **Step 2:** actualizar 2.6 → 2.7 en el emulador con el perfil de prueba: entrenos, rutinas, rango y ajustes intactos.
- [ ] **Step 3:** revisión final con opus, una tanda de arreglos y su re-revisión.
- [ ] **Step 4:** `assembleRelease`, APK guardado en el espacio de trabajo, y lista para el usuario: textos por leer, 14 puntos debatibles, ejercicios sin animación y decisiones.
- [ ] **Step 5: Commit** — `chore(biblioteca): cierre de la versión 2.7`
