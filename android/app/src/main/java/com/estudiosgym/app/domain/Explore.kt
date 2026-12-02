package com.estudiosgym.app.domain

import com.estudiosgym.app.data.model.Study
import java.time.LocalDate

enum class Sort { DATE, SCORE }

data class ExploreQuery(
    val category: String? = null,
    val text: String = "",
    val age: AgeFilter = AgeFilter.ALL,
    val minScore: Int = 0,
    val sort: Sort = Sort.DATE,
)

fun applyQuery(studies: List<Study>, query: ExploreQuery, today: LocalDate): List<Study> {
    val words = normalize(query.text).split(' ').filter { it.isNotBlank() }
    val cutoff = query.age.cutoff(today)
    val matching = studies.filter { study ->
        (query.category == null || query.category in study.categories) &&
            (cutoff == null || !study.publishedDate.isBefore(cutoff)) &&
            study.score.total >= query.minScore &&
            (words.isEmpty() || searchText(study).let { text -> words.all { it in text } })
    }
    val order = when (query.sort) {
        Sort.DATE -> compareByDescending<Study> { it.published }.thenByDescending { it.score.total }
        Sort.SCORE -> compareByDescending<Study> { it.score.total }.thenByDescending { it.published }
    }
    return matching.sortedWith(compareBy<Study> { it.retracted }.then(order).thenBy { it.id })
}

private fun searchText(study: Study): String =
    normalize(listOfNotNull(study.title, study.titleEs, study.authors, study.journal).joinToString(" "))
