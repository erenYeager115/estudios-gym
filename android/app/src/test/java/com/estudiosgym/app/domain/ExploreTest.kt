package com.estudiosgym.app.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val studies = listOf(
        testStudy("a", title = "Caffeine and power", published = "2026-11-01", score = 80, categories = listOf("cafeina")),
        testStudy("b", title = "Other", titleEs = "Cafeína y fuerza", published = "2020-01-01", score = 60, categories = listOf("cafeina")),
        testStudy("c", title = "Hamstring curl", published = "2026-10-01", score = 40, categories = listOf("isquiotibiales")),
        testStudy("d", title = "Retracted curl", published = "2026-11-20", score = 0, retracted = true, categories = listOf("isquiotibiales")),
        testStudy("e", title = "Leg study", authors = "Pérez J", published = "2025-01-01", score = 75),
    )

    private fun ids(q: ExploreQuery) = applyQuery(studies, q, today).map { it.id }

    @Test
    fun textSearchIgnoresCaseAndAccents() {
        assertEquals(listOf("b"), ids(ExploreQuery(text = "cafeina")))
        assertEquals(listOf("e"), ids(ExploreQuery(text = "perez")))
    }

    @Test
    fun filtersCombine() {
        assertEquals(listOf("a"), ids(ExploreQuery(category = "cafeina", age = AgeFilter.Y1)))
        assertEquals(listOf("a", "e"), ids(ExploreQuery(minScore = 70, sort = Sort.SCORE)))
    }

    @Test
    fun sortsByDateWithRetractedLast() {
        assertEquals(listOf("c", "d"), ids(ExploreQuery(category = "isquiotibiales")))
        assertEquals(listOf("a", "c", "e", "b", "d"), ids(ExploreQuery()))
    }

    @Test
    fun sortsByScore() {
        assertEquals(listOf("a", "e", "b", "c", "d"), ids(ExploreQuery(sort = Sort.SCORE)))
    }
}
