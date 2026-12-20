package com.estudiosgym.app.ui.tools

import com.estudiosgym.app.domain.training.DEFAULT_PLATES_KG
import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.domain.training.platesPerSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsTextTest {

    private fun text(target: Double, bar: Double = 20.0, plates: List<Double> = DEFAULT_PLATES_KG) =
        platesText(platesPerSide(target, bar, plates), target, bar)

    @Test fun groupedPlatesCountRepeatedOnes() {
        assertEquals(listOf("3 × 25 kg", "1 × 10 kg"), groupPlates(listOf(25.0, 25.0, 25.0, 10.0)))
        assertEquals(listOf("1 × 1,25 kg"), groupPlates(listOf(1.25)))
        assertEquals(emptyList<String>(), groupPlates(emptyList()))
    }

    @Test fun exactResultListsPlatesAndTheTotalBreakdown() {
        val t = text(100.0)
        assertEquals("Por cada lado", t.title)
        assertEquals(listOf("2 × 20 kg"), t.perSide)
        assertEquals("Total: 100 kg = barra de 20 kg + 2 × 40 kg.", t.note)
    }

    @Test fun theBarAloneNeedsNoPlates() {
        val t = text(20.0)
        assertEquals("Solo la barra", t.title)
        assertTrue(t.perSide.isEmpty())
        assertEquals("Pesa 20 kg: no hace falta ningún disco.", t.note)
    }

    @Test fun closestResultSaysItIsNotExactAndHowFarOff() {
        val below = text(61.0)
        assertEquals("No se puede cargar justo 61 kg con tus discos", below.title)
        assertEquals(listOf("1 × 20 kg"), below.perSide)
        assertEquals("Lo más cercano es 60 kg (1 kg menos). Total: barra de 20 kg + 2 × 20 kg.", below.note)
        val above = text(62.0)
        assertEquals("Lo más cercano es 62,5 kg (0,5 kg más). Total: barra de 20 kg + 2 × 21,25 kg.", above.note)
    }

    @Test fun closestWithNoPlatesLeavesTheBar() {
        val t = text(50.0, plates = emptyList())
        assertTrue(t.perSide.isEmpty())
        assertEquals("Lo más cercano es 20 kg (30 kg menos): solo la barra, sin discos.", t.note)
    }

    @Test fun belowBarTellsTheBarWeight() {
        val t = text(15.0, bar = 20.0)
        assertEquals("Menos que la barra", t.title)
        assertEquals("La barra pesa 20 kg. Escribe un peso de 20 kg o más.", t.note)
        assertTrue(t.perSide.isEmpty())
    }

    @Test fun inputMessagesCoverEmptyAndInvalidText() {
        assertNull(weightInputError("100"))
        assertNull(weightInputError("62,5"))
        assertEquals("Escribe el peso total que quieres cargar, barra incluida.", weightInputError(""))
        assertEquals("Escribe el peso total que quieres cargar, barra incluida.", weightInputError("   "))
        assertEquals("Escribe un peso válido: un número de hasta 500 kg, con coma para los decimales.", weightInputError("abc"))
        assertEquals("Escribe un peso válido: un número de hasta 500 kg, con coma para los decimales.", weightInputError("99999999999"))
        assertEquals("Escribe un peso válido: un número de hasta 500 kg, con coma para los decimales.", weightInputError("-5"))
        assertEquals("Escribe un peso válido: un número de hasta 500 kg, con coma para los decimales.", weightInputError("1e9"))
    }

    @Test fun percentRowsAreFormattedWithACommaAndAUnit() {
        assertEquals("50 %", percentLabel(50))
        assertEquals("62,5 kg", kgText(62.5))
        assertEquals("60 kg", kgText(60.0))
    }

    @Test fun recordLinesShowEachMarkWithItsDay() {
        val day = java.time.LocalDate.of(2026, 10, 8)
        val record = com.estudiosgym.app.domain.progress.ExerciseRecords(
            "x", "Press banca",
            com.estudiosgym.app.domain.progress.RecordMark(93.5, day),
            com.estudiosgym.app.domain.progress.RecordMark(8, day),
            null,
        )
        val lines = recordLines(record)
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("1RM estimado: 93,5 kg · 8 "))
        assertTrue(lines[0].endsWith(" 2026"))
        assertTrue(lines[1].startsWith("Más repeticiones: 8 · "))
        val timed = record.copy(oneRm = null, maxReps = null, bestSeconds = com.estudiosgym.app.domain.progress.RecordMark(70, day))
        assertTrue(recordLines(timed).single().startsWith("Mejor tiempo: 70 s · "))
    }

    @Test fun theEstimateNoticeIsExact() {
        assertEquals("Estimación: no hace falta probar tu máximo.", ESTIMATE_NOTICE)
    }

    @Test fun noCoarseStepNoteWithTheDefaultPlates() {
        assertNull(coarseStepNote(TrainingSettings()))
        assertNull(coarseStepNote(TrainingSettings(availablePlates = listOf(25.0, 20.0, 10.0, 2.5)).sanitized()))
    }

    @Test fun coarseStepNoteWhenTheSmallestPlateIsFiveOrMore() {
        val s = TrainingSettings(availablePlates = listOf(25.0, 20.0, 15.0, 10.0, 5.0)).sanitized()
        assertEquals(5.0, s.smallestAvailableKg, 0.0)
        assertEquals(
            "Con tu disco más pequeño de 5 kg, las sugerencias de barra suben de 10 en 10 kg.",
            coarseStepNote(s),
        )
        val ten = TrainingSettings(availablePlates = listOf(20.0, 10.0)).sanitized()
        assertEquals(
            "Con tu disco más pequeño de 10 kg, las sugerencias de barra suben de 20 en 20 kg.",
            coarseStepNote(ten),
        )
    }
}
