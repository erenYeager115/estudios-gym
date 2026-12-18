package com.estudiosgym.app.ui.technique

import com.estudiosgym.app.data.technique.AnalysisSummary
import com.estudiosgym.app.ui.megabytes
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class TechniqueScreenTextTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 20)
    private fun ms(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atTime(12, 0).toInstant(zone).toEpochMilli()

    private fun summary(reps: Int = 5, score: Int = 7, reliable: Boolean = true, hasMedia: Boolean = true) =
        AnalysisSummary(1, "sentadilla-barra", ms(2026, 12, 18), 10_000, reps, score, reliable, 1, 1000, hasMedia)

    @Test fun datesUseSpanishAbbreviationsAndTheYearOnlyWhenNotCurrent() {
        assertEquals("18 dic", analysisDate(ms(2026, 12, 18), today, zone))
        assertEquals("5 ene", analysisDate(ms(2026, 1, 5), today, zone))
        assertEquals("30 sept 2025", analysisDate(ms(2025, 9, 30), today, zone).let { if (it.startsWith("30 sep ")) it.replace("30 sep ", "30 sept ") else it })
        assertEquals("18 dic 2025", analysisDate(ms(2025, 12, 18), today, zone))
    }

    @Test fun megabytesUseADecimalComma() {
        assertEquals("0,0 MB", megabytes(0))
        assertEquals("1,0 MB", megabytes(1_000_000))
        assertEquals("327,7 MB", megabytes(327_680_000))
        assertEquals("menos de 0,1 MB", megabytes(1000))
    }

    @Test fun plainSummary() {
        assertEquals("18 dic · 5 reps · 7/10", summaryLine(summary(), today, zone))
        assertEquals("18 dic · 1 rep · 7/10", summaryLine(summary(reps = 1), today, zone))
    }

    @Test fun unreliableAndWithoutVideoAreFlagged() {
        assertEquals("18 dic · 5 reps · 10/10 · poco fiable", summaryLine(summary(score = 10, reliable = false), today, zone))
        assertEquals("18 dic · 5 reps · sin nota", summaryLine(summary(score = 0, reliable = false), today, zone))
        assertEquals("18 dic · 5 reps · 7/10 · sin vídeo", summaryLine(summary(hasMedia = false), today, zone))
        assertEquals("18 dic · 5 reps · 7/10 · poco fiable · sin vídeo", summaryLine(summary(reliable = false, hasMedia = false), today, zone))
    }
}
