package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.StatsPeriod
import com.estudiosgym.app.domain.training.estimatedOneRm
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.data.training.BodyWeight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesTest {

    private val catalog = realCatalog()

    /** Un viernes: su semana empieza el lunes 7. */
    private val today = LocalDate.of(2026, 12, 11)

    private fun ago(days: Long) = today.minusDays(days)

    private fun entry(
        id: String,
        vararg sets: SetLog,
        date: LocalDate = today,
        session: Long = date.toEpochDay(),
        body: Double = 80.0,
        measure: Measure = catalog.find(id)?.measure ?: Measure.REPS,
    ) = LoggedExercise(session, date, id, measure, body, sets.toList())

    private fun series(id: String, vararg log: LoggedExercise, since: LocalDate? = null) =
        exerciseSeries(catalog.find(id)!!, log.toList(), since)

    @Test fun periodsStartThatManyMonthsAgo() {
        assertEquals(LocalDate.of(2026, 9, 11), Period.THREE.since(today))
        assertEquals(LocalDate.of(2026, 6, 11), Period.SIX.since(today))
        assertNull(Period.ALL.since(today))
    }

    @Test fun oneRmPerDayTakesTheBestSet() {
        val id = "press-banca-barra"
        val result = series(
            id,
            entry(id, SetLog(60.0, 10), SetLog(80.0, 3), SetLog(200.0, 1, warmup = true), date = ago(2)),
            // Otro entreno el mismo día, más flojo.
            entry(id, SetLog(70.0, 6), date = ago(2), session = 99),
            entry(id, SetLog(90.0, 1), date = ago(9)),
            // Ni otro ejercicio ni otra forma de medir.
            entry("sentadilla-barra", SetLog(150.0, 5), date = ago(5)),
            entry(id, SetLog(300.0, 1), date = ago(4), measure = Measure.SECONDS),
        )
        assertEquals(SeriesKind.ONE_RM, result.kind)
        assertEquals(
            listOf(Point(ago(9), estimatedOneRm(90.0, 1)!!), Point(ago(2), estimatedOneRm(80.0, 3)!!)),
            result.points,
        )
    }

    @Test fun theSeriesStartsWithThePeriod() {
        val id = "press-banca-barra"
        val result = series(
            id,
            entry(id, SetLog(60.0, 5), date = ago(11)),
            entry(id, SetLog(62.5, 5), date = ago(10)),
            entry(id, SetLog(65.0, 5), date = ago(1)),
            since = ago(10),
        )
        assertEquals(listOf(ago(10), ago(1)), result.points.map { it.date })
    }

    @Test fun timedAssistedAndBodyweightUseTheirOwnMeasure() {
        val plank = series("plancha", entry("plancha", SetLog(0.0, 30), SetLog(0.0, 45), SetLog(0.0, 90, warmup = true)))
        assertEquals(SeriesKind.SECONDS, plank.kind)
        assertEquals(listOf(Point(today, 45.0)), plank.points)

        val assisted = series(
            "dominada-asistida",
            entry("dominada-asistida", SetLog(30.0, 8), SetLog(20.0, 5), SetLog(5.0, 3, warmup = true)),
        )
        assertEquals(SeriesKind.ASSISTANCE, assisted.kind)
        assertEquals(listOf(Point(today, 20.0)), assisted.points)

        // Dominadas: cuerpo más lastre, y las series largas cuentan como 12, igual que al puntuar.
        val pullups = series("dominada-pronacion", entry("dominada-pronacion", SetLog(10.0, 5), SetLog(0.0, 20)))
        assertEquals(SeriesKind.TOTAL_ONE_RM, pullups.kind)
        assertEquals(listOf(Point(today, bodyweightOneRm(80.0, SetLog(0.0, 20))!!)), pullups.points)
        assertEquals(112.0, pullups.points.single().value, 1e-9)

        val pushups = series("flexiones", entry("flexiones", SetLog(0.0, 15), SetLog(0.0, 22)))
        assertEquals(SeriesKind.REPS, pushups.kind)
        assertEquals(listOf(Point(today, 22.0)), pushups.points)
    }

    @Test fun daysWithoutAnEstimateHaveNoPoint() {
        val id = "press-banca-barra"
        val result = series(
            id,
            entry(id, SetLog(40.0, 15), SetLog(40.0, 15), date = ago(3)),
            entry(id, SetLog(60.0, 5, warmup = true), date = ago(2)),
            entry(id, SetLog(60.0, 5), date = ago(1)),
        )
        assertEquals(listOf(ago(1)), result.points.map { it.date })
        assertTrue(series(id, entry(id, SetLog(40.0, 15))).points.isEmpty())
    }

    @Test fun weeksIncludeTheEmptyOnes() {
        val log = listOf(
            entry("press-banca-barra", SetLog(60.0, 10), SetLog(20.0, 10, warmup = true), date = today.minusWeeks(3)),
            // Mismo entreno: el de mancuernas cuenta las dos, el retirado como barra y el de tiempo nada.
            entry("press-banca-mancuernas", SetLog(20.0, 10)),
            entry("ejercicio-que-ya-no-esta", SetLog(30.0, 10)),
            entry("plancha", SetLog(10.0, 60)),
        )
        assertEquals(
            listOf(
                Week(LocalDate.of(2026, 11, 16), 1, 600.0),
                Week(LocalDate.of(2026, 11, 23), 0, 0.0),
                Week(LocalDate.of(2026, 11, 30), 0, 0.0),
                Week(LocalDate.of(2026, 12, 7), 1, 700.0),
            ),
            weeklyTotals(log, null, today, catalog, emptyList()),
        )
    }

    @Test fun weeksRunFromMondayToSundayAndReachToday() {
        val sunday = LocalDate.of(2026, 11, 29)
        val monday = LocalDate.of(2026, 11, 30)
        val log = listOf(
            entry("press-banca-barra", SetLog(50.0, 2), date = sunday),
            entry("press-banca-barra", SetLog(50.0, 4), date = monday),
            entry("press-banca-barra", SetLog(50.0, 6), date = monday, session = 99),
        )
        assertEquals(
            listOf(
                Week(LocalDate.of(2026, 11, 23), 1, 100.0),
                Week(monday, 2, 500.0),
                Week(LocalDate.of(2026, 12, 7), 0, 0.0),
            ),
            weeklyTotals(log, null, today, catalog, emptyList()),
        )
        // El periodo empieza en la semana del primer entreno que entra en él.
        assertEquals(monday, weeklyTotals(log, monday, today, catalog, emptyList()).first().start)
    }

    @Test fun theFirstWeekOfThePeriodIsWhole() {
        val monday = LocalDate.of(2026, 11, 30)
        val log = listOf(
            entry("press-banca-barra", SetLog(50.0, 8), date = monday.minusDays(1)),
            entry("press-banca-barra", SetLog(50.0, 2), date = monday),
            entry("press-banca-barra", SetLog(50.0, 4), date = monday.plusDays(3)),
        )
        // El periodo empieza un miércoles: su primera semana cuenta desde el lunes.
        assertEquals(Week(monday, 2, 300.0), weeklyTotals(log, monday.plusDays(2), today, catalog, emptyList()).first())
    }

    @Test fun noWorkoutsNoWeeks() {
        assertTrue(weeklyTotals(emptyList(), null, today, catalog, emptyList()).isEmpty())
        val old = listOf(entry("press-banca-barra", SetLog(50.0, 5), date = ago(100)))
        assertTrue(weeklyTotals(old, ago(90), today, catalog, emptyList()).isEmpty())
    }

    @Test fun lastSevenDaysCountsSecondaryAsHalf() {
        val three = Array(3) { SetLog(60.0, 8) }
        val log = listOf(
            entry("press-banca-barra", *three, SetLog(20.0, 10, warmup = true), date = ago(6)),
            entry("press-banca-barra", *three, date = ago(7)),
            entry("ejercicio-que-ya-no-esta", *three),
        )
        val sets = setsLast7Days(log, today, catalog)
        assertEquals(3.0, sets.getValue(MuscleGroup.CHEST), 0.0)
        assertEquals(1.5, sets.getValue(MuscleGroup.TRICEPS), 0.0)
        assertEquals(0.0, sets.getValue(MuscleGroup.BACK), 0.0)
        // El deltoides anterior no suma series a los hombros.
        assertEquals(0.0, sets.getValue(MuscleGroup.SHOULDERS), 0.0)
    }

    @Test fun workLevels() {
        assertEquals(WorkLevel.NONE, workLevel(0.0, 12))
        assertEquals(WorkLevel.LOW, workLevel(5.0, 12))
        assertEquals(WorkLevel.ALMOST, workLevel(6.0, 12))
        assertEquals(WorkLevel.ALMOST, workLevel(11.5, 12))
        assertEquals(WorkLevel.DONE, workLevel(12.0, 12))
    }

    private fun point(date: LocalDate, value: Double) = Point(date, value)

    @Test fun groupingKeepsTheBestMarkOfEachWeek() {
        val points = listOf(
            point(LocalDate.of(2026, 12, 7), 100.0), point(LocalDate.of(2026, 12, 10), 110.0), // misma semana
            point(LocalDate.of(2026, 12, 15), 105.0),
        )
        assertEquals(
            listOf(point(LocalDate.of(2026, 12, 7), 110.0), point(LocalDate.of(2026, 12, 14), 105.0)),
            groupedByPeriod(points, StatsPeriod.WEEK, SeriesKind.ONE_RM),
        )
    }

    @Test fun groupingByMonthAndQuarter() {
        val points = listOf(
            point(LocalDate.of(2026, 10, 5), 90.0), point(LocalDate.of(2026, 11, 20), 95.0), point(LocalDate.of(2026, 12, 2), 92.0),
            point(LocalDate.of(2027, 1, 4), 100.0),
        )
        assertEquals(
            listOf(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)),
            groupedByPeriod(points, StatsPeriod.MONTH, SeriesKind.ONE_RM).map { it.date },
        )
        assertEquals(
            listOf(point(LocalDate.of(2026, 10, 1), 95.0), point(LocalDate.of(2027, 1, 1), 100.0)),
            groupedByPeriod(points, StatsPeriod.QUARTER, SeriesKind.ONE_RM),
        )
    }

    @Test fun groupingAssistedKeepsTheLowestAssistance() {
        val points = listOf(point(LocalDate.of(2026, 12, 7), 40.0), point(LocalDate.of(2026, 12, 9), 30.0))
        assertEquals(listOf(point(LocalDate.of(2026, 12, 7), 30.0)), groupedByPeriod(points, StatsPeriod.WEEK, SeriesKind.ASSISTANCE))
    }

    @Test fun groupingNothingGivesNothing() {
        assertTrue(groupedByPeriod(emptyList(), StatsPeriod.MONTH, SeriesKind.REPS).isEmpty())
    }

    // ── Una sola regla de tonelaje (la del resumen del entreno) ─────────────────

    private val zone = ZoneId.systemDefault()
    private fun startOf(date: LocalDate, hour: Long = 10) = date.atStartOfDay(zone).toInstant().plusSeconds(hour * 3600)

    private fun pullUps(date: LocalDate, sessionKg: Double? = null, vararg sets: SetLog) = LoggedExercise(
        date.toEpochDay(), date, "dominada-pronacion", Measure.REPS, 70.0, sets.toList(),
        sessionBodyKg = sessionKg, startedAt = startOf(date),
    )

    @Test fun weeklyVolumeCountsBodyPlusBeltForBodyweightExercises() {
        val log = listOf(pullUps(today, 80.0, SetLog(10.0, 5), SetLog(0.0, 5, warmup = true)))
        // (80 + 10) × 5; el calentamiento no cuenta.
        assertEquals(450.0, weeklyTotals(log, null, today, catalog, emptyList()).last().volumeKg, 1e-9)
    }

    @Test fun weeklyVolumeUsesTheLastWeightUpToTheStartThenTheMostRecent() {
        val log = listOf(pullUps(today, null, SetLog(0.0, 10)))
        val before = BodyWeight(1, startOf(today, 8), 75.0)
        val older = BodyWeight(2, startOf(today.minusDays(5)), 90.0)
        val after = BodyWeight(3, startOf(today, 20), 60.0)
        // El último apuntado hasta el inicio del entreno (no el más cercano, ni el del perfil, ni 70 por defecto).
        assertEquals(750.0, weeklyTotals(log, null, today, catalog, listOf(older, before, after)).last().volumeKg, 1e-9)
        // Si todos son posteriores al entreno, el más reciente.
        assertEquals(600.0, weeklyTotals(log, null, today, catalog, listOf(after)).last().volumeKg, 1e-9)
        // Sin ninguno, esos ejercicios no suman (como en el resumen), aunque LoggedExercise.bodyWeightKg valga 70.
        assertEquals(0.0, weeklyTotals(log, null, today, catalog, emptyList()).last().volumeKg, 1e-9)
    }

    @Test fun weeklyVolumeSkipsWeightsWhenBodyweightExerciseIsHeld() {
        // Una plancha (tiempo) no suma tonelaje.
        val log = listOf(
            LoggedExercise(1, today, "plancha", Measure.SECONDS, 70.0, listOf(SetLog(0.0, 60)), startedAt = startOf(today)),
        )
        assertEquals(0.0, weeklyTotals(log, null, today, catalog, emptyList()).last().volumeKg, 1e-9)
    }

    @Test fun groupingWeeksFromSunday() {
        val points = listOf(
            point(LocalDate.of(2026, 12, 13), 100.0), // domingo
            point(LocalDate.of(2026, 12, 15), 110.0), // misma semana si empieza en domingo
            point(LocalDate.of(2026, 12, 20), 105.0), // domingo siguiente
        )
        assertEquals(
            listOf(point(LocalDate.of(2026, 12, 13), 110.0), point(LocalDate.of(2026, 12, 20), 105.0)),
            groupedByPeriod(points, StatsPeriod.WEEK, SeriesKind.ONE_RM, java.time.DayOfWeek.SUNDAY),
        )
    }
}
