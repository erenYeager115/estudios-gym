package com.estudiosgym.app.domain

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTest {
    private val today = LocalDate.of(2026, 12, 2)

    /** El catálogo que había en la visita anterior: versión 3, generado el 1 de diciembre a las 12:00. */
    private val previous = SeenMark(version = 3, generatedAt = Instant.parse("2026-12-01T12:00:00Z"))

    @Test
    fun withoutPreviousVisitShowsLatest() {
        val studies = (1..25).map { testStudy("s$it", published = "2026-01-%02d".format(it)) }
        val news = buildNews(studies, emptySet(), null, today)
        assertTrue(news.isFallback)
        assertEquals(20, news.studies.size)
        assertEquals("s25", news.studies.first().id)
    }

    @Test
    fun newStudiesAreThoseAddedAfterTheSeenCatalogVersion() {
        val studies = listOf(
            testStudy("nuevo", published = "2026-11-20", addedVersion = 4),
            testStudy("viejo_publicado", published = "2024-01-01", addedVersion = 4),
            testStudy("ya_visto", published = "2026-11-25", addedVersion = 3),
        )
        val news = buildNews(studies, emptySet(), previous, today)
        assertFalse(news.isFallback)
        assertEquals(listOf("nuevo"), news.studies.map { it.id })
    }

    @Test
    fun studyAddedBeforeAnOfflineOpenIsStillNew() {
        // Añadido en el servidor antes de una apertura sin conexión: su hora es anterior a esa
        // apertura, pero la versión que se vio seguía siendo la 3, así que sigue siendo nuevo.
        val studies = listOf(
            testStudy("x", published = "2026-11-28", addedVersion = 4, addedAt = "2026-11-30T05:00:00Z"),
        )
        assertEquals(listOf("x"), buildNews(studies, emptySet(), previous, today).studies.map { it.id })
    }

    @Test
    fun noNewStudiesFallsBackToLatest() {
        val studies = listOf(testStudy("a", addedVersion = 2))
        val news = buildNews(studies, emptySet(), previous, today)
        assertTrue(news.isFallback)
        assertEquals(listOf("a"), news.studies.map { it.id })
    }

    @Test
    fun alertsAfterTheSeenCatalogWithSavedFirst() {
        val studies = listOf(
            testStudy("old1", evidence = listOf(evidence("new1"))),
            testStudy("old2", evidence = listOf(evidence("new2", verdict = "contradice"))),
            testStudy("old3", evidence = listOf(evidence("new3", createdAt = "2026-12-01T12:00:00Z"))),
            testStudy("old4", evidence = listOf(evidence("missing"))),
            testStudy("old5", evidence = listOf(evidence("new1", highlight = false))),
            testStudy("old6", evidence = listOf(evidence("new1", verdict = "raro"))),
            testStudy("new1"), testStudy("new2"), testStudy("new3"),
        )
        val news = buildNews(studies, setOf("old2"), previous, today)
        assertEquals(listOf("old2", "old1"), news.alerts.map { it.older.id })
        assertTrue(news.alerts.first().affectsSaved)
        assertEquals("new2", news.alerts.first().newer.id)
    }
}
