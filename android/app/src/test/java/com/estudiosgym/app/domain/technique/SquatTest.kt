package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.SquatAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SquatTest {
    /**
     * Sentadilla sintética de [count] repeticiones. [bottomTheta] = ángulo de cadera→rodilla en el
     * fondo (90 = cadera a la altura de la rodilla; más = cadera más arriba); [leanBottom] = inclinación
     * del torso en el fondo; [leanBump] = grados que el torso se inclina de más en el primer 40 % de la
     * subida; [topKnee]/[topHip] = ángulos arriba; [heelLift] = lo que sube el talón entre p = 0,25 y 0,75.
     */
    private fun squat(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        bottomTheta: Float = 88f,
        leanBottom: Float = 40f,
        leanBump: Float = 0f,
        topKnee: Float = 178f,
        topHip: Float = 178f,
        heelLift: Float = 0f,
        hideHeelInRep: Int = 0,
    ): PoseTrack {
        val leanTop = topKnee - topHip
        val seq = lifter.sequence(count, repMs = 2500, turnHoldMs = 300) { p ->
            val d = bell(p)
            val lean = when {
                p <= 0.5f -> mix(leanTop, leanBottom, d)
                p <= 0.7f -> leanBottom + leanBump * sin(PI * (p - 0.5f) / 0.2f).toFloat()
                else -> mix(leanTop, leanBottom, 0.5f + 0.5f * kotlin.math.cos(PI * (p - 0.7f) / 0.3f).toFloat())
            }
            Angles(
                knee = mix(topKnee, bottomTheta - 25f, d),
                ankle = 25f * d,
                torso = lean,
            )
        }
        return lifter.track(
            seq,
            tweak = { f, j ->
                if (heelLift > 0f && f.rep > 0 && f.phase in 0.25f..0.75f) {
                    val h = j.getValue(BodyPart.HEEL)
                    j[BodyPart.HEEL] = Vec(h.fwd, h.up + heelLift)
                }
            },
            hidden = { f, part -> hideHeelInRep > 0 && f.rep == hideHeelInRep && part == BodyPart.HEEL },
        )
    }

    private fun faults(track: PoseTrack) = findingsOf(SquatAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("sentadilla-barra", squat(), listOf(SquatAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitDepthGoodAndOneCleanFinding() {
        val f = findingsOf(SquatAnalyzer, squat())
        assertEquals(5, f.count { it.code == "SQ_DEPTH_GOOD" })
        assertEquals(1, f.count { it.code == "SQ_CLEAN" })
    }

    @Test
    fun depthShortJustAboveThreshold() {
        // La cadera queda 0,22·thigh por encima de la rodilla (umbral 0,20).
        val f = findingsOf(SquatAnalyzer, squat(bottomTheta = 102.7f))
        assertTrue("SQ_DEPTH_SHORT" in f.faultCodes())
        assertTrue(f.filter { it.code == "SQ_DEPTH_SHORT" }.all { it.severity == 1 })
        assertFalse("SQ_DEPTH_GOOD" in f.goodCodes())
        assertFalse("SQ_CLEAN" in f.goodCodes())
    }

    @Test
    fun depthShortJustBelowThreshold() {
        // 0,18·thigh por encima: ni fallo ni acierto de profundidad, y sin fallos no hay «limpia» que niegue nada.
        val f = findingsOf(SquatAnalyzer, squat(bottomTheta = 100.4f))
        assertFalse("SQ_DEPTH_SHORT" in f.faultCodes())
        assertFalse("SQ_DEPTH_GOOD" in f.goodCodes())
    }

    @Test
    fun hipsFirstJustAboveThreshold() {
        val f = findingsOf(SquatAnalyzer, squat(leanBump = 13.5f))
        assertTrue("SQ_HIPS_FIRST" in f.faultCodes())
        assertTrue(f.filter { it.code == "SQ_HIPS_FIRST" }.all { it.severity == 2 })
    }

    @Test
    fun hipsFirstJustBelowThreshold() {
        assertFalse("SQ_HIPS_FIRST" in faults(squat(leanBump = 10.5f)))
    }

    @Test
    fun heelLiftJustAboveThreshold() {
        // foot = 0,10: el umbral es 0,025; el talón sube 0,032 con la punta en el suelo.
        val f = findingsOf(SquatAnalyzer, squat(heelLift = 0.032f))
        assertTrue("SQ_HEEL_LIFT" in f.faultCodes())
        assertTrue(f.filter { it.code == "SQ_HEEL_LIFT" }.all { it.severity == 2 })
    }

    @Test
    fun heelLiftJustBelowThreshold() {
        assertFalse("SQ_HEEL_LIFT" in faults(squat(heelLift = 0.018f)))
    }

    @Test
    fun heelLiftIsNotFlaggedWhenTheWholeFootRises() {
        val lifter = SyntheticLifter()
        val seq = lifter.sequence(5, repMs = 2500, turnHoldMs = 300) { p ->
            val d = bell(p)
            Angles(knee = mix(178f, 65f, d), ankle = 25f * d, torso = 40f * d)
        }
        val track = lifter.track(seq, tweak = { f, j ->
            if (f.rep > 0 && f.phase in 0.25f..0.75f) {
                for (part in listOf(BodyPart.HEEL, BodyPart.FOOT_INDEX)) {
                    val v = j.getValue(part)
                    j[part] = Vec(v.fwd, v.up + 0.05f)
                }
            }
        })
        assertFalse("SQ_HEEL_LIFT" in faults(track))
    }

    @Test
    fun noLockoutWhenKneeAndHipAreBelow160() {
        val f = findingsOf(SquatAnalyzer, squat(topKnee = 157f, topHip = 157f))
        assertTrue("SQ_NO_LOCKOUT" in f.faultCodes())
        assertTrue(f.filter { it.code == "SQ_NO_LOCKOUT" }.all { it.severity == 1 })
    }

    @Test
    fun noLockoutDoesNotFireIfKneeOrHipReaches160() {
        assertFalse("SQ_NO_LOCKOUT" in faults(squat(topKnee = 162f, topHip = 157f)))
        assertFalse("SQ_NO_LOCKOUT" in faults(squat(topKnee = 157f, topHip = 162f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "sentadilla-barra",
            squat(
                lifter = SyntheticLifter(facing = facing, side = side),
                bottomTheta = 102.7f, leanBump = 14f, heelLift = 0.032f,
            ),
            listOf(SquatAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("SQ_DEPTH_SHORT", "SQ_HIPS_FIRST", "SQ_HEEL_LIFT"), a.markers.map { it.code }.toSet())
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
        // Más o menos inclinación del torso constante: es una variante (barra alta o baja), no un fallo.
        for (lean in listOf(25f, 55f)) {
            assertEquals("lean $lean", emptySet<String>(), faults(squat(leanBottom = lean)))
        }
    }

    @Test
    fun unseenRulePointsAreNeitherFaultsNorClean() {
        // En la repetición 2 no se ve el talón: no se puede decir nada del talón ni darla por limpia.
        val f = findingsOf(SquatAnalyzer, squat(hideHeelInRep = 2, heelLift = 0.05f))
        assertTrue(f.filter { it.code == "SQ_HEEL_LIFT" }.none { it.rep == 2 })
        assertTrue(f.filter { it.code == "SQ_CLEAN" }.none { it.rep == 2 })
    }

    @Test
    fun unseenPointsAreNotFaultsWhenTheBodyIsPartlyHidden() {
        val lifter = SyntheticLifter()
        val seq = lifter.sequence(5, repMs = 2500, turnHoldMs = 300) { p ->
            val d = bell(p)
            Angles(knee = mix(178f, 65f, d), ankle = 25f * d, torso = 40f * d)
        }
        // Sin hombro no hay torsoLean: no se puede puntuar «cadera primero».
        val track = lifter.track(seq, hidden = { _, part -> part == BodyPart.SHOULDER })
        val f = findingsOf(SquatAnalyzer, track)
        assertEquals(emptySet<String>(), f.faultCodes())
        assertTrue(f.none { it.code == "SQ_CLEAN" })
    }
}
