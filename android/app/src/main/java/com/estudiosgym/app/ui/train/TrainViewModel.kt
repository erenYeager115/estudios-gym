package com.estudiosgym.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.progress.Rank
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.ui.progress.ProgressState
import com.estudiosgym.app.ui.progress.progressState
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lo que enseña la tarjeta de rango; [rank] es null si no hay rango estimado. */
data class CardRank(val title: String = "Tu rango", val rank: Rank? = null)

private val NO_RANK = CardRank("Tu rango: sin clasificar")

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
            NO_RANK
        }
    }
    // Lo que falle al leer el historial.
    .catch { if (it is Exception && it !is CancellationException) emit(NO_RANK) else throw it }

data class TrainState(
    val loaded: Boolean = false,
    val routine: Routine? = null,
    val nextDay: Int = 0,
    val activeSessionId: Long? = null,
    val activeDayName: String? = null,
    val bodyWeightKg: Double? = null,
    val hasHistory: Boolean = false,
    val rank: CardRank = CardRank(),
)

class TrainViewModel(
    private val repository: TrainingRepository,
    standards: Standards,
    catalog: ExerciseCatalog,
) : ViewModel() {

    // Con valor inicial para que la pantalla no espere a que se calcule el rango.
    private val rank = cardRanks(repository.trainingLog) { progressState(it, standards, catalog, LocalDate.now()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardRank())

    val state: StateFlow<TrainState> = combine(
        repository.routine, repository.history, repository.activeHeader, repository.bodyWeights, rank,
    ) { routine, history, active, weights, rank ->
        TrainState(
            loaded = true,
            routine = routine,
            nextDay = repository.nextDayIndex(),
            activeSessionId = active?.id,
            activeDayName = active?.dayName,
            bodyWeightKg = weights.firstOrNull()?.kg,
            hasHistory = history.isNotEmpty(),
            rank = rank,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrainState())

    fun start(routineId: Long, onStarted: () -> Unit) {
        viewModelScope.launch {
            repository.startSession(routineId)
            onStarted()
        }
    }

    fun discard(sessionId: Long) {
        viewModelScope.launch { repository.discardSession(sessionId) }
    }
}
