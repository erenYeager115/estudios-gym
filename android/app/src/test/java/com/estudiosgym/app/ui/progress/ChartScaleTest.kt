package com.estudiosgym.app.ui.progress

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartScaleTest {

    /** Ticks de menor a mayor, a la misma distancia y de 3 a 6. */
    private fun assertUsable(axis: AxisRange) {
        assertTrue("$axis", axis.max > axis.min)
        assertTrue("$axis", axis.ticks.size in 3..6)
        assertEquals("$axis", axis.min, axis.ticks.first(), 0.0)
        assertEquals("$axis", axis.max, axis.ticks.last(), 0.0)
        val steps = axis.ticks.zipWithNext { a, b -> b - a }
        steps.forEach { assertEquals("$axis", steps.first(), it, 1e-9) }
        assertTrue("$axis", steps.first() > 0)
    }

    @Test fun flatSeriesStillHasHeight() {
        val axis = axisRange(listOf(80.0, 80.0))
        assertUsable(axis)
        assertTrue("$axis", axis.min < 80 && axis.max > 80)
    }

    @Test fun singleAndEmptyValues() {
        assertUsable(axisRange(listOf(5.0)))
        assertUsable(axisRange(emptyList()))
        assertUsable(axisRange(listOf(0.0), includeZero = true))
        // Ni con un cero solo se baja de cero.
        assertEquals(0.0, axisRange(listOf(0.0)).min, 0.0)
    }

    @Test fun ticksAreRoundAndCoverTheData() {
        val axis = axisRange(listOf(61.0, 97.0))
        assertUsable(axis)
        assertTrue("$axis", axis.ticks.first() <= 61 && axis.ticks.last() >= 97)
        assertEquals(listOf(60.0, 70.0, 80.0, 90.0, 100.0), axis.ticks)
    }

    @Test fun includeZeroStartsAtZero() {
        val axis = axisRange(listOf(4200.0, 9800.0), includeZero = true)
        assertUsable(axis)
        assertEquals(0.0, axis.min, 0.0)
        assertTrue("$axis", axis.max >= 9800)
    }

    @Test fun wholeNumbersGetWholeTicks() {
        // Los entrenos no se parten.
        for (max in 1..14) {
            val axis = axisRange(listOf(0.0, max.toDouble()), includeZero = true)
            assertUsable(axis)
            axis.ticks.forEach { assertEquals("$axis", 0.0, it % 1, 0.0) }
        }
    }

    @Test fun nearlyEqualValuesDoNotRepeatLabels() {
        val axis = axisRange(listOf(100.0, 100.001))
        assertUsable(axis)
        assertTrue("$axis", axis.ticks[1] - axis.ticks[0] >= 0.5)
    }

    @Test fun horizontalPositionFollowsTime() {
        val first = LocalDate.of(2026, 1, 1)
        val last = first.plusDays(200)
        assertEquals(0f, timeFraction(first, first, last), 0f)
        assertEquals(1f, timeFraction(last, first, last), 0f)
        // Un hueco de meses ocupa su sitio.
        assertEquals(0.05f, timeFraction(first.plusDays(10), first, last), 1e-6f)
        // Con un solo día, en medio: no se divide entre cero.
        assertEquals(0.5f, timeFraction(first, first, first), 0f)
    }
}
