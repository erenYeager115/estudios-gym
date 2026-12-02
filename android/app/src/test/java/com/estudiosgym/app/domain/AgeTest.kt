package com.estudiosgym.app.domain

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgeTest {
    private val today = LocalDate.of(2026, 12, 2)

    @Test
    fun relativeAges() {
        assertEquals("hoy", relativeAge(today, today))
        assertEquals("hace 1 día", relativeAge(today.minusDays(1), today))
        assertEquals("hace 29 días", relativeAge(today.minusDays(29), today))
        assertEquals("hace 1 mes", relativeAge(today.minusDays(31), today))
        assertEquals("hace 5 meses", relativeAge(today.minusMonths(5), today))
        assertEquals("hace 1 año", relativeAge(today.minusDays(400), today))
        assertEquals("hace 3 años", relativeAge(today.minusYears(3), today))
        assertEquals("hoy", relativeAge(today.plusDays(3), today))
    }

    @Test
    fun ageFilterCutoffs() {
        assertEquals(LocalDate.of(2026, 6, 2), AgeFilter.M6.cutoff(today))
        assertEquals(LocalDate.of(2021, 12, 2), AgeFilter.Y5.cutoff(today))
        assertNull(AgeFilter.ALL.cutoff(today))
    }

    @Test
    fun staleness() {
        val now = Instant.parse("2026-12-10T00:00:00Z")
        assertTrue(isStale(Instant.parse("2026-12-02T00:00:00Z"), now))
        assertFalse(isStale(Instant.parse("2026-12-04T00:00:00Z"), now))
        assertTrue(isStale(null, now))
    }

    @Test
    fun parsesPublishedTimes() {
        assertEquals(
            Instant.parse("2026-12-02T17:38:24.472160Z"),
            parseInstant("2026-12-02T17:38:24.472160+00:00"),
        )
        assertNull(parseInstant("basura"))
    }
}
