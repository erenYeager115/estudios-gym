package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.OverheadPressAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class OverheadPressTest {
    /**
     * Press militar sintético, de pie. [topElbow]/[topShoulder] = codo y brazo arriba (180 = vertical);
     * [startShoulder]/[startElbow] = la barra en los hombros (por defecto) o el brazo colgando;
     * [leanBack] = inclinación hacia atrás constante del torso y [leanBump] = lo que se echa de más hacia
     * atrás al llegar arriba; [dip] = cuánto se flexionan las rodillas justo antes de subir.
     */
    private fun press(
        lifter: SyntheticLifter = SyntheticLifter(),
        count: Int = 5,
        topElbow: Float = 178f,
        topShoulder: Float = 180f,
        startShoulder: Float = 30f,
        startElbow: Float = 40f,
        leanBack: Float = 0f,
        leanBump: Float = 0f,
        dip: Float = 0f,
        kneeBase: Float = 178f,
        hideKneeInRep: Int = 0,
    ): PoseTrack {
        val seq = lifter.sequence(count, repMs = 3000, turnHoldMs = 300) { p ->
            val d = bell(p)
            val knee = if (dip > 0f && p < 0.1f) kneeBase - dip * sin(PI * p / 0.1f).toFloat() else kneeBase
            Angles(
                knee = knee,
                torso = -(leanBack + leanBump * d),
                shoulder = mix(startShoulder, topShoulder, d),
                elbow = mix(startElbow, topElbow, d),
            )
        }
        return lifter.track(seq, hidden = { f, part -> hideKneeInRep > 0 && f.rep == hideKneeInRep && part == BodyPart.KNEE })
    }

    private fun faults(track: PoseTrack) = findingsOf(OverheadPressAnalyzer, track).faultCodes()

    @Test
    fun cleanRepsHaveNoFaults() {
        val out = analyze("press-militar-barra", press(), listOf(OverheadPressAnalyzer))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(5, out.reps.size)
        assertTrue(out.markers.none { it.verdict == Verdict.FAULT })
        assertTrue(out.markers.any { it.verdict == Verdict.GOOD })
        assertEquals(10, out.score.value)
    }

    @Test
    fun cleanRepsEmitExactlyOneCleanFinding() {
        assertEquals(1, findingsOf(OverheadPressAnalyzer, press()).count { it.code == "OHP_CLEAN" })
    }

    @Test
    fun phasesAreCoherent() {
        val out = analyze("press-militar-barra", press(), listOf(OverheadPressAnalyzer)) as AnalysisOutcome.Ok
        for (r in out.reps) assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
    }

    @Test
    fun leanBackJustAboveThreshold() {
        // torso 0,28: el umbral es 0,056 de hombro por detrás de la cadera = 11,5°; se echa hacia atrás 13°.
        val f = findingsOf(OverheadPressAnalyzer, press(leanBump = 13f))
        assertTrue("OHP_LEAN_BACK" in f.faultCodes())
        assertTrue(f.filter { it.code == "OHP_LEAN_BACK" }.all { it.severity == 2 })
        assertFalse("OHP_CLEAN" in f.goodCodes())
    }

    @Test
    fun leanBackJustBelowThreshold() {
        assertFalse("OHP_LEAN_BACK" in faults(press(leanBump = 10f)))
    }

    @Test
    fun legDriveJustAboveThreshold() {
        // Las rodillas bajan a 160° (< 165°) justo antes de subir y vuelven.
        val f = findingsOf(OverheadPressAnalyzer, press(dip = 18f))
        assertTrue("OHP_LEG_DRIVE" in f.faultCodes())
        assertTrue(f.filter { it.code == "OHP_LEG_DRIVE" }.all { it.severity == 1 })
    }

    @Test
    fun legDriveJustBelowThreshold() {
        assertFalse("OHP_LEG_DRIVE" in faults(press(dip = 10f)))
    }

    @Test
    fun noLockoutWhenTheElbowIsBelow155() {
        val f = findingsOf(OverheadPressAnalyzer, press(topElbow = 150f))
        assertTrue("OHP_NO_LOCKOUT" in f.faultCodes())
        assertTrue(f.filter { it.code == "OHP_NO_LOCKOUT" }.all { it.severity == 1 })
    }

    @Test
    fun noLockoutDoesNotFireJustAbove155() {
        assertFalse("OHP_NO_LOCKOUT" in faults(press(topElbow = 160f)))
    }

    @Test
    fun noLockoutWhenTheWristDoesNotPassTheShoulder() {
        // Brazos rectos pero la barra acaba por debajo de la altura del hombro.
        val f = findingsOf(OverheadPressAnalyzer, press(startShoulder = 0f, startElbow = 178f, topShoulder = 75f))
        assertTrue("OHP_NO_LOCKOUT" in f.faultCodes())
    }

    @Test
    fun noLockoutDoesNotFireWhenTheWristIsJustAboveTheShoulder() {
        assertFalse("OHP_NO_LOCKOUT" in faults(press(startShoulder = 0f, startElbow = 178f, topShoulder = 100f)))
    }

    @Test
    fun sameResultFacingLeftAndRight() {
        fun run(facing: Int, side: Side) = analyze(
            "press-militar-barra",
            press(lifter = SyntheticLifter(facing = facing, side = side), leanBump = 13f, dip = 18f, topElbow = 150f),
            listOf(OverheadPressAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT)
        assertEquals(setOf("OHP_LEAN_BACK", "OHP_LEG_DRIVE", "OHP_NO_LOCKOUT"), a.markers.map { it.code }.toSet())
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
        // Un poco de inclinación hacia atrás constante (la propia del press) no es un fallo.
        assertEquals(emptySet<String>(), faults(press(leanBack = 8f)))
        // Empezar con el brazo más abierto o más cerrado tampoco.
        assertEquals(emptySet<String>(), faults(press(startShoulder = 15f, startElbow = 60f)))
    }

    @Test
    fun aConstantKneeBendIsNotLegDrive() {
        // Rodillas fijas a 150° toda la serie: no hay «bajar y volver», es una postura.
        assertFalse("OHP_LEG_DRIVE" in faults(press(kneeBase = 150f)))
    }

    @Test
    fun unseenKneeIsNeitherLegDriveNorClean() {
        val f = findingsOf(OverheadPressAnalyzer, press(dip = 18f, hideKneeInRep = 3))
        assertTrue(f.filter { it.code == "OHP_LEG_DRIVE" }.none { it.rep == 3 })
        assertTrue(f.filter { it.code == "OHP_CLEAN" }.none { it.rep == 3 })
    }

    @Test
    fun sameResultWithoutReliableFeet() {
        // Sin pies fiables el sentido sale de la nariz respecto a la oreja: el mismo resultado mirando a cada lado.
        fun run(facing: Int, side: Side, feet: Boolean, nose: Float) = analyze(
            "press-militar-barra",
            press(lifter = SyntheticLifter(facing = facing, side = side, feetVisible = feet, nose = nose), leanBump = 13f, dip = 18f, topElbow = 150f),
            listOf(OverheadPressAnalyzer),
        ) as AnalysisOutcome.Ok
        val a = run(1, Side.LEFT, true, 0f)
        for ((facing, side) in listOf(1 to Side.LEFT, -1 to Side.RIGHT, 1 to Side.RIGHT, -1 to Side.LEFT)) {
            val b = run(facing, side, false, 0.05f)
            assertEquals(a.markers, b.markers)
            assertEquals(a.score, b.score)
        }
    }

    @Test
    fun unknownFacingNeitherFaultsLeanBackNorGivesClean() {
        // De pie, sin pies ni nariz: no se sabe hacia dónde mira. Sin sentido no se mide la inclinación.
        for (facing in listOf(1, -1)) {
            val lifter = SyntheticLifter(facing = facing, feetVisible = false)
            val f = findingsOf(OverheadPressAnalyzer, press(lifter = lifter, leanBump = 13f))
            assertTrue("OHP_LEAN_BACK" !in f.faultCodes())
            assertTrue("OHP_CLEAN" !in f.goodCodes())
            val out = analyze("press-militar-barra", press(lifter = lifter, leanBump = 13f), listOf(OverheadPressAnalyzer)) as AnalysisOutcome.Ok
            assertFalse(out.score.reliable)
        }
    }
}
