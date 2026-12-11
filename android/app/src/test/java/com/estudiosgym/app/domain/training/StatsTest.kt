package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    private fun sets(vararg weights: Double) = weights.map { SetLog(it, 8) }

    @Test fun flagsAWeightFarAboveWhatWasEverLifted() {
        assertEquals(225.0, mistypedWeight(sets(22.5, 225.0, 22.5), 22.5, 2.0, false))
        assertEquals(225.0, mistypedWeight(sets(225.0, 225.0), 22.5, 2.0, false))
        assertEquals(null, mistypedWeight(sets(24.0, 24.0), 22.5, 2.0, false))
        // Con pesos pequeños, doblar puede ser un solo escalón.
        assertEquals(null, mistypedWeight(sets(4.0), 2.0, 2.0, false))
        assertEquals(null, mistypedWeight(listOf(SetLog(225.0, 8, warmup = true)), 22.5, 2.0, false))
        assertEquals(null, mistypedWeight(sets(20.0), 0.0, 2.5, false))
    }

    @Test fun theFirstTimeComparesWithTheOtherSetsOfTheDay() {
        assertEquals(225.0, mistypedWeight(sets(22.5, 225.0, 22.5), null, 2.0, false))
        assertEquals(225.0, mistypedWeight(sets(22.5, 225.0), null, 2.0, false))
        assertEquals(null, mistypedWeight(sets(40.0, 50.0, 60.0), null, 2.5, false))
    }

    @Test fun withAssistanceTheRiskIsTypingTooLittle() {
        assertEquals(4.0, mistypedWeight(sets(4.0), 40.0, 5.0, true))
        assertEquals(4.0, mistypedWeight(sets(40.0, 4.0), null, 5.0, true))
        assertEquals(null, mistypedWeight(sets(60.0), 40.0, 5.0, true))
    }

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

    @Test fun bestMarksDependOnTheKindOfExercise() {
        val sets = listOf(SetLog(100.0, 1, warmup = true), SetLog(60.0, 10), SetLog(70.0, 3))
        val barbell = bestMarks(Measure.REPS, LoadType.BARBELL, sets)
        assertEquals(70.0, barbell.weightKg!!, 0.0)
        assertEquals(80.0, barbell.oneRmKg!!, 0.01)
        assertEquals(null, barbell.seconds)
        assertEquals(BestMarks(60.0, null, null), bestMarks(Measure.REPS, LoadType.ASSISTED, sets))
        assertEquals(BestMarks(null, null, 45), bestMarks(Measure.SECONDS, LoadType.BODYWEIGHT, listOf(SetLog(0.0, 45))))
        assertEquals(BestMarks(null, null, null), bestMarks(Measure.REPS, LoadType.BODYWEIGHT, listOf(SetLog(0.0, 20))))
        assertEquals(BestMarks(null, null, null), bestMarks(Measure.REPS, LoadType.BARBELL, emptyList()))
    }
}
