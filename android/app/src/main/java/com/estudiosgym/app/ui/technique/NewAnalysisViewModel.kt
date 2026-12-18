package com.estudiosgym.app.ui.technique

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.technique.CreateResult
import com.estudiosgym.app.domain.technique.Rejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lo que hace falta del repositorio para crear un análisis (en las pruebas se sustituye por uno falso).
 * [S] es el origen del vídeo: un `Uri` en la app (en las pruebas locales `Uri` no funciona y se usa otro tipo).
 */
fun interface AnalysisCreator<S : Any> {
    suspend fun create(exerciseId: String, source: S, onProgress: (Float) -> Unit): CreateResult
}

/** Pasos del nuevo análisis: elegir ejercicio, guía de grabación, analizando, fallo o terminado. */
sealed interface NewAnalysisState {
    data object ChooseExercise : NewAnalysisState
    data class Guide(val exerciseId: String) : NewAnalysisState
    data class Analyzing(val progress: Float) : NewAnalysisState
    data class Failed(val rejection: Rejection) : NewAnalysisState
    data class Done(val id: Long) : NewAnalysisState
}

/**
 * El análisis corre en [viewModelScope]: girar la pantalla no lo corta (el modelo vive con la
 * entrada de navegación) y salir de la pantalla lo cancela. El repositorio no deja nada guardado
 * si se cancela.
 */
class NewAnalysisViewModel<S : Any>(private val creator: AnalysisCreator<S>) : ViewModel() {

    private val _state = MutableStateFlow<NewAnalysisState>(NewAnalysisState.ChooseExercise)
    val state: StateFlow<NewAnalysisState> = _state.asStateFlow()

    private var exerciseId: String? = null
    private var job: Job? = null

    /** El ejercicio elegido, para pintar su guía también tras un fallo. */
    val chosenExercise: String? get() = exerciseId

    fun chooseExercise(id: String) {
        if (_state.value !is NewAnalysisState.ChooseExercise) return
        exerciseId = id
        _state.value = NewAnalysisState.Guide(id)
    }

    /** Vuelve a la lista de ejercicios (desde la guía o desde un fallo). */
    fun backToChoose() {
        if (_state.value is NewAnalysisState.Analyzing) return
        exerciseId = null
        _state.value = NewAnalysisState.ChooseExercise
    }

    /** Vuelve a la guía del ejercicio (desde un fallo). */
    fun backToGuide() {
        val id = exerciseId ?: return
        if (_state.value is NewAnalysisState.Analyzing) return
        _state.value = NewAnalysisState.Guide(id)
    }

    /** El vídeo elegido en la galería: empieza el análisis (desde la guía o tras un fallo). */
    fun videoPicked(source: S) {
        val id = exerciseId ?: return
        if (_state.value !is NewAnalysisState.Guide && _state.value !is NewAnalysisState.Failed) return
        _state.value = NewAnalysisState.Analyzing(0f)
        job = viewModelScope.launch {
            val next = try {
                // El avance llega desde otro hilo: el flujo de estado se puede actualizar desde cualquiera.
                when (val result = creator.create(id, source) { p ->
                    _state.update { if (it is NewAnalysisState.Analyzing) NewAnalysisState.Analyzing(p.coerceIn(0f, 1f)) else it }
                }) {
                    is CreateResult.Saved -> NewAnalysisState.Done(result.id)
                    is CreateResult.Rejected -> NewAnalysisState.Failed(result.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NewAnalysisState.Failed(Rejection.UNREADABLE)
            }
            // Si mientras tanto se canceló, no se pisa el estado.
            _state.update { if (it is NewAnalysisState.Analyzing) next else it }
        }
    }

    /** Cancela el análisis en curso y vuelve a la guía. El repositorio borra lo que hubiera copiado. */
    fun cancel() {
        val id = exerciseId ?: return
        if (_state.value !is NewAnalysisState.Analyzing) return
        _state.value = NewAnalysisState.Guide(id)
        job?.cancel()
        job = null
    }
}
