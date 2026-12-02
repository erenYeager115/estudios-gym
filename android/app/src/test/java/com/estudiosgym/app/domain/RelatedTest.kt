package com.estudiosgym.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RelatedTest {
    @Test
    fun groupsEvidenceAndSkipsUnknownOrUnrelated() {
        val study = testStudy(
            "x",
            similar = listOf("s1", "gone"),
            evidence = listOf(
                evidence("newer", otherIsNewer = true, highlight = true),
                evidence("older", otherIsNewer = false, highlight = true),
                evidence("cmp", verdict = "amplia", highlight = false),
                evidence("nada", verdict = "sin_relacion", highlight = false),
                evidence("gone", highlight = true),
            ),
        )
        val byId = listOf("s1", "newer", "older", "cmp", "nada").associateWith { testStudy(it) }
        val view = relatedFor(study, byId)
        assertEquals(listOf("newer"), view.newerEvidence.map { it.second.id })
        assertEquals(listOf("older"), view.updates.map { it.second.id })
        assertEquals(listOf("cmp"), view.comparisons.map { it.second.id })
        assertEquals(listOf("s1"), view.similar.map { it.id })
    }
}
