package com.estudiosgym.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.InMemorySettingsStore
import com.estudiosgym.app.data.training.SettingsStore
import com.estudiosgym.app.data.training.StaleSession
import com.estudiosgym.app.data.training.WorkoutStore
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import com.estudiosgym.app.ui.launchSafely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Si hay un entreno olvidado se pregunta qué hacer; nunca se cierra sin preguntar. Se mira con [check] al abrir la app y
 * cada vez que vuelve a primer plano (con el servicio del cronómetro la app sigue viva, y es el caso normal de olvido).
 * Mirar es una escritura (cierra los abiertos más viejos que el más reciente), pero es barata y no cambia nada si no hay.
 */
class StaleWorkoutViewModel(
    private val store: WorkoutStore,
    private val now: () -> Long = System::currentTimeMillis,
    /** Cuánto se calla tras «Seguir»; si no se indica, el umbral de los ajustes. */
    private val snoozeMs: Long? = null,
    private val settings: SettingsStore = InMemorySettingsStore(),
) : ViewModel() {

    private val _stale = MutableStateFlow<StaleSession?>(null)
    val stale: StateFlow<StaleSession?> = _stale.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    /** Un aviso si terminar o descartar no se ha podido guardar. */
    val error: StateFlow<String?> = _error.asStateFlow()

    fun clearError() { _error.value = null }

    /** Tras «Seguir»: ese entreno no se vuelve a preguntar hasta esta hora (otro umbral completo desde que se dijo). */
    private var snoozed: Pair<Long, Long>? = null
    private var checking = false

    /**
     * Mira si hay un entreno olvidado. No hace nada mientras el aviso está abierto o ya se está mirando,
     * ni vuelve a preguntar por el mismo entreno tras «Seguir» hasta que pase otro umbral.
     */
    fun check() {
        if (_stale.value != null || checking) return
        checking = true
        viewModelScope.launchSafely(onError = { /* Sin aviso antes que una app que no abre. */ }) {
            try {
                val at = now()
                val found = store.staleSession(at, settings.current.staleMs)
                val snooze = snoozed
                _stale.value = found?.takeUnless { snooze != null && snooze.first == it.sessionId && at < snooze.second }
            } finally {
                checking = false
            }
        }
    }

    /** «Seguir»: el aviso se cierra y el entreno queda como está; no se vuelve a preguntar durante un umbral. */
    fun keepGoing() {
        val current = _stale.value ?: return
        snoozed = current.sessionId to now() + (snoozeMs ?: settings.current.staleMs)
        _stale.value = null
    }

    /** «Terminarlo»: con la hora de la última serie marcada; sin series no se guarda nada. */
    fun finishIt() {
        val id = _stale.value?.sessionId ?: return
        _stale.value = null
        viewModelScope.launchSafely(onError = { _error.value = SAVE_FAILED_TEXT }) { store.closeAtLastSet(id) }
    }

    /** «Descartar»: se borra el entreno. */
    fun discard() {
        val id = _stale.value?.sessionId ?: return
        _stale.value = null
        viewModelScope.launchSafely(onError = { _error.value = SAVE_FAILED_TEXT }) { store.discardSession(id) }
    }
}
