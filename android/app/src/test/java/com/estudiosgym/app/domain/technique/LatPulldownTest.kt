package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.LatPulldownAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatPulldownTest {
    /**
     * Jalón al pecho sintético: sentado (muslos horizontales) con el torso echado [lean] grados hacia
     * atrás más [swing] grados que se echa de más al bajar la barra. La muñeca va de unos brazos
     * estirados sobre la cabeza hasta [bottomUp]/[bottomFwd] respecto al hombro (altura y hacia
     * delante) y [returnFraction] es la fracción de la mitad de subida que dura la vuelta arriba.
     */
    private fun pulldown(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        lean: Float = 20f,
        swing: Float = 0f,
        bottomUp: Float = 0.03f,
        bottomFwd: Float = 0.08f,
        returnFraction: Float = 1f,
        hideEarInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 2400, turnHoldMs = 300) { p ->
            Angles(knee = 90f, ankle = 0f, torso = -(lean + swing * bell(p)))
        }
        return lifter.track(
            seq,
            tweak = { f, j ->
                val d = profile(f.phase, 1f, returnFraction)
                val shoulder = j.getValue(BodyPart.SHOULDER)
                val top = Vec(shoulder.fwd, shoulder.up + 0.255f)
                val bottom = Vec(shoulder.fwd + bottomFwd, shoulder.up + bottomUp)
                val wrist = mixVec(top, bottom, d)
                j[BodyPart.WRIST] = wrist
                j[BodyPart.ELBOW] = elbowFor(shoulder, wrist)
            },
            hidden = { f, part -> hideEarInRep > 0 && f.rep == hideEarInRep && part == BodyPart.EAR },
        )
    }

    private fun faults(track: PoseTrack) = findingsOf(LatPulldownAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("jalon-pecho", pulldown(), listOf(LatPulldownAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        assertEquals(1, findingsOf(LatPulldownAnalyzer, pulldown()).count { it.code == "LP_CLEAN" })
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("jalon-pecho", pulldown(), listOf(LatPulldownAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun swingJustAboveThreshold() {
        val f = findingsOf(LatPulldownAnalyzer, pulldown(swing = 28f))
        assertTrue("LP_SWING" in f.faultCodes())
        assertTrue(f.filter { it.code == "LP_SWING" }.all { it.severity == 2 })
        assertFalse("LP_CLEAN" in f.goodCodes())
    }

    @Test
    fun swingJustBelowThreshold() {
        assertFalse("LP_SWING" in faults(pulldown(swing = 22f)))
    }

    @Test
    fun excessLeanJustAboveThreshold() {
        val f = findingsOf(LatPulldownAnalyzer, pulldown(lean = 43f))
        assertTrue("LP_EXCESS_LEAN" in f.faultCodes())
        assertTrue(f.filter { it.code == "LP_EXCESS_LEAN" }.all { it.severity == 1 })
    }

    @Test
    fun excessLeanJustBelowThreshold() {
        assertFalse("LP_EXCESS_LEAN" in faults(pulldown(lean = 37f)))
    }

    @Test
    fun shortWhenTheWristStaysAboveTheEar() {
        // La oreja queda a 0,094 sobre el hombro; la barra se queda a 0,115.
        val f = findingsOf(LatPulldownAnalyzer, pulldown(bottomUp = 0.115f))
        assertTrue("LP_SHORT" in f.faultCodes())
        assertTrue(f.filter { it.code == "LP_SHORT" }.all { it.severity == 1 })
    }

    @Test
    fun shortDoesNotFireWhenTheWristReachesJustBelowTheEar() {
        assertFalse("LP_SHORT" in faults(pulldown(bottomUp = 0.075f)))
    }

    @Test
    fun behindNeckJustAboveThreshold() {
        // 0,10·torso = 0,028 por detrás de la oreja; la barra queda a 0,046.
        val f = findingsOf(LatPulldownAnalyzer, pulldown(bottomFwd = -0.08f))
        assertTrue("LP_BEHIND_NECK" in f.faultCodes())
        assertTrue(f.filter { it.code == "LP_BEHIND_NECK" }.all { it.severity == 2 })
    }

    @Test
    fun behindNeckJustBelowThreshold() {
        // 0,011 por detrás de la oreja: dentro de lo que se tolera.
        assertFalse("LP_BEHIND_NECK" in faults(pulldown(bottomFwd = -0.045f)))
    }

    @Test
    fun fastReturnJustAboveThreshold() {
        // La vuelta arriba dura unos 0,3 s (umbral 0,35 s).
        val f = findingsOf(LatPulldownAnalyzer, pulldown(returnFraction = 0.25f))
        assertTrue("LP_FAST_RETURN" in f.faultCodes())
        assertTrue(f.filter { it.code == "LP_FAST_RETURN" }.all { it.severity == 1 })
    }

    @Test
    fun fastReturnJustBelowThreshold() {
        // Unos 0,42 s de vuelta, aunque hay una pausa abajo (la pausa no cuenta como vuelta).
        assertFalse("LP_FAST_RETURN" in faults(pulldown(returnFraction = 0.35f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        // Tres combinaciones de fallos: cada una tiene que dar lo mismo con las cuatro orientaciones.
        class Case(
            val expected: Set<String>, val lean: Float = 20f, val swing: Float = 0f,
            val bottomUp: Float = 0.03f, val bottomFwd: Float = 0.08f, val ret: Float = 1f,
        )
        val cases = listOf(
            Case(setOf("LP_SWING", "LP_SHORT"), lean = 10f, swing = 28f, bottomUp = 0.115f),
            Case(setOf("LP_FAST_RETURN"), ret = 0.25f),
            Case(setOf("LP_EXCESS_LEAN", "LP_BEHIND_NECK"), lean = 45f, bottomFwd = -0.1f),
        )
        for (c in cases) {
            fun run(facing: Int, side: Side) = analyze(
                "jalon-pecho",
                pulldown(
                    lifter = SyntheticLifter(facing = facing, side = side),
                    lean = c.lean, swing = c.swing, bottomUp = c.bottomUp, bottomFwd = c.bottomFwd, returnFraction = c.ret,
                ),
                listOf(LatPulldownAnalyzer),
            ) as AnalysisOutcome.Ok
            val a = run(1, Side.LEFT)
            assertEquals(c.expected, a.markers.filter { it.verdict == Verdict.FAULT }.map { it.code }.toSet())
            for ((facing, side) in listOf(-1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
                val b = run(facing, side)
                assertEquals(facing, if (b.side == side) facing else 0)
                // La posición exacta del extremo del balanceo puede variar un fotograma con el espejo (meseta de la señal).
                fun norm(m: Marker) = if (m.code == "LP_SWING") m.copy(frameIndex = 0, timeMs = 0) else m
                assertEquals(a.markers.map(::norm).sortedBy { it.code }, b.markers.map(::norm).sortedBy { it.code })
                assertEquals(a.score, b.score)
                assertEquals(a.reps, b.reps)
            }
        }
    }

    @Test
    fun variantsAreNotFaults() {
        // Con una inclinación constante hacia atrás de 20° (o de 10° o 30°) no hay ningún fallo.
        for (lean in listOf(10f, 20f, 30f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(pulldown(lean = lean)))
        }
    }

    @Test
    fun unseenEarIsNeitherFaultNorClean() {
        val f = findingsOf(LatPulldownAnalyzer, pulldown(bottomUp = 0.115f, hideEarInRep = 2))
        assertTrue(f.filter { it.code == "LP_SHORT" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "LP_CLEAN" }.none { it.rep == 2 })
    }

    @Test
    fun sameResultWithoutReliableFeet() {
        // Detrás de la nuca y mucha inclinación: con la nariz como guía sale igual mirando a cada lado.
        fun run(facing: Int, side: Side, feet: Boolean, nose: Float) = analyze(
            "jalon-pecho",
            pulldown(lifter = SyntheticLifter(facing = facing, side = side, feetVisible = feet, nose = nose), lean = 45f, bottomFwd = -0.1f),
            listOf(LatPulldownAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT, true, 0f)
        assertEquals(setOf("LP_EXCESS_LEAN", "LP_BEHIND_NECK"), a.markers.map { it.code }.toSet())
        for ((facing, side) in listOf(1 to Side.LEFT, -1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side, false, 0.05f)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
        }
    }

    @Test
    fun facingFromTheKneeWhenNoFeetAndNoNose() {
        // Sentado, el muslo horizontal dice hacia dónde mira: mismo resultado sin pies ni nariz.
        fun run(facing: Int) = analyze(
            "jalon-pecho",
            pulldown(lifter = SyntheticLifter(facing = facing, feetVisible = false), lean = 45f, bottomFwd = -0.1f),
            listOf(LatPulldownAnalyzer),
        ) as AnalysisOutcome.Ok
        assertEquals(setOf("LP_EXCESS_LEAN", "LP_BEHIND_NECK"), run(1).markers.map { it.code }.toSet())
        assertEquals(run(1).markers, run(-1).markers)
    }

    @Test
    fun unknownFacingDoesNotInventBehindNeckNorGiveClean() {
        // Sin pies, nariz ni rodilla no se sabe hacia dónde mira: ni «detrás de la nuca» ni acierto, nota poco fiable.
        for (facing in listOf(1, -1)) {
            val lifter = SyntheticLifter(facing = facing, feetVisible = false, kneeHidden = true)
            val bad = findingsOf(LatPulldownAnalyzer, pulldown(lifter = lifter, lean = 45f, bottomFwd = -0.1f))
            assertTrue("LP_BEHIND_NECK" !in bad.faultCodes() && "LP_EXCESS_LEAN" !in bad.faultCodes())
            val clean = analyze("jalon-pecho", pulldown(lifter = lifter), listOf(LatPulldownAnalyzer)) as AnalysisOutcome.Ok
            assertTrue(clean.markers.none { it.verdict == Verdict.GOOD })
            assertFalse(clean.score.reliable)
        }
    }
}
