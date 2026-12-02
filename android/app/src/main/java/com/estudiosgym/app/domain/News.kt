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

/**
 * El catálogo que el usuario tenía en su visita anterior. Se compara con datos del propio
 * servidor (versión y hora de generación), nunca con el reloj del móvil.
 */
data class SeenMark(val version: Int, val generatedAt: Instant?)

private const val RECENT_DAYS = 90L
private const val LATEST = 20
private const val MAX_ALERTS = 10

fun buildNews(studies: List<Study>, saved: Set<String>, previous: SeenMark?, today: LocalDate): News {
    val byId = studies.associateBy { it.id }
    val alerts = studies.flatMap { older ->
        older.evidence
            .filter { it.highlight && it.otherIsNewer && isShownVerdict(it.verdict) && isAfter(it.createdAt, previous?.generatedAt) }
            .mapNotNull { e -> byId[e.otherId]?.let { EvidenceAlert(older, it, e, older.id in saved) } }
    }.sortedWith(compareByDescending<EvidenceAlert> { it.affectsSaved }.thenByDescending { it.evidence.createdAt })
        .take(MAX_ALERTS)

    val recent = today.minusDays(RECENT_DAYS)
    val fresh = if (previous == null) emptyList() else studies
        .filter { it.addedVersion > previous.version && !it.publishedDate.isBefore(recent) }
        .sortedByDescending { it.published }
    if (fresh.isNotEmpty()) return News(alerts, fresh, isFallback = false)
    return News(alerts, studies.sortedByDescending { it.published }.take(LATEST), isFallback = true)
}

private fun isAfter(time: String, reference: Instant?): Boolean {
    if (reference == null) return true
    return parseInstant(time)?.isAfter(reference) ?: false
}
