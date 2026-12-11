package com.estudiosgym.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.training.Routine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrainState(
    val loaded: Boolean = false,
    val routine: Routine? = null,
    val nextDay: Int = 0,
    val activeSessionId: Long? = null,
    val activeDayName: String? = null,
    val bodyWeightKg: Double? = null,
)

class TrainViewModel(private val repository: TrainingRepository) : ViewModel() {

    val state: StateFlow<TrainState> = combine(
        repository.routine, repository.history, repository.activeSession, repository.bodyWeights,
    ) { routine, _, active, weights ->
        TrainState(
            loaded = true,
            routine = routine,
            nextDay = repository.nextDayIndex(),
            activeSessionId = active?.header?.id,
            activeDayName = active?.header?.dayName,
            bodyWeightKg = weights.firstOrNull()?.kg,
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
