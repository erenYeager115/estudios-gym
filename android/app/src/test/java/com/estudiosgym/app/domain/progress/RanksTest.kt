package com.estudiosgym.app.domain.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RanksTest {

    @Test fun tiersAndDivisions() {
        val expected = listOf(
            0.0 to "Hierro IV", 19.99 to "Hierro I", 20.0 to "Bronce IV", 60.0 to "Oro IV", 71.25 to "Oro I",
            92.0 to "Diamante IV", 97.0 to "Maestro", 99.0 to "Gran Maestro", 99.7 to "Élite",
        )
        for ((percentile, label) in expected) assertEquals("$percentile", label, rankFor(percentile).label)
    }

    @Test fun nextThresholds() {
        assertEquals(5.0, nextThreshold(0.0)!!, 1e-9)
        assertEquals(63.75, nextThreshold(62.0)!!, 1e-9)
        assertEquals(75.0, nextThreshold(74.0)!!, 1e-9)
        assertEquals(99.0, nextThreshold(97.5)!!, 1e-9)
        assertNull(nextThreshold(99.8))
    }

    @Test fun stepStarts() {
        val expected = listOf(0.0 to 0.0, 62.0 to 60.0, 63.75 to 63.75, 74.0 to 71.25, 97.5 to 97.0, 99.8 to 99.7)
        for ((percentile, start) in expected) assertEquals("$percentile", start, stepStart(percentile), 1e-9)
    }

    @Test fun ranksAreOrderedFromIronToElite() {
        val ranks = generateSequence(0.0) { nextThreshold(it) }.map(::rankFor).toList()
        // Siete tramos con cuatro divisiones y tres sin ellas.
        assertEquals(31, ranks.size)
        ranks.zipWithNext().forEach { (lower, higher) -> assertTrue("$lower < $higher", lower < higher) }
        assertEquals(0, rankFor(62.0).compareTo(rankFor(63.0)))
    }
}
