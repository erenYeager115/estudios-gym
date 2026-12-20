package com.estudiosgym.app.ui.progress

import com.estudiosgym.app.domain.training.StatsPeriod
import com.estudiosgym.app.domain.training.WorkoutStats
import com.estudiosgym.app.domain.training.WorkoutStatsAt
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodStatsTabTest {
    private val today = LocalDate.of(2026, 12, 19) // sábado; su semana empieza el 14

    private fun at(date: LocalDate) =
        WorkoutStatsAt(date, WorkoutStats(1, 1, 100.0, emptyMap(), 3, 20, 0, 2, 0.0, emptyList()))

    @Test fun labelsAreInSpanish() {
        assertEquals("Semana del 15 dic", periodLabel(LocalDate.of(2026, 12, 15), StatsPeriod.WEEK, today))
        assertEquals("Semana del 28 dic 2025", periodLabel(LocalDate.of(2025, 12, 28), StatsPeriod.WEEK, today))
        assertEquals("Diciembre 2026", periodLabel(LocalDate.of(2026, 12, 1), StatsPeriod.MONTH, today))
        assertEquals("Marzo 2026", periodLabel(LocalDate.of(2026, 3, 1), StatsPeriod.MONTH, today))
        assertEquals("4.º trimestre 2026", periodLabel(LocalDate.of(2026, 10, 1), StatsPeriod.QUARTER, today))
        assertEquals("1.er trimestre 2026", periodLabel(LocalDate.of(2026, 1, 1), StatsPeriod.QUARTER, today))
    }

    @Test fun axisLabelsAreShort() {
        assertEquals("14 dic", periodAxisLabel(LocalDate.of(2026, 12, 14), StatsPeriod.WEEK))
        assertEquals("dic 2026", periodAxisLabel(LocalDate.of(2026, 12, 1), StatsPeriod.MONTH))
        assertEquals("T4 2026", periodAxisLabel(LocalDate.of(2026, 10, 1), StatsPeriod.QUARTER))
    }

    @Test fun shiftingMovesByWholePeriods() {
        assertEquals(LocalDate.of(2026, 12, 7), shiftPeriod(LocalDate.of(2026, 12, 14), StatsPeriod.WEEK, -1))
        assertEquals(LocalDate.of(2026, 11, 1), shiftPeriod(LocalDate.of(2026, 12, 1), StatsPeriod.MONTH, -1))
        assertEquals(LocalDate.of(2026, 7, 1), shiftPeriod(LocalDate.of(2026, 10, 1), StatsPeriod.QUARTER, -1))
        assertEquals(LocalDate.of(2027, 1, 1), shiftPeriod(LocalDate.of(2026, 10, 1), StatsPeriod.QUARTER, 1))
    }

    @Test fun cannotGoPastTheCurrentPeriod() {
        assertFalse(canGoNext(LocalDate.of(2026, 12, 14), StatsPeriod.WEEK, today))
        assertTrue(canGoNext(LocalDate.of(2026, 12, 7), StatsPeriod.WEEK, today))
        assertFalse(canGoNext(LocalDate.of(2026, 12, 1), StatsPeriod.MONTH, today))
        assertFalse(canGoNext(LocalDate.of(2026, 10, 1), StatsPeriod.QUARTER, today))
    }

    @Test fun cannotGoBackBeforeTheFirstWorkout() {
        val sessions = listOf(at(LocalDate.of(2026, 11, 18)), at(LocalDate.of(2026, 12, 15)))
        // El primero cae en la semana del 16 de noviembre.
        assertTrue(canGoBack(LocalDate.of(2026, 11, 23), StatsPeriod.WEEK, sessions))
        assertFalse(canGoBack(LocalDate.of(2026, 11, 16), StatsPeriod.WEEK, sessions))
        assertFalse(canGoBack(LocalDate.of(2026, 12, 1), StatsPeriod.MONTH, sessions.take(0)))
    }

    @Test fun changingTheKindOfPeriodKeepsTheDayAndNeverPassesToday() {
        assertEquals(LocalDate.of(2026, 12, 1), convertStart(LocalDate.of(2026, 12, 14), StatsPeriod.MONTH, today))
        assertEquals(LocalDate.of(2026, 10, 1), convertStart(LocalDate.of(2026, 11, 1), StatsPeriod.QUARTER, today))
        // De trimestre a semana: el lunes de esa semana (el primer día del trimestre), nunca después de hoy.
        assertEquals(LocalDate.of(2026, 9, 28), convertStart(LocalDate.of(2026, 10, 1), StatsPeriod.WEEK, today))
        assertEquals(LocalDate.of(2026, 12, 14), convertStart(LocalDate.of(2027, 3, 1), StatsPeriod.WEEK, today))
    }

    @Test fun chartsShowTwelveTwelveAndEight() {
        assertEquals(12, chartCount(StatsPeriod.WEEK))
        assertEquals(12, chartCount(StatsPeriod.MONTH))
        assertEquals(8, chartCount(StatsPeriod.QUARTER))
    }

    @Test fun totalTimeIsInHoursAndMinutes() {
        assertEquals("0 min", totalTimeText(0))
        assertEquals("45 min", totalTimeText(45 * 60_000L))
        assertEquals("1 h 05 min", totalTimeText(65 * 60_000L))
        assertEquals("3 h 00 min", totalTimeText(180 * 60_000L))
    }

    @Test fun chartValuesAreRounded() {
        assertEquals(46.0, minutesOf(45 * 60_000L + 40_000L), 0.0)
    }
}
