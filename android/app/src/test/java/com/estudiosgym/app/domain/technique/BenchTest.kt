package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BenchAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class BenchTest {
    // Persona tumbada de lado: cabeza a la izquierda del plano (fwd negativo), pies en el suelo a la derecha.
    private val shoulderAt = Vec(-0.2857f, 0.28f)
    private val hipAt = Vec(-0.0057f, 0.28f)
    private val kneeAt = Vec(0.2083f, 0.23f)
    private val ankleAt = Vec(0.30f, 0.03f)

    /**
     * Press banca sintético. [bottomElbow]/[topElbow] = ángulo del codo abajo y arriba; [forearmTilt] =      * cuánto se inclina el antebrazo respecto a la vertical (0 = vertical sobre el codo, como en un press normal; el brazo sigue al codo); [descent]/[ascent] = fracción de cada mitad
     * que dura el movimiento (el resto se está parado); [linear] = perfil en V; [turnHoldMs] = pausa en
     * el pecho; [hipLift] = cuánto sube la cadera entre las fases 0,5 y 0,85.
     */
    private fun bench(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        bottomElbow: Float = 80f,
        topElbow: Float = 176f,
        forearmTilt: Float = 0f,
        descent: Float = 1f,
        ascent: Float = 1f,
        linear: Boolean = false,
        repMs: Int = 3000,
        turnHoldMs: Int = 300,
        hipLift: Float = 0f,
        hideHipInRep: Int = 0,
        hideElbowInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = repMs, turnHoldMs = turnHoldMs) { Angles(knee = 178f, torso = 0f) }
        return lifter.track(
            seq,
            tweak = { f, j ->
                val d = profile(f.phase, descent, ascent, linear)
                // Antebrazo vertical sobre el codo: el brazo apunta a 180° − codo (más el ángulo del antebrazo).
                val e = mix(topElbow, bottomElbow, d)
                val (elbow, wrist) = armJoints(shoulderAt, 180f - e + forearmTilt, e)
                val lift = if (hipLift > 0f && f.rep > 0 && f.phase in 0.5f..0.85f) {
                    hipLift * sin(PI * (f.phase - 0.5f) / 0.35f).toFloat()
                } else 0f
                j[BodyPart.SHOULDER] = shoulderAt
                j[BodyPart.ELBOW] = elbow
                j[BodyPart.WRIST] = wrist
                j[BodyPart.HIP] = Vec(hipAt.fwd, hipAt.up + lift)
                j[BodyPart.KNEE] = kneeAt
                j[BodyPart.ANKLE] = ankleAt
                j[BodyPart.HEEL] = Vec(ankleAt.fwd - 0.03f, 0f)
                j[BodyPart.FOOT_INDEX] = Vec(ankleAt.fwd + 0.07f, 0f)
            },
            hidden = { f, part ->
                (hideHipInRep > 0 && f.rep == hideHipInRep && part == BodyPart.HIP) ||
                    (hideElbowInRep > 0 && f.rep == hideElbowInRep && part == BodyPart.ELBOW)
            },
        )
    }

    private fun faults(track: PoseTrack) = findingsOf(BenchAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("press-banca-barra", bench(), listOf(BenchAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        val f = findingsOf(BenchAnalyzer, bench())
        assertEquals(1, f.count { it.code == "BP_CLEAN" })
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("press-banca-barra", bench(), listOf(BenchAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun notToChestJustAboveThreshold() {
        val f = findingsOf(BenchAnalyzer, bench(bottomElbow = 118f))
        assertTrue("BP_NOT_TO_CHEST" in f.faultCodes())
        assertTrue(f.filter { it.code == "BP_NOT_TO_CHEST" }.all { it.severity == 2 })
        assertFalse("BP_CLEAN" in f.goodCodes())
    }

    @Test
    fun aRepBottomingAt125DegreesIsCountedAndFlagged() {
        // Geometría normal (antebrazo vertical): con el codo a 125° la muñeca recorre ~0,43·upperArm.
        val out = analyze("press-banca-barra", bench(bottomElbow = 125f), listOf(BenchAnalyzer)) as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.any { it.code == "BP_NOT_TO_CHEST" })
    }

    @Test
    fun aRepBottomingAt110DegreesIsCountedAndNotFlagged() {
        val out = analyze("press-banca-barra", bench(bottomElbow = 110f), listOf(BenchAnalyzer)) as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.code == "BP_NOT_TO_CHEST" })
    }

    @Test
    fun notToChestJustBelowThreshold() {
        val f = findingsOf(BenchAnalyzer, bench(bottomElbow = 112f))
        assertFalse("BP_NOT_TO_CHEST" in f.faultCodes())
        // Entre 90° y 115° no hay fallo, pero tampoco se da por «limpia».
        assertFalse("BP_CLEAN" in f.goodCodes())
    }

    @Test
    fun noLockoutJustAboveThreshold() {
        val f = findingsOf(BenchAnalyzer, bench(topElbow = 150f))
        assertTrue("BP_NO_LOCKOUT" in f.faultCodes())
        assertTrue(f.filter { it.code == "BP_NO_LOCKOUT" }.all { it.severity == 1 })
    }

    @Test
    fun noLockoutJustBelowThreshold() {
        assertFalse("BP_NO_LOCKOUT" in faults(bench(topElbow = 160f)))
    }

    @Test
    fun bounceWhenFastDescentAndNoPauseAtTheChest() {
        // Bajada de unos 0,3 s y subida rápida en V, sin pausa: rebote.
        val f = findingsOf(BenchAnalyzer, bench(repMs = 1800, descent = 0.4f, ascent = 0.6f, linear = true, turnHoldMs = 0))
        assertTrue("BP_BOUNCE" in f.faultCodes())
        assertTrue(f.filter { it.code == "BP_BOUNCE" }.all { it.severity == 1 })
    }

    @Test
    fun noBounceWhenTheDescentIsSlow() {
        // Bajada de unos 0,6 s sin pausa: no es un rebote.
        assertFalse("BP_BOUNCE" in faults(bench(repMs = 1800, descent = 0.75f, ascent = 0.6f, linear = true, turnHoldMs = 0)))
    }

    @Test
    fun noBounceWhenThereIsAPauseAtTheChest() {
        // Bajada rápida pero con 200 ms de pausa: la condición necesita las dos cosas a la vez.
        assertFalse("BP_BOUNCE" in faults(bench(repMs = 1800, descent = 0.4f, ascent = 0.6f, linear = true, turnHoldMs = 200)))
    }

    @Test
    fun hipsUpJustAboveThreshold() {
        // thigh ≈ 0,22: el umbral es 0,026; la cadera sube 0,034.
        val f = findingsOf(BenchAnalyzer, bench(hipLift = 0.034f))
        assertTrue("BP_HIPS_UP" in f.faultCodes())
        assertTrue(f.filter { it.code == "BP_HIPS_UP" }.all { it.severity == 3 })
    }

    @Test
    fun hipsUpJustBelowThreshold() {
        assertFalse("BP_HIPS_UP" in faults(bench(hipLift = 0.02f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "press-banca-barra",
            bench(lifter = SyntheticLifter(facing = facing, side = side), bottomElbow = 118f, topElbow = 148f, hipLift = 0.034f),
            listOf(BenchAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("BP_NOT_TO_CHEST", "BP_NO_LOCKOUT", "BP_HIPS_UP"), a.markers.map { it.code }.toSet())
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
        // Codos más pegados o más abiertos (otro agarre y otra trayectoria de la barra): no se puntúa.
        for (tilt in listOf(-10f, 15f)) {
            assertEquals("tilt $tilt", emptySet<String>(), faults(bench(forearmTilt = tilt)))
        }
        // Con o sin pausa en el pecho tampoco.
        assertEquals(emptySet<String>(), faults(bench(turnHoldMs = 0)))
    }

    @Test
    fun unseenElbowIsNeitherFaultNorClean() {
        val f = findingsOf(BenchAnalyzer, bench(hideElbowInRep = 2, bottomElbow = 125f))
        assertTrue(f.filter { it.code == "BP_NOT_TO_CHEST" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "BP_CLEAN" }.none { it.rep == 2 })
    }

    @Test
    fun unseenHipIsNotAFaultAndBlocksClean() {
        val lifter = SyntheticLifter()
        val track = bench(lifter = lifter, hipLift = 0.05f, hideHipInRep = 3)
        val f = findingsOf(BenchAnalyzer, track)
        assertTrue(f.filter { it.code == "BP_HIPS_UP" }.none { it.rep == 3 })
        assertTrue(f.filter { it.code == "BP_CLEAN" }.none { it.rep == 3 })
    }
}
