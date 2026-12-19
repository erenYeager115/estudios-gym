package com.estudiosgym.app.ui.routine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.UserProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RoutineState(
    val routine: Routine? = null,
    val profile: UserProfile? = null,
    val training: Boolean = false,
) {
    val goal: Goal get() = profile?.goal ?: Goal.MUSCLE
}

class RoutineViewModel(private val repository: TrainingRepository) : ViewModel() {

    val state: StateFlow<RoutineState> =
        combine(repository.routine, repository.profile, repository.activeHeader) { routine, profile, active ->
            RoutineState(routine, profile, active != null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RoutineState())

    fun edit(change: (Routine) -> Routine) {
        viewModelScope.launch { repository.editRoutine(change) }
    }

    fun start(routineId: Long, onStarted: () -> Unit) {
        viewModelScope.launch {
            repository.startSession(routineId)
            onStarted()
        }
    }
}
