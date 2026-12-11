package com.estudiosgym.app.data

import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_GENERATED_AT
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_LAST_SYNC
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_PREVIOUS_SEEN_GENERATED_AT
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_PREVIOUS_SEEN_VERSION
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_SEEN_GENERATED_AT
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_SEEN_VERSION
import com.estudiosgym.app.domain.SeenMark
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.domain.parseInstant
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SyncUiState {
    data object Idle : SyncUiState
    data object Running : SyncUiState
    data class Done(val result: SyncResult) : SyncUiState
}

/** Punto único de acceso al catálogo para las pantallas. */
class CatalogRepository(
    private val local: LocalCatalog,
    private val sync: SyncEngine,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _studies = MutableStateFlow<List<Study>>(emptyList())
    val studies: StateFlow<List<Study>> = _studies.asStateFlow()

    val byId: StateFlow<Map<String, Study>> =
        _studies.map { list -> list.associateBy { it.id } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val saved: StateFlow<Set<String>> = local.savedIds().stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val _syncState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val syncState: StateFlow<SyncUiState> = _syncState.asStateFlow()

    private val _generatedAt = MutableStateFlow<Instant?>(null)
    val generatedAt: StateFlow<Instant?> = _generatedAt.asStateFlow()

    private val _previousSeen = MutableStateFlow<SeenMark?>(null)
    /** El catálogo de la visita anterior; null la primera vez. */
    val previousSeen: StateFlow<SeenMark?> = _previousSeen.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** true cuando ya se ha leído el catálogo local al menos una vez. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var syncJob: Job? = null

    suspend fun load() = withContext(io) {
        _studies.value = local.allStudies()
        _generatedAt.value = local.meta(META_GENERATED_AT)?.let(::parseInstant)
        _loaded.value = true
    }

    fun syncInBackground(): Job {
        syncJob?.takeIf { it.isActive }?.let { return it }
        _syncState.value = SyncUiState.Running
        return scope.launch(io) {
            val result = sync.sync()
            when (result) {
                is SyncResult.Updated -> load()
                SyncResult.UpToDate -> _generatedAt.value = local.meta(META_GENERATED_AT)?.let(::parseInstant)
                else -> Unit
            }
            if (result is SyncResult.Updated || result == SyncResult.UpToDate) {
                local.setMeta(META_LAST_SYNC, clock.instant().toString())
            }
            _syncState.value = SyncUiState.Done(result)
        }.also { syncJob = it }
    }

    suspend fun toggleSaved(id: String) = withContext(io) {
        val isSaved = id in local.savedIdList()
        local.setSaved(id, !isSaved)
    }

    @Volatile private var newsWasShown = false

    /** La app ya no se abre en Novedades: solo lo que se ha podido ver cuenta como visto. */
    fun newsShown() { newsWasShown = true }

    /** Empieza una visita nueva: compara con el último catálogo que se llegó a tener. */
    suspend fun startVisit() {
        newsWasShown = false
        withContext(io) { rotateSeenMark() }
    }

    private suspend fun rotateSeenMark() {
        val version = local.meta(META_SEEN_VERSION)
        val generatedAt = local.meta(META_SEEN_GENERATED_AT)
        local.setMeta(META_PREVIOUS_SEEN_VERSION, version.orEmpty())
        local.setMeta(META_PREVIOUS_SEEN_GENERATED_AT, generatedAt.orEmpty())
        _previousSeen.value = mark(version, generatedAt)
    }

    /** La pantalla se restaura tras cerrar Android el proceso: sigue la misma visita. */
    suspend fun restoreVisit() = withContext(io) {
        _previousSeen.value = mark(local.meta(META_PREVIOUS_SEEN_VERSION), local.meta(META_PREVIOUS_SEEN_GENERATED_AT))
    }

    /** Al pasar a segundo plano: el catálogo cargado ya se ha visto. */
    suspend fun rememberSeen() = withContext(io) {
        if (!newsWasShown || !_loaded.value || _studies.value.isEmpty()) return@withContext
        val version = local.localVersion() ?: return@withContext
        local.setMeta(META_SEEN_VERSION, version.toString())
        local.setMeta(META_SEEN_GENERATED_AT, local.meta(META_GENERATED_AT).orEmpty())
    }

    private fun mark(version: String?, generatedAt: String?): SeenMark? =
        version?.toIntOrNull()?.let { SeenMark(it, generatedAt?.let(::parseInstant)) }

    suspend fun downloads(): List<String> = withContext(io) { local.downloads() }

    suspend fun addDownload(uri: String, studyId: String) = withContext(io) { local.addDownload(uri, studyId) }

    suspend fun clearDownloads() = withContext(io) { local.clearDownloads() }

    fun today() = clock.instant().atZone(java.time.ZoneId.systemDefault()).toLocalDate()

    fun now(): Instant = clock.instant()
}
