package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import kotlin.math.roundToInt

enum class VolumeDirection { UP, DOWN }

/** Cuántas series se han sumado (o restado) en el ejercicio de la posición [position]. */
data class VolumeChange(val exerciseId: String, val position: Int, val deltaSets: Int)

sealed interface VolumeResult {
    data class Changed(val routine: RoutineDay, val changes: List<VolumeChange>) : VolumeResult
    data object AtLimit : VolumeResult
}

private const val VOLUME_STEP = 0.2
private const val MAX_SETS_PER_EXERCISE = 6
private const val MAX_DIRECT_SETS_PER_GROUP = 10

/**
 * Sube o baja un 20 % las series de trabajo de la rutina (mínimo 1), de una en una y repartiendo.
 * Subir: primero grupos prioritarios y los más atrasados respecto a `weeklyTargets`; bajar, al revés.
 * Sin perfil se reparte por igual en el orden de la rutina. Si no cabe ninguna serie: [VolumeResult.AtLimit].
 */
fun adjustVolume(
    routine: RoutineDay,
    direction: VolumeDirection,
    profile: UserProfile?,
    catalog: ExerciseCatalog,
): VolumeResult {
    val up = direction == VolumeDirection.UP
    val sets = routine.exercises.map { it.sets }.toMutableList()
    val touched = IntArray(sets.size)
    val exercises = routine.exercises.map { catalog.find(it.exerciseId) }
    val targets = profile?.let { weeklyTargets(it) }.orEmpty()
    var remaining = maxOf(1, (sets.sum() * VOLUME_STEP).roundToInt())

    fun direct(group: MuscleGroup) = sets.indices.sumOf { i ->
        if (exercises[i]?.let { contribution(it, group) } == 1.0) sets[i] else 0
    }

    fun canMove(i: Int): Boolean {
        val exercise = exercises[i]
        if (!up) return sets[i] > 1
        // El suave no sube solo; el usuario puede añadirle series a mano.
        if (routine.exercises[i].adaptedFor.isNotEmpty() || sets[i] >= MAX_SETS_PER_EXERCISE) return false
        return exercise == null || MuscleGroup.entries.none { g ->
            contribution(exercise, g) == 1.0 && direct(g) + 1 > MAX_DIRECT_SETS_PER_GROUP
        }
    }

    // Proporción de las series de la rutina frente al objetivo semanal del grupo principal más atrasado.
    fun ratio(i: Int): Double {
        val exercise = exercises[i] ?: return Double.MAX_VALUE
        return targets.mapNotNull { (group, target) ->
            if (contribution(exercise, group) == 1.0) {
                sets.indices.sumOf { j -> sets[j] * (exercises[j]?.let { contribution(it, group) } ?: 0.0) } / target
            } else null
        }.minOrNull() ?: Double.MAX_VALUE
    }

    fun isPriority(i: Int): Boolean =
        profile != null && exercises[i]?.let { e -> profile.priorities.any { contribution(e, it) == 1.0 } } == true

    while (remaining > 0) {
        val candidates = sets.indices.filter { canMove(it) }
        if (candidates.isEmpty()) break
        // Antes, los que menos han cambiado en esta pasada; después, el criterio de prioridad.
        val fewest = candidates.minOf { touched[it] }
        val pool = candidates.filter { touched[it] == fewest }
        val pick = when {
            profile == null -> if (up) pool.min() else pool.max()
            up -> pool.sortedWith(compareByDescending<Int> { isPriority(it) }.thenBy { ratio(it) }.thenBy { it }).first()
            else -> pool.sortedWith(compareBy<Int> { isPriority(it) }.thenByDescending { ratio(it) }.thenByDescending { it }).first()
        }
        sets[pick] += if (up) 1 else -1
        touched[pick]++
        remaining--
    }

    val changes = sets.indices.filter { sets[it] != routine.exercises[it].sets }
        .map { VolumeChange(routine.exercises[it].exerciseId, it, sets[it] - routine.exercises[it].sets) }
    if (changes.isEmpty()) return VolumeResult.AtLimit
    val updated = routine.exercises.mapIndexed { i, e ->
        if (sets[i] == e.sets) e else e.copy(sets = sets[i], planned = resized(e.planned, sets[i], e.repMax))
    }
    return VolumeResult.Changed(routine.copy(exercises = updated), changes)
}
