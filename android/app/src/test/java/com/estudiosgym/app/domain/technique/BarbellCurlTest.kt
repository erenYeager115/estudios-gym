package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BarbellCurlAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarbellCurlTest {
    /**
     * Curl con barra sintético, de pie. [bottomElbow]/[topElbow] = codo abajo y arriba (180 = recto);
     * [elbowForward] = grados que el brazo se adelanta al subir (el codo va por delante del hombro);
     * [swing] = grados que el torso se inclina de más al subir; [lean] = inclinación constante;
     * [lowerFraction] = fracción de la mitad de bajada que dura la bajada.
     */
    private fun curl(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        bottomElbow: Float = 175f,
        topElbow: Float = 55f,
        elbowForward: Float = 0f,
        swing: Float = 0f,
        lean: Float = 3f,
        lowerFraction: Float = 1f,
        hideShoulderInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 2400, turnHoldMs = 300) { p ->
            val d = profile(p, 1f, lowerFraction)
            Angles(knee = 178f, torso = lean + swing * d, shoulder = elbowForward * d, elbow = mix(bottomElbow, topElbow, d))
        }
        return lifter.track(seq, hidden = { f, part -> hideShoulderInRep > 0 && f.rep == hideShoulderInRep && part == BodyPart.SHOULDER })
    }

    private fun faults(track: PoseTrack) = findingsOf(BarbellCurlAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("curl-barra", curl(), listOf(BarbellCurlAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        assertEquals(1, findingsOf(BarbellCurlAnalyzer, curl()).count { it.code == "CURL_CLEAN" })
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("curl-barra", curl(), listOf(BarbellCurlAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun swingJustAboveThreshold() {
        val f = findingsOf(BarbellCurlAnalyzer, curl(swing = 16f))
        assertTrue("CURL_SWING" in f.faultCodes())
        assertTrue(f.filter { it.code == "CURL_SWING" }.all { it.severity == 2 })
        assertFalse("CURL_CLEAN" in f.goodCodes())
    }

    @Test
    fun swingJustBelowThreshold() {
        assertFalse("CURL_SWING" in faults(curl(swing = 9f)))
    }

    @Test
    fun elbowsForwardJustAboveThreshold() {
        // El codo queda sen(24°) = 0,41·upperArm por delante del hombro (umbral 0,35).
        val f = findingsOf(BarbellCurlAnalyzer, curl(elbowForward = 24f))
        assertTrue("CURL_ELBOWS_FORWARD" in f.faultCodes())
        assertTrue(f.filter { it.code == "CURL_ELBOWS_FORWARD" }.all { it.severity == 1 })
    }

    @Test
    fun elbowsForwardJustBelowThreshold() {
        // sen(18°) = 0,31.
        assertFalse("CURL_ELBOWS_FORWARD" in faults(curl(elbowForward = 18f)))
    }

    @Test
    fun shortAtTheTopJustAboveThreshold() {
        val f = findingsOf(BarbellCurlAnalyzer, curl(topElbow = 80f))
        assertTrue("CURL_SHORT" in f.faultCodes())
        assertTrue(f.filter { it.code == "CURL_SHORT" }.all { it.severity == 1 })
    }

    @Test
    fun shortAtTheTopJustBelowThreshold() {
        assertFalse("CURL_SHORT" in faults(curl(topElbow = 70f)))
    }

    @Test
    fun shortAtTheBottomJustAboveThreshold() {
        assertTrue("CURL_SHORT" in faults(curl(bottomElbow = 145f)))
    }

    @Test
    fun shortAtTheBottomJustBelowThreshold() {
        assertFalse("CURL_SHORT" in faults(curl(bottomElbow = 155f)))
    }

    @Test
    fun fastLowerJustAboveThreshold() {
        // La bajada dura unos 0,36 s (umbral 0,4 s).
        val f = findingsOf(BarbellCurlAnalyzer, curl(lowerFraction = 0.3f))
        assertTrue("CURL_FAST_LOWER" in f.faultCodes())
        assertTrue(f.filter { it.code == "CURL_FAST_LOWER" }.all { it.severity == 1 })
    }

    @Test
    fun fastLowerJustBelowThreshold() {
        // Unos 0,6 s de bajada, aunque hay una pausa arriba (no cuenta como bajada).
        assertFalse("CURL_FAST_LOWER" in faults(curl(lowerFraction = 0.5f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "curl-barra",
            curl(lifter = SyntheticLifter(facing = facing, side = side), swing = 16f, elbowForward = 24f, topElbow = 80f, lowerFraction = 0.3f),
            listOf(BarbellCurlAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(
            setOf("CURL_SWING", "CURL_ELBOWS_FORWARD", "CURL_SHORT", "CURL_FAST_LOWER"),
            a.markers.map { it.code }.toSet(),
        )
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
        // Más o menos inclinación del torso, siempre constante, no es un fallo.
        for (lean in listOf(0f, 12f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(curl(lean = lean)))
        }
    }

    @Test
    fun unseenShoulderIsNeitherFaultNorClean() {
        val f = findingsOf(BarbellCurlAnalyzer, curl(swing = 16f, hideShoulderInRep = 2))
        assertTrue(f.filter { it.code == "CURL_SWING" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "CURL_CLEAN" }.none { it.rep == 2 })
    }

    @Test
    fun sameResultWithoutReliableFeet() {
        fun run(facing: Int, side: Side, feet: Boolean, nose: Float) = analyze(
            "curl-barra",
            curl(lifter = SyntheticLifter(facing = facing, side = side, feetVisible = feet, nose = nose), swing = 16f, elbowForward = 24f, topElbow = 80f, lowerFraction = 0.3f),
            listOf(BarbellCurlAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT, true, 0f)
        for ((facing, side) in listOf(1 to Side.LEFT, -1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side, false, 0.05f)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
        }
    }

    @Test
    fun unknownFacingNeitherFaultsElbowsForwardNorGivesClean() {
        for (facing in listOf(1, -1)) {
            val lifter = SyntheticLifter(facing = facing, feetVisible = false)
            val f = findingsOf(BarbellCurlAnalyzer, curl(lifter = lifter, elbowForward = 24f, swing = 16f))
            assertTrue("CURL_ELBOWS_FORWARD" !in f.faultCodes() && "CURL_SWING" !in f.faultCodes())
            val out = analyze("curl-barra", curl(lifter = lifter), listOf(BarbellCurlAnalyzer)) as AnalysisOutcome.Ok
            assertTrue(out.markers.none { it.verdict == Verdict.GOOD })
            assertFalse(out.score.reliable)
        }
    }
}
