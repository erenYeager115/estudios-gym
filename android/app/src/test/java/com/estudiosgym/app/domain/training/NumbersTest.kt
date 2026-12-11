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
}
