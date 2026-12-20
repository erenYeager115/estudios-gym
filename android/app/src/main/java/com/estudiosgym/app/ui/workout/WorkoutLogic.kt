package com.estudiosgym.app.ui.workout

import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.plannedSets
import kotlin.math.abs

/** Un ejercicio de la rutina que quedaría con menos series si se guardan los pesos de hoy. */
data class Shortening(val exerciseId: String, val planned: Int, val done: Int)

private fun SessionExercise.doneWork() = sets.count { it.done && !it.warmup }

/** Cada ejercicio de la sesión se empareja con el primero libre de la rutina que sea el mismo (como al guardar). */
private fun pairWithRoutine(session: SessionDetail, routine: RoutineDay): List<Pair<SessionExercise, Int>> {
    val used = mutableSetOf<Int>()
    return session.exercises.mapNotNull { entry ->
        if (entry.doneWork() == 0) return@mapNotNull null
        val index = routine.exercises.indices.firstOrNull { it !in used && routine.exercises[it].exerciseId == entry.exerciseId }
            ?: return@mapNotNull null
        used += index
        entry to index
    }
}

/**
 * Los ejercicios a los que «Guardar estos pesos en la rutina» quitaría series: la rutina pasa a tener
 * tantas series como se hicieron hoy (los calentamientos no cuentan).
 */
fun routineShortenings(session: SessionDetail, routine: RoutineDay): List<Shortening> =
    pairWithRoutine(session, routine).mapNotNull { (entry, index) ->
        val planned = routine.exercises[index].plannedSets().size
        val done = entry.doneWork()
        if (done < planned) Shortening(entry.exerciseId, planned, done) else null
    }

/** Solo desde una rutina que sigue existiendo y con alguna serie de trabajo hecha que se pueda emparejar. */
fun canSaveWeights(session: SessionDetail, routine: RoutineDay?): Boolean =
    session.header.routineId != null && routine != null && pairWithRoutine(session, routine).isNotEmpty()

private fun close(a: Double, b: Double) = abs(a - b) < 1e-9

/**
 * Si las series que quedan por hacer no coinciden con la sugerencia de la app (porque vienen de pesos
 * previstos en la rutina), se enseña la sugerencia como pista aparte.
 */
fun suggestionDiffers(exercise: SessionExercise): Boolean {
    val suggestion = exercise.suggestion ?: return false
    // La sugerencia va por serie de trabajo: se compara cada serie pendiente con la de su misma posición.
    val pending = exercise.sets.filter { !it.warmup }.withIndex().filter { !it.value.done }
    return pending.any { (i, set) ->
        val weightDiffers = suggestion.weightKg != null && (set.weightKg == null || !close(set.weightKg, suggestion.weightKg))
        val repsDiffers = suggestion.reps.getOrNull(i)?.let { it != set.reps } ?: false
        weightDiffers || repsDiffers
    }
}

private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24 * HOUR_MS

/** «menos de una hora», «1 hora», «5 horas», «1 día», «3 días». */
fun idleText(idleMs: Long): String {
    val days = idleMs / DAY_MS
    val hours = idleMs / HOUR_MS
    return when {
        hours < 1 -> "menos de una hora"
        days >= 1 -> if (days == 1L) "1 día" else "$days días"
        hours == 1L -> "1 hora"
        else -> "$hours horas"
    }
}
