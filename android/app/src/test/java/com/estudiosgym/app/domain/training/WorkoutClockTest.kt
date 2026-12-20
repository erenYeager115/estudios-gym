package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutClockTest {

    @Test fun elapsedWithoutPauses() {
        assertEquals(90_000L, WorkoutClock.elapsedMs(startedAt = 1_000, pausedAt = null, pausedMs = 0, now = 91_000))
    }

    @Test fun elapsedSubtractsAccumulatedAndCurrentPause() {
        // 100 s desde el inicio, 20 s de pausas ya cerradas y una pausa abierta desde hace 30 s: 50 s.
        assertEquals(50_000L, WorkoutClock.elapsedMs(startedAt = 0, pausedAt = 70_000, pausedMs = 20_000, now = 100_000))
        // Solo pausas acumuladas.
        assertEquals(80_000L, WorkoutClock.elapsedMs(startedAt = 0, pausedAt = null, pausedMs = 20_000, now = 100_000))
    }

    @Test fun neverNegative() {
        assertEquals(0L, WorkoutClock.elapsedMs(startedAt = 5_000, pausedAt = null, pausedMs = 0, now = 1_000))
        assertEquals(0L, WorkoutClock.elapsedMs(startedAt = 0, pausedAt = null, pausedMs = 500_000, now = 100_000))
        // Un reloj que va hacia atrás no suma tiempo por la pausa abierta.
        assertEquals(10_000L, WorkoutClock.elapsedMs(startedAt = 0, pausedAt = 50_000, pausedMs = 0, now = 10_000))
    }

    @Test fun formatsMinutesAndHours() {
        assertEquals("00:00", formatElapsed(0))
        assertEquals("12:34", formatElapsed(754_000))
        assertEquals("59:59", formatElapsed(3_599_999))
        assertEquals("1:02:03", formatElapsed(3_723_000))
        assertEquals("00:00", formatElapsed(-5))
    }
}
