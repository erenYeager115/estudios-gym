package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.bestMarks
import com.estudiosgym.app.domain.training.Measure
import java.time.LocalDate

/** Una marca con el primer día en que se logró. */
data class RecordMark<T>(val value: T, val date: LocalDate)

/**
 * Las mejores marcas de un ejercicio. [oneRm] va redondeado a medio kilo (es una estimación, como en «Tus marcas»);
 * cada marca solo existe si tiene sentido para ese ejercicio.
 */
data class ExerciseRecords(
    val exerciseId: String,
    val name: String,
    val oneRm: RecordMark<Double>?,
    val maxReps: RecordMark<Int>?,
    val bestSeconds: RecordMark<Int>?,
    /** Ejercicio de barra: solo con esos tiene sentido la tabla de porcentajes (cuenta el peso de la barra). */
    val barbell: Boolean = false,
)

private const val EPSILON = 1e-9

/**
 * Los récords de cada ejercicio del catálogo con series hechas, por nombre. Usa la misma definición que la ficha
 * del ejercicio ([bestMarks]: solo series de trabajo, 1RM de Epley con hasta 12 repeticiones, tiempo máximo en los
 * ejercicios por tiempo) y de cada marca da el primer día en que se logró. Los ejercicios retirados y las marcas
 * hechas con otra forma de medir quedan fuera; los de ayuda (donde más peso no es mejor) no dan récords.
 */
fun personalRecords(log: List<LoggedExercise>, catalog: ExerciseCatalog): List<ExerciseRecords> =
    log.groupBy { it.exerciseId }.mapNotNull { (id, entries) ->
        val exercise = catalog.find(id) ?: return@mapNotNull null
        val own = entries.filter { it.measure == exercise.measure }.sortedBy { it.date }
        if (own.isEmpty()) return@mapNotNull null
        val total = bestMarks(exercise.measure, exercise.load, own.flatMap { it.sets })

        /** El primer día cuya mejor marca [mark] llega a [best]. */
        fun <T : Comparable<T>> firstDayReaching(best: T?, mark: (LoggedExercise) -> T?, reaches: (T, T) -> Boolean): RecordMark<T>? =
            best?.let { target ->
                own.firstOrNull { e -> mark(e)?.let { reaches(it, target) } == true }?.let { RecordMark(target, it.date) }
            }

        val oneRm = firstDayReaching(
            total.oneRmKg,
            { e -> bestMarks(exercise.measure, exercise.load, e.sets).oneRmKg },
            { value, target -> value >= target - EPSILON },
        )?.let { it.copy(value = Math.round(it.value * 2) / 2.0) }
        val seconds = firstDayReaching(total.seconds, { e -> bestMarks(exercise.measure, exercise.load, e.sets).seconds }, { v, t -> v >= t })
        val maxReps = if (exercise.measure != Measure.REPS || exercise.load == LoadType.ASSISTED) null else {
            val reps = { e: LoggedExercise -> e.sets.filter { !it.warmup }.maxOfOrNull { it.reps } }
            firstDayReaching(own.mapNotNull(reps).maxOrNull(), reps, { v, t -> v >= t })
        }
        if (oneRm == null && maxReps == null && seconds == null) null
        else ExerciseRecords(id, exercise.name, oneRm, maxReps, seconds, exercise.load == LoadType.BARBELL)
    }.sortedBy { it.name.lowercase() }
