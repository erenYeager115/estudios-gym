package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.TrainingLog
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

private const val MS_PER_MINUTE = 60_000.0

/**
 * Las cifras de un entreno. [activeMs] es el tiempo en el gimnasio sin las pausas explícitas del cronómetro
 * (los descansos cuentan) y [totalMs] el tiempo de reloj desde el inicio; [kgPerMinute] sale del activo.
 * [records] son ids de ejercicio.
 */
data class WorkoutStats(
    val activeMs: Long,
    val totalMs: Long,
    val tonnageKg: Double,
    val tonnageByGroup: Map<MuscleGroup, Double>,
    val workSets: Int,
    val reps: Int,
    val holdSeconds: Int,
    val exercises: Int,
    val kgPerMinute: Double,
    val records: List<String>,
    /** Grupos con alguna serie de trabajo hecha, aunque no sumen tonelaje (planchas, peso corporal sin peso conocido). */
    val workedGroups: Set<MuscleGroup> = emptySet(),
)

/** Si el entreno sigue abierto, el tiempo llega hasta [now]. Solo cuentan las series marcadas y nunca los calentamientos. */
fun workoutStats(session: SessionDetail, history: TrainingLog, catalog: ExerciseCatalog, now: Long): WorkoutStats {
    val header = session.header
    val startedAt = header.startedAt.toEpochMilli()
    val end = header.endedAt?.toEpochMilli() ?: now
    val activeMs = WorkoutClock.elapsedMs(startedAt, if (header.endedAt == null) header.pausedAt else null, header.pausedMs, end)
    val totalMs = (end - startedAt).coerceAtLeast(0L)
    // Peso corporal: el del día; si no, el último apuntado hasta el inicio del entreno (si todos son posteriores, el más
    // reciente); si no hay ninguno, esos ejercicios no suman tonelaje.
    val bodyKg = bodyWeightFor(header.bodyWeightKg, history.bodyWeights, header.startedAt)

    var tonnage = 0.0
    val byGroup = mutableMapOf<MuscleGroup, Double>()
    var workSets = 0
    var reps = 0
    var hold = 0
    var exercises = 0
    val records = mutableListOf<String>()
    val worked = mutableSetOf<MuscleGroup>()

    for (entry in session.exercises) {
        val work = entry.sets.filter { it.done && !it.warmup }
        if (work.isEmpty()) continue
        val exercise = catalog.find(entry.exerciseId)
        exercises++
        workSets += work.size
        if (entry.measure == Measure.SECONDS) hold += work.sumOf { it.reps } else reps += work.sumOf { it.reps }
        val kg = tonnageOf(entry, exercise, work, bodyKg)
        tonnage += kg
        // De un ejercicio retirado no se sabe el músculo: suma al total pero no a un grupo.
        primaryGroup(exercise)?.let { group ->
            worked += group
            if (kg > 0) byGroup.merge(group, kg, Double::plus)
        }
        if (exercise != null && isRecordVsHistory(entry, exercise, history, header.id)) records += entry.exerciseId
    }
    val minutes = activeMs / MS_PER_MINUTE
    return WorkoutStats(
        activeMs, totalMs, tonnage, byGroup, workSets, reps, hold, exercises,
        if (minutes > 0) tonnage / minutes else 0.0, records.distinct(), worked,
    )
}

/**
 * El peso corporal con el que se mide un entreno, igual en el resumen y en las gráficas: el apuntado en el propio entreno;
 * si no, el último apuntado hasta su inicio (si todos son posteriores, el más reciente); null si no hay ninguno.
 */
fun bodyWeightFor(sessionBodyKg: Double?, bodyWeights: List<BodyWeight>, startedAt: Instant): Double? =
    sessionBodyKg
        ?: bodyWeights.filter { it.at <= startedAt }.maxByOrNull { it.at }?.kg
        ?: bodyWeights.maxByOrNull { it.at }?.kg

/**
 * El tonelaje de un ejercicio: la única regla de la app (resumen, estadísticas y gráficas). Solo cuentan las series de
 * trabajo; las de tiempo no suman. Con peso corporal es cuerpo + lastre por repetición, y sin peso conocido no suma.
 */
fun exerciseTonnageKg(measure: Measure, load: LoadType, sets: List<SetLog>, bodyKg: Double?): Double {
    if (measure == Measure.SECONDS) return 0.0
    if (load != LoadType.BODYWEIGHT) return volumeKg(measure, load, sets)
    if (bodyKg == null) return 0.0
    return sets.filter { !it.warmup }.sumOf { (bodyKg + it.weightKg) * it.reps }
}

/**
 * El historial tal y como estaba el día del entreno [sessionId]: sin los entrenos de días posteriores, para que las
 * marcas de un entreno antiguo no dependan de lo que se hizo después. Si el entreno no está en el historial, queda entero.
 */
fun TrainingLog.upToSessionDay(sessionId: Long): TrainingLog {
    val day = exercises.firstOrNull { it.sessionId == sessionId }?.date ?: return this
    return copy(exercises = exercises.filter { it.date <= day })
}

/** El músculo principal manda: el primero que cuenta para volumen; si ninguno, el primero. */
private fun primaryGroup(exercise: Exercise?): MuscleGroup? =
    exercise?.primary?.let { muscles -> (muscles.firstOrNull { it.countsForVolume } ?: muscles.firstOrNull())?.group }

private fun tonnageOf(entry: SessionExercise, exercise: Exercise?, work: List<com.estudiosgym.app.data.training.SessionSet>, bodyKg: Double?): Double {
    // Un ejercicio retirado cuenta como de barra, igual que al terminar el entreno.
    val load = exercise?.load ?: LoadType.BARBELL
    return exerciseTonnageKg(entry.measure, load, work.map { SetLog(it.weightKg ?: 0.0, it.reps) }, bodyKg)
}

/** ¿Hoy hay una marca respecto a los entrenos anteriores? Mismo criterio que los rangos (`isRecord`). */
private fun isRecordVsHistory(entry: SessionExercise, exercise: Exercise, history: TrainingLog, sessionId: Long): Boolean {
    val now = entry.sets.filter { it.done }.map { SetLog(it.weightKg ?: 0.0, it.reps, it.warmup) }
    val before = history.exercises
        .filter { it.exerciseId == entry.exerciseId && it.measure == entry.measure && it.sessionId != sessionId }
        .flatMap { it.sets }
    return isRecord(entry.measure, exercise.load, now, before)
}

data class WorkoutComparison(val tonnageDeltaKg: Double, val activeDeltaMs: Long, val setsDelta: Int)

/** Hoy menos la última vez (positivo = más hoy). Null si no hay entreno anterior de esa rutina. */
fun compareWithPrevious(current: WorkoutStats, previous: WorkoutStats?): WorkoutComparison? =
    previous?.let {
        WorkoutComparison(current.tonnageKg - it.tonnageKg, current.activeMs - it.activeMs, current.workSets - it.workSets)
    }

enum class StatsPeriod(val label: String) { WEEK("Semana"), MONTH("Mes"), QUARTER("Trimestre") }

/**
 * El primer día de la franja que contiene [date]: el primer día de la semana ([firstDayOfWeek], lunes por defecto),
 * día 1 del mes o día 1 del trimestre natural.
 */
fun periodStart(date: LocalDate, period: StatsPeriod, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): LocalDate = when (period) {
    StatsPeriod.WEEK -> date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    StatsPeriod.MONTH -> date.withDayOfMonth(1)
    StatsPeriod.QUARTER -> date.withDayOfMonth(1).withMonth((date.monthValue - 1) / 3 * 3 + 1)
}

/** Las cifras de un entreno con el día en que se hizo. */
data class WorkoutStatsAt(val date: LocalDate, val stats: WorkoutStats)

data class PeriodStats(
    val start: LocalDate,
    val sessions: Int,
    val activeMs: Long,
    val tonnageKg: Double,
    val tonnageByGroup: Map<MuscleGroup, Double>,
    val workSets: Int,
    val reps: Int,
    val kgPerMinute: Double,
)

/** Los últimos [count] periodos hasta el de [today] incluido, del más antiguo al actual; los vacíos van a cero. */
fun periodStats(
    sessions: List<WorkoutStatsAt>,
    period: StatsPeriod,
    count: Int,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): List<PeriodStats> {
    val current = periodStart(today, period, firstDayOfWeek)
    val byStart = sessions.groupBy { periodStart(it.date, period, firstDayOfWeek) }
    return (count - 1 downTo 0).map { back ->
        val start = when (period) {
            StatsPeriod.WEEK -> current.minusWeeks(back.toLong())
            StatsPeriod.MONTH -> current.minusMonths(back.toLong())
            StatsPeriod.QUARTER -> current.minusMonths(3L * back)
        }
        val items = byStart[start].orEmpty().map { it.stats }
        val active = items.sumOf { it.activeMs }
        val tonnage = items.sumOf { it.tonnageKg }
        val minutes = active / MS_PER_MINUTE
        PeriodStats(
            start, items.size, active, tonnage,
            items.flatMap { it.tonnageByGroup.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() },
            items.sumOf { it.workSets }, items.sumOf { it.reps },
            if (minutes > 0) tonnage / minutes else 0.0,
        )
    }
}

/**
 * Las cifras de cada entreno terminado con su día en la zona [zone], midiendo cada uno con lo que había hasta su día
 * (como el resumen del entreno): las marcas y el peso corporal no dependen de lo hecho después.
 */
fun sessionStatsByDay(sessions: List<SessionDetail>, log: TrainingLog, catalog: ExerciseCatalog, zone: ZoneId): List<WorkoutStatsAt> =
    sessions.map { session ->
        val header = session.header
        val atTheTime = log.upToSessionDay(header.id)
        // Terminado: el reloj de ahora no interviene.
        WorkoutStatsAt(header.startedAt.atZone(zone).toLocalDate(), workoutStats(session, atTheTime, catalog, header.startedAt.toEpochMilli()))
    }
