package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.StatsPeriod
import com.estudiosgym.app.domain.training.bodyWeightFor
import com.estudiosgym.app.domain.training.contribution
import com.estudiosgym.app.domain.training.exerciseTonnageKg
import com.estudiosgym.app.domain.training.estimatedOneRm
import com.estudiosgym.app.domain.training.periodStart
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class Point(val date: LocalDate, val value: Double)

/** El tramo de historial que se enseña en las gráficas. */
enum class Period(val label: String, val months: Long?) {
    THREE("3 meses", 3), SIX("6 meses", 6), ALL("Todo", null);

    /** El primer día que entra, o null si entra todo. */
    fun since(today: LocalDate): LocalDate? = months?.let(today::minusMonths)
}

/** Qué se dibuja de un ejercicio: depende de cómo se mide y con qué se carga. */
enum class SeriesKind(val title: String, val unit: String) {
    ONE_RM("1RM estimado", "kg"),
    TOTAL_ONE_RM("1RM estimado (cuerpo + lastre)", "kg"),
    REPS("Más repeticiones en una serie", "reps"),
    SECONDS("Mejor marca", "s"),
    ASSISTANCE("Menor ayuda", "kg"),
}

data class ExerciseSeries(val kind: SeriesKind, val points: List<Point>)

/** Un punto por día con la mejor serie de trabajo. Los días sin dato no dan punto. */
fun exerciseSeries(exercise: Exercise, log: List<LoggedExercise>, since: LocalDate?): ExerciseSeries {
    val kind = when {
        exercise.measure == Measure.SECONDS -> SeriesKind.SECONDS
        exercise.load == LoadType.ASSISTED -> SeriesKind.ASSISTANCE
        exercise.load != LoadType.BODYWEIGHT -> SeriesKind.ONE_RM
        RANKED_EXERCISES[exercise.id]?.bodyweight == true -> SeriesKind.TOTAL_ONE_RM
        else -> SeriesKind.REPS
    }
    val points = log
        .filter { it.exerciseId == exercise.id && it.measure == exercise.measure && it.isSince(since) }
        .groupBy { it.date }
        .mapNotNull { (date, entries) ->
            val values = entries.flatMap { entry ->
                entry.sets.filter { !it.warmup }.mapNotNull { set ->
                    when (kind) {
                        SeriesKind.ONE_RM -> estimatedOneRm(set.weightKg, set.reps)
                        SeriesKind.TOTAL_ONE_RM -> bodyweightOneRm(entry.bodyWeightKg, set)
                        SeriesKind.REPS, SeriesKind.SECONDS -> set.reps.toDouble()
                        SeriesKind.ASSISTANCE -> set.weightKg
                    }
                }
            }
            // Con ayuda, la mejor marca es la que menos usa.
            val best = if (kind == SeriesKind.ASSISTANCE) values.minOrNull() else values.maxOrNull()
            best?.let { Point(date, it) }
        }
        .sortedBy { it.date }
    return ExerciseSeries(kind, points)
}

/**
 * La mejor marca de cada semana, mes o trimestre (la más baja con ayuda), puesta en el primer día de la franja.
 * Las franjas sin datos no dan punto.
 */
fun groupedByPeriod(
    points: List<Point>,
    period: StatsPeriod,
    kind: SeriesKind,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): List<Point> =
    points.groupBy { periodStart(it.date, period, firstDayOfWeek) }
        .map { (start, inPeriod) ->
            val values = inPeriod.map { it.value }
            Point(start, (if (kind == SeriesKind.ASSISTANCE) values.minOrNull() else values.maxOrNull()) ?: 0.0)
        }
        .sortedBy { it.date }

/** Una semana completa; [start] es su primer día (lunes por defecto). */
data class Week(val start: LocalDate, val sessions: Int, val volumeKg: Double)

/**
 * Entrenos y volumen de cada semana, desde la del primer entreno del periodo hasta la de hoy,
 * sin saltarse las vacías. Si el periodo empieza a mitad de semana, esa semana entra entera.
 */
fun weeklyTotals(
    log: List<LoggedExercise>,
    since: LocalDate?,
    today: LocalDate,
    catalog: ExerciseCatalog,
    bodyWeights: List<BodyWeight>,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): List<Week> {
    val weekStart = { date: LocalDate -> date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)) }
    val from = since?.let(weekStart)
    val byWeek = log.filter { it.isSince(from) }.groupBy { weekStart(it.date) }
    val first = byWeek.keys.minOrNull() ?: return emptyList()
    val last = weekStart(today)
    return generateSequence(first) { it.plusWeeks(1) }
        .takeWhile { it <= last }
        .map { start ->
            val entries = byWeek[start].orEmpty()
            val volume = entries.sumOf { entry ->
                // Un ejercicio retirado cuenta como de barra, igual que al terminar el entreno.
                val load = catalog.find(entry.exerciseId)?.load ?: LoadType.BARBELL
                // Misma regla y mismo peso corporal que el resumen del entreno (WorkoutStats).
                val startedAt = entry.startedAt ?: entry.date.atStartOfDay(ZoneId.systemDefault()).toInstant()
                exerciseTonnageKg(entry.measure, load, entry.sets, bodyWeightFor(entry.sessionBodyKg, bodyWeights, startedAt))
            }
            Week(start, entries.distinctBy { it.sessionId }.size, volume)
        }
        .toList()
}

/** Series de trabajo de cada grupo en los últimos siete días, contando hoy. */
fun setsLast7Days(log: List<LoggedExercise>, today: LocalDate, catalog: ExerciseCatalog): Map<MuscleGroup, Double> {
    val weekAgo = today.minusDays(7)
    // De un ejercicio retirado no se sabe qué músculos trabajaba.
    val done = log.filter { it.date > weekAgo }.mapNotNull { entry ->
        catalog.find(entry.exerciseId)?.let { it to entry.sets.count { set -> !set.warmup } }
    }
    return MuscleGroup.entries.associateWith { group ->
        done.sumOf { (exercise, sets) -> sets * contribution(exercise, group) }
    }
}

/** Cómo va un grupo frente a sus series semanales objetivo. */
enum class WorkLevel(val label: String) { NONE("Nada"), LOW("Menos de la mitad"), ALMOST("Casi"), DONE("Cumplido") }

fun workLevel(sets: Double, target: Int): WorkLevel = when {
    sets <= 0 -> WorkLevel.NONE
    sets < target / 2.0 -> WorkLevel.LOW
    sets < target -> WorkLevel.ALMOST
    else -> WorkLevel.DONE
}

private fun LoggedExercise.isSince(since: LocalDate?): Boolean = since == null || date >= since
