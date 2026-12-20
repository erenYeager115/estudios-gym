package com.estudiosgym.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.StaleSession
import com.estudiosgym.app.data.training.WorkoutStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Al abrir la app: si hay un entreno olvidado se pregunta qué hacer; nunca se cierra sin preguntar.
 * Mirar es una escritura (cierra los abiertos más viejos que el más reciente), por eso se hace una sola vez.
 */
class StaleWorkoutViewModel(
    private val store: WorkoutStore,
    now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _stale = MutableStateFlow<StaleSession?>(null)
    val stale: StateFlow<StaleSession?> = _stale.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                _stale.value = store.staleSession(now())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin aviso antes que una app que no abre.
            }
        }
    }

    /** «Seguir»: el aviso se cierra y el entreno queda como está. */
    fun keepGoing() {
        _stale.value = null
    }

    /** «Terminarlo»: con la hora de la última serie marcada; sin series no se guarda nada. */
    fun finishIt() {
        val id = _stale.value?.sessionId ?: return
        _stale.value = null
        viewModelScope.launch { store.closeAtLastSet(id) }
    }

    /** «Descartar»: se borra el entreno. */
    fun discard() {
        val id = _stale.value?.sessionId ?: return
        _stale.value = null
        viewModelScope.launch { store.discardSession(id) }
    }
}
