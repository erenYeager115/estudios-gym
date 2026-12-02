package com.estudiosgym.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LabelsTest {
    @Test
    fun categoryLabels() {
        assertEquals("Bíceps", categoryLabel("biceps"))
        assertEquals("Cuádriceps", categoryLabel("cuadriceps"))
        assertEquals("Dieta y energía", categoryLabel("dieta_energia"))
        assertEquals("Otros suplementos", categoryLabel("otros_suplementos"))
        assertEquals("raro", categoryLabel("raro"))
        assertEquals(12, MUSCLES.size)
        assertEquals(5, NUTRITION.size)
        assertEquals("pecho", MUSCLES.first())
        assertEquals("general", MUSCLES.last())
    }

    @Test
    fun designAndVerdictLabels() {
        assertEquals("Metaanálisis", designLabel("meta_analysis"))
        assertEquals("Ensayo aleatorizado", designLabel("rct"))
        assertEquals("Tipo desconocido", designLabel("unknown"))
        assertEquals("Amplía", verdictLabel("amplia"))
        assertEquals("Contradice", verdictLabel("contradice"))
    }

    @Test
    fun relationSentencesSayWhichStudyIsNewer() {
        assertEquals("Un estudio posterior amplía este", relationSentence(evidence("x", "amplia", otherIsNewer = true)))
        assertEquals("Este estudio contradice uno anterior", relationSentence(evidence("x", "contradice", otherIsNewer = false)))
        assertEquals(null, relationSentence(evidence("x", "sin_relacion")))
        assertEquals(null, relationSentence(evidence("x", "raro")))
    }

    @Test
    fun scoreBands() {
        assertEquals(ScoreBand.GREEN, scoreBand(70))
        assertEquals(ScoreBand.AMBER, scoreBand(69))
        assertEquals(ScoreBand.AMBER, scoreBand(45))
        assertEquals(ScoreBand.RED, scoreBand(44))
    }
}
