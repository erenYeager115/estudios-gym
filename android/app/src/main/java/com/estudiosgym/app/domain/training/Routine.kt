package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import kotlin.math.ceil
import kotlinx.serialization.Serializable

/** Una serie prevista: repeticiones (o segundos) y, si el usuario quiere, el peso. */
@Serializable
data class PlannedSet(val reps: Int, val weightKg: Double? = null)

/**
 * En ejercicios por tiempo, `repMin` y `repMax` son segundos. Si `planned` está vacío equivale a `sets`
 * series de `repMax` sin peso; si no, `sets` vale siempre `planned.size`.
 */
@Serializable
data class RoutineExercise(
    val exerciseId: String,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val planned: List<PlannedSet> = emptyList(),
    /** Zonas por las que el cuestionario lo puso en versión suave. */
    val adaptedFor: Set<PainZone> = emptySet(),
)

/** Las series previstas, materializadas aunque `planned` esté vacío. */
fun RoutineExercise.plannedSets(): List<PlannedSet> =
    planned.ifEmpty { List(sets) { PlannedSet(repMax) } }

/** Una rutina del usuario. `id` 0 = sin asignar (se asigna con `withIds`). */
@Serializable
data class RoutineDay(val name: String, val exercises: List<RoutineExercise>, val id: Long = 0)

@Serializable
data class Routine(val days: List<RoutineDay>, val lastId: Long = 0) {
    val isEmpty: Boolean get() = days.all { it.exercises.isEmpty() }
}

data class RepScheme(val repMin: Int, val repMax: Int, val restSeconds: Int)

fun repScheme(goal: Goal, compound: Boolean, measure: Measure = Measure.REPS): RepScheme = when {
    measure == Measure.SECONDS -> RepScheme(20, 60, 60)
    goal == Goal.STRENGTH -> if (compound) RepScheme(3, 6, 180) else RepScheme(6, 10, 120)
    goal == Goal.FITNESS -> if (compound) RepScheme(8, 12, 90) else RepScheme(10, 15, 60)
    else -> if (compound) RepScheme(6, 10, 150) else RepScheme(10, 15, 90)
}

fun eligible(exercise: Exercise, profile: UserProfile): Boolean {
    val available = availableEquipment(profile.gear, profile.pullupBar)
    return !exercise.libraryOnly &&
        exercise.equipment.all { it in available } &&
        exercise.level <= profile.level &&
        painFit(exercise, profile) != PainFit.EXCLUDED
}

fun weeklyTargets(profile: UserProfile): Map<MuscleGroup, Int> {
    val base = when {
        profile.goal == Goal.FITNESS -> if (profile.level == Level.BEGINNER) 8 else 10
        profile.level == Level.BEGINNER -> 8
        profile.level == Level.INTERMEDIATE -> 12
        else -> 16
    }
    return TARGET_GROUPS.associateWith { if (it in profile.priorities) base + 4 else base }
}

/** Lo que aporta una serie a un grupo: 1 como principal, 0,5 como secundario. */
fun contribution(exercise: Exercise, group: MuscleGroup): Double = when {
    exercise.primary.any { it.group == group && it.countsForVolume } -> 1.0
    exercise.secondary.any { it.group == group && it.countsForVolume } -> 0.5
    else -> 0.0
}

fun weeklySets(routine: Routine, catalog: ExerciseCatalog): Map<MuscleGroup, Double> {
    val entries = routine.days.flatMap { it.exercises }
    return MuscleGroup.entries.associateWith { group ->
        entries.sumOf { entry -> catalog.find(entry.exerciseId)?.let { entry.sets * contribution(it, group) } ?: 0.0 }
    }
}

private const val WARMUP_SECONDS = 480
private const val SET_SECONDS = 40
private const val CHANGE_SECONDS = 60

fun estimateMinutes(day: RoutineDay, catalog: ExerciseCatalog): Int {
    if (day.exercises.isEmpty()) return 0
    val work = day.exercises.sumOf { entry ->
        val timed = catalog.find(entry.exerciseId)?.measure == Measure.SECONDS
        entry.sets * ((if (timed) entry.repMax else SET_SECONDS) + entry.restSeconds)
    }
    return ceil((WARMUP_SECONDS + work + CHANGE_SECONDS * (day.exercises.size - 1)) / 60.0).toInt()
}

sealed interface RoutineWarning {
    data class Shortfall(
        val group: MuscleGroup,
        val planned: Double,
        val target: Int,
        /** La rutina sin ninguna molestia pondría al grupo más series que las previstas. */
        val reducedByPain: Boolean = false,
    ) : RoutineWarning
    data class NoExercise(val group: MuscleGroup) : RoutineWarning
}

fun routineWarnings(routine: Routine, profile: UserProfile, catalog: ExerciseCatalog): List<RoutineWarning> {
    val planned = weeklySets(routine, catalog)
    val usable = catalog.all.filter { eligible(it, profile) }
    // Solo se genera si hay molestias y algún grupo se queda corto.
    val painless by lazy { weeklySets(routineWithoutPains(profile, catalog), catalog) }
    return weeklyTargets(profile).mapNotNull { (group, target) ->
        val sets = planned[group] ?: 0.0
        when {
            sets == 0.0 && usable.none { contribution(it, group) == 1.0 } -> RoutineWarning.NoExercise(group)
            sets < target - 1 -> RoutineWarning.Shortfall(
                group, sets, target, profile.pains.isNotEmpty() && painless.getValue(group) > sets,
            )
            else -> null
        }
    }
}
