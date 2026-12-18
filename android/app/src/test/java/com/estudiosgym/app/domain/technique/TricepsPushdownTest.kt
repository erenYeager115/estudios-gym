package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.TricepsPushdownAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TricepsPushdownTest {
    /**
     * Extensión de tríceps en polea sintética, de pie con los codos junto al cuerpo. [bottomElbow] =
     * codo abajo (180 = recto), [drift] = grados que el brazo se separa del cuerpo (el codo se
     * desplaza) y [swing] = grados que el torso se inclina de más.
     */
    private fun pushdown(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        bottomElbow: Float = 176f,
        drift: Float = 0f,
        swing: Float = 0f,
        lean: Float = 6f,
        hideElbowInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 2400, turnHoldMs = 300) { p ->
            val d = bell(p)
            Angles(knee = 178f, torso = lean + swing * d, shoulder = drift * d, elbow = mix(90f, bottomElbow, d))
        }
        return lifter.track(seq, hidden = { f, part -> hideElbowInRep > 0 && f.rep == hideElbowInRep && part == BodyPart.ELBOW })
    }

    private fun faults(track: PoseTrack) = findingsOf(TricepsPushdownAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("extension-polea-cuerda", pushdown(), listOf(TricepsPushdownAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        assertEquals(1, findingsOf(TricepsPushdownAnalyzer, pushdown()).count { it.code == "TP_CLEAN" })
    }

    @Test
    fun ropeAndBarShareTheAnalyzer() {
        assertEquals(setOf("extension-polea-cuerda", "extension-polea-barra"), TricepsPushdownAnalyzer.exerciseIds)
        val out = analyze("extension-polea-barra", pushdown(), listOf(TricepsPushdownAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("extension-polea-barra", pushdown(), listOf(TricepsPushdownAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun elbowDriftJustAboveThreshold() {
        // 2·sen(8°) = 0,278·upperArm de desplazamiento (umbral 0,25).
        val f = findingsOf(TricepsPushdownAnalyzer, pushdown(drift = 16f))
        assertTrue("TP_ELBOW_DRIFT" in f.faultCodes())
        assertTrue(f.filter { it.code == "TP_ELBOW_DRIFT" }.all { it.severity == 2 })
        assertFalse("TP_CLEAN" in f.goodCodes())
    }

    @Test
    fun elbowDriftJustBelowThreshold() {
        // 2·sen(6°) = 0,209.
        assertFalse("TP_ELBOW_DRIFT" in faults(pushdown(drift = 12f)))
    }

    @Test
    fun shortJustAboveThreshold() {
        val f = findingsOf(TricepsPushdownAnalyzer, pushdown(bottomElbow = 145f))
        assertTrue("TP_SHORT" in f.faultCodes())
        assertTrue(f.filter { it.code == "TP_SHORT" }.all { it.severity == 1 })
    }

    @Test
    fun shortJustBelowThreshold() {
        assertFalse("TP_SHORT" in faults(pushdown(bottomElbow = 155f)))
    }

    @Test
    fun swingJustAboveThreshold() {
        val f = findingsOf(TricepsPushdownAnalyzer, pushdown(swing = 16f))
        assertTrue("TP_SWING" in f.faultCodes())
        assertTrue(f.filter { it.code == "TP_SWING" }.all { it.severity == 1 })
    }

    @Test
    fun swingJustBelowThreshold() {
        assertFalse("TP_SWING" in faults(pushdown(swing = 9f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "extension-polea-cuerda",
            pushdown(lifter = SyntheticLifter(facing = facing, side = side), drift = 16f, bottomElbow = 145f, swing = 16f),
            listOf(TricepsPushdownAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("TP_ELBOW_DRIFT", "TP_SHORT", "TP_SWING"), a.markers.map { it.code }.toSet())
        for ((facing, side) in listOf(-1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side)
            assertEquals(facing, if (b.side == side) facing else 0)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
            assertEquals(a.reps, b.reps)
        }
    }

    @Test
    fun variantsAreNotFaults() {
        // Más o menos inclinación del torso, siempre que sea constante, no es un fallo.
        for (lean in listOf(0f, 20f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(pushdown(lean = lean)))
        }
    }

    @Test
    fun unseenElbowIsNeitherFaultNorClean() {
        val f = findingsOf(TricepsPushdownAnalyzer, pushdown(drift = 16f, hideElbowInRep = 2))
        assertTrue(f.filter { it.code == "TP_ELBOW_DRIFT" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "TP_CLEAN" }.none { it.rep == 2 })
    }
}
