package com.estudiosgym.app.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.domain.AgeFilter
import com.estudiosgym.app.domain.ExploreQuery
import com.estudiosgym.app.domain.Sort
import com.estudiosgym.app.domain.applyQuery
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@OptIn(FlowPreview::class)
class ExploreViewModel(
    private val repository: CatalogRepository,
    worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _query = MutableStateFlow(ExploreQuery())
    val query: StateFlow<ExploreQuery> = _query.asStateFlow()

    private val _text = MutableStateFlow("")
    /** Lo que se ve en el buscador, sin esperar. */
    val text: StateFlow<String> = _text.asStateFlow()

    private val _showingList = MutableStateFlow(false)
    val showingList: StateFlow<Boolean> = _showingList.asStateFlow()

    val results: StateFlow<List<Study>> = combine(
        repository.studies, _query, _text.debounce(TEXT_DEBOUNCE_MS),
    ) { studies, query, text ->
        applyQuery(studies, query.copy(text = text), repository.today())
    }.flowOn(worker).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Abre la lista de una categoría; null = todos los estudios. */
    fun open(category: String?) {
        _query.update { it.copy(category = category) }
        _showingList.value = true
    }

    fun backToGrid() {
        _showingList.value = false
    }

    fun setText(text: String) {
        _text.value = text
    }

    fun setAge(age: AgeFilter) = _query.update { it.copy(age = age) }

    fun setMinScore(minScore: Int) = _query.update { it.copy(minScore = minScore) }

    fun setSort(sort: Sort) = _query.update { it.copy(sort = sort) }

    private companion object {
        const val TEXT_DEBOUNCE_MS = 200L
    }
}
