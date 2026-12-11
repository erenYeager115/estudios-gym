package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {
    @Test fun weightAcceptsCommaOrDot() {
        assertEquals(62.5, parseWeight("62,5")!!, 0.0)
        assertEquals(62.5, parseWeight(" 62.5 ")!!, 0.0)
        assertEquals(500.0, parseWeight("500")!!, 0.0)
    }

    @Test fun badWeightsAreRejected() =
        listOf("", "abc", "-1", "999999", "501", "6,2,5", "NaN", "1e3").forEach { assertEquals(it, null, parseWeight(it)) }

    @Test fun repsAndSeconds() {
        assertEquals(10, parseReps("10"))
        assertEquals(null, parseReps("10,5"))
        assertEquals(null, parseReps("101"))
        assertEquals(90, parseSeconds("90"))
        assertEquals(null, parseSeconds("601"))
    }

    @Test fun formatting() {
        assertEquals("62,5", formatKg(62.5))
        assertEquals("60", formatKg(60.0))
        assertEquals("0", formatKg(0.0))
        assertEquals("1,25", formatKg(1.25))
    }

    @Test fun describesSets() {
        assertEquals("60 kg × 10, 10, 8", describeSets(listOf(SetLog(60.0, 10), SetLog(60.0, 10), SetLog(60.0, 8)), Measure.REPS))
        assertEquals("60 kg × 10 · 62,5 kg × 8", describeSets(listOf(SetLog(60.0, 10), SetLog(62.5, 8)), Measure.REPS))
        assertEquals("10, 9 reps", describeSets(listOf(SetLog(0.0, 10), SetLog(0.0, 9)), Measure.REPS))
        assertEquals("40, 35 s", describeSets(listOf(SetLog(0.0, 40), SetLog(0.0, 35)), Measure.SECONDS))
        assertEquals("24 kg × 40 s", describeSets(listOf(SetLog(24.0, 40)), Measure.SECONDS))
        assertEquals("60 kg × 10", describeSets(listOf(SetLog(20.0, 10, warmup = true), SetLog(60.0, 10)), Measure.REPS))
        assertEquals("", describeSets(emptyList(), Measure.REPS))
    }
}
