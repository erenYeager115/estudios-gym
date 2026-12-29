package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog

val SETS_RANGE = 1..10
val REPS_RANGE = 1..50
val HOLD_RANGE = 5..600
val REST_RANGE = 0..600
const val HOLD_STEP = 5
const val REST_STEP = 15
private const val ADDED_SETS = 3

private fun Routine.editDay(routineId: Long, change: (MutableList<RoutineExercise>) -> Unit): Routine {
    val day = indexOf(routineId)
    if (day < 0) return this
    val exercises = days[day].exercises.toMutableList().also(change)
    return copy(days = days.mapIndexed { i, d -> if (i == day) d.copy(exercises = exercises) else d })
}

private fun entryFor(exercise: Exercise, goal: Goal, sets: Int, defaultRestSeconds: Int?): RoutineExercise {
    val scheme = repScheme(goal, exercise.compound, exercise.measure).withDefaultRest(defaultRestSeconds)
    return RoutineExercise(exercise.id, sets, scheme.repMin, scheme.repMax, scheme.restSeconds)
}

fun Routine.addExercise(
    routineId: Long,
    exercise: Exercise,
    goal: Goal,
    defaultRestSeconds: Int? = null,
): Routine = editDay(routineId) { it.add(entryFor(exercise, goal, ADDED_SETS, defaultRestSeconds)) }

fun Routine.removeExercise(routineId: Long, position: Int): Routine =
    editDay(routineId) { if (position in it.indices) it.removeAt(position) }

fun Routine.moveExercise(routineId: Long, from: Int, to: Int): Routine =
    editDay(routineId) { if (from in it.indices && to in it.indices) it.add(to, it.removeAt(from)) }

/**
 * Conserva las series. El rango y el descanso solo cambian si cambia el tipo de ejercicio. Uno adaptado sigue
 * siéndolo por las zonas de [keptZones]; si no queda ninguna, entra como un ejercicio recién añadido.
 */
fun Routine.replaceExercise(
    routineId: Long,
    position: Int,
    exercise: Exercise,
    goal: Goal,
    catalog: ExerciseCatalog,
    defaultRestSeconds: Int? = null,
): Routine =
    editDay(routineId) { list ->
        val old = list.getOrNull(position) ?: return@editDay
        val previous = catalog.find(old.exerciseId)
        // Las repeticiones previstas se conservan; los pesos no valen para otro ejercicio.
        val planned = old.planned.map { it.copy(weightKg = null) }
        val kept = keptZones(old.adaptedFor, exercise)
        list[position] = when {
            old.adaptedFor.isNotEmpty() ->
                if (kept.isNotEmpty()) {
                    val scheme = adaptedScheme(exercise.compound, exercise.measure)
                    val sameRange = scheme.repMin == old.repMin && scheme.repMax == old.repMax
                    old.copy(
                        exerciseId = exercise.id, repMin = scheme.repMin, repMax = scheme.repMax,
                        restSeconds = scheme.restSeconds, planned = if (sameRange) planned else emptyList(),
                        adaptedFor = kept,
                    )
                } else {
                    entryFor(exercise, goal, ADDED_SETS, defaultRestSeconds)
                }
            previous != null && previous.compound == exercise.compound && previous.measure == exercise.measure ->
                old.copy(exerciseId = exercise.id, planned = planned)
            else -> entryFor(exercise, goal, old.sets, defaultRestSeconds)
        }
    }

/** Guarda series, rango y descanso, siempre dentro de los límites. */
fun Routine.updateExercise(routineId: Long, position: Int, updated: RoutineExercise, catalog: ExerciseCatalog): Routine =
    editDay(routineId) { list ->
        if (position !in list.indices) return@editDay
        val range = if (catalog.find(updated.exerciseId)?.measure == Measure.SECONDS) HOLD_RANGE else REPS_RANGE
        val min = updated.repMin.coerceIn(range)
        val sets = updated.sets.coerceIn(SETS_RANGE)
        val repMax = updated.repMax.coerceIn(range).coerceAtLeast(min)
        list[position] = updated.copy(
            sets = sets,
            repMin = min,
            repMax = repMax,
            restSeconds = updated.restSeconds.coerceIn(REST_RANGE),
            planned = resized(updated.planned, sets, repMax),
        )
    }

/** Ajusta las series previstas a `sets`: recorta o repite la última. Vacío se queda vacío. */
internal fun resized(planned: List<PlannedSet>, sets: Int, repMax: Int): List<PlannedSet> = when {
    planned.isEmpty() -> planned
    planned.size >= sets -> planned.take(sets)
    else -> planned + List(sets - planned.size) { planned.lastOrNull() ?: PlannedSet(repMax) }
}

private fun RoutineExercise.withPlanned(planned: List<PlannedSet>): RoutineExercise =
    if (planned.isEmpty()) copy(planned = emptyList()) else copy(planned = planned, sets = planned.size)

/** Fija las series previstas (reps y peso de cada una). Máximo 10; vacío vuelve a «sets × repMax». */
fun Routine.setPlanned(routineId: Long, position: Int, planned: List<PlannedSet>): Routine =
    editDay(routineId) { list ->
        val old = list.getOrNull(position) ?: return@editDay
        val clean = planned.take(SETS_RANGE.last).map {
            PlannedSet(it.reps.coerceIn(0, HOLD_RANGE.last), it.weightKg?.takeIf { w -> w >= 0 })
        }
        list[position] = old.withPlanned(clean)
    }

/** Añade una serie prevista copiando la última. No pasa de 10 series. */
fun Routine.addPlannedSet(routineId: Long, position: Int): Routine =
    editDay(routineId) { list ->
        val old = list.getOrNull(position) ?: return@editDay
        val current = old.plannedSets()
        if (current.size >= SETS_RANGE.last) return@editDay
        list[position] = old.withPlanned(current + current.last())
    }

/** Quita una serie prevista. Siempre queda al menos una. */
fun Routine.removePlannedSet(routineId: Long, position: Int, setIndex: Int): Routine =
    editDay(routineId) { list ->
        val old = list.getOrNull(position) ?: return@editDay
        val current = old.plannedSets()
        if (setIndex !in current.indices || current.size <= 1) return@editDay
        list[position] = old.withPlanned(current.filterIndexed { i, _ -> i != setIndex })
    }

/**
 * Ejercicios que sirven en lugar de [current]: comparten un músculo principal, el mismo patrón primero.
 * Con perfil respeta el material y las molestias; sin perfil (copia importada) vale todo el catálogo,
 * menos lo que solo está en la biblioteca.
 */
fun alternatives(current: Exercise, catalog: ExerciseCatalog, profile: UserProfile?): List<Exercise> =
    alternativesAnyEquipment(current, catalog)
        .filter { if (profile == null) !it.libraryOnly else eligible(it, profile) }

/** «Ver todo el catálogo de ese músculo»: sin filtros de material ni molestias. */
fun alternativesAnyEquipment(current: Exercise, catalog: ExerciseCatalog): List<Exercise> = catalog.all
    .filter { it.id != current.id && it.primary.any(current.primary::contains) }
    .sortedBy { it.pattern != current.pattern }
