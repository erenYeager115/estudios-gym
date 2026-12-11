package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.estimatedOneRm
import java.time.LocalDate
import kotlin.math.ceil

private const val RECENT_MONTHS = 6L
private const val MAX_BODYWEIGHT_REPS = 12

/** Con menos familias de movimiento puntuadas no hay puntuación general. */
const val FAMILIES_NEEDED = 3

/**
 * La estimación de un ejercicio. [oneRmKg] es el 1RM estimado (en los de peso corporal, peso total)
 * y [missingKg] lo que le falta para el siguiente escalón, o null si ya está en el más alto.
 */
data class ExerciseRating(
    val exerciseId: String,
    val oneRmKg: Double,
    val percentile: Double,
    val approximate: Boolean,
    val bodyweight: Boolean,
    val missingKg: Double?,
    val date: LocalDate,
) {
    val rank: Rank get() = rankFor(percentile)
}

/** [exercises] va de mayor a menor percentil. */
data class Rating(
    val overall: Double?,
    val families: Set<Family>,
    val exercises: List<ExerciseRating>,
    val groups: Map<MuscleGroup, Double>,
)

data class RankUp(val exerciseId: String, val rank: Rank)

/**
 * 1RM estimado de una dominada o un fondo: peso corporal más el lastre. Aquí las series largas
 * no se descartan, cuentan como 12 repeticiones. No mira si la serie es de calentamiento.
 */
fun bodyweightOneRm(bodyKg: Double, set: SetLog): Double? =
    if (set.reps < 1) null else estimatedOneRm(bodyKg + set.weightKg, minOf(set.reps, MAX_BODYWEIGHT_REPS))

private data class Mark(val oneRmKg: Double, val bodyKg: Double, val date: LocalDate)

/**
 * Puntúa lo apuntado en los últimos seis meses; no hace falta probar ningún máximo.
 * [sex] tiene que ser [Sex.MALE] o [Sex.FEMALE]: nunca se supone una tabla.
 */
fun rate(
    log: List<LoggedExercise>,
    standards: Standards,
    sex: Sex,
    age: Int,
    today: LocalDate,
    catalog: ExerciseCatalog,
): Rating {
    val since = today.minusMonths(RECENT_MONTHS)
    val exercises = log
        .filter { it.date >= since && it.measure == Measure.REPS }
        .groupBy { it.exerciseId }
        .mapNotNull { (id, entries) ->
            val ranked = RANKED_EXERCISES[id] ?: return@mapNotNull null
            val mark = bestMark(entries, ranked.bodyweight) ?: return@mapNotNull null
            val ratio = if (sex == Sex.FEMALE) ranked.femaleRatio else ranked.maleRatio
            // La referencia del ejercicio es la del levantamiento por la proporción.
            val percentile = standards.percentile(ranked.lift, sex, age, mark.bodyKg, mark.oneRmKg / ratio)
            val missing = nextThreshold(percentile)?.let { next ->
                val target = ratio * standards.weightAt(ranked.lift, sex, age, mark.bodyKg, next)
                roundUpToHalf(target - mark.oneRmKg)
            }
            ExerciseRating(id, mark.oneRmKg, percentile, ranked.approximate, ranked.bodyweight, missing, mark.date)
        }
        .sortedByDescending { it.percentile }

    val familyBest = mutableMapOf<Family, Double>()
    val groups = mutableMapOf<MuscleGroup, Double>()
    // Al ir de mayor a menor, el primero que llega a cada familia o grupo es el mejor.
    for (exercise in exercises) {
        RANKED_EXERCISES.getValue(exercise.exerciseId).family?.let { familyBest.putIfAbsent(it, exercise.percentile) }
        catalog.find(exercise.exerciseId)?.primary?.forEach { groups.putIfAbsent(it.group, exercise.percentile) }
    }
    val overall = if (familyBest.size < FAMILIES_NEEDED) null else familyBest.values.average()
    return Rating(overall, familyBest.keys.toSet(), exercises, groups)
}

/** La mayor marca; si se repite, la más reciente. */
private fun bestMark(entries: List<LoggedExercise>, bodyweight: Boolean): Mark? =
    entries
        .flatMap { entry ->
            entry.sets.filter { !it.warmup }.mapNotNull { set ->
                val oneRm = if (bodyweight) {
                    bodyweightOneRm(entry.bodyWeightKg, set)
                } else {
                    estimatedOneRm(set.weightKg, set.reps)
                }
                oneRm?.let { Mark(it, entry.bodyWeightKg, entry.date) }
            }
        }
        .maxWithOrNull(compareBy<Mark> { it.oneRmKg }.thenBy { it.date })

private fun roundUpToHalf(kg: Double): Double = maxOf(0.5, ceil(kg * 2) / 2)

/** Los ejercicios ya puntuados en [before] que en [after] están en un escalón más alto. */
fun rankUps(before: Rating, after: Rating): List<RankUp> {
    val previous = before.exercises.associate { it.exerciseId to it.rank }
    return after.exercises.mapNotNull { now ->
        val old = previous[now.exerciseId]
        if (old != null && now.rank > old) RankUp(now.exerciseId, now.rank) else null
    }
}
