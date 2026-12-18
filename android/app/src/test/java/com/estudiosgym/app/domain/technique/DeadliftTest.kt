package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.DeadliftAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadliftTest {
    /**
     * Peso muerto sintético. La barra (la muñeca) sube de 0,11 a 0,44 sobre el suelo y se coloca a
     * mano: [barOff] = distancia horizontal de la muñeca al medio pie durante toda la repetición.
     *
     * - [leanBottom]/[leanTop]: inclinación del torso en el suelo y arriba (negativa = hombro por detrás).
     * - [kneeBoost]: la rodilla se estira [kneeBoost] veces más rápido que la barra sube (cadera primero).
     * - [hipsFirstLean]: grados que el torso se inclina de más durante el primer tramo de la subida.
     * - [liftBoth]: alturas de imagen que suben cadera y hombro a la vez en el primer tramo.
     */
    private fun deadlift(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        leanBottom: Float = 55f,
        leanTop: Float = 0f,
        kneeBoost: Float = 1f,
        hipsFirstLean: Float? = null,
        liftBoth: Float = 0f,
        barOff: Float = 0f,
        turnHoldMs: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 2500, turnHoldMs = turnHoldMs) { p ->
            val l = bell(p)
            val kp = minOf(1f, l * kneeBoost)
            val lean = if (hipsFirstLean == null) {
                mix(leanBottom, leanTop, l)
            } else if (l <= 0.45f) {
                leanBottom + hipsFirstLean * (l / 0.45f)
            } else {
                (leanBottom + hipsFirstLean) * (1f - l) / 0.55f
            }
            Angles(knee = mix(105f, 180f, kp), ankle = mix(20f, 0f, kp), torso = lean)
        }
        return lifter.track(seq, tweak = { f, j ->
            val l = bell(f.phase)
            val heel = j.getValue(BodyPart.HEEL).fwd
            val toe = j.getValue(BodyPart.FOOT_INDEX).fwd
            val off = if (f.rep > 0 && f.phase > 0f) barOff else 0f
            j[BodyPart.WRIST] = Vec((heel + toe) / 2f + off, 0.11f + 0.33f * l)
            if (liftBoth != 0f) {
                val ramp = ((l - 0.078f) / 0.307f).coerceIn(0f, 1f)
                for (part in listOf(BodyPart.HIP, BodyPart.SHOULDER)) {
                    val v = j.getValue(part)
                    j[part] = Vec(v.fwd, v.up + liftBoth * ramp)
                }
            }
        })
    }

    private fun faults(track: PoseTrack) = findingsOf(DeadliftAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("peso-muerto", deadlift(), listOf(DeadliftAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.code == "DL_CLEAN" })
        assertEquals(10, out.score.value)
    }

    @Test
    fun barAwayJustAboveThreshold() {
        // thigh = 0,22: el umbral es 0,088; la barra queda 0,095 por delante del medio pie.
        val f = findingsOf(DeadliftAnalyzer, deadlift(barOff = 0.095f))
        assertTrue("DL_BAR_AWAY" in f.faultCodes())
        assertTrue(f.filter { it.code == "DL_BAR_AWAY" }.all { it.severity == 2 })
        assertFalse("DL_CLEAN" in f.goodCodes())
    }

    @Test
    fun barAwayBehindTheFootCountsToo() {
        assertTrue("DL_BAR_AWAY" in faults(deadlift(barOff = -0.095f)))
    }

    @Test
    fun barAwayJustBelowThreshold() {
        assertFalse("DL_BAR_AWAY" in faults(deadlift(barOff = 0.080f)))
    }

    @Test
    fun hipsFirstWhenHipsShootUpAndTheTorsoTips() {
        val f = findingsOf(DeadliftAnalyzer, deadlift(kneeBoost = 2f, hipsFirstLean = 30f))
        assertTrue("DL_HIPS_FIRST" in f.faultCodes())
        assertTrue(f.filter { it.code == "DL_HIPS_FIRST" }.all { it.severity == 2 })
    }

    @Test
    fun hipsFirstLeanJustAboveThreshold() {
        // El torso se inclina unos 11° de más (umbral 10°) y el hombro no sube.
        assertTrue("DL_HIPS_FIRST" in faults(deadlift(hipsFirstLean = 16.5f)))
    }

    @Test
    fun hipsFirstLeanJustBelowThreshold() {
        // 9° de inclinación de más: aunque la cadera suba más del doble, no llega a 10°.
        assertFalse("DL_HIPS_FIRST" in faults(deadlift(hipsFirstLean = 13f)))
    }

    @Test
    fun hipsFirstNeedsTheHipsToRiseMoreThanTwiceTheShoulders() {
        // Misma inclinación de más, pero hombro y cadera suben juntos: no es «cadera primero».
        assertTrue("DL_HIPS_FIRST" in faults(deadlift(kneeBoost = 2f, hipsFirstLean = 30f, liftBoth = 0.08f)))
        assertFalse("DL_HIPS_FIRST" in faults(deadlift(kneeBoost = 2f, hipsFirstLean = 30f, liftBoth = 0.20f)))
    }

    @Test
    fun noLockoutJustBelowThreshold() {
        // Arriba la cadera queda a 163,5° (umbral 165°).
        val f = findingsOf(DeadliftAnalyzer, deadlift(leanTop = 16.5f, turnHoldMs = 600))
        assertTrue("DL_NO_LOCKOUT" in f.faultCodes())
        assertTrue(f.filter { it.code == "DL_NO_LOCKOUT" }.all { it.severity == 1 })
    }

    @Test
    fun noLockoutJustAboveThreshold() {
        // 166°.
        assertFalse("DL_NO_LOCKOUT" in faults(deadlift(leanTop = 14f, turnHoldMs = 600)))
    }

    @Test
    fun leanBackJustAboveThreshold() {
        // Arriba el hombro queda 0,165·thigh por detrás de la cadera (umbral 0,15).
        val f = findingsOf(DeadliftAnalyzer, deadlift(leanTop = -7.45f, turnHoldMs = 600))
        assertTrue("DL_LEAN_BACK" in f.faultCodes())
        assertTrue(f.filter { it.code == "DL_LEAN_BACK" }.all { it.severity == 1 })
        assertFalse("DL_NO_LOCKOUT" in f.faultCodes())
    }

    @Test
    fun leanBackJustBelowThreshold() {
        assertFalse("DL_LEAN_BACK" in faults(deadlift(leanTop = -6.1f, turnHoldMs = 600)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "peso-muerto",
            deadlift(
                lifter = SyntheticLifter(facing = facing, side = side),
                barOff = 0.095f, leanTop = -7.45f, turnHoldMs = 600,
            ),
            listOf(DeadliftAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("DL_BAR_AWAY", "DL_LEAN_BACK"), a.markers.map { it.code }.toSet())
        for ((facing, side) in listOf(-1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
            assertEquals(a.reps, b.reps)
        }
    }

    @Test
    fun variantsAreNotFaults() {
        // Más o menos torso inclinado al despegar es una variante (técnica o proporciones), no un fallo.
        for (lean in listOf(45f, 65f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(deadlift(leanBottom = lean)))
        }
    }

    @Test
    fun unseenPointsAreNeitherFaultsNorClean() {
        val lifter = SyntheticLifter()
        val seq = lifter.sequence(5, repMs = 2500) { p ->
            val l = bell(p)
            Angles(knee = mix(105f, 180f, l), ankle = mix(20f, 0f, l), torso = mix(55f, 0f, l))
        }
        val track = lifter.track(
            seq,
            tweak = { f, j ->
                val mid = (j.getValue(BodyPart.HEEL).fwd + j.getValue(BodyPart.FOOT_INDEX).fwd) / 2f
                val off = if (f.rep > 0 && f.phase > 0f) 0.095f else 0f
                j[BodyPart.WRIST] = Vec(mid + off, 0.11f + 0.33f * bell(f.phase))
            },
            hidden = { f, part -> f.rep == 3 && part == BodyPart.FOOT_INDEX },
        )
        val f = findingsOf(DeadliftAnalyzer, track)
        // Sin punta no hay medio pie en la repetición 3: no se puede decir nada de la barra ahí.
        assertTrue(f.filter { it.code == "DL_BAR_AWAY" }.map { it.rep }.containsAll(listOf(1, 2, 4, 5)))
        assertTrue(f.filter { it.code == "DL_BAR_AWAY" }.none { it.rep == 3 })
        assertTrue(f.filter { it.code == "DL_CLEAN" }.none { it.rep == 3 })
    }
}
