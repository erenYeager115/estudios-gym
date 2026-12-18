package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BarbellRowAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarbellRowTest {
    /**
     * Remo con barra sintético, con el torso inclinado [lean] grados sobre la vertical (90 = horizontal)
     * y [swing] grados que se incorpora al tirar (balanceo). [topElbow] = ángulo del codo arriba.
     */
    private fun row(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        lean: Float = 55f,
        swing: Float = 0f,
        topElbow: Float = 80f,
        hideShoulderInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 3000, turnHoldMs = 300) { p ->
            Angles(knee = 165f, torso = lean - swing * bell(p))
        }
        return lifter.track(
            seq,
            tweak = { f, j ->
                val d = bell(f.phase)
                val (elbow, wrist) = armJoints(j.getValue(BodyPart.SHOULDER), mix(180f, 255f, d), mix(178f, topElbow, d))
                j[BodyPart.ELBOW] = elbow
                j[BodyPart.WRIST] = wrist
            },
            hidden = { f, part -> hideShoulderInRep > 0 && f.rep == hideShoulderInRep && part == BodyPart.SHOULDER },
        )
    }

    private fun faults(track: PoseTrack) = findingsOf(BarbellRowAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("remo-barra", row(), listOf(BarbellRowAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        assertEquals(1, findingsOf(BarbellRowAnalyzer, row()).count { it.code == "ROW_CLEAN" })
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("remo-barra", row(), listOf(BarbellRowAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun tooUprightJustAboveThreshold() {
        // Media del torso a 32° de la vertical (umbral 35°).
        val f = findingsOf(BarbellRowAnalyzer, row(lean = 32f))
        assertTrue("ROW_TOO_UPRIGHT" in f.faultCodes())
        assertTrue(f.filter { it.code == "ROW_TOO_UPRIGHT" }.all { it.severity == 1 })
        assertFalse("ROW_CLEAN" in f.goodCodes())
    }

    @Test
    fun tooUprightJustBelowThreshold() {
        assertFalse("ROW_TOO_UPRIGHT" in faults(row(lean = 38f)))
    }

    @Test
    fun torsoSwingJustAboveThreshold() {
        val f = findingsOf(BarbellRowAnalyzer, row(swing = 18f))
        assertTrue("ROW_TORSO_SWING" in f.faultCodes())
        assertTrue(f.filter { it.code == "ROW_TORSO_SWING" }.all { it.severity == 2 })
    }

    @Test
    fun torsoSwingJustBelowThreshold() {
        assertFalse("ROW_TORSO_SWING" in faults(row(swing = 12f)))
    }

    @Test
    fun shortJustAboveThreshold() {
        // En lo más alto el codo sigue a 115° (umbral 110°).
        val f = findingsOf(BarbellRowAnalyzer, row(topElbow = 115f))
        assertTrue("ROW_SHORT" in f.faultCodes())
        assertTrue(f.filter { it.code == "ROW_SHORT" }.all { it.severity == 1 })
    }

    @Test
    fun shortJustBelowThreshold() {
        assertFalse("ROW_SHORT" in faults(row(topElbow = 105f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "remo-barra",
            row(lifter = SyntheticLifter(facing = facing, side = side), lean = 40f, swing = 18f, topElbow = 115f),
            listOf(BarbellRowAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("ROW_TOO_UPRIGHT", "ROW_TORSO_SWING", "ROW_SHORT"), a.markers.map { it.code }.toSet())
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
        // Remo Yates (torso más alto) o casi horizontal tipo Pendlay: ambos son variantes válidas.
        for (lean in listOf(45f, 80f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(row(lean = lean)))
        }
    }

    @Test
    fun unseenShoulderIsNeitherFaultNorClean() {
        val f = findingsOf(BarbellRowAnalyzer, row(swing = 18f, hideShoulderInRep = 2))
        assertTrue(f.filter { it.code == "ROW_TORSO_SWING" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "ROW_CLEAN" }.none { it.rep == 2 })
    }
}
