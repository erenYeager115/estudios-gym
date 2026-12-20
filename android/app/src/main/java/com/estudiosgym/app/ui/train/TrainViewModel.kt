package com.estudiosgym.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.RoutineStore
import com.estudiosgym.app.domain.progress.Rank
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.ui.progress.ProgressState
import com.estudiosgym.app.ui.routine.createEmptyRoutine
import com.estudiosgym.app.ui.progress.progressState
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import com.estudiosgym.app.ui.launchSafely

/** Lo que enseña la tarjeta de rango; [rank] es null si no hay rango estimado. */
data class CardRank(val title: String = "Tu rango", val rank: Rank? = null)

private val NO_RANK = CardRank("Tu rango: sin clasificar")

/** Si el cálculo falla no se dice «sin clasificar» (sería un dato falso): se dice que no se pudo. */
private val FAILED_RANK = CardRank("Tu rango: no se pudo calcular")

/** Si falta algo para estimar el rango, la tarjeta dice el qué. */
fun cardRank(state: ProgressState): CardRank {
    val rank = state.rating?.overall?.let(::rankFor)
    return when {
        state.needsProfile -> CardRank("Tu rango: contesta el cuestionario")
        state.needsTableChoice -> CardRank("Tu rango: elige con qué tabla compararte")
        rank == null -> NO_RANK
        else -> CardRank("Tu rango: ${rank.label}", rank)
    }
}

/** La tarjeta para cada historial. Un fallo la deja sin rango: nunca llega a la pantalla de inicio. */
fun cardRanks(log: Flow<TrainingLog>, compute: (TrainingLog) -> ProgressState): Flow<CardRank> = log
    .map {
        try {
            cardRank(compute(it))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FAILED_RANK
        }
    }
    // Lo que falle al leer el historial.
    .catch { if (it is Exception && it !is CancellationException) emit(FAILED_RANK) else throw it }

data class TrainState(
    val loaded: Boolean = false,
    val routines: List<RoutineDay> = emptyList(),
    val hasProfile: Boolean = false,
    val activeSessionId: Long? = null,
    val activeDayName: String? = null,
    val bodyWeightKg: Double? = null,
    val hasHistory: Boolean = false,
    val rank: CardRank = CardRank(),
) {
    /** Las rutinas con las que se puede empezar un entreno (las vacías no). */
    val startable: List<RoutineDay> get() = routines.filter { it.exercises.isNotEmpty() }
}

class TrainViewModel(
    private val store: RoutineStore,
    standards: Standards,
    catalog: ExerciseCatalog,
) : ViewModel() {

    // Con valor inicial para que la pantalla no espere a que se calcule el rango.
    private val rank = cardRanks(store.trainingLog) { progressState(it, standards, catalog, LocalDate.now()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardRank())

    val state: StateFlow<TrainState> = combine(
        store.routines, store.profile, store.history, store.activeHeader, store.bodyWeights,
    ) { routines, profile, history, active, weights ->
        TrainState(
            loaded = true,
            routines = routines.days,
            hasProfile = profile != null,
            activeSessionId = active?.id,
            activeDayName = active?.dayName,
            bodyWeightKg = weights.firstOrNull()?.kg,
            hasHistory = history.isNotEmpty(),
        )
    }.combine(rank) { state, rank -> state.copy(rank = rank) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrainState())

    private val _message = MutableStateFlow<String?>(null)
    /** Un aviso para el snackbar (p. ej. la rutina elegida ya no tiene ejercicios). */
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() { _message.value = null }

    private fun failed(e: Exception) { _message.value = SAVE_FAILED_TEXT }

    fun start(routineId: Long, onStarted: () -> Unit) {
        viewModelScope.launchSafely(::failed) {
            try {
                store.startSession(routineId)
            } catch (e: IllegalArgumentException) {
                _message.value = "No se pudo empezar: la rutina no tiene ejercicios."
                return@launchSafely
            }
            onStarted()
        }
    }

    /** Entreno libre: sin rutina; los ejercicios se añaden sobre la marcha. */
    fun startFree(onStarted: () -> Unit) {
        viewModelScope.launchSafely(::failed) {
            store.startFreeSession()
            onStarted()
        }
    }

    /** Crea una rutina vacía; false si el nombre no vale. */
    fun create(name: String, onCreated: (Long) -> Unit): Boolean = viewModelScope.createEmptyRoutine(store, name, { _message.value = SAVE_FAILED_TEXT }, onCreated)

    fun discard(sessionId: Long) {
        viewModelScope.launchSafely(::failed) { store.discardSession(sessionId) }
    }
}
