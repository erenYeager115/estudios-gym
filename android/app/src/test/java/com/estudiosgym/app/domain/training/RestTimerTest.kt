package com.estudiosgym.app.domain.training

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class RestTimerTest {
    private val start = Instant.parse("2026-12-11T10:00:00Z")

    @Test fun restCountsDownRoundingUp() {
        val timer = RestTimer(start.plusSeconds(90))
        assertEquals(90, timer.remainingSeconds(start))
        assertEquals(1, timer.remainingSeconds(start.plusMillis(89_500)))
        assertEquals(0, timer.remainingSeconds(start.plusSeconds(90)))
        assertEquals(0, timer.remainingSeconds(start.plusSeconds(500)))
    }

    @Test fun holdWaitsFiveSecondsThenCounts() {
        val timer = HoldTimer(start)
        assertEquals(5, timer.prepSeconds(start))
        assertEquals(1, timer.prepSeconds(start.plusMillis(4_100)))
        assertEquals(0, timer.heldSeconds(start))
        assertEquals(0, timer.prepSeconds(start.plusSeconds(5)))
        assertEquals(0, timer.heldSeconds(start.plusSeconds(5)))
        assertEquals(42, timer.heldSeconds(start.plusMillis(47_900)))
        assertEquals(600, timer.heldSeconds(start.plusSeconds(7_200)))
    }
}
