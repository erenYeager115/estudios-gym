package com.estudiosgym.app.domain

import com.estudiosgym.app.data.model.Evidence
import com.estudiosgym.app.data.model.Study

data class RelatedView(
    /** Estudios posteriores que confirman, amplían o contradicen a este (aviso destacado). */
    val newerEvidence: List<Pair<Evidence, Study>>,
    /** Estudios anteriores a los que este actualiza (enlace de vuelta). */
    val updates: List<Pair<Evidence, Study>>,
    /** El resto de comparaciones, sin aviso destacado. */
    val comparisons: List<Pair<Evidence, Study>>,
    val similar: List<Study>,
)

fun relatedFor(study: Study, byId: Map<String, Study>): RelatedView {
    val known = study.evidence
        .filter { it.verdict != "sin_relacion" }
        .mapNotNull { e -> byId[e.otherId]?.let { e to it } }
    val (highlighted, rest) = known.partition { it.first.highlight }
    return RelatedView(
        newerEvidence = highlighted.filter { it.first.otherIsNewer },
        updates = highlighted.filter { !it.first.otherIsNewer },
        comparisons = rest,
        similar = study.similar.mapNotNull { byId[it] },
    )
}
