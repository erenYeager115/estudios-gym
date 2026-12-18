package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.RomanianDeadliftAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanianDeadliftTest {
    /**
     * Peso muerto rumano sintético: de pie con las piernas rectas, la cadera baja hacia atrás y la
     * rodilla se dobla hasta [bottomKnee]; el torso se inclina hasta [leanBottom]. La barra (la muñeca)
     * baja de 0,44 a 0,25 de altura y queda [barOff] por delante de la rodilla en el fondo.
     */
    private fun rdl(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        bottomKnee: Float = 160f,
        leanBottom: Float = 80f,
        barOff: Float = 0f,
        hideKneeInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 2500, turnHoldMs = 300) { p ->
            val d = bell(p)
            Angles(knee = mix(180f, bottomKnee, d), ankle = 0f, torso = leanBottom * d)
        }
        return lifter.track(
            seq,
            tweak = { f, j ->
                val d = bell(f.phase)
                j[BodyPart.WRIST] = Vec(j.getValue(BodyPart.KNEE).fwd + barOff * d, mix(0.44f, 0.25f, d))
            },
            hidden = { f, part -> hideKneeInRep > 0 && f.rep == hideKneeInRep && part == BodyPart.KNEE },
        )
    }

    private fun faults(track: PoseTrack) = findingsOf(RomanianDeadliftAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("peso-muerto-rumano", rdl(), listOf(RomanianDeadliftAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertEquals(setOf("RDL_HINGE_GOOD", "RDL_CLEAN"), out.markers.map { it.code }.toSet())
        assertEquals(10, out.score.value)
    }

    @Test
    fun kneesBentJustBelowThreshold() {
        // Rodilla a 128° en el fondo (umbral 130°).
        val f = findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 128f))
        assertTrue("RDL_KNEES_BENT" in f.faultCodes())
        assertTrue(f.filter { it.code == "RDL_KNEES_BENT" }.all { it.severity == 2 })
        assertFalse("RDL_HINGE_GOOD" in f.goodCodes())
        assertFalse("RDL_CLEAN" in f.goodCodes())
    }

    @Test
    fun kneesBentJustAboveThreshold() {
        assertFalse("RDL_KNEES_BENT" in faults(rdl(bottomKnee = 132f)))
    }

    @Test
    fun hipsNotBackJustBelowThreshold() {
        // La cadera va hacia atrás 0,09·thigh (umbral 0,10).
        val f = findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 174.84f))
        assertTrue("RDL_HIPS_NOT_BACK" in f.faultCodes())
        assertTrue(f.filter { it.code == "RDL_HIPS_NOT_BACK" }.all { it.severity == 2 })
    }

    @Test
    fun hipsNotBackJustAboveThreshold() {
        // 0,11·thigh.
        assertFalse("RDL_HIPS_NOT_BACK" in faults(rdl(bottomKnee = 173.7f)))
    }

    @Test
    fun barAwayJustAboveThreshold() {
        // thigh = 0,22: el umbral es 0,077; la barra queda 0,083 por delante de la rodilla.
        val f = findingsOf(RomanianDeadliftAnalyzer, rdl(barOff = 0.083f))
        assertTrue("RDL_BAR_AWAY" in f.faultCodes())
        assertTrue(f.filter { it.code == "RDL_BAR_AWAY" }.all { it.severity == 2 })
    }

    @Test
    fun barAwayJustBelowThreshold() {
        assertFalse("RDL_BAR_AWAY" in faults(rdl(barOff = 0.071f)))
    }

    @Test
    fun hingeGoodNeedsHipsBackAtLeastAQuarterThigh() {
        assertTrue("RDL_HINGE_GOOD" in findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 164.5f)).goodCodes())
        assertFalse("RDL_HINGE_GOOD" in findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 166.5f)).goodCodes())
    }

    @Test
    fun hingeGoodNeedsTheKneeAtLeast150() {
        assertTrue("RDL_HINGE_GOOD" in findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 152f)).goodCodes())
        assertFalse("RDL_HINGE_GOOD" in findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 148f)).goodCodes())
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "peso-muerto-rumano",
            rdl(lifter = SyntheticLifter(facing = facing, side = side), bottomKnee = 128f, barOff = 0.083f),
            listOf(RomanianDeadliftAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("RDL_KNEES_BENT", "RDL_BAR_AWAY"), a.markers.map { it.code }.toSet())
        for ((facing, side) in listOf(-1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
            assertEquals(a.reps, b.reps)
        }
    }

    @Test
    fun variantsAreNotFaults() {
        // Más o menos inclinación del torso en el fondo depende de la flexibilidad: no es un fallo.
        for (lean in listOf(60f, 90f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(rdl(leanBottom = lean)))
        }
    }

    @Test
    fun unseenKneeIsNeitherFaultNorClean() {
        val f = findingsOf(RomanianDeadliftAnalyzer, rdl(bottomKnee = 128f, hideKneeInRep = 2))
        assertTrue(f.filter { it.code == "RDL_KNEES_BENT" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "RDL_CLEAN" }.none { it.rep == 2 })
    }

    @Test
    fun sameResultWithoutReliableFeet() {
        fun run(facing: Int, side: Side, feet: Boolean, nose: Float) = analyze(
            "peso-muerto-rumano",
            rdl(lifter = SyntheticLifter(facing = facing, side = side, feetVisible = feet, nose = nose), bottomKnee = 128f, barOff = 0.083f),
            listOf(RomanianDeadliftAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT, true, 0f)
        for ((facing, side) in listOf(1 to Side.LEFT, -1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side, false, 0.05f)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
        }
    }
}
