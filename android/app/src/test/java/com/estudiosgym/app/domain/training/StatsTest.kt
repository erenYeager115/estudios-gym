package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    @Test fun epleyOnlyUpToTwelveReps() {
        assertEquals(133.33, estimatedOneRm(100.0, 10)!!, 0.01)
        assertEquals(null, estimatedOneRm(100.0, 13))
        assertEquals(null, estimatedOneRm(0.0, 5))
    }

    @Test fun volumeDoublesPairsAndSkipsWarmupsAssistedAndHolds() {
        val sets = listOf(SetLog(20.0, 10), SetLog(10.0, 10, warmup = true))
        assertEquals(400.0, volumeKg(Measure.REPS, LoadType.DUMBBELL_PAIR, sets), 0.0)
        assertEquals(200.0, volumeKg(Measure.REPS, LoadType.BARBELL, sets), 0.0)
        assertEquals(0.0, volumeKg(Measure.REPS, LoadType.ASSISTED, sets), 0.0)
        assertEquals(0.0, volumeKg(Measure.SECONDS, LoadType.DUMBBELL_PAIR, sets), 0.0)
    }

    @Test fun records() {
        val before = listOf(SetLog(60.0, 8))
        assertTrue(isRecord(Measure.REPS, LoadType.BARBELL, listOf(SetLog(62.5, 3)), before))
        assertTrue(isRecord(Measure.REPS, LoadType.BARBELL, listOf(SetLog(60.0, 9)), before))
        assertFalse(isRecord(Measure.REPS, LoadType.BARBELL, listOf(SetLog(60.0, 8)), before))
        assertFalse(isRecord(Measure.REPS, LoadType.BARBELL, listOf(SetLog(100.0, 8)), emptyList()))
        assertFalse(isRecord(Measure.REPS, LoadType.ASSISTED, listOf(SetLog(100.0, 8)), before))
        val holds = listOf(SetLog(0.0, 45), SetLog(10.0, 20))
        assertTrue(isRecord(Measure.SECONDS, LoadType.BODYWEIGHT, listOf(SetLog(0.0, 50)), holds))
        assertFalse(isRecord(Measure.SECONDS, LoadType.BODYWEIGHT, listOf(SetLog(0.0, 45)), holds))
        assertTrue(isRecord(Measure.SECONDS, LoadType.BODYWEIGHT, listOf(SetLog(15.0, 5)), holds))
    }
}
