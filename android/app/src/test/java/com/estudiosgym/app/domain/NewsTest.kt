package com.estudiosgym.app.domain

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val previous = Instant.parse("2026-12-01T12:00:00Z")

    @Test
    fun withoutPreviousVisitShowsLatest() {
        val studies = (1..25).map { testStudy("s$it", published = "2026-01-%02d".format(it)) }
        val news = buildNews(studies, emptySet(), null, today)
        assertTrue(news.isFallback)
        assertEquals(20, news.studies.size)
        assertEquals("s25", news.studies.first().id)
    }

    @Test
    fun newStudiesAreAddedSinceVisitAndRecent() {
        val studies = listOf(
            testStudy("nuevo", published = "2026-11-20", addedAt = "2026-12-02T05:00:00Z"),
            testStudy("viejo_publicado", published = "2024-01-01", addedAt = "2026-12-02T05:00:00Z"),
            testStudy("ya_visto", published = "2026-11-25", addedAt = "2026-11-30T05:00:00Z"),
        )
        val news = buildNews(studies, emptySet(), previous, today)
        assertFalse(news.isFallback)
        assertEquals(listOf("nuevo"), news.studies.map { it.id })
    }

    @Test
    fun noNewStudiesFallsBackToLatest() {
        val studies = listOf(testStudy("a", addedAt = "2026-11-01T00:00:00Z"))
        val news = buildNews(studies, emptySet(), previous, today)
        assertTrue(news.isFallback)
        assertEquals(listOf("a"), news.studies.map { it.id })
    }

    @Test
    fun alertsSinceVisitWithSavedFirst() {
        val studies = listOf(
            testStudy("old1", evidence = listOf(evidence("new1"))),
            testStudy("old2", evidence = listOf(evidence("new2", verdict = "contradice"))),
            testStudy("old3", evidence = listOf(evidence("new3", createdAt = "2026-11-01T00:00:00Z"))),
            testStudy("old4", evidence = listOf(evidence("missing"))),
            testStudy("old5", evidence = listOf(evidence("new1", highlight = false))),
            testStudy("new1"), testStudy("new2"), testStudy("new3"),
        )
        val news = buildNews(studies, setOf("old2"), previous, today)
        assertEquals(listOf("old2", "old1"), news.alerts.map { it.older.id })
        assertTrue(news.alerts.first().affectsSaved)
        assertEquals("new2", news.alerts.first().newer.id)
    }
}
