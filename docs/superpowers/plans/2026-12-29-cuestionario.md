# Cuestionario ampliado (versión 2.10): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que el cuestionario admita varios objetivos, no tener peso objetivo, sesiones de 30 a 150 minutos, días por si acaso, intensidad, músculos que no se entrenan y cardio, y que las rutinas nuevas lo cumplan.

**Architecture:** `generateRoutine` sigue haciendo solo los días seguros de pesas. Una función nueva, `proposeRoutine`, le añade el cardio, los días extra y la rutina de cardio. El cardio es un ejercicio más del catálogo, sin músculos y con una medida nueva, `MINUTES`, que se guarda donde van las repeticiones.

**Tech Stack:** Kotlin, Jetpack Compose, Room, kotlinx.serialization, JUnit 4.

**Estado: APROBADO por el usuario el 2026-12-29.** Sin programar: espera a que se cierre la 2.9.

**Spec:** `docs/superpowers/specs/2026-12-29-cuestionario-design.md` (aprobado por el usuario el 2026-12-29). Hay que leerlo junto con este plan.

## Antes de empezar

No se programa nada hasta que se cumplan **las dos** condiciones:

1. El usuario ha dado el visto bueno a este plan.
2. La 2.9 está cerrada: última tarea de `plans/2026-12-29-molestias.md` hecha, `versionName = "2.9"` en `feat/molestias` y `ESTADO.md` al día.

Entonces, en esta copia: `git switch -c feat/cuestionario feat/molestias` y `git cherry-pick 7619af3..claude/cuestionario-5b537e` (solo trae estos documentos). Después, comprobar que existen con esta forma los nombres de la 2.9 que usa el plan: `painFit`, `PainFit`, `adaptedScheme`, `RoutineExercise.adaptedFor`, `UserProfile.mildPains`, `Answers.painLevels`, `painNotices`, `SessionExercise.adaptedFor`. Si alguno cambió, se corrige el plan antes de programar.

## Tiempo estimado (trabajo de Claude, con pruebas y revisión)

| Tarea | Qué verá el usuario | Tiempo |
|---|---|---|
| 1. Perfil, reglas y copia de seguridad | nada todavía | 40 min |
| 2. Cuestionario | **las pantallas nuevas (capturas)** | 50 min |
| 3. Generador: sesiones largas, exclusiones y extra | nada todavía | 50 min |
| 4. Ejercicios de cardio y medida en minutos | los ocho en la biblioteca | 50 min |
| 5. La propuesta completa | la rutina con cardio y día extra | 45 min |
| 6. Cardio en la rutina, el entreno y las estadísticas | apuntar minutos | 50 min |
| 7. Revisión final y cierre 2.10 | APK listo | 1 h |
| **Total** | | **unas 6 h**, sin contar esperas por el límite de uso |

Es una estimación a partir de la que se hizo para la 2.9, no una medida.

## Global Constraints

- **Puede haber un móvil real conectado con datos del usuario.** Todo `adb` con `-s emulator-5554`; Gradle con dispositivo, con `ANDROID_SERIAL=emulator-5554`. Si `emulator-5554` no sale en `adb devices`, no se ejecuta nada con dispositivo. El emulador puede estar usándolo otra conversación: preguntar antes.
- Sin `push`, sin fusiones, sin `git stash`. No tocar `feat/molestias` ni `.superpowers/wt-biblioteca`. No borrar `.superpowers/sdd/`. Sin descargas, sin uso de pago, sin red, permisos ni dependencias nuevas.
- **Las rutinas guardadas no cambian.** Con un solo objetivo, hasta 90 minutos, `AUTO`, sin extras, exclusiones ni cardio, la rutina propuesta es **idéntica a la de la 2.9**.
- Room sigue en la versión 6. La copia de seguridad pasa al **formato 6**; las del 1 al 5 se abren igual.
- Todo campo nuevo es opcional, con valor por defecto y **al final** de su clase (hay llamadas por posición).
- Las cuatro respuestas de objetivo **no se tocan** y no se añade ninguna. Las repeticiones se llaman «Intensidad».
- Interfaz y comentarios en español, identificadores en inglés, solo kg, coma decimal. Nunca animar a probar el máximo. Los textos entre «» son literales.
- Un solo proceso de Gradle a la vez, desde `android/`: `./gradlew --offline --max-workers=2 …`. Durante la tarea, solo las clases tocadas con `--tests`; la batería JVM entera, en segundo plano, una vez antes del último commit de cada tarea. Ninguna clase de prueba nueva debe pasar de 60 s.
- Commits en español, terminados en `Co-Authored-By: Claude <modelo> <noreply@anthropic.com>`.
- Si falla una prueba existente por algo que el plan no nombra, no se afloja: parar e informar.
- En `android/local.properties` (no versionado) puede faltar `sdk.dir`.

Rutas abreviadas: `…/` es `android/app/src/main/java/com/estudiosgym/app/`; las pruebas JVM están en `android/app/src/test/java/com/estudiosgym/app/`. Registro en `C:/Proyecto Gimnasio/.superpowers/sdd/2026-12-29-cuestionario/` (`REG`).

## Review Focus

1. **Volver atrás y acortar la sesión tras elegir el cardio:** se borra solo lo que ya no vale y no se puede avanzar sin contestarlo (tarea 2, `shorterSessionsClearTheCardioThatNoLongerFits`).
2. **Sugerencias apagadas en los ajustes:** la fila de cardio nace con peso 0 y se puede marcar como hecha (tarea 6, `cardioCanBeCompletedWithSuggestionsOff`).
3. **Cambiar cardio por pesas, o al revés, en la rutina y en el entreno:** 3 series normales o 1 fila de minutos, nunca «3 × 20 min» ni una serie de 20 repeticiones (tarea 6, `swappingBetweenCardioAndWeightsStartsFresh`).
4. **«Más volumen» en una rutina con cardio:** no añade series al cardio (tarea 6, `volumeChangesLeaveCardioAlone`).
5. **Un entreno solo de cardio:** se guarda y en el historial no sale como «1 serie» ni «0 series» (tarea 6, `aCardioOnlyWorkoutIsKept`).

---

### Task 1: Perfil, reglas y copia de seguridad

**Files:**
- Modify: `…/domain/training/Profile.kt`, `Routine.kt`, `RoutineEdit.kt`; `…/data/training/Backup.kt`, `TrainingRepository.kt`; `…/ui/routine/RoutineViewModel.kt`, `RoutineScreen.kt`; `…/ui/profile/RoutinePreviewScreen.kt`
- Test: `domain/training/ProfileTest.kt`, `domain/training/TrainingRulesTest.kt` (nuevo), `domain/training/RoutineEditTest.kt`, `data/training/BackupTest.kt`, `TrainingFixtures.kt`; `RoutineSnapshot.kt` (temporal, no se versiona)

**Interfaces:**
- Produces, en `Profile.kt`:
  - `enum class Intensity(val label: String)`: `AUTO` «Que decida la app según mis objetivos», `LOW_REPS` «Pocas repeticiones y más peso», `MEDIUM_REPS` «Repeticiones medias», `HIGH_REPS` «Muchas repeticiones y menos peso».
  - `enum class CardioPlace(val label: String)`: `START` «Al empezar», `END` «Al terminar las pesas», `OWN_DAYS` «En días aparte».
  - `enum class CardioEffort(val label: String)`: `EASY` «Suave», `MODERATE` «Media», `HARD` «Fuerte».
  - `@Serializable data class CardioPlan(val place: CardioPlace, val minutes: Int, val effort: CardioEffort, val daysPerWeek: Int = 0)`; `daysPerWeek` solo con `OWN_DAYS`.
  - En `UserProfile`: `targetWeightKg: Double?`, y al final `goals: Set<Goal> = emptySet()`, `intensity: Intensity = Intensity.AUTO`, `extraDays: Int = 0`, `excluded: Set<MuscleGroup> = emptySet()`, `cardio: CardioPlan? = null`.
  - `val UserProfile.allGoals: Set<Goal>` (`goals`, o `setOf(goal)` si está vacío), `val UserProfile.excludedGroups: Set<MuscleGroup>` (`excluded − priorities`), `val UserProfile.weightMinutes: Int` (`minutesPerSession`, menos `cardio.minutes + 1` si el cardio va en `START` o `END`), `val UserProfile.style: TrainingStyle`.
  - `fun targetNotice(goals: Set<Goal>, currentKg: Double, targetKg: Double?): String?`
- Produces, en `Routine.kt`: `data class TrainingStyle(val goals: Set<Goal>, val intensity: Intensity = Intensity.AUTO)` con `constructor(goal: Goal)`; `fun repScheme(style: TrainingStyle, compound: Boolean, measure: Measure = Measure.REPS): RepScheme`. La versión con `Goal` se queda y llama a esta.
- `addExercise` y `replaceExercise` cambian `goal: Goal` por `style: TrainingStyle`; `RoutineState.goal` pasa a `style`. En las pruebas existentes solo se envuelve: `TrainingStyle(Goal.MUSCLE)`.

**Reglas**
- `repScheme`, por orden: por tiempo, 20–60 s y 60 s; `LOW_REPS` 3–6/180 y 6–10/120; `MEDIUM_REPS` 6–10/150 y 10–15/90; `HIGH_REPS` 12–20/90 y 15–25/60 (grande y pequeño). `AUTO`: fuerza con músculo o grasa, grandes como `LOW_REPS` y pequeños como `MEDIUM_REPS`; fuerza sin ellos, como `LOW_REPS`; solo `FITNESS`, 8–12/90 y 10–15/60; el resto, como `MEDIUM_REPS`.
- `weeklyTargets`: la base menor de `FITNESS` solo si es el único objetivo. Con `weightMinutes > 90`, base × 1,25 redondeada (8→10, 12→15, 16→20). El +4 de prioritario va después. Los excluidos no están en el mapa.
- `eligible`: además, `exercise.primary.firstOrNull()?.group !in profile.excludedGroups`.
- `estimateMinutes`: una serie de repeticiones cuenta 55 s, no 40, si `repMax >= 20` y `adaptedFor` está vacío.
- `targetNotice`: sin peso objetivo, null. El aviso de músculo, solo si no está también `FAT_LOSS`; el de grasa, solo si no está también `MUSCLE`.
- `Backup`: `FORMAT = 6`. `valid` acepta `targetWeightKg` null y exige `extraDays in 0..2`, `daysPerWeek + extraDays <= 6`, `excluded.size <= 5` y, con cardio, `minutes in 10..60` y `daysPerWeek in 0..3`.

- [ ] **1.** Antes de tocar nada, `RoutineSnapshot` escribe en `REG/rutinas-2.9.txt` una línea por perfil con la rutina de todas las combinaciones de `GeneratorTest.allCombinationsRespectConstraints`, más las mismas con cada zona como leve (`mildPains`). Ejecutarla.
- [ ] **2.** Pruebas en rojo en `TrainingRulesTest`:

```kotlin
private fun range(intensity: Intensity, vararg goals: Goal) = listOf(true, false).map { compound ->
    repScheme(TrainingStyle(goals.toSet(), intensity), compound).let { Triple(it.repMin, it.repMax, it.restSeconds) }
}

@Test fun oneGoalIsWhatItWas() {
    assertEquals(listOf(Triple(6, 10, 150), Triple(10, 15, 90)), range(AUTO, MUSCLE))
    assertEquals(listOf(Triple(6, 10, 150), Triple(10, 15, 90)), range(AUTO, FAT_LOSS))
    assertEquals(listOf(Triple(3, 6, 180), Triple(6, 10, 120)), range(AUTO, STRENGTH))
    assertEquals(listOf(Triple(8, 12, 90), Triple(10, 15, 60)), range(AUTO, FITNESS))
}

@Test fun severalGoalsAreCombined() {
    assertEquals(range(AUTO, MUSCLE), range(AUTO, MUSCLE, FAT_LOSS, FITNESS))
    assertEquals(range(AUTO, STRENGTH), range(AUTO, STRENGTH, FITNESS))
    assertEquals(listOf(Triple(3, 6, 180), Triple(10, 15, 90)), range(AUTO, STRENGTH, MUSCLE))
}

@Test fun theChosenIntensityWins() {
    assertEquals(listOf(Triple(12, 20, 90), Triple(15, 25, 60)), range(HIGH_REPS, STRENGTH))
    assertEquals(range(AUTO, STRENGTH), range(LOW_REPS, FITNESS))
    assertEquals(RepScheme(20, 60, 60), repScheme(TrainingStyle(setOf(STRENGTH), HIGH_REPS), false, Measure.SECONDS))
}

/** Si coincidieran, la app mezclaría los pesos suaves con los normales. */
@Test fun noIntensityMatchesTheAdaptedRanges() {
    val adapted = listOf(true, false).map { adaptedScheme(it, Measure.REPS).let { s -> s.repMin to s.repMax } }
    Intensity.entries.forEach { i -> range(i, MUSCLE).forEach { assertFalse("$i", (it.first to it.second) in adapted) } }
}

@Test fun longSessionsRaiseTheWeeklyTargetAndExcludedMusclesHaveNone() {
    assertEquals(12, weeklyTargets(profile(minutes = 90))[MuscleGroup.CHEST])
    assertEquals(15, weeklyTargets(profile(minutes = 105))[MuscleGroup.CHEST])
    val withCardio = profile(minutes = 105).copy(cardio = CardioPlan(CardioPlace.END, 15, CardioEffort.EASY))
    assertEquals(89, withCardio.weightMinutes)
    assertEquals(12, weeklyTargets(withCardio)[MuscleGroup.CHEST])
    val noArms = profile().copy(excluded = setOf(MuscleGroup.TRICEPS))
    assertFalse(MuscleGroup.TRICEPS in weeklyTargets(noArms))
    assertFalse(eligible(catalog.find("patada-triceps")!!, noArms))
    assertTrue(eligible(catalog.find("press-banca-barra")!!, noArms))
}
```

- [ ] **3.** Pruebas en rojo en `ProfileTest`: `noTargetMeansNoNotice` (null en los cuatro objetivos) y `muscleAndFatLossTogetherDoNotComplainAboutTheTarget` (80 → 70 kg con los dos, null; solo músculo, aviso). En `BackupTest`: `aFormat5BackupStillReads` (`"format":5` con el JSON de `backupWithoutCompareAsStillReads`: `allGoals == setOf(MUSCLE)`, `intensity == AUTO`, `targetWeightKg == 75.0`, `cardio == null`), `theNewAnswersSurviveABackup` (todos los campos nuevos y peso objetivo null, `format == 6`), `aFormat7BackupIsTooNew` y `cardioOutOfRangeIsRejected` (5 y 61 minutos).
- [ ] **4.** Verlas fallar, implementar y pasar: `./gradlew --offline --max-workers=2 testDebugUnitTest --tests "*TrainingRulesTest" --tests "*ProfileTest" --tests "*BackupTest" --tests "*RoutineEditTest" --tests "*GeneratorTest"`.
- [ ] **5.** El repositorio usa `decodeProfile(...)?.style ?: TrainingStyle(Goal.MUSCLE)` en `addExerciseToSession` y `swapExercise`. La gráfica de peso ya admite un objetivo null: comprobar que compila sin cambios de aspecto.
- [ ] **6.** Repetir `RoutineSnapshot` y comparar con `rutinas-2.9.txt`: **ninguna diferencia**.
- [ ] **7.** Batería JVM entera: 0 fallos. Commit `feat(cuestionario): reglas de objetivos, intensidad y músculos excluidos en el perfil`.

### Task 2: El cuestionario

**Files:**
- Modify: `…/domain/training/Questionnaire.kt`, `…/ui/profile/QuestionnaireScreen.kt`, `…/ui/profile/QuestionnaireViewModel.kt`
- Create: `…/ui/profile/CardioQuestion.kt`, `…/ui/profile/QuestionTexts.kt`
- Test: `domain/training/QuestionnaireTest.kt`, `ui/profile/QuestionTextsTest.kt` (nuevo), `ui/profile/QuestionnaireViewModelTest.kt`

**Interfaces:**
- Consumes: todo lo de `Profile.kt` de la tarea 1.
- Produces:
  - `enum class Step`: `NOTICE, SEX, AGE, HEIGHT, WEIGHT, GOAL, TARGET_WEIGHT, LEVEL, DAYS, MINUTES, CARDIO, INTENSITY, GEAR, PULLUP_BAR, PRIORITIES, EXCLUDED, PAINS`.
  - `Answers`: `goal` pasa a `goals: Set<Goal> = emptySet()`; nuevos `hasTarget: Boolean? = null`, `extraDays: Int = 0`, `cardio: CardioAnswer? = null`, `intensity: Intensity = Intensity.AUTO`, `excluded: Set<MuscleGroup>? = null`.
  - `data class CardioAnswer(val place: CardioPlace? = null, val minutes: Int? = null, val effort: CardioEffort? = null, val days: Int? = null)`; `place` null es «No».
  - `val SESSION_MINUTES: List<Int>` (30 a 150 de 15 en 15), `const val MAX_EXCLUDED = 5`, `const val MIN_WEIGHT_MINUTES = 30`.
  - `fun extraDayOptions(days: Int): List<Int>` (0 a 2 sin pasar de 6 en total), `fun cardioPlaces(minutes: Int): List<CardioPlace>`, `fun cardioMinuteOptions(place: CardioPlace, minutes: Int, effort: CardioEffort?): List<Int>` (de 10, 15, 20, 30, 45 y 60), `fun cardioDayOptions(days: Int, extraDays: Int): List<Int>` (1 a 3 sin pasar de 7 en total).
  - `fun toggleExcluded(current: Set<MuscleGroup>, group: MuscleGroup): Set<MuscleGroup>`, `fun Answers.normalized(): Answers`.
  - `fun minutesLabel(minutes: Int): String` («30 min», «1 h», «1 h 15 min») y `fun questionNotices(step: Step, answers: Answers): List<String>` en `QuestionTexts.kt`.

**Reglas**
- `canAdvance`: `GOAL`, al menos uno; `TARGET_WEIGHT`, `hasTarget != null`; `CARDIO`, «No» o lugar, minutos e intensidad (y días con `OWN_DAYS`), todos entre sus opciones; `EXCLUDED`, `excluded != null`; `INTENSITY`, siempre.
- `normalized()` se aplica en cada `answer` del ViewModel: baja `extraDays` a la mayor opción válida; quita el cardio si su lugar ya no cabe; pone a null solo los minutos o los días que ya no valen; y saca de `excluded` los prioritarios.
- `toProfile`: `goal` es el primero de `goals` en el orden del enum. `targetWeightKg` es null con `hasTarget == false`.
- `answersFrom` con un perfil antiguo: `goals = allGoals`, `hasTarget = targetWeightKg != null`, `excluded` vacío pero contestado y `cardio = CardioAnswer()`.

- [ ] **1.** Pruebas en rojo en `QuestionnaireTest`. `complete` pasa a llevar `goals = setOf(Goal.MUSCLE)`, `hasTarget = true`, `excluded = emptySet()` y `cardio = CardioAnswer()`; `cannotAdvanceWithoutAnswer` pasa `TARGET_WEIGHT` a la lista de las que hay que contestar y añade `CARDIO` y `EXCLUDED`.

```kotlin
@Test fun fifteenQuestionsInTheGymSixteenAtHome() {
    assertEquals(15, steps(complete).size - 1)
    assertEquals(16, steps(complete.copy(gear = Gear.BODYWEIGHT)).size - 1)
}

@Test fun severalGoalsAndNoTarget() {
    val p = toProfile(complete.copy(goals = setOf(Goal.FAT_LOSS, Goal.MUSCLE), hasTarget = false))!!
    assertEquals(setOf(Goal.MUSCLE, Goal.FAT_LOSS), p.allGoals)
    assertEquals(Goal.MUSCLE, p.goal)
    assertEquals(null, p.targetWeightKg)
    assertEquals(false, answersFrom(p).hasTarget)
}

@Test fun optionsNeverGoOverTheWeek() {
    assertEquals(listOf(0, 1, 2), extraDayOptions(4))
    assertEquals(listOf(0), extraDayOptions(6))
    assertEquals(listOf(1, 2, 3), cardioDayOptions(3, 1))
    assertEquals(listOf(1), cardioDayOptions(5, 1))
}

@Test fun cardioLeavesHalfAnHourOfWeights() {
    assertEquals(listOf(CardioPlace.OWN_DAYS), cardioPlaces(30))
    assertEquals(CardioPlace.entries, cardioPlaces(45))
    assertEquals(listOf(10, 15), cardioMinuteOptions(CardioPlace.END, 45, null))
    assertEquals(listOf(10, 15, 20, 30, 45, 60), cardioMinuteOptions(CardioPlace.OWN_DAYS, 30, CardioEffort.EASY))
    assertEquals(listOf(10, 15, 20, 30), cardioMinuteOptions(CardioPlace.START, 150, CardioEffort.HARD))
}

@Test fun shorterSessionsClearTheCardioThatNoLongerFits() {
    val a = complete.copy(minutes = 90, cardio = CardioAnswer(CardioPlace.END, 60, CardioEffort.EASY)).normalized()
    assertTrue(canAdvance(Step.CARDIO, a))
    val shorter = a.copy(minutes = 60).normalized()
    assertEquals(CardioAnswer(CardioPlace.END, null, CardioEffort.EASY), shorter.cardio)
    assertFalse(canAdvance(Step.CARDIO, shorter))
    assertEquals(null, a.copy(minutes = 30).normalized().cardio)
}

@Test fun excludedStopsAtFiveAndNeverHoldsAPriority() {
    val all = TARGET_GROUPS.fold(emptySet<MuscleGroup>(), ::toggleExcluded)
    assertEquals(5, all.size)
    val a = complete.copy(excluded = setOf(MuscleGroup.GLUTES, MuscleGroup.CALVES)).normalized()
    assertEquals(setOf(MuscleGroup.CALVES), a.excluded) // GLUTES es prioritario en `complete`
}

@Test fun anOldProfileCanBeSavedWithoutTouchingAnything() {
    val old = profile(goal = Goal.STRENGTH)
    val again = answersFrom(old).copy(accepted = true)
    assertTrue(steps(again).all { canAdvance(it, again) })
    assertEquals(old.copy(goals = setOf(Goal.STRENGTH)), toProfile(again))
}
```

- [ ] **2.** Pruebas en rojo en `QuestionTextsTest`: `minutesLabel` para 30, 60, 75 y 150, y `questionNotices`, que devuelve solo lo que toque:
  - `GOAL`, músculo y grasa: «Se pueden conseguir las dos cosas, aunque más despacio que una sola.»
  - `CARDIO`, sesión de 30: «Con sesiones de 30 minutos, el cardio va en días aparte: si no, casi no quedaría tiempo para las pesas.»
  - `CARDIO`, `HARD`: «Si llevas tiempo sin hacer ejercicio o tienes un problema de corazón, consulta antes a un médico.»
  - `CARDIO`, `HARD` en `START` o `END` con más de 3 días: «Será fuerte 3 días por semana y medio los demás.»
  - `CARDIO`, `START` con fuerza: «Puedes llegar más cansado a las pesas. Para ganar fuerza suele ir mejor al terminar.»
  - `INTENSITY`, principiante y `LOW_REPS`: «Si estás empezando, te convienen las repeticiones medias hasta dominar la técnica.»
  - `INTENSITY`, fuerza y `HIGH_REPS`: «Con muchas repeticiones se gana menos fuerza que con pocas.»
  - `EXCLUDED`, de 1 a 5: «Algunos ejercicios los trabajarán un poco de paso.» Con 4 o 5, además: «Dejas fuera buena parte del cuerpo: la rutina será menos equilibrada.»
- [ ] **3.** Verlas fallar, implementar y pasar con `--tests "*QuestionnaireTest" --tests "*QuestionTextsTest" --tests "*QuestionnaireViewModelTest"`.
- [ ] **4.** Pantallas, con los componentes que ya hay (`Choices`, `Check`, `NumberWheel`) y `FilterChip` en un `FlowRow` para las opciones cortas. Títulos: «¿Cuáles son tus objetivos?» con «Puedes marcar varios.»; «¿Tienes un peso objetivo?» (la rueda, solo con «Sí»); «¿Cuántos días entrenas seguro?» y, debajo, «¿Algún día más, por si acaso?»; «¿Cuánto tiempo tienes por sesión?» con «Pesas y cardio incluidos.»; «¿Quieres incluir cardio?» («No» y los tres lugares; al elegir uno se despliegan «Días», «Duración» e «Intensidad»); «¿Con qué intensidad?» con el rango de cada opción debajo («3–6 en los ejercicios grandes, 6–10 en los pequeños», «6–10 … 10–15 …», «12–20 … 15–25 …»); «¿Hay músculos que no quieras entrenar? (hasta 5)», con «Ninguno» y sin los prioritarios. Bajo cada intensidad de cardio: «Puedes hablar sin problema», «Puedes hablar, pero con frases cortas» y «A ratos, solo unas palabras».
- [ ] **5.** Los avisos de `questionNotices` van bajo la pregunta, en `bodySmall`. TalkBack lee pregunta y opción en cada botón corto («Duración: 20 minutos»).
- [ ] **6.** Emulador (`tools/emulador/ui.py`): capturas de las siete pantallas nuevas o cambiadas, a 100 % y a 200 % de letra con 320 dp (`wm size 640x1280`, `wm density 320`; al terminar, `reset` de ambos y letra a 1.0). **Enseñárselas al usuario y esperar su respuesta antes de la tarea 5**; las tareas 3 y 4 pueden seguir mientras.
- [ ] **7.** Batería JVM entera: 0 fallos. Commit `feat(cuestionario): pantallas de objetivos, días, tiempo, cardio, intensidad y músculos excluidos`.

### Task 3: El generador: sesiones largas, exclusiones y día extra

**Files:**
- Modify: `…/domain/training/Generator.kt`
- Create: `…/domain/training/ExtraDays.kt`
- Test: `domain/training/LongAndExcludedTest.kt`, `domain/training/ExtraDaysTest.kt` (nuevos)

**Interfaces:**
- Consumes: `weightMinutes`, `excludedGroups`, `weeklyTargets`, `style` (tarea 1); `painFit` (2.9).
- Produces: `generateRoutine(profile, catalog): Routine`, misma firma, **solo días seguros y pesas**; `fun extraDays(profile: UserProfile, sure: Routine, catalog: ExerciseCatalog): List<RoutineDay>`.

**Cambios en `generateRoutine`, y solo estos:**
- El límite de tiempo es `weightMinutes`.
- Ejercicios por día: 8; con `weightMinutes > 90`, 8 para principiante, 10 para intermedio y 12 para avanzado.
- Con `excludedGroups` no vacío: cada día pierde los grupos excluidos. Si le quedan menos de 2 grupos con algún ejercicio posible (`eligible` y contribución 1,0), pasa a tener todos los grupos no excluidos. Su nombre es entonces «Torso» si todos son de torso, «Pierna» si todos son de pierna y «Cuerpo completo» si no.
- La puntuación se multiplica por 0,3 si el ejercicio trabaja un excluido con contribución 1,0 (la sentadilla al excluir glúteos).
- La rutina sin molestias que la 2.9 calcula para su tope conserva las demás respuestas del perfil.

**`extraDays`.** Para cada uno de los `profile.extraDays`, contando lo ya puesto (seguros y extra anteriores):
1. Grupos: los de `weeklyTargets` que no son prioritarios, ordenados por series ÷ objetivo (a igualdad, orden del enum); los 5 primeros. Necesidad de cada uno: `max(objetivo − series, 3)`.
2. Candidatos: `painFit == NORMAL` y `eligible`; todos sus grupos con contribución 1,0 están entre los 5 (y hay al menos uno); ninguna contribución a un prioritario.
3. Mientras haya menos de 5 ejercicios y `estimateMinutes ≤ min(45, weightMinutes)`, añade el mejor a 3 series o, si no cabe ninguno, a 2. Puntuación: suma de `min(series × contribución, necesidad) × (0,25 + necesidad ÷ objetivo)`; × 1,35 si es básico; × 0,6 si ya sale en la semana; × 0,4 sin material en un gimnasio, salvo abdomen; × 0,3 como arriba; × 0,5 por cada ejercicio de ese día con el mismo primer músculo. A igualdad, orden del catálogo.
4. Nombre: «Extra · Por si acaso»; si se piden dos, «Extra 1 · Por si acaso» y «Extra 2 · Por si acaso». Un día vacío no se devuelve.

- [ ] **1.** Pruebas en rojo en `LongAndExcludedTest`:

```kotlin
@Test fun longSessionsMatchTheTableOfTheDesign() {
    val expected = mapOf(BEGINNER to (80 to 67), INTERMEDIATE to (96 to 88), ADVANCED to (112 to 110))
    expected.forEach { (level, minutes) ->
        listOf(3 to minutes.first, 4 to minutes.second).forEach { (days, average) ->
            val routine = generateRoutine(profile(days = days, minutes = 120, level = level), catalog)
            assertEquals("$level $days", average.toDouble(), routine.days.map { estimateMinutes(it, catalog) }.average(), 2.0)
        }
    }
}

@Test fun longSessionsKeepTheirLimits() {
    val most = mapOf(BEGINNER to 8, INTERMEDIATE to 10, ADVANCED to 12)
    for (level in Level.entries) for (gear in Gear.entries) for (days in 2..6) for (minutes in listOf(105, 120, 150))
        generateRoutine(profile(days, minutes, level, gear), catalog).days.forEach { day ->
            assertTrue(day.exercises.isNotEmpty() && day.exercises.size <= most.getValue(level))
            assertTrue(estimateMinutes(day, catalog) <= minutes)
            TARGET_GROUPS.forEach { g -> assertTrue("$g", day.exercises.sumOf { e ->
                if (contribution(catalog.find(e.exerciseId)!!, g) == 1.0) e.sets else 0 } <= 10) }
        }
}

/** Todos los grupos de 1, 2 y 5 músculos excluidos; los de 3 y 4 se simularon al diseñar. */
@Test fun noEmptyDayAndNoDedicatedExercise() {
    for (excluded in subsets(1) + subsets(2) + subsets(5)) for (gear in Gear.entries) for (days in 2..6) for (minutes in listOf(30, 60)) {
        val p = profile(days, minutes, Level.BEGINNER, gear).copy(excluded = excluded)
        generateRoutine(p, catalog).days.forEach { day ->
            assertTrue("$p", day.exercises.isNotEmpty() && estimateMinutes(day, catalog) <= minutes)
            assertTrue("$p", day.exercises.none { catalog.find(it.exerciseId)!!.primary.first().group in excluded })
        }
    }
}

@Test fun withoutLegsTheLegDaysBecomeUpperDays() {
    val p = profile().copy(excluded = setOf(QUADS, HAMSTRINGS, GLUTES, CALVES, ABS))
    assertTrue(generateRoutine(p, catalog).days.all { it.name.endsWith("Torso") })
}
```

  `subsets(k)` devuelve todos los subconjuntos de `TARGET_GROUPS` de tamaño k. Añadir `mildPainsKeepTheirCapWithTheNewAnswers`: con hombro leve, 120 minutos, `HIGH_REPS` y tríceps excluido, los adaptados siguen a 2 series y 12–15 o 15–20, y el tope de dos tercios de la 2.9 se cumple.
- [ ] **2.** Pruebas en rojo en `ExtraDaysTest`:

```kotlin
@Test fun theExampleOfTheDesign() {
    val p = profile(days = 3).copy(extraDays = 1)
    val extra = extraDays(p, generateRoutine(p, catalog), catalog).single()
    assertEquals("Extra · Por si acaso", extra.name)
    assertEquals(listOf("press-inclinado-mancuernas", "gemelos-mancuernas", "sentadilla-goblet", "plancha"),
        extra.exercises.map { it.exerciseId })
    assertEquals(43, estimateMinutes(extra, catalog))
}

@Test fun theSureDaysDoNotDependOnTheExtraOnes() = (2..4).forEach { days ->
    assertEquals(generateRoutine(profile(days), catalog), generateRoutine(profile(days).copy(extraDays = 2), catalog))
}
```

  Y `extraDaysRespectEverything`, con todos los niveles y materiales, 2 a 4 días, 30, 60 y 120 minutos, prioritarios {} / {CHEST} / {BACK, QUADS, GLUTES}, excluidos {} / {TRICEPS} y molestias {} / hombro leve / rodilla fuerte: de 2 a 5 ejercicios, `min(45, minutos)` como máximo, ninguno con contribución a un prioritario, ninguno que cargue una zona marcada, `adaptedFor` vacío y ningún grupo excluido. Con molestias se admite desde 1 ejercicio.
- [ ] **3.** Verlas fallar, implementar y pasar con `--tests "*LongAndExcludedTest" --tests "*ExtraDaysTest" --tests "*GeneratorTest" --tests "*AdaptedRoutineTest"`.
- [ ] **4.** `RoutineSnapshot` frente a `rutinas-2.9.txt`: ninguna diferencia.
- [ ] **5.** Batería JVM entera: 0 fallos. Commit `feat(cuestionario): sesiones largas, músculos excluidos y días por si acaso`.

### Task 4: Ejercicios de cardio y medida en minutos

**Files:**
- Modify: `…/domain/training/Exercise.kt`, `Numbers.kt`, `Stats.kt`, `WorkoutStats.kt`, `Progression.kt`, `ExerciseSearch.kt`; `…/domain/progress/Series.kt`; `…/data/training/Backup.kt`; `…/ui/library/LibraryScreen.kt`, `ExerciseInfoScreen.kt`; `…/ui/routine/ExerciseScreen.kt`, `ExercisePickerScreen.kt`; `assets/exercises.json`, `assets/exercise_info.json`; `docs/catalogo-ejercicios.md`
- Test: `domain/training/CardioMeasureTest.kt` (nuevo), `ExerciseCatalogTest.kt`, `ExerciseInfoTest.kt`, `domain/anatomy/ClipCatalogTest.kt`, `BackupTest.kt`

**Interfaces:**
- Produces: `Pattern.CARDIO`, `Measure.MINUTES` (los dos al final de su enum), `val Exercise.isCardio: Boolean`, `const val MAX_CARDIO_MINUTES = 180`, `fun parseMinutes(text: String): Int?` (1 a 180), `WorkoutStats.cardioMinutes: Int = 0` y `PeriodStats.cardioMinutes: Int = 0` (al final), `SeriesKind.MINUTES("Más minutos en un día", "min")`, `LibraryFilter.cardio: Boolean = false`.

**Los ocho ejercicios.** Todos: `primary` y `secondary` vacíos, patrón `CARDIO`, `BEGINNER`, `compound` false, `load` `BODYWEIGHT`, `increment` 1.0, `measure` `MINUTES` y tres `cues`.

| id | Nombre | Material | `stresses` |
|---|---|---|---|
| `cardio-caminar` | Caminar rápido | — | — |
| `cardio-correr` | Correr | — | KNEE, HIP |
| `cardio-cinta-andando` | Cinta andando | MACHINE | — |
| `cardio-cinta-corriendo` | Cinta corriendo | MACHINE | KNEE, HIP |
| `cardio-bici` | Bici estática | MACHINE | KNEE |
| `cardio-eliptica` | Elíptica | MACHINE | — |
| `cardio-remo` | Remoergómetro | MACHINE | LOWER_BACK |
| `cardio-comba` | Saltar a la comba | — | KNEE |

(«Remo en máquina» se confundiría con el ejercicio de espalda.)

**Reglas de `MINUTES`:** no suma tonelaje, series, repeticiones ni segundos; nunca es marca; `bestMarks` queda sin datos; `suggest` devuelve `Suggestion(0.0, List(sets) { repMax }, "")`; `describeSets` da «20 min»; en una copia, la serie admite de 0 a 180. Todo `when` o `if` sobre `Measure.SECONDS` del código se revisa: `grep -rn "Measure\." …/` y anotar en el informe qué hace cada uno con `MINUTES`.

- [ ] **1.** Pruebas en rojo en `CardioMeasureTest`:

```kotlin
private val log = listOf(SetLog(0.0, 20))

@Test fun minutesNeverCountAsWeightWork() {
    assertEquals(0.0, volumeKg(Measure.MINUTES, LoadType.BODYWEIGHT, log), 0.0)
    assertEquals(0.0, exerciseTonnageKg(Measure.MINUTES, LoadType.BODYWEIGHT, log, 75.0), 0.0)
    assertFalse(isRecord(Measure.MINUTES, LoadType.BODYWEIGHT, listOf(SetLog(0.0, 40)), log))
    assertEquals("20 min", describeSets(log, Measure.MINUTES))
}

@Test fun parsing() {
    assertEquals(180, parseMinutes("180"))
    listOf("0", "181", "", "2,5").forEach { assertNull(it, parseMinutes(it)) }
}

@Test fun cardioNeverEntersTheWeightRoutine() = Gear.entries.forEach { gear ->
    val used = generateRoutine(profile(gear = gear), catalog).days.flatMap { it.exercises }
    assertTrue(used.none { catalog.find(it.exerciseId)!!.isCardio })
}
```

  Y en el mismo archivo, `statsKeepCardioApart`: un entreno con press (3 series hechas) y `cardio-eliptica` (20 min hechos) da `workSets == 3`, `cardioMinutes == 20` y `workedGroups` sin grupos de más; en `periodStats`, los minutos se suman.
- [ ] **2.** En `ExerciseCatalogTest`: total 156 (`in 120..160`); `everyExerciseHasPrimaryAndThreeCues` pide músculo principal solo si no es cardio; `cardioIsTheApprovedList` comprueba la tabla entera (id, nombre, material y `stresses`) y que nadie más usa `CARDIO` ni `MINUTES`. En `ExerciseInfoTest`, 156. En `ClipCatalogTest`, los ocho entran en la lista de los que no tienen animación.
- [ ] **3.** En `BackupTest`: `cardioSetsSurviveABackup` (sesión con `measure = MINUTES`, 45 minutos) y `tooManyCardioMinutesAreRejected` (181).
- [ ] **4.** Verlas fallar, implementar y pasar con `--tests "*CardioMeasureTest" --tests "*ExerciseCatalogTest" --tests "*ExerciseInfoTest" --tests "*ClipCatalogTest" --tests "*BackupTest" --tests "*StatsTest" --tests "*ProgressionTest"`.
- [ ] **5.** Las ocho fichas de `exercise_info.json`, con los tamaños que pide `ExerciseInfoTest` y nombrando en las precauciones cada articulación de `stresses`. Sin cifras de calorías ni pulsaciones. Guardar una copia legible en `REG/textos-cardio.md` para que el usuario los lea.
- [ ] **6.** Pantallas: donde sale la lista de músculos, un ejercicio de cardio dice «Cardio»; en sus fichas no salen «Músculos», «Ver en anatomía» ni «Ver estudios». En los filtros de la biblioteca, «Cardio» va junto a los grupos musculares y se suma a ellos (vale cualquiera de los marcados). Buscar «cardio» los encuentra.
- [ ] **7.** Emulador: captura de la biblioteca filtrada y de una ficha. Batería JVM entera: 0 fallos. Commit `feat(cardio): ocho ejercicios y medida en minutos`.

### Task 5: La propuesta completa

**Files:**
- Create: `…/domain/training/Cardio.kt`, `…/domain/training/Proposal.kt`
- Modify: `…/domain/training/Routine.kt`, `…/ui/profile/QuestionnaireViewModel.kt`, `RoutinePreviewScreen.kt`, `QuestionTexts.kt`; `…/ui/routine/Format.kt`
- Test: `domain/training/ProposalTest.kt` (nuevo), `ui/profile/QuestionTextsTest.kt`, `ui/profile/QuestionnaireViewModelTest.kt`

**Interfaces:**
- Consumes: `generateRoutine`, `extraDays` (tarea 3); los ejercicios de la tarea 4.
- Produces:
  - `RoutineExercise.cardioEffort: CardioEffort? = null`, último parámetro; `val RoutineExercise.cardioMinutes: Int` (`planned.firstOrNull()?.reps ?: repMax`).
  - En `Cardio.kt`: `fun cardioExercise(effort: CardioEffort, profile: UserProfile, catalog: ExerciseCatalog): Exercise?`, `fun cardioEntry(exercise: Exercise, minutes: Int, effort: CardioEffort): RoutineExercise` (1 serie, `repMin = repMax = minutes`, descanso 0) y `fun cardioTip(exerciseId: String, effort: CardioEffort): String`.
  - En `Proposal.kt`: `data class Proposal(val sure: Routine, val extra: List<RoutineDay>, val cardioDay: RoutineDay?)` con `val all: Routine` (los tres, en ese orden, `withIds()`), y `fun proposeRoutine(profile: UserProfile, catalog: ExerciseCatalog): Proposal`.
  - En `QuestionTexts.kt`: `fun spareTimeNotice(profile: UserProfile, sure: Routine, warnings: List<RoutineWarning>, catalog: ExerciseCatalog): String?`.

**Reglas**
- `cardioExercise`: el primero que sea `eligible` de su lista. Gimnasio completo: suave, cinta andando y elíptica; media, elíptica y cinta andando; fuerte, bici y elíptica. Resto: suave y media, caminar; fuerte, correr y caminar.
- En `START` o `END`, el cardio va primero o último en **todos** los días seguros. Con `HARD` y más de 3 días, solo son fuertes los de posición `k * días / 3` (k = 0, 1 y 2, división entera); los demás, `MODERATE`.
- En `OWN_DAYS`, una sola rutina: «Cardio · 1 día por semana», «Cardio · 2 días por semana»… El día extra no lleva cardio.
- `estimateMinutes`: el cardio cuenta sus minutos; el calentamiento de 8 minutos solo se suma si hay algún ejercicio de pesas.
- `cardioTip`: «Puedes hablar sin problema.», «Puedes hablar, pero con frases cortas.» y «Alterna 1 minuto fuerte, en el que solo te salgan unas palabras, con 2 suaves.» Con `cardio-caminar` y `HARD` añade « Busca una cuesta para la parte fuerte.»
- `prescription` de un cardio: «20 min · Media» (sin intensidad, «20 min»).
- Los avisos de `routineWarnings` se calculan solo con los días seguros.
- `spareTimeNotice`: null si a `weightMinutes` le sobran menos de 20 minutos sobre el día seguro más largo, sin contar el cardio. Si no: sin avisos, «Tus pesas ocupan unos X minutos. No hemos añadido más series porque cada vez aportan menos. »; con avisos, «Tus pesas ocupan unos X de los Y minutos que tienes. ». Termina en «Puedes descansar más o añadir cardio.» o, si ya hay cardio, «Puedes descansar más.»

- [ ] **1.** Pruebas en rojo en `ProposalTest`:

```kotlin
private fun with(place: CardioPlace, minutes: Int, effort: CardioEffort, days: Int = 0, p: UserProfile = profile()) =
    proposeRoutine(p.copy(cardio = CardioPlan(place, minutes, effort, days)), catalog)
private fun RoutineDay.cardio() = exercises.filter { catalog.find(it.exerciseId)!!.isCardio }

@Test fun withoutNewAnswersNothingChanges() {
    val p = proposeRoutine(profile(), catalog)
    assertEquals(generateRoutine(profile(), catalog), p.all)
    assertEquals(null, p.cardioDay)
}

@Test fun cardioGoesWhereItWasAskedAndFits() {
    for (place in listOf(CardioPlace.START, CardioPlace.END)) for (total in SESSION_MINUTES) for (effort in CardioEffort.entries)
        for (minutes in cardioMinuteOptions(place, total, effort)) for (days in 2..6) {
            if (place !in cardioPlaces(total)) continue
            with(place, minutes, effort, p = profile(days = days, minutes = total)).sure.days.forEach { day ->
                val entry = day.cardio().single()
                assertEquals(if (place == CardioPlace.START) 0 else day.exercises.lastIndex, day.exercises.indexOf(entry))
                assertTrue(estimateMinutes(day, catalog) <= total && day.exercises.size >= 2)
            }
        }
}

@Test fun hardCardioIsThreeDaysAtMost() {
    val efforts = with(CardioPlace.END, 20, HARD, p = profile(days = 6)).sure.days.map { it.cardio().single().cardioEffort }
    assertEquals(listOf(HARD, MODERATE, HARD, MODERATE, HARD, MODERATE), efforts)
}

@Test fun ownDaysGiveOneRoutineAndLeaveTheOthersAlone() {
    val p = with(CardioPlace.OWN_DAYS, 45, EASY, days = 2)
    assertEquals(generateRoutine(profile(), catalog).days, p.sure.days)
    assertEquals("Cardio · 2 días por semana", p.cardioDay!!.name)
    assertEquals(45, estimateMinutes(p.cardioDay!!, catalog))
}

@Test fun everyGearAndPainHasSomeCardio() {
    for (gear in Gear.entries) for (effort in CardioEffort.entries) for (zone in PainZone.entries)
        assertNotNull("$gear $effort $zone", cardioExercise(effort, profile(gear = gear, pains = setOf(zone)), catalog))
    assertEquals("cardio-caminar",
        cardioExercise(HARD, profile(gear = Gear.BODYWEIGHT, pains = setOf(PainZone.KNEE)), catalog)!!.id)
}
```

- [ ] **2.** Pruebas en rojo de `spareTimeNotice` en `QuestionTextsTest` (null con 60 minutos y 4 días; con 120 minutos, 4 días e intermedio, el texto con los minutos del día más largo; con avisos, la otra frase; con cardio, el final corto) y, en `QuestionnaireViewModelTest`, `savingAppendsSureExtraAndCardio`: con 1 extra y cardio en 2 días aparte se añaden 4 + 1 + 1 rutinas, en ese orden.
- [ ] **3.** Verlas fallar, implementar y pasar con `--tests "*ProposalTest" --tests "*QuestionTextsTest" --tests "*QuestionnaireViewModelTest"`.
- [ ] **4.** Rutina propuesta: bajo el cardio, `cardioTip`; en el día extra, «Si no vas, no te falta nada. Si vas, mejor un día en que no tengas cargados estos músculos.»; `spareTimeNotice` con los demás avisos; los `questionNotices` de objetivos, cardio, intensidad y excluidos no se repiten aquí.
- [ ] **5.** `RoutineSnapshot` con `proposeRoutine(...).all` frente a `rutinas-2.9.txt`: ninguna diferencia. Borrar `RoutineSnapshot` del árbol.
- [ ] **6.** Emulador: capturas de la propuesta con cardio al final y un día extra, y con cardio aparte, a 100 % y a 200 % con 320 dp (y restablecer). **Enseñárselas al usuario.**
- [ ] **7.** Batería JVM entera: 0 fallos. Commit `feat(cuestionario): la propuesta lleva cardio y días por si acaso`.

### Task 6: El cardio en la rutina, el entreno y las estadísticas

**Files:**
- Modify: `…/domain/training/RoutineEdit.kt`, `Volume.kt`; `…/data/training/TrainingModels.kt`, `TrainingRepository.kt`, `…/data/db/TrainingDao.kt` (solo la consulta de `historyWithCounts`); `…/ui/routine/RoutineScreen.kt`, `RoutineViewModel.kt`, `ExercisePickerScreen.kt`; `…/ui/workout/WorkoutScreen.kt`, `SetRow.kt`, `SummaryScreen.kt`; `…/ui/history/SessionScreen.kt`, `HistoryScreen.kt`; `…/ui/progress/PeriodStatsTab.kt`
- Test: `domain/training/RoutineEditTest.kt`, `VolumeTest.kt`, `ui/routine/RoutineViewModelTest.kt`, `androidTest/…/data/training/TrainingRepositoryTest.kt`

**Interfaces:**
- Consumes: `cardioEntry`, `cardioTip`, `cardioMinutes`, `parseMinutes`.
- Produces: `SessionExercise.cardioEffort: CardioEffort? = null`, último parámetro, tomado de la rutina igual que `adaptedFor`; `fun Routine.setCardioMinutes(routineId: Long, position: Int, minutes: Int): Routine` (deja `planned` vacío y `repMin = repMax`, dentro de 1..180).

**Reglas**
- Añadir un cardio a una rutina o a un entreno: `cardioEntry(…, 20, MODERATE)`. El descanso por defecto de los ajustes no se aplica.
- Cambiar cardio por cardio conserva minutos e intensidad. De cardio a pesas: 3 series con el esquema del perfil. De pesas a cardio: 20 minutos, `MODERATE`.
- `alternatives` de un cardio: los demás cardios que sean `eligible`. Texto cuando no hay: «No hay alternativas con tus respuestas.»
- `adjustVolume` ignora el cardio al contar y al repartir.
- `insertPlannedSets` con `MINUTES`: peso 0.0 y los minutos previstos, haya o no sugerencias.
- `historyWithCounts` no cuenta las series con medida `MINUTES`; con 0 series, el historial dice «Cardio». Es una consulta: Room sigue en la versión 6.

- [ ] **1.** Pruebas en rojo:
  - `RoutineEditTest.swappingBetweenCardioAndWeightsStartsFresh`: elíptica de 30 min por `press-banca-barra` → 3 × 6–10, 150 s, `cardioEffort` null; al revés → 1 × 20 min, descanso 0, `MODERATE`; elíptica por bici → 30 min y la misma intensidad.
  - `RoutineEditTest.cardioMinutesStayInRange`: 0 → 1 y 500 → 180.
  - `VolumeTest.volumeChangesLeaveCardioAlone`: subir y bajar una rutina con cardio lo deja en 1 serie; con solo cardio, `AtLimit`.
  - `RoutineViewModelTest`: `setReps` en un cardio acepta «45» y rechaza «0» y «181».
- [ ] **2.** Implementar y pasar con `--tests "*RoutineEditTest" --tests "*VolumeTest" --tests "*RoutineViewModelTest"`.
- [ ] **3.** Pruebas instrumentadas en rojo en `TrainingRepositoryTest`: `cardioCanBeCompletedWithSuggestionsOff` (`showSuggestions = false`: peso 0.0, minutos de la rutina y `updateSet(done = true)` no falla); `aCardioOnlyWorkoutIsKept` (se guarda, `sets == 0` en el historial, `volumeKg == 0`, sin marcas); `deletingTheRoutineKeepsTheCardio` (borrar la rutina a mitad: los minutos siguen y `cardioEffort` queda null); `cardioMinutesOverTheLimitAreRejected` (181). Implementar y pasar con `ANDROID_SERIAL=emulator-5554 ./gradlew --offline --max-workers=2 connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.estudiosgym.app.data.training.TrainingRepositoryTest`.
- [ ] **4.** Rutina: la tarjeta de un cardio tiene un solo campo, «Minutos», y su `cardioTip`; sin peso, «Añadir serie» ni «Rango y descanso».
- [ ] **5.** Entreno e historial: una fila con minutos (los botones cambian de 5 en 5, de 1 a 180) y «hecha»; sin peso, «+ serie», cronómetro de aguante, descanso, frase «Hoy prueba» ni pregunta de esfuerzo. Con la intensidad conocida, «Media · Puedes hablar, pero con frases cortas.»
- [ ] **6.** Resumen y estadísticas por periodo: «Cardio» con «20 min», solo si es mayor que 0.
- [ ] **7.** Emulador: crear la rutina desde el cuestionario, hacer un entreno con pesas y cardio y otro solo de cardio. Capturas de rutina, entreno, resumen, historial y estadísticas, a 100 % y a 200 % con 320 dp (y restablecer). **Enseñárselas al usuario.**
- [ ] **8.** Batería JVM entera: 0 fallos. Commit `feat(cardio): apuntar los minutos en el entreno y verlos en las estadísticas`.

### Task 7: Revisión final y cierre de la 2.10

**Files:** `android/app/build.gradle.kts`, `docs/ESTADO.md`, `docs/pendientes.md`, `docs/historial-sdd/cuestionario.md`

- [ ] **1.** Revisión final de `feat/molestias..HEAD` con `opus`, con el diseño delante, y una tanda de arreglos.
- [ ] **2.** `versionCode = 13`, `versionName = "2.10"` (o los siguientes a los que haya dejado la 2.9).
- [ ] **3.** Batería JVM entera: 0 fallos. Emulador arrancado en frío y batería instrumentada entera: 0 fallos (los avisos de primera vez de `RoutinesFlowTest`, atendidos antes; `pendientes.md` §7).
- [ ] **4.** `assembleRelease`; misma firma que el APK de la 2.9 (`apksigner verify --print-certs` en los dos); copia en `REG/apk/EstudiosGym-2.10.apk`.
- [ ] **5.** En el emulador: instalar la 2.9 con perfil, rutinas y un entreno a medias; exportar; instalar la 2.10 encima (`install -r`); exportar otra vez. Rutinas y entrenos, idénticos. «Cambiar mis respuestas» se puede recorrer sin tocar nada y conserva el objetivo y el peso objetivo. Importar en la 2.10 la copia de la 2.9 funciona; importar en la 2.9 la de la 2.10 dice que es más nueva.
- [ ] **6.** `ESTADO.md` (sección nueva, ramas y cómo seguir), `pendientes.md` (los límites del §8 del diseño y los textos de cardio que debe leer el usuario) e historial con cada decisión y su coste. Commit. Sin `push` ni instalar en el móvil del usuario.
