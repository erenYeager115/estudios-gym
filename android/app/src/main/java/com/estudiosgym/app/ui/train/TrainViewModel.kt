package com.estudiosgym.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.progress.Rank
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.ui.progress.progressState
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrainState(
    val loaded: Boolean = false,
    val routine: Routine? = null,
    val nextDay: Int = 0,
    val activeSessionId: Long? = null,
    val activeDayName: String? = null,
    val bodyWeightKg: Double? = null,
    val hasHistory: Boolean = false,
    /** El rango general estimado, o null si está sin clasificar. */
    val rank: Rank? = null,
)

class TrainViewModel(
    private val repository: TrainingRepository,
    standards: Standards,
    catalog: ExerciseCatalog,
) : ViewModel() {

    private val rank = repository.trainingLog
        .map { progressState(it, standards, catalog, LocalDate.now()).rating?.overall?.let(::rankFor) }
        .flowOn(Dispatchers.Default)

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

    fun start(dayIndex: Int, onStarted: () -> Unit) {
        viewModelScope.launch {
            repository.startSession(dayIndex)
            onStarted()
        }
    }

    fun discard(sessionId: Long) {
        viewModelScope.launch { repository.discardSession(sessionId) }
    }
}
