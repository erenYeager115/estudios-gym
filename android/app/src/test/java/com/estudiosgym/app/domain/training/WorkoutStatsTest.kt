package com.estudiosgym.app.domain.training

import java.time.DayOfWeek
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.TrainingLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class WorkoutStatsTest {
    private val catalog = realCatalog()
    private val start = 1_000_000_000_000L
    private val minute = 60_000L

    private fun set(kg: Double?, reps: Int, warmup: Boolean = false, done: Boolean = true) =
        SessionSet(0, kg, reps, warmup, done)

    private fun exercise(id: String, vararg sets: SessionSet, measure: Measure = Measure.REPS) =
        SessionExercise(0, id, measure, 8, 12, sets.size, 90, null, false, null, sets.toList())

    private fun session(
        vararg exercises: SessionExercise,
        bodyKg: Double? = null,
        endMin: Long? = 60,
        pausedMs: Long = 0,
        id: Long = 10,
    ) = SessionDetail(
        SessionHeader(id, Instant.ofEpochMilli(start), endMin?.let { Instant.ofEpochMilli(start + it * minute) }, 0, "Torso", bodyKg, 1, null, pausedMs),
        exercises.toList(),
    )

    private fun log(
        exercises: List<LoggedExercise> = emptyList(),
        weights: List<BodyWeight> = emptyList(),
    ) = TrainingLog(exercises, weights, null)

    private fun stats(s: SessionDetail, history: TrainingLog = log()) = workoutStats(s, history, catalog, start + 90 * minute)

    @Test fun tonnageExcludesWarmups() {
        val s = stats(session(exercise("press-banca-barra", set(40.0, 10, warmup = true), set(80.0, 5), set(80.0, 5, done = false))))
        assertEquals(400.0, s.tonnageKg, 1e-9)
        assertEquals(1, s.workSets)
        assertEquals(5, s.reps)
        assertEquals(1, s.exercises)
    }

    @Test fun bodyweightUsesDayWeightElseLast() {
        val pullUps = exercise("dominada-pronacion", set(null, 10))
        // Con peso del día: 80 × 10.
        assertEquals(800.0, stats(session(pullUps, bodyKg = 80.0), log(weights = listOf(BodyWeight(1, Instant.ofEpochMilli(start), 90.0)))).tonnageKg, 1e-9)
        // Sin peso del día: el último apuntado (el más reciente), con lastre incluido.
        val weights = listOf(BodyWeight(2, Instant.ofEpochMilli(start), 70.0), BodyWeight(1, Instant.ofEpochMilli(start - 1000), 99.0))
        val withBelt = exercise("dominada-pronacion", set(10.0, 10))
        assertEquals(800.0, stats(session(withBelt), log(weights = weights)).tonnageKg, 1e-9)
        // Sin ningún peso: 0, pero sigue contando series y repeticiones.
        val none = stats(session(pullUps))
        assertEquals(0.0, none.tonnageKg, 1e-9)
        assertEquals(10, none.reps)
        assertEquals(1, none.workSets)
    }

    @Test fun holdSetsCountSecondsNotReps() {
        val s = stats(session(exercise("plancha", set(null, 45), set(null, 30), measure = Measure.SECONDS), bodyKg = 80.0))
        assertEquals(75, s.holdSeconds)
        assertEquals(0, s.reps)
        assertEquals(2, s.workSets)
        assertEquals(0.0, s.tonnageKg, 1e-9)
    }

    @Test fun tonnageGoesToPrimaryGroup() {
        // Press banca: pecho medio como principal; el tríceps y el hombro secundarios no reciben nada.
        val s = stats(session(exercise("press-banca-barra", set(100.0, 5)), exercise("press-banca-mancuernas", set(30.0, 10))))
        // Mancuernas en pareja: 30 × 10 × 2 = 600.
        assertEquals(500.0 + 600.0, s.tonnageKg, 1e-9)
        assertEquals(mapOf(MuscleGroup.CHEST to 1100.0), s.tonnageByGroup)
    }

    @Test fun kgPerMinuteUsesActiveTime() {
        // 60 min de reloj, 20 min de pausas: 40 min activos; los descansos cuentan.
        val s = stats(session(exercise("press-banca-barra", set(100.0, 10)), pausedMs = 20 * minute))
        assertEquals(40 * minute, s.activeMs)
        assertEquals(60 * minute, s.totalMs)
        assertEquals(1000.0 / 40, s.kgPerMinute, 1e-9)
    }

    @Test fun openSessionRunsUntilNowAndRespectsCurrentPause() {
        val open = SessionDetail(
            SessionHeader(1, Instant.ofEpochMilli(start), null, 0, "x", null, 1, start + 30 * minute, 0),
            listOf(exercise("press-banca-barra", set(50.0, 10))),
        )
        val s = workoutStats(open, log(), catalog, start + 50 * minute)
        assertEquals(30 * minute, s.activeMs)
        assertEquals(50 * minute, s.totalMs)
    }

    @Test fun recordsMatchRankLogic() {
        fun past(kg: Double, reps: Int) = LoggedExercise(5, LocalDate.of(2026, 1, 1), "press-banca-barra", Measure.REPS, 80.0, listOf(SetLog(kg, reps)))
        val s = session(exercise("press-banca-barra", set(100.0, 5)))
        assertEquals(listOf("press-banca-barra"), stats(s, log(listOf(past(90.0, 5)))).records)
        assertTrue(stats(s, log(listOf(past(100.0, 5)))).records.isEmpty())
        // La primera vez que se hace un ejercicio no es una marca.
        assertTrue(stats(s).records.isEmpty())
        // El propio entreno ya guardado en el historial no se compara consigo mismo.
        val self = LoggedExercise(10, LocalDate.of(2026, 2, 1), "press-banca-barra", Measure.REPS, 80.0, listOf(SetLog(100.0, 5)))
        assertTrue(stats(s, log(listOf(past(100.0, 5), self))).records.isEmpty())
    }

    @Test fun comparisonWithPrevious() {
        val a = stats(session(exercise("press-banca-barra", set(100.0, 10), set(100.0, 10)), endMin = 70))
        val b = stats(session(exercise("press-banca-barra", set(100.0, 10)), endMin = 60))
        val c = compareWithPrevious(a, b)
        assertNotNull(c)
        assertEquals(1000.0, c!!.tonnageDeltaKg, 1e-9)
        assertEquals(10 * minute, c.activeDeltaMs)
        assertEquals(1, c.setsDelta)
        assertNull(compareWithPrevious(a, null))
    }

    // ── Franjas ─────────────────────────────────────────────────────────────

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    private fun at(date: LocalDate, tonnage: Double, active: Long = 30 * minute, sets: Int = 3, group: MuscleGroup = MuscleGroup.CHEST) =
        WorkoutStatsAt(date, WorkoutStats(active, active, tonnage, mapOf(group to tonnage), sets, 20, 0, 2, 0.0, emptyList()))

    @Test fun weekStartsMonday() {
        assertEquals(day(2026, 12, 14), periodStart(day(2026, 12, 20), StatsPeriod.WEEK)) // sábado
        assertEquals(day(2026, 12, 14), periodStart(day(2026, 12, 14), StatsPeriod.WEEK))
        assertEquals(day(2026, 12, 21), periodStart(day(2026, 12, 27), StatsPeriod.WEEK)) // domingo
        assertEquals(day(2026, 12, 1), periodStart(day(2026, 12, 19), StatsPeriod.MONTH))
    }

    @Test fun quarterBoundaries() {
        assertEquals(day(2026, 1, 1), periodStart(day(2026, 3, 31), StatsPeriod.QUARTER))
        assertEquals(day(2026, 4, 1), periodStart(day(2026, 4, 1), StatsPeriod.QUARTER))
        assertEquals(day(2026, 7, 1), periodStart(day(2026, 9, 30), StatsPeriod.QUARTER))
        assertEquals(day(2026, 10, 1), periodStart(day(2026, 12, 31), StatsPeriod.QUARTER))
    }

    @Test fun yearChangeInPeriods() {
        val today = day(2026, 1, 8)
        val weeks = periodStats(emptyList(), StatsPeriod.WEEK, 3, today)
        assertEquals(listOf(day(2025, 12, 22), day(2025, 12, 29), day(2026, 1, 5)), weeks.map { it.start })
        val months = periodStats(emptyList(), StatsPeriod.MONTH, 3, today)
        assertEquals(listOf(day(2025, 11, 1), day(2025, 12, 1), day(2026, 1, 1)), months.map { it.start })
        val quarters = periodStats(emptyList(), StatsPeriod.QUARTER, 3, today)
        assertEquals(listOf(day(2025, 7, 1), day(2025, 10, 1), day(2026, 1, 1)), quarters.map { it.start })
        // Un entreno del 31/12 y otro del 2/1 caen en la misma semana, pero en meses distintos.
        val both = listOf(at(day(2025, 12, 31), 100.0), at(day(2026, 1, 2), 200.0))
        assertEquals(2, periodStats(both, StatsPeriod.WEEK, 2, today)[0].sessions)
        assertEquals(listOf(1, 1), periodStats(both, StatsPeriod.MONTH, 2, today).map { it.sessions })
    }

    @Test fun emptyPeriodsAreZero() {
        val today = day(2026, 12, 19)
        val result = periodStats(listOf(at(day(2026, 12, 15), 1000.0, sets = 4), at(day(2026, 12, 17), 500.0, sets = 2)), StatsPeriod.WEEK, 12, today)
        assertEquals(12, result.size)
        val last = result.last()
        assertEquals(day(2026, 12, 14), last.start)
        assertEquals(2, last.sessions)
        assertEquals(1500.0, last.tonnageKg, 1e-9)
        assertEquals(6, last.workSets)
        assertEquals(40, last.reps)
        assertEquals(60 * minute, last.activeMs)
        assertEquals(25.0, last.kgPerMinute, 1e-9)
        assertEquals(mapOf(MuscleGroup.CHEST to 1500.0), last.tonnageByGroup)
        val empty = result.first()
        assertEquals(0, empty.sessions)
        assertEquals(0.0, empty.tonnageKg, 1e-9)
        assertEquals(0.0, empty.kgPerMinute, 1e-9)
        assertTrue(empty.tonnageByGroup.isEmpty())
        // Un entreno fuera de los 12 periodos no aparece.
        val old = periodStats(listOf(at(day(2025, 1, 1), 999.0)), StatsPeriod.WEEK, 12, today)
        assertEquals(0.0, old.sumOf { it.tonnageKg }, 1e-9)
    }

    @Test fun workedGroupsIncludeThoseWithoutTonnage() {
        val s = stats(
            session(
                exercise("plancha", set(null, 45), measure = Measure.SECONDS),
                exercise("press-banca-barra", set(100.0, 5), set(60.0, 5, done = false)),
                exercise("remo-barra", set(50.0, 8, done = false)),
                bodyKg = 80.0,
            ),
        )
        // La plancha no suma tonelaje pero el abdomen está trabajado; el remo sin series hechas no.
        assertEquals(setOf(MuscleGroup.ABS, MuscleGroup.CHEST), s.workedGroups)
        assertEquals(setOf(MuscleGroup.CHEST), s.tonnageByGroup.keys)
    }

    @Test fun lastBodyWeightIgnoresWeighInsAfterTheWorkout() {
        val pullUps = exercise("dominada-pronacion", set(null, 10))
        // Dos pesajes antes (el más reciente es 80) y uno posterior (60): manda el último anterior al entreno.
        val weights = listOf(
            BodyWeight(3, Instant.ofEpochMilli(start + 5 * minute), 60.0),
            BodyWeight(2, Instant.ofEpochMilli(start - minute), 80.0),
            BodyWeight(1, Instant.ofEpochMilli(start - 10 * minute), 99.0),
        )
        assertEquals(800.0, stats(session(pullUps), log(weights = weights)).tonnageKg, 1e-9)
    }

    @Test fun lastBodyWeightFallsBackToTheMostRecentWhenAllAreLater() {
        val pullUps = exercise("dominada-pronacion", set(null, 10))
        val weights = listOf(
            BodyWeight(2, Instant.ofEpochMilli(start + 9 * minute), 70.0),
            BodyWeight(1, Instant.ofEpochMilli(start + 5 * minute), 60.0),
        )
        assertEquals(700.0, stats(session(pullUps), log(weights = weights)).tonnageKg, 1e-9)
    }

    @Test fun recordsOfAnOldWorkoutIgnoreLaterTraining() {
        fun logged(id: Long, date: LocalDate, kg: Double) =
            LoggedExercise(id, date, "press-banca-barra", Measure.REPS, 80.0, listOf(SetLog(kg, 5)))
        val old = logged(10, LocalDate.of(2026, 2, 1), 100.0)
        val before = logged(5, LocalDate.of(2026, 1, 1), 90.0)
        val later = logged(20, LocalDate.of(2026, 3, 1), 120.0)
        val full = log(listOf(before, old, later))
        val s = session(exercise("press-banca-barra", set(100.0, 5)))
        // Con todo el historial, un entreno posterior más pesado quita la marca; recortado al día, vuelve a haberla.
        assertTrue(stats(s, full).records.isEmpty())
        assertEquals(listOf("press-banca-barra"), stats(s, full.upToSessionDay(10)).records)
        // El resto del historial no cambia y un entreno que no está en él lo deja entero.
        assertEquals(full.bodyWeights, full.upToSessionDay(10).bodyWeights)
        assertEquals(full, full.upToSessionDay(999))
    }

    @Test fun summaryAndWeeklyChartsShareOneTonnageRule() {
        val day = LocalDate.of(2026, 3, 4)
        val at = Instant.ofEpochMilli(start)
        val weights = listOf(BodyWeight(1, at.minusSeconds(3600), 82.0))
        val s = session(
            exercise("dominada-pronacion", set(5.0, 8), set(null, 6), set(30.0, 5, warmup = true)),
            exercise("press-banca-barra", set(80.0, 5), set(60.0, 10)),
            exercise("plancha", set(null, 45), measure = Measure.SECONDS),
        )
        val fromSummary = stats(s, log(weights = weights)).tonnageKg
        fun sets(id: String, vararg x: SetLog) =
            LoggedExercise(10, day, id, if (id == "plancha") Measure.SECONDS else Measure.REPS, 70.0, x.toList(), startedAt = at)
        val entries = listOf(
            sets("dominada-pronacion", SetLog(5.0, 8), SetLog(0.0, 6), SetLog(30.0, 5, warmup = true)),
            sets("press-banca-barra", SetLog(80.0, 5), SetLog(60.0, 10)),
            sets("plancha", SetLog(0.0, 45)),
        )
        val fromCharts = com.estudiosgym.app.domain.progress
            .weeklyTotals(entries, null, day, catalog, weights).single().volumeKg
        assertEquals(fromSummary, fromCharts, 1e-9)
        assertEquals((87.0 * 8 + 82.0 * 6) + 400.0 + 600.0, fromCharts, 1e-9)
    }

    @Test fun weekCanStartOnSunday() {
        val sunday = DayOfWeek.SUNDAY
        assertEquals(day(2026, 12, 20), periodStart(day(2026, 12, 20), StatsPeriod.WEEK, sunday)) // domingo
        assertEquals(day(2026, 12, 20), periodStart(day(2026, 12, 26), StatsPeriod.WEEK, sunday)) // sábado
        assertEquals(day(2026, 12, 13), periodStart(day(2026, 12, 19), StatsPeriod.WEEK, sunday)) // sábado anterior
        // Mes y trimestre no dependen del primer día de la semana.
        assertEquals(day(2026, 12, 1), periodStart(day(2026, 12, 19), StatsPeriod.MONTH, sunday))
        assertEquals(day(2026, 10, 1), periodStart(day(2026, 12, 19), StatsPeriod.QUARTER, sunday))
    }

    @Test fun sessionsOnSundayFallInDifferentWeeksDependingOnTheSetting() {
        val today = day(2026, 12, 23)
        // Un entreno el domingo 20 y otro el lunes 21.
        val sessions = listOf(at(day(2026, 12, 20), 1000.0), at(day(2026, 12, 21), 500.0))
        val monday = periodStats(sessions, StatsPeriod.WEEK, 2, today)
        assertEquals(listOf(1, 1), monday.map { it.sessions }) // domingo en la semana anterior, lunes en la actual
        val sunday = periodStats(sessions, StatsPeriod.WEEK, 2, today, DayOfWeek.SUNDAY)
        assertEquals(listOf(0, 2), sunday.map { it.sessions }) // los dos en la semana que empieza el 20
        assertEquals(day(2026, 12, 20), sunday.last().start)
    }
}
