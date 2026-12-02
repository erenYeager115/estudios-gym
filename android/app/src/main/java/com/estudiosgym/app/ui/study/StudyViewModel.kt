package com.estudiosgym.app.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.PdfDownloader
import com.estudiosgym.app.data.PdfResult
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.data.pdfFileName
import com.estudiosgym.app.data.remote.AbstractApi
import com.estudiosgym.app.domain.RelatedView
import com.estudiosgym.app.domain.relatedFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AbstractState {
    data object Loading : AbstractState
    data class Loaded(val text: String) : AbstractState
    data object Failed : AbstractState
}

class StudyViewModel(
    private val id: String,
    private val repository: CatalogRepository,
    private val abstractApi: AbstractApi,
    private val pdfDownloader: PdfDownloader,
) : ViewModel() {

    val study: StateFlow<Study?> = repository.byId.map { it[id] }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.byId.value[id])

    val related: StateFlow<RelatedView?> = combine(study, repository.byId) { study, byId ->
        study?.let { relatedFor(it, byId) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val saved: StateFlow<Boolean> = repository.saved.map { id in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, id in repository.saved.value)

    private val _abstract = MutableStateFlow<AbstractState>(AbstractState.Loading)
    val abstract: StateFlow<AbstractState> = _abstract.asStateFlow()

    private val _downloading = MutableStateFlow(false)
    val downloading: StateFlow<Boolean> = _downloading.asStateFlow()

    fun today() = repository.today()

    fun toggleSaved() {
        viewModelScope.launch { repository.toggleSaved(id) }
    }

    /** Carga el resumen oficial en inglés (solo hace falta si no hay resumen propio). */
    fun loadAbstract() {
        val current = study.value ?: return
        _abstract.value = AbstractState.Loading
        viewModelScope.launch {
            _abstract.value = abstractApi.fetch(current.source, current.sourceId)
                ?.let { AbstractState.Loaded(it) } ?: AbstractState.Failed
        }
    }

    suspend fun downloadPdf(): PdfResult {
        val current = study.value ?: return PdfResult.Failed("estudio no disponible")
        val url = current.links.pdf ?: return PdfResult.Failed("sin PDF")
        _downloading.value = true
        try {
            val result = pdfDownloader.download(url, pdfFileName(current.id, current.doi))
            if (result is PdfResult.Saved) repository.addDownload(result.uri, current.id)
            return result
        } finally {
            _downloading.value = false
        }
    }
}
