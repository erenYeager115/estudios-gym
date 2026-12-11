package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog

val SETS_RANGE = 1..10
val REPS_RANGE = 1..50
val HOLD_RANGE = 5..600
val REST_RANGE = 0..600
const val HOLD_STEP = 5
const val REST_STEP = 15
private const val ADDED_SETS = 3

private fun Routine.editDay(day: Int, change: (MutableList<RoutineExercise>) -> Unit): Routine {
    if (day !in days.indices) return this
    val exercises = days[day].exercises.toMutableList().also(change)
    return copy(days = days.mapIndexed { i, d -> if (i == day) d.copy(exercises = exercises) else d })
}

private fun entryFor(exercise: Exercise, goal: Goal, sets: Int): RoutineExercise {
    val scheme = repScheme(goal, exercise.compound, exercise.measure)
    return RoutineExercise(exercise.id, sets, scheme.repMin, scheme.repMax, scheme.restSeconds)
}

fun Routine.addExercise(day: Int, exercise: Exercise, goal: Goal): Routine =
    editDay(day) { it.add(entryFor(exercise, goal, ADDED_SETS)) }

fun Routine.removeExercise(day: Int, position: Int): Routine =
    editDay(day) { if (position in it.indices) it.removeAt(position) }

fun Routine.moveExercise(day: Int, from: Int, to: Int): Routine =
    editDay(day) { if (from in it.indices && to in it.indices) it.add(to, it.removeAt(from)) }

/** Conserva las series. El rango y el descanso solo cambian si cambia el tipo de ejercicio. */
fun Routine.replaceExercise(day: Int, position: Int, exercise: Exercise, goal: Goal, catalog: ExerciseCatalog): Routine =
    editDay(day) { list ->
        val old = list.getOrNull(position) ?: return@editDay
        val previous = catalog.find(old.exerciseId)
        list[position] =
            if (previous != null && previous.compound == exercise.compound && previous.measure == exercise.measure) {
                old.copy(exerciseId = exercise.id)
            } else {
                entryFor(exercise, goal, old.sets)
            }
    }

/** Guarda series, rango y descanso, siempre dentro de los límites. */
fun Routine.updateExercise(day: Int, position: Int, updated: RoutineExercise, catalog: ExerciseCatalog): Routine =
    editDay(day) { list ->
        if (position !in list.indices) return@editDay
        val range = if (catalog.find(updated.exerciseId)?.measure == Measure.SECONDS) HOLD_RANGE else REPS_RANGE
        val min = updated.repMin.coerceIn(range)
        list[position] = updated.copy(
            sets = updated.sets.coerceIn(SETS_RANGE),
            repMin = min,
            repMax = updated.repMax.coerceIn(range).coerceAtLeast(min),
            restSeconds = updated.restSeconds.coerceIn(REST_RANGE),
        )
    }

/** Ejercicios que sirven en lugar de [current]: comparten un músculo principal, el mismo patrón primero. */
fun alternatives(current: Exercise, catalog: ExerciseCatalog, profile: UserProfile?): List<Exercise> = catalog.all
    .filter { it.id != current.id && (profile == null || eligible(it, profile)) }
    .filter { it.primary.any(current.primary::contains) }
    .sortedBy { it.pattern != current.pattern }
