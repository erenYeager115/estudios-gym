package com.estudiosgym.app.ui.news

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.SyncResult
import com.estudiosgym.app.data.SyncUiState
import com.estudiosgym.app.domain.News
import com.estudiosgym.app.domain.buildNews
import com.estudiosgym.app.domain.isStale
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class NewsUiState(
    val loaded: Boolean = false,
    val news: News = News(emptyList(), emptyList(), isFallback = true),
    val empty: Boolean = true,
    val syncing: Boolean = false,
    val stale: Boolean = false,
    val needsAppUpdate: Boolean = false,
    val failedWithoutData: Boolean = false,
    val today: LocalDate = LocalDate.now(),
)

class NewsViewModel(private val repository: CatalogRepository) : ViewModel() {

    val state: StateFlow<NewsUiState> = combine(
        repository.studies, repository.saved, repository.previousVisit,
        combine(repository.syncState, repository.generatedAt, repository.loaded, ::Triple),
    ) { studies, saved, previous, (sync, generatedAt, loaded) ->
        val result = (sync as? SyncUiState.Done)?.result
        NewsUiState(
            loaded = loaded,
            news = buildNews(studies, saved, previous, repository.today()),
            empty = studies.isEmpty(),
            syncing = sync == SyncUiState.Running,
            stale = studies.isNotEmpty() && isStale(generatedAt, repository.now()),
            needsAppUpdate = result == SyncResult.NeedsAppUpdate,
            failedWithoutData = result is SyncResult.Failed && studies.isEmpty(),
            today = repository.today(),
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NewsUiState())

    fun retry() {
        repository.syncInBackground()
    }
}
