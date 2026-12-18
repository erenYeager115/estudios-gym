package com.estudiosgym.app.ui.technique

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.technique.SavedAnalysis
import com.estudiosgym.app.domain.technique.PersonTrack
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Orden de saltar a un instante y pausar; [token] distingue dos órdenes al mismo instante. */
data class SeekRequest(val timeMs: Long, val token: Int)

/**
 * Estado del repaso. Mientras [loading] no hay nada; si ya no está [loading] y [analysis] es `null`,
 * el análisis no existe. [track] es `null` si no hay vídeo o los puntos no se pudieron leer.
 */
data class ReviewState(
    val loading: Boolean = true,
    val analysis: SavedAnalysis? = null,
    val track: PersonTrack? = null,
    val currentMarker: Int? = null,
    val skeletonVisible: Boolean = true,
    /** Último instante conocido del vídeo; sobrevive a girar la pantalla. */
    val positionMs: Long = 0L,
    val seek: SeekRequest? = null,
) {
    /** Hay una copia del vídeo en este móvil. */
    val hasVideo: Boolean get() = analysis?.videoFile != null
}

/** Distancia (ms) a la que una marca deja de considerarse la actual. */
private const val MARKER_NEAR_MS = 500L

/** Margen (ms) para que «siguiente» y «anterior» no repitan la marca sobre la que se está. */
private const val MARKER_EPS_MS = 50L

/**
 * Lógica del repaso: carga el análisis y los puntos, y lleva la marca actual, la posición y el
 * interruptor del esqueleto. El vídeo lo manejan la pantalla y [ReviewViewModel.state]`.seek`.
 */
class ReviewViewModel(
    id: Long,
    private val load: suspend (Long) -> SavedAnalysis?,
    private val readTrack: suspend (File) -> PersonTrack?,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _state = MutableStateFlow(ReviewState())
    val state: StateFlow<ReviewState> = _state.asStateFlow()

    private var playing = false
    private var seekToken = 0

    init {
        viewModelScope.launch {
            val analysis = load(id)
            val file = analysis?.takeIf { it.videoFile != null }?.poseFile
            val track = if (file != null) withContext(work) { runCatching { readTrack(file) }.getOrNull() } else null
            _state.update { it.copy(loading = false, analysis = analysis, track = track) }
        }
    }

    private val markers get() = _state.value.analysis?.markers.orEmpty()

    /** Salta a la marca [index] y pausa. */
    fun select(index: Int) {
        val m = markers.getOrNull(index) ?: return
        _state.update {
            it.copy(currentMarker = index, positionMs = m.timeMs, seek = SeekRequest(m.timeMs, ++seekToken))
        }
    }

    /** Marca siguiente: respecto a la actual, o a la posición del vídeo si no hay ninguna. Si no hay más, se queda. */
    fun next() {
        val s = _state.value
        val target = s.currentMarker?.plus(1)?.takeIf { it < markers.size }
            ?: if (s.currentMarker == null) markers.indexOfFirst { it.timeMs > s.positionMs + MARKER_EPS_MS }.takeIf { it >= 0 } else null
        target?.let(::select)
    }

    /** Marca anterior: respecto a la actual, o a la posición del vídeo si no hay ninguna. Si no hay más, se queda. */
    fun previous() {
        val s = _state.value
        val target = s.currentMarker?.minus(1)?.takeIf { it >= 0 }
            ?: if (s.currentMarker == null) markers.indexOfLast { it.timeMs < s.positionMs - MARKER_EPS_MS }.takeIf { it >= 0 } else null
        target?.let(::select)
    }

    fun toggleSkeleton() = _state.update { it.copy(skeletonVisible = !it.skeletonVisible) }

    /** Saltar y pausar en un instante (arrastrar la línea de tiempo, un fotograma): quita la marca si se aleja. */
    fun seekTo(timeMs: Long) {
        _state.update {
            it.copy(
                positionMs = timeMs,
                currentMarker = it.currentMarker.takeIf { _ -> nearCurrent(it, timeMs) },
                seek = SeekRequest(timeMs, ++seekToken),
            )
        }
    }

    /** Cambia entre reproducir y pausar; el reproductor avisa aquí para que la posición se siga solo con el vídeo en marcha. */
    fun onPlaying(isPlaying: Boolean) {
        playing = isPlaying
    }

    /** Posición del reproductor mientras se reproduce. */
    fun onPosition(timeMs: Long) {
        if (!playing) return
        _state.update { it.copy(positionMs = timeMs, currentMarker = it.currentMarker.takeIf { _ -> nearCurrent(it, timeMs) }) }
    }

    /** La pantalla ya atendió la orden de salto: así no se repite al volver a crear el reproductor. */
    fun seekHandled(token: Int) = _state.update { if (it.seek?.token == token) it.copy(seek = null) else it }

    /** Guarda la posición al salir o girar la pantalla. */
    fun savePosition(timeMs: Long) = _state.update { it.copy(positionMs = timeMs) }

    private fun nearCurrent(s: ReviewState, timeMs: Long): Boolean {
        val m = s.currentMarker?.let { s.analysis?.markers?.getOrNull(it) } ?: return false
        return abs(timeMs - m.timeMs) <= MARKER_NEAR_MS
    }
}
