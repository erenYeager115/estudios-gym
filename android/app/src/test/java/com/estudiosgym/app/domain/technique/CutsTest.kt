package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutsTest {
    /** Persona de lado (hombro y cadera del lado izquierdo) desplazada y a escala; imagen cuadrada. */
    private fun person(dx: Float = 0f, dy: Float = 0f, scale: Float = 1f): Array<Point> = poseOf(
        lm(Landmark.LEFT_SHOULDER, 0.4f + dx, 0.3f + dy),
        lm(Landmark.LEFT_HIP, 0.4f + dx, 0.3f + dy + 0.25f * scale),
    )

    private fun track(vararg poses: Array<Point>?, gapMs: Long = 100) = PersonTrack(
        100, 100, LongArray(poses.size) { it * gapMs }, poses.toList(),
    )

    private fun frames(n: Int, pose: () -> Array<Point>?) = Array(n) { pose() }

    @Test
    fun continuousMovementHasNoCuts() {
        // Un vaivén suave de 0,02 por fotograma (0,08 torsos): nada que ver con un corte.
        val poses = Array(40) { person(dx = 0.01f * (it % 10)) }
        assertEquals(0, countCuts(track(*poses)))
    }

    @Test
    fun hardCutToAnotherPlaceIsDetected() {
        val poses = frames(10) { person() } + frames(10) { person(dx = 0.3f) }
        assertEquals(1, countCuts(track(*poses)))
        assertTrue(countCuts(track(*poses)) >= CUTS_TO_REJECT)
    }

    @Test
    fun hardCutToAnotherScaleIsDetected() {
        // Mismo hombro, pero el torso pasa de 0,25 a 0,45 (+80 %).
        val poses = frames(10) { person() } + frames(10) { person(scale = 1.8f) }
        assertEquals(1, countCuts(track(*poses)))
    }

    @Test
    fun singleFrameGlitchIsNotACut() {
        val poses = frames(10) { person() } + arrayOf(person(dx = 0.4f)) + frames(10) { person() }
        assertEquals(0, countCuts(track(*poses)))
    }

    @Test
    fun glitchOfTwoFramesIsNotACut() {
        val poses = frames(10) { person() } + frames(2) { person(dx = 0.4f) } + frames(10) { person() }
        assertEquals(0, countCuts(track(*poses)))
    }

    @Test
    fun leavingAndReturningElsewhereAfterALongGapIsNotACut() {
        val poses = frames(10) { person() } + frames(10) { person(dx = 0.3f) }
        val times = LongArray(20) { if (it < 10) it * 100L else 5000L + it * 100L }
        assertEquals(0, countCuts(PersonTrack(100, 100, times, poses.toList())))
    }

    @Test
    fun unreliablePointsAreIgnored() {
        // Tras el salto los puntos no son fiables: no se puede afirmar que haya corte.
        val unreliable = poseOf(
            lm(Landmark.LEFT_SHOULDER, 0.7f, 0.3f, 0.2f),
            lm(Landmark.LEFT_HIP, 0.7f, 0.55f, 0.2f),
        )
        val poses = frames(10) { person() } + frames(10) { unreliable }
        assertEquals(0, countCuts(track(*poses)))
    }

    @Test
    fun missingFramesAndEmptyTracksGiveZero() {
        assertEquals(0, countCuts(track()))
        assertEquals(0, countCuts(track(null, null, null)))
    }
}
