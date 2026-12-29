# Entrenamiento adaptado a molestias (versión 2.9): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que el cuestionario pregunte cuánto molesta cada zona y que, con «un poco», la rutina nueva use variantes suaves con menos series, menos peso y recorrido corto.

**Architecture:** el catálogo dice qué ejercicios son suaves para cada zona (`gentle`). Una función pura, `painFit`, decide si un ejercicio es normal, adaptado o excluido, y la usan el generador, las alternativas y las pantallas. La marca «adaptado» vive en la rutina (`adaptedFor`); el entreno en curso la lee de ahí, sin tocar la base de datos.

**Tech Stack:** Kotlin, Jetpack Compose, Room, kotlinx.serialization, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-29-molestias-design.md` (aprobado por el usuario el 2026-12-29).

## Tiempo estimado (trabajo de Claude, con pruebas y revisión)

| Tarea | Qué verá el usuario | Tiempo |
|---|---|---|
| 1. Catálogo | con «hombro» marcado, dejan de salir las flexiones con manos elevadas y las elevaciones laterales | 25 min |
| 2. Reglas y perfil | nada todavía | 20 min |
| 3. Generador | nada todavía | 30 min |
| 4. Pregunta y rutina propuesta | la pregunta nueva y la rutina suavizada | 35 min |
| 5. Rutina guardada y entreno | etiquetas, frases y consejo de peso | 40 min |
| 6. Revisión final y cierre 2.9 | APK listo | 1 h |
| **Total** | | **unas 3 h 30 min**, sin contar esperas por el límite de uso |

## Global Constraints

- **Puede haber un móvil real conectado con datos del usuario.** Todo `adb` con `-s emulator-5554`; Gradle con dispositivo, con `ANDROID_SERIAL=emulator-5554`. Si `emulator-5554` no sale en `adb devices`, no se ejecuta nada con dispositivo.
- Copia de trabajo `C:/Proyecto Gimnasio/.superpowers/wt-biblioteca`, rama `feat/molestias`. Sin `push`, sin fusiones, sin cambiar de rama, sin `git stash`. No borrar `.superpowers/sdd/`. Sin descargas ni uso de pago.
- **Las rutinas guardadas no cambian.** Solo se adaptan las rutinas nuevas del cuestionario. Los entrenos libres no se adaptan.
- Room sigue en la versión 6 y la copia de seguridad en el formato 5. Todo campo nuevo es opcional, con valor por defecto y al final de su clase (hay llamadas por posición).
- Adaptado = **2 series**; **12–15** repeticiones si es compuesto, **15–20** si no; por tiempo, **20–40 s**; descanso **90 s**. Tope por zona: **dos tercios** de las series de la rutina sin molestias, hacia abajo.
- Interfaz y comentarios en español, identificadores en inglés, solo kg, coma decimal. Nunca animar a probar el máximo ni a aguantar dolor, ni prometer que la molestia se cura antes.
- Los textos entre «» del plan son literales.
- Un solo proceso de Gradle a la vez, desde `android/`: `./gradlew --offline --max-workers=2 …`. Durante la tarea, solo las clases tocadas con `--tests`; la batería JVM entera (6–7 min, en segundo plano) una vez, antes del último commit de la tarea.
- Commits en español, terminados en `Co-Authored-By: Claude <modelo> <noreply@anthropic.com>` con el modelo que lo haga.
- Si una prueba existente falla por algo que el plan no nombra, no se afloja: parar e informar.

Rutas abreviadas: `…/` es `android/app/src/main/java/com/estudiosgym/app/`; las pruebas JVM están en `android/app/src/test/java/com/estudiosgym/app/`.

## Diferencias menores con el texto del diseño

- «…aunque otros también la usan» no concuerda con «el hombro» ni con varias zonas. Queda: «…, aunque otros también pueden notarse ahí.»
- Si hay una zona con «un poco» pero la rutina no lleva ningún ejercicio adaptado para ella (casi siempre pasa con la lumbar), «Hemos suavizado…» sería falso. Queda: «Hemos cambiado los ejercicios que más cargan la zona lumbar por otros.»
- «Súbelo solo si…» no vale para ejercicios sin peso: «Completaste todas las series. Sigue así mientras no moleste.»

## Review Focus

1. **Editar las respuestas con un perfil de la 2.8 que ya tenía molestias:** salen marcadas como «Bastante», se puede avanzar sin tocar nada y la rutina es la de siempre (tarea 4, `anOldProfileOpensAsStrong`).
2. **Dos zonas, una «un poco» y otra «bastante», que comparten ejercicio** (hombro y muñeca en las flexiones con manos elevadas): no sale (tarea 2, `aStrongZoneAlwaysWins`).
3. **Cambiar en la rutina un ejercicio adaptado por uno normal:** no debe quedarse la etiqueta ni las 2 series (tarea 5, `swappingOutOfAGentleExerciseGoesBackToNormal`).
4. **Borrar o editar la rutina con el entreno a medias:** el entreno sigue, sin etiqueta y sin cerrarse (tarea 5, `deletingTheRoutineKeepsTheAdaptedWorkout`).
5. **Letra al 200 % y 320 dp:** «Bastante, o es una lesión reciente» y las etiquetas se leen enteras (tareas 4 y 5, capturas).

---

### Task 1: Variantes suaves en el catálogo

**Files:**
- Modify: `…/domain/training/Exercise.kt`, `android/app/src/main/assets/exercises.json`, `android/app/src/main/assets/exercise_info.json`, `docs/catalogo-ejercicios.md`
- Test: `domain/training/ExerciseCatalogTest.kt`, `domain/training/GeneratorTest.kt`; `domain/training/RoutineSnapshot.kt` (temporal, no se versiona)

**Interfaces:**
- Produces: `Exercise.gentle: Map<PainZone, String> = emptyMap()`: zonas para las que es una variante suave, con su frase.

- [ ] **1.** Antes de tocar nada, `RoutineSnapshot` (prueba temporal) escribe en `.superpowers/sdd/2026-12-29-molestias/rutinas-2.8.txt` (en la carpeta principal) las rutinas de todas las combinaciones de `GeneratorTest.allCombinationsRespectConstraints`, una línea por perfil. Ejecutarla.
- [ ] **2.** Pruebas en rojo en `ExerciseCatalogTest`:

```kotlin
@Test fun gentleListIsTheApprovedOne() {
    val expected = mapOf(
        PainZone.SHOULDER to setOf("press-suelo-mancuernas", "press-pecho-maquina", "flexiones-inclinadas",
            "elevaciones-laterales", "elevaciones-laterales-polea", "elevaciones-laterales-maquina"),
        PainZone.ELBOW to setOf("curl-mancuernas", "extension-polea-cuerda"),
        PainZone.WRIST to setOf("flexiones-inclinadas"),
        PainZone.LOWER_BACK to setOf("hip-thrust-mancuerna", "pull-through"),
        PainZone.HIP to setOf("hip-thrust-maquina", "hip-thrust-mancuerna", "zancada-inversa"),
        PainZone.KNEE to setOf("prensa", "sentadilla-goblet", "sentadilla-aire", "sentadilla-pared"),
    )
    assertEquals(expected, PainZone.entries.associateWith { z -> catalog.all.filter { z in it.gentle }.map { it.id }.toSet() })
}

@Test fun gentleZonesAreAlsoStressedAndHaveText() = catalog.all.forEach { e ->
    assertTrue(e.id, e.stresses.containsAll(e.gentle.keys))
    assertTrue(e.id, e.gentle.values.none(String::isBlank))
}
```

- [ ] **3.** Añadir el campo y, en `exercises.json`, `gentle` con las frases literales de la tabla 4.4 del diseño (sin el «(*)»). `SHOULDER` entra en `stresses` de `flexiones-inclinadas` y de las tres elevaciones laterales.
- [ ] **4.** `ExerciseInfoTest.everyStressedJointIsNamedInTheCautions` pide nombrar el hombro en `elevaciones-laterales-polea`: añadir al final de su precaución «Si te molesta el hombro, sube menos.»
- [ ] **5.** Sustituir en `GeneratorTest` `shoulderPainStillGetsAChestExercise` (esa excepción ya no existe) por:

```kotlin
/** Con «bastante» no queda pecho directo y la app lo dice; las variantes suaves son para «un poco». */
@Test fun strongShoulderPainLeavesNoChestAndSaysSo() = Gear.entries.forEach { gear ->
    val p = profile(gear = gear, pains = setOf(PainZone.SHOULDER))
    val routine = generateRoutine(p, catalog)
    assertTrue("$gear", routine.days.flatMap { it.exercises }
        .none { contribution(catalog.find(it.exerciseId)!!, MuscleGroup.CHEST) == 1.0 })
    // Si otro ejercicio lo trabaja de paso, el aviso es de pocas series; si no, de que no hay ninguno.
    assertTrue("$gear", routineWarnings(routine, p, catalog).any {
        it == RoutineWarning.NoExercise(MuscleGroup.CHEST) || (it as? RoutineWarning.Shortfall)?.group == MuscleGroup.CHEST
    })
}
```

- [ ] **6.** Repetir `RoutineSnapshot` en otro archivo y comparar: solo pueden cambiar perfiles con molestia de hombro (solo o con todas las zonas). Cualquier otra diferencia es un fallo. Borrar `RoutineSnapshot` del árbol.
- [ ] **7.** `docs/catalogo-ejercicios.md`: «Carga» de los cuatro ejercicios y una tabla nueva «Variantes suaves» (zona, ejercicio, frase).
- [ ] **8.** `./gradlew --offline --max-workers=2 testDebugUnitTest`: 0 fallos. Commit `feat(molestias): variantes suaves en el catálogo y hombro en cuatro ejercicios`.

### Task 2: Cuánto molesta: perfil y reglas

**Files:**
- Create: `…/domain/training/PainAdaptation.kt`
- Modify: `…/domain/training/Profile.kt`, `…/domain/training/Routine.kt` (`RoutineExercise`, `eligible`)
- Test: `domain/training/PainAdaptationTest.kt` (nuevo), `domain/training/TrainingFixtures.kt`, `data/training/BackupTest.kt`

**Interfaces:**
- Consumes: `Exercise.gentle` (tarea 1).
- Produces:
  - `UserProfile.mildPains: Set<PainZone> = emptySet()`, último parámetro. `pains` sigue siendo **todas** las zonas marcadas.
  - `val UserProfile.mildZones: Set<PainZone>` (`mildPains` ∩ `pains`) y `val UserProfile.strongZones: Set<PainZone>` (`pains` − `mildPains`).
  - `RoutineExercise.adaptedFor: Set<PainZone> = emptySet()`, último parámetro.
  - `enum class PainFit { NORMAL, ADAPTED, EXCLUDED }`, `fun painFit(exercise: Exercise, profile: UserProfile): PainFit`.
  - `fun adaptedZones(exercise: Exercise, profile: UserProfile): Set<PainZone>`: vacío si no es `ADAPTED`.
  - `const val ADAPTED_SETS = 2`, `fun adaptedScheme(compound: Boolean, measure: Measure): RepScheme`.
  - `fun adaptedLabel(zones: Set<PainZone>): String` → «Adaptado: hombro y muñeca» (orden del enum; comas y una «y» final).
  - `fun adaptedTip(exercise: Exercise?, zones: Set<PainZone>): String`: frases de esas zonas, sin repetir, separadas por un espacio; vacío si no hay ejercicio.
  - En las pruebas, `profile(…, mildPains: Set<PainZone> = emptySet())`.

Reglas de `painFit`: alguna zona de `stresses` en `strongZones` → `EXCLUDED`; alguna en `mildZones` sin entrada en `gentle` → `EXCLUDED`; alguna en `mildZones` → `ADAPTED`; si no, `NORMAL`. `eligible` cambia su última condición por `painFit(exercise, profile) != PainFit.EXCLUDED`.

- [ ] **1.** Pruebas en rojo en `PainAdaptationTest`:

```kotlin
private fun fit(id: String, pains: Set<PainZone>, mild: Set<PainZone> = emptySet()) =
    painFit(catalog.find(id)!!, profile(pains = pains, mildPains = mild))

@Test fun mildAllowsOnlyGentleExercises() {
    val shoulder = setOf(PainZone.SHOULDER)
    assertEquals(PainFit.ADAPTED, fit("press-suelo-mancuernas", shoulder, shoulder))
    assertEquals(PainFit.EXCLUDED, fit("press-banca-mancuernas", shoulder, shoulder))
    assertEquals(PainFit.NORMAL, fit("sentadilla-goblet", shoulder, shoulder))
    assertEquals(PainFit.EXCLUDED, fit("press-suelo-mancuernas", shoulder))
}

@Test fun aStrongZoneAlwaysWins() {
    val both = setOf(PainZone.SHOULDER, PainZone.WRIST)
    assertEquals(PainFit.ADAPTED, fit("flexiones-inclinadas", both, both))
    assertEquals(PainFit.EXCLUDED, fit("flexiones-inclinadas", both, setOf(PainZone.SHOULDER)))
}

@Test fun aMildZoneThatIsNotMarkedCountsForNothing() =
    assertEquals(PainFit.NORMAL, fit("press-suelo-mancuernas", emptySet(), setOf(PainZone.SHOULDER)))

/** El historial se separa por rango: si coincidieran, los pesos suaves se mezclarían con los normales. */
@Test fun adaptedRangesNeverMatchANormalOne() {
    assertEquals(RepScheme(12, 15, 90), adaptedScheme(true, Measure.REPS))
    assertEquals(RepScheme(15, 20, 90), adaptedScheme(false, Measure.REPS))
    assertEquals(RepScheme(20, 40, 90), adaptedScheme(false, Measure.SECONDS))
    val normal = Goal.entries.flatMap { g -> Measure.entries.flatMap { m -> listOf(true, false).map { repScheme(g, it, m) } } }
        .map { it.repMin to it.repMax }
    listOf(12 to 15, 15 to 20, 20 to 40).forEach { assertFalse("$it", it in normal) }
}

@Test fun labelAndTip() {
    assertEquals("Adaptado: hombro y muñeca", adaptedLabel(setOf(PainZone.WRIST, PainZone.SHOULDER)))
    assertEquals("Agarra el borde del apoyo para doblar menos la muñeca.",
        adaptedTip(catalog.find("flexiones-inclinadas"), setOf(PainZone.WRIST)))
    assertEquals("", adaptedTip(null, setOf(PainZone.WRIST)))
}
```

- [ ] **2.** Pruebas en rojo en `BackupTest`: `oldProfileWithPainsReadsAsStrong` (el JSON de `backupWithoutCompareAsStillReads` con `"pains":["KNEE"]` da `mildPains` vacío y `strongZones == setOf(KNEE)`); `mildPainsAndAdaptedForSurviveABackup` (perfil y rutina con ambos campos se leen iguales y `format` sigue siendo 5).
- [ ] **3.** Verlas fallar, implementar y pasar: `./gradlew --offline --max-workers=2 testDebugUnitTest --tests "*PainAdaptationTest" --tests "*BackupTest" --tests "*GeneratorTest"`.
- [ ] **4.** Batería JVM entera: 0 fallos. Commit `feat(molestias): reglas de «un poco» y «bastante» en el perfil`.

### Task 3: El generador adapta y respeta el tope

**Files:**
- Modify: `…/domain/training/Generator.kt`, `…/domain/training/Routine.kt` (`RoutineWarning`, `routineWarnings`)
- Test: `domain/training/AdaptedRoutineTest.kt` (nuevo)

**Interfaces:**
- Consumes: todo lo de la tarea 2.
- Produces: `generateRoutine(profile, catalog)` con la misma firma; `RoutineWarning.Shortfall(group, planned, target, reducedByPain: Boolean = false)`.

Cambios en el generador, y solo estos:
- La función actual pasa a privada con un parámetro más, `caps: Map<PainZone, Int>`. `generateRoutine` la llama con `caps` vacío si no hay `mildZones`; si las hay, genera primero la rutina con `pains` y `mildPains` vacíos y pone como tope de cada zona `series semanales de los ejercicios con esa zona en stresses * 2 / 3` (división entera).
- `entry` de un ejercicio `ADAPTED`: `adaptedScheme` y `adaptedFor = adaptedZones(…)`.
- `fits` de un `ADAPTED`: además, para cada una de sus zonas, series adaptadas ya puestas en la semana + las nuevas ≤ tope.
- Series que cuentan para `score` y para descontar `deficit`: `sets * 1,5` si es `ADAPTED`; `sets` si no. El límite de 10 series por día, el tiempo y `weeklySets` usan las series reales.
- Elección en cada turno: primero compiten juntos los normales a 3 series y los adaptados a `ADAPTED_SETS`; si no cabe ninguno, los normales a 2. Orden: puntuación, **a igualdad el normal antes que el adaptado**, y después lo de hoy (compuesto primero, orden del catálogo).

`reducedByPain` es verdadero si la rutina lleva algún ejercicio con `adaptedFor` no vacío y `contribution == 1.0` para ese grupo.

- [ ] **1.** Pruebas en rojo en `AdaptedRoutineTest`. Función auxiliar `zoneSets(routine, zone)`: series semanales de los ejercicios con esa zona en `stresses`.

```kotlin
private fun check(zones: Set<PainZone>) {
    for (days in listOf(2, 4, 6)) for (minutes in listOf(30, 60, 90)) for (level in Level.entries)
        for (gear in Gear.entries) for (goal in listOf(Goal.MUSCLE, Goal.STRENGTH, Goal.FITNESS)) {
            val p = profile(days, minutes, level, gear, goal, zones, mildPains = zones)
            val routine = generateRoutine(p, catalog)
            val normal = generateRoutine(p.copy(pains = emptySet(), mildPains = emptySet()), catalog)
            zones.forEach { assertTrue("$p $it", zoneSets(routine, it) <= zoneSets(normal, it) * 2 / 3) }
            routine.days.forEach { day ->
                assertTrue("$p", day.exercises.isNotEmpty() && estimateMinutes(day, catalog) <= minutes)
                day.exercises.forEach { e ->
                    val exercise = catalog.find(e.exerciseId)!!
                    assertEquals("$p ${e.exerciseId}", adaptedZones(exercise, p), e.adaptedFor)
                    assertTrue("$p ${e.exerciseId}", painFit(exercise, p) != PainFit.EXCLUDED)
                    if (e.adaptedFor.isNotEmpty()) assertEquals(
                        RepScheme(e.repMin, e.repMax, e.restSeconds) to e.sets,
                        adaptedScheme(exercise.compound, exercise.measure) to 2,
                    )
                }
            }
        }
}
// Una prueba por zona (shoulder(), elbow(), wrist(), lowerBack(), hip(), knee()) y otra con los 15 pares.

@Test fun theExampleOfTheDesign() {
    val p = profile(3, 60, Level.BEGINNER, Gear.BASIC_GYM, pains = setOf(SHOULDER), mildPains = setOf(SHOULDER))
    val routine = generateRoutine(p, catalog)
    assertEquals(
        listOf("remo-mancuerna-una-mano", "jalon-pecho", "crunch-polea", "curl-barra",
            "peso-muerto-rumano-mancuernas", "press-suelo-mancuernas").toSet(),
        routine.days[0].exercises.map { it.exerciseId }.toSet(),
    )
    assertEquals(4.0, weeklySets(routine, catalog)[MuscleGroup.CHEST]!!, 0.0)
    val chest = routineWarnings(routine, p, catalog).filterIsInstance<RoutineWarning.Shortfall>().single { it.group == MuscleGroup.CHEST }
    assertTrue(chest.reducedByPain)
}

@Test fun noMuscleIsLeftOutAtHomeOrInTheGym() = Gear.entries.forEach { gear -> PainZone.entries.forEach { zone ->
    fun without(p: UserProfile) = TARGET_GROUPS.filter { g -> catalog.all.none { eligible(it, p) && contribution(it, g) == 1.0 } }
    val base = profile(level = Level.BEGINNER, gear = gear)
    val lost = without(base.copy(pains = setOf(zone), mildPains = setOf(zone))) - without(base).toSet()
    val expected = if (gear == Gear.BODYWEIGHT && zone == PainZone.WRIST) listOf(MuscleGroup.TRICEPS) else emptyList()
    assertEquals("$gear $zone", expected, lost)
} }
```

- [ ] **2.** Verlas fallar, implementar y pasar con `--tests "*AdaptedRoutineTest" --tests "*GeneratorTest"`. Si `AdaptedRoutineTest` pasa de 90 s, avisar; no recortar combinaciones por cuenta propia.
- [ ] **3.** Repetir la comparación con `rutinas-2.8.txt` de la tarea 1 (perfiles sin `mildPains`): las mismas diferencias que allí y ninguna más.
- [ ] **4.** Batería JVM entera: 0 fallos. Commit `feat(molestias): las rutinas nuevas suavizan la zona y nunca pasan del tope`.

### Task 4: La pregunta y la rutina propuesta

**Files:**
- Create: `…/ui/components/AdaptedNote.kt`, `…/ui/profile/PainTexts.kt`
- Modify: `…/domain/training/Questionnaire.kt`, `…/ui/profile/QuestionnaireScreen.kt`, `…/ui/profile/RoutinePreviewScreen.kt`
- Test: `domain/training/QuestionnaireTest.kt`, `ui/profile/PainTextsTest.kt` (nuevo), `ui/profile/QuestionnaireViewModelTest.kt`

**Interfaces:**
- Consumes: `adaptedLabel`, `adaptedTip`, `mildZones`, `strongZones`, `Shortfall.reducedByPain`.
- Produces:
  - `enum class PainLevel(val label: String) { MILD("Un poco: lo noto, pero lo muevo bien"), STRONG("Bastante, o es una lesión reciente") }` en `Questionnaire.kt`.
  - `Answers.painLevels: Map<PainZone, PainLevel> = emptyMap()`, `fun Answers.togglePain(zone: PainZone): Answers` (desmarcar borra su nivel), `fun Answers.withoutPains(): Answers`, `fun Answers.withPainLevel(zone: PainZone, level: PainLevel): Answers`.
  - `fun painNotices(profile: UserProfile, routine: Routine): List<String>` en `PainTexts.kt`; `warningText` se queda donde está.
  - `@Composable fun AdaptedNote(exercise: Exercise?, zones: Set<PainZone>, modifier: Modifier = Modifier)`: etiqueta con fondo `secondaryContainer` y, debajo, la frase en `bodySmall`; no dibuja nada si `zones` está vacío.

Reglas: `canAdvance(PAINS)` exige `pains != null` y un nivel en cada zona marcada; `toProfile` da `null` si falta alguno; `answersFrom` pone `MILD` a `mildZones` y `STRONG` al resto.

- [ ] **1.** Pruebas en rojo en `QuestionnaireTest`:

```kotlin
@Test fun everyMarkedZoneNeedsItsLevel() {
    val marked = complete.togglePain(PainZone.KNEE)
    assertFalse(canAdvance(Step.PAINS, marked))
    assertEquals(null, toProfile(marked))
    val answered = marked.withPainLevel(PainZone.KNEE, PainLevel.MILD)
    assertTrue(canAdvance(Step.PAINS, answered))
    assertEquals(setOf(PainZone.KNEE), toProfile(answered)!!.mildPains)
    // Volver a marcarla pregunta de nuevo.
    assertFalse(canAdvance(Step.PAINS, answered.togglePain(PainZone.KNEE).togglePain(PainZone.KNEE)))
    assertEquals(emptySet<PainZone>(), toProfile(answered.withoutPains())!!.pains)
}

@Test fun anOldProfileOpensAsStrong() {
    val old = toProfile(complete)!!.copy(pains = setOf(PainZone.SHOULDER))
    val again = answersFrom(old)
    assertEquals(mapOf(PainZone.SHOULDER to PainLevel.STRONG), again.painLevels)
    assertTrue(canAdvance(Step.PAINS, again))
    assertEquals(old, toProfile(again))
}
```

- [ ] **2.** Pruebas en rojo en `PainTextsTest`. `painNotices` devuelve, en este orden y solo lo que toque:
  - Con algún ejercicio adaptado para zonas leves: «Hemos suavizado los ejercicios de hombro y rodilla.»
  - Zonas leves sin ninguno adaptado: «Hemos cambiado los ejercicios que más cargan la zona lumbar por otros.»
  - Si hay zonas leves: «Una molestia leve que no va a más es aceptable. Para si aumenta, o si al día siguiente estás peor.»
  - Zonas fuertes: «Hemos quitado los ejercicios que más cargan la rodilla, aunque otros también pueden notarse ahí. Si algo duele, para. Antes de seguir, consulta a un profesional.»
  - Si hay alguna molestia: «Ve al médico si no mejora en dos semanas, si te impide tu vida normal o dormir, o si la zona está hinchada y caliente. Ve a urgencias si fue tras un golpe fuerte, no puedes apoyar el peso o has perdido sensibilidad.»

  Artículos: el hombro, el codo, la muñeca, la zona lumbar, la cadera, la rodilla. Casos: ninguna molestia (lista vacía), una leve, una fuerte, leve y fuerte a la vez, y lumbar leve sin adaptados. Además, `warningText(Shortfall(CHEST, 4.0, 8, reducedByPain = true))` = «Pecho: 4 series por semana, menos a propósito por tu molestia».
- [ ] **3.** Implementar y pasar con `--tests "*QuestionnaireTest" --tests "*PainTextsTest" --tests "*QuestionnaireViewModelTest"`.
- [ ] **4.** Pantalla de la pregunta: bajo cada zona marcada, sus dos opciones como botones de opción, sangradas 32 dp, sin ninguna elegida. La fila entera se puede tocar y TalkBack lee zona y opción («Hombro: Un poco…»).
- [ ] **5.** Rutina propuesta: los avisos de `painNotices` van **arriba**, en una `NoticeCard`, y sustituyen al texto de molestias de abajo; `AdaptedNote` bajo cada ejercicio adaptado.
- [ ] **6.** Emulador (`tools/emulador/ui.py`, `ANDROID_SERIAL=emulator-5554`): capturas de la pregunta y de la propuesta, a 100 % y a 200 % de letra con 320 dp (`wm size 640x1280`, `wm density 320`; al terminar, `wm size reset`, `wm density reset` y letra a 1.0). **El controlador se las enseña al usuario.**
- [ ] **7.** Batería JVM entera: 0 fallos. Commit `feat(molestias): el cuestionario pregunta cuánto molesta y la propuesta lo explica`.

### Task 5: Rutina guardada y entreno

**Files:**
- Modify: `…/domain/training/RoutineEdit.kt` (`replaceExercise`), `…/domain/training/Progression.kt` (`suggest`), `…/data/training/TrainingModels.kt`, `…/data/training/TrainingRepository.kt`, `…/ui/routine/RoutineScreen.kt`, `…/ui/routine/ExercisePickerScreen.kt`, `…/ui/workout/WorkoutScreen.kt`
- Test: `domain/training/ProgressionTest.kt`, `domain/training/RoutineEditTest.kt`, `domain/training/PainAdaptationTest.kt`, `androidTest/…/data/training/TrainingRepositoryTest.kt`

**Interfaces:**
- Consumes: `RoutineExercise.adaptedFor`, `adaptedScheme`, `AdaptedNote`.
- Produces: `suggest(…, adapted: Boolean = false)`, último parámetro; `SessionExercise.adaptedFor: Set<PainZone> = emptySet()`, último parámetro; `fun painTags(exercise: Exercise, profile: UserProfile?): Pair<List<PainZone>, List<PainZone>>` en `PainAdaptation.kt` (suaves y cargadas).

`suggest` con `adapted`:
- Primera vez, con peso: `weightKg = null`, «Elige un peso con el que llegues a $repMax repeticiones sin que moleste y pudiendo hacer 3 o 4 más.» Sin peso: «Haz hasta $repMax sin que moleste y sin llegar al límite.» Por tiempo: «Aguanta hasta $repMax segundos mientras no moleste.»
- Todas las series completas: **mismo peso**, `reps = repMax` en todas, y:
  - con peso: «Completaste todas las series. Súbelo solo si no te ha molestado, tampoco al día siguiente.»
  - peso corporal con lastre posible: «Completaste todas las series. Añade lastre solo si no te ha molestado, tampoco al día siguiente.»
  - con ayuda: «Completaste todas las series. Reduce la ayuda solo si no te ha molestado, tampoco al día siguiente.»
  - sin peso ni lastre: «Completaste todas las series. Sigue así mientras no moleste.» Nunca propone la variante más difícil.
- Las demás reglas (tres semanas sin hacerlo, dos sesiones flojas, sumar repeticiones) no cambian.

`replaceExercise` sobre un ejercicio con `adaptedFor`: si el nuevo tiene **todas** esas zonas en `gentle`, conserva `adaptedFor` y las series, y toma `adaptedScheme` del nuevo; si no, queda como un ejercicio recién añadido (`entryFor` con 3 series y sin `adaptedFor`). Sobre uno normal, igual que hoy.

En el repositorio, solo para el entreno en curso y con `routineId`: `adaptedFor` es el de la entrada de esa rutina con el mismo `exerciseId`, `repMin` y `repMax`; si no hay, vacío. `HistoryKey` incluye si está adaptado, y `insertPlannedSets` también lo pasa a `fromHistory`.

- [ ] **1.** Pruebas en rojo en `ProgressionTest`:

```kotlin
private val floorPress = catalog.find("press-suelo-mancuernas")!!
private fun adapted(exercise: Exercise, vararg history: Performance) =
    suggest(exercise, exercise.increment, history.toList(), 12, 15, 2, today, adapted = true)

@Test fun adaptedKeepsTheWeightAndLetsTheUserDecide() {
    val s = adapted(floorPress, perf(10.0, 15, 15, min = 12, max = 15, planned = 2))
    assertEquals(10.0, s.weightKg!!, 0.0)
    assertEquals(listOf(15, 15), s.reps)
    assertEquals("Completaste todas las series. Súbelo solo si no te ha molestado, tampoco al día siguiente.", s.reason)
}

@Test fun ifTheUserRaisesTheWeightItCarriesOnFromThere() =
    assertEquals(12.0, adapted(floorPress, perf(12.0, 12, 12, min = 12, max = 15, planned = 2)).weightKg!!, 0.0)

@Test fun adaptedFirstTimeProposesNoWeight() {
    val s = adapted(floorPress, perf(30.0, 10, 10, 10))
    assertEquals(null, s.weightKg)
    assertEquals("Elige un peso con el que llegues a 15 repeticiones sin que moleste y pudiendo hacer 3 o 4 más.", s.reason)
}

@Test fun adaptedNeverSuggestsAHarderVariant() =
    assertEquals("Completaste todas las series. Sigue así mientras no moleste.",
        adapted(airSquat, perf(0.0, 15, 15, min = 12, max = 15, planned = 2)).reason)
```

- [ ] **2.** Pruebas en rojo en `RoutineEditTest`, con una rutina cuyo único ejercicio es `RoutineExercise("press-suelo-mancuernas", 2, 12, 15, 90, adaptedFor = setOf(PainZone.SHOULDER))` y objetivo `MUSCLE`:
  - `swappingBetweenGentleExercisesKeepsTheAdaptation`: a `elevaciones-laterales` → 2 series, 15–20, 90 s, `adaptedFor` igual.
  - `swappingOutOfAGentleExerciseGoesBackToNormal`: a `press-banca-mancuernas` → 3 series, 6–10, 150 s, `adaptedFor` vacío.
  - `editingSetsAndRangeKeepsTheLabel`: `updateExercise` con 3 series conserva `adaptedFor`.
- [ ] **3.** Prueba en rojo de `painTags` en `PainAdaptationTest`: con hombro leve, `press-suelo-mancuernas` da suaves `[SHOULDER]` y cargadas `[]`; `press-banca-barra`, suaves `[]` y cargadas `[SHOULDER]`; con hombro fuerte, el press en el suelo da cargadas `[SHOULDER]`; sin perfil, las dos vacías.
- [ ] **4.** Implementar la lógica y pasar con `--tests "*ProgressionTest" --tests "*RoutineEditTest" --tests "*PainAdaptationTest"`.
- [ ] **5.** Pruebas instrumentadas en rojo en `TrainingRepositoryTest`: `adaptedExerciseIsMarkedInTheActiveWorkout` (rutina con el press en el suelo adaptado: `adaptedFor == setOf(SHOULDER)` y la frase de primera vez; en `session(id)` de un entreno terminado, vacío); `deletingTheRoutineKeepsTheAdaptedWorkout` (empezar, borrar la rutina con `editRoutine`, apuntar una serie: el entreno sigue con sus series y `adaptedFor` vacío); `savedRoutinesAreUntouchedWhenAnAdaptedOneIsAdded` (`saveProfileAndAppendRoutines` con molestia leve: las rutinas anteriores, idénticas). Implementar y pasar con `ANDROID_SERIAL=emulator-5554 ./gradlew --offline --max-workers=2 connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.estudiosgym.app.data.training.TrainingRepositoryTest`.
- [ ] **6.** Pantallas: `AdaptedNote` bajo el nombre del ejercicio en la rutina y en el entreno. En la lista de ejercicios, «Suave para hombro» en `onSurfaceVariant` y «Carga hombro» como hoy; si hay de los dos, dos líneas.
- [ ] **7.** Emulador: crear una rutina adaptada, hacer dos entrenos completándola y capturar la rutina, el entreno (primera vez y tras completar) y la lista, a 100 % y a 200 % con 320 dp (y restablecer). **El controlador se las enseña al usuario.**
- [ ] **8.** Batería JVM entera: 0 fallos. Commit `feat(molestias): la rutina y el entreno enseñan lo adaptado y el peso lo decide el usuario`.

### Task 6: Revisión final y cierre de la 2.9

**Files:** `android/app/build.gradle.kts`, `docs/ESTADO.md`, `docs/pendientes.md`, `docs/historial-sdd/molestias.md`

- [ ] **1.** Revisión final de `feat/anatomia2..HEAD` con `opus`, con el diseño delante, y una tanda de arreglos.
- [ ] **2.** `versionCode = 12`, `versionName = "2.9"`.
- [ ] **3.** Batería JVM entera: 0 fallos. Emulador arrancado en frío y batería instrumentada entera: 0 fallos (los avisos de primera vez de `RoutinesFlowTest`, atendidos antes; `pendientes.md` §7).
- [ ] **4.** `assembleRelease`; misma firma que `EstudiosGym-2.8.apk` (`apksigner verify --print-certs` en los dos); copia en `C:/Proyecto Gimnasio/.superpowers/sdd/2026-12-29-molestias/apk/EstudiosGym-2.9.apk`.
- [ ] **5.** En el emulador: instalar la 2.8 con un perfil con molestia de rodilla, rutinas y un entreno a medias; exportar; instalar la 2.9 encima (`install -r`); exportar otra vez. Rutinas y entrenos idénticos; al cambiar las respuestas, la rodilla sale como «Bastante».
- [ ] **6.** `ESTADO.md` (§4i, ramas, cómo seguir), `pendientes.md` (§9 cerrado; límites del diseño §7 como pendientes) e historial con cada decisión y su coste. Commit. Sin `push` ni instalar en el móvil del usuario.
