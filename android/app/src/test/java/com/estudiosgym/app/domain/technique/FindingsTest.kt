package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindingsTest {
    private val times = LongArray(100) { it * 100L }

    private fun fault(code: String, rep: Int, frame: Int, magnitude: Float, severity: Int = 2) =
        Finding(code, Verdict.FAULT, severity, rep, frame, magnitude)

    private fun good(code: String, rep: Int, frame: Int, magnitude: Float) =
        Finding(code, Verdict.GOOD, 0, rep, frame, magnitude)

    @Test
    fun repeatedFaultIsOneMarkerAtTheClearestRep() {
        val markers = groupFindings(
            listOf(
                fault("KNEES_IN", 1, 10, 0.1f),
                fault("KNEES_IN", 2, 30, 0.5f),
                fault("KNEES_IN", 3, 50, 0.3f),
            ),
            times,
        )
        assertEquals(1, markers.size)
        val m = markers[0]
        assertEquals("KNEES_IN", m.code)
        assertEquals(2, m.rep)
        assertEquals(30, m.frameIndex)
        assertEquals(3000L, m.timeMs)
        assertEquals(listOf(1, 3), m.alsoInReps)
    }

    @Test
    fun atMostTwoGoodMarkers() {
        val markers = groupFindings(
            listOf(
                good("G1", 1, 5, 0.1f),
                good("G2", 1, 6, 0.4f),
                good("G3", 2, 7, 0.3f),
                good("G4", 2, 8, 0.2f),
            ),
            times,
        )
        assertEquals(listOf("G2", "G3"), markers.map { it.code })
        assertTrue(markers.all { it.verdict == Verdict.GOOD })
    }

    @Test
    fun markersAreSortedByTime() {
        val markers = groupFindings(
            listOf(
                fault("B", 1, 40, 1f),
                good("G", 1, 5, 1f),
                fault("A", 1, 20, 1f),
            ),
            times,
        )
        assertEquals(listOf("G", "A", "B"), markers.map { it.code })
    }

    @Test
    fun sameFaultTwiceInTheSameRepDoesNotListThatRepAsAlso() {
        val markers = groupFindings(
            listOf(fault("A", 1, 10, 0.2f), fault("A", 1, 12, 0.4f)),
            times,
        )
        assertEquals(1, markers.size)
        assertEquals(12, markers[0].frameIndex)
        assertEquals(emptyList<Int>(), markers[0].alsoInReps)
    }
}
