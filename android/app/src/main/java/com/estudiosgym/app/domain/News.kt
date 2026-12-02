package com.estudiosgym.app.domain

import com.estudiosgym.app.data.model.Evidence
import com.estudiosgym.app.data.model.Study
import java.time.Instant
import java.time.LocalDate

data class EvidenceAlert(
    val older: Study,
    val newer: Study,
    val evidence: Evidence,
    val affectsSaved: Boolean,
)

data class News(val alerts: List<EvidenceAlert>, val studies: List<Study>, val isFallback: Boolean)

private const val RECENT_DAYS = 90L
private const val LATEST = 20
private const val MAX_ALERTS = 10

fun buildNews(studies: List<Study>, saved: Set<String>, previousVisit: Instant?, today: LocalDate): News {
    val byId = studies.associateBy { it.id }
    val alerts = studies.flatMap { older ->
        older.evidence
            .filter { it.highlight && it.otherIsNewer && isAfter(it.createdAt, previousVisit) }
            .mapNotNull { e -> byId[e.otherId]?.let { EvidenceAlert(older, it, e, older.id in saved) } }
    }.sortedWith(compareByDescending<EvidenceAlert> { it.affectsSaved }.thenByDescending { it.evidence.createdAt })
        .take(MAX_ALERTS)

    val recent = today.minusDays(RECENT_DAYS)
    val fresh = if (previousVisit == null) emptyList() else studies
        .filter { isAfter(it.addedAt, previousVisit) && !it.publishedDate.isBefore(recent) }
        .sortedByDescending { it.published }
    if (fresh.isNotEmpty()) return News(alerts, fresh, isFallback = false)
    return News(alerts, studies.sortedByDescending { it.published }.take(LATEST), isFallback = true)
}

private fun isAfter(time: String, previousVisit: Instant?): Boolean {
    if (previousVisit == null) return true
    return parseInstant(time)?.isAfter(previousVisit) ?: false
}
