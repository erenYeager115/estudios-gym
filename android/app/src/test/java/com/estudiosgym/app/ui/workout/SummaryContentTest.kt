package com.estudiosgym.app.ui.workout

import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.WorkoutComparison
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryContentTest {
    private val minute = 60_000L

    @Test fun barsAreSortedAndScaledToTheBiggestGroup() {
        val bars = groupBars(mapOf(MuscleGroup.BACK to 500.0, MuscleGroup.CHEST to 2000.0, MuscleGroup.ABS to 0.0))
        assertEquals(listOf(MuscleGroup.CHEST, MuscleGroup.BACK), bars.map { it.group })
        assertEquals(1f, bars[0].fraction, 1e-6f)
        assertEquals(0.25f, bars[1].fraction, 1e-6f)
        assertTrue(groupBars(emptyMap()).isEmpty())
    }

    @Test fun timesUseTheSameFormatAsTheClock() {
        assertEquals("52:10", durationText(52 * minute + 10_000))
        assertEquals("1:05:30", durationText(65 * minute + 30_000))
        assertEquals("00:00", durationText(0))
    }

    @Test fun comparisonUsesSignsAndDecimalComma() {
        val lines = comparisonLines(WorkoutComparison(tonnageDeltaKg = 1250.5, activeDeltaMs = -(4 * minute + 10_000), setsDelta = 2))
        assertEquals(
            listOf("Tonelaje: +1250,5 kg", "Tiempo activo: −04:10", "Series: +2"),
            lines,
        )
    }

    @Test fun equalValuesSayEqual() {
        val lines = comparisonLines(WorkoutComparison(0.0, 0, 0))
        assertEquals(listOf("Tonelaje: igual", "Tiempo activo: igual", "Series: igual"), lines)
        // Un cambio que se redondea a cero también es «igual».
        assertEquals("Tonelaje: igual", comparisonLines(WorkoutComparison(0.001, 0, 0))[0])
    }

    @Test fun negativeValuesUseAMinusSign() {
        val lines = comparisonLines(WorkoutComparison(-300.0, 90_000, -1))
        assertEquals(listOf("Tonelaje: −300 kg", "Tiempo activo: +01:30", "Series: −1"), lines)
    }

    @Test fun densityAndTonnageUseDecimalComma() {
        assertEquals("42,5 kg/min", densityText(42.5))
        assertEquals("0 kg/min", densityText(0.0))
        assertEquals("1143,8 kg/min", densityText(1143.84))
        assertEquals("12450 kg", tonnageText(12450.0))
        assertEquals("62,5 kg", tonnageText(62.5))
    }

    @Test fun titleOfAFreeWorkoutIsFree() {
        assertEquals("Entreno libre", summaryTitle("Entreno libre"))
        assertEquals("Torso A", summaryTitle("Torso A"))
        assertEquals("Entreno", summaryTitle("  "))
    }
}
