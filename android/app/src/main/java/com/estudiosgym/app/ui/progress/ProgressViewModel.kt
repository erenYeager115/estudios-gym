package com.estudiosgym.app.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.progress.RankUp
import com.estudiosgym.app.domain.progress.Rating
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.rankUps
import com.estudiosgym.app.domain.progress.rate
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.tableSex
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lo que enseña Progreso. [rating] es null mientras no se sepa con qué tabla comparar. */
data class ProgressState(
    val loaded: Boolean = false,
    val log: TrainingLog? = null,
    val today: LocalDate = LocalDate.now(),
    val rating: Rating? = null,
) {
    val profile: UserProfile? get() = log?.profile
    val needsProfile: Boolean get() = loaded && profile == null
    val needsTableChoice: Boolean get() = profile.let { it != null && it.tableSex() == null }
}

fun progressState(log: TrainingLog, standards: Standards, catalog: ExerciseCatalog, today: LocalDate): ProgressState {
    val profile = log.profile
    // Sin saber la tabla no se puntúa: nunca se supone una.
    val rating = profile?.tableSex()?.let { rate(log.exercises, standards, it, profile.age, today, catalog) }
    return ProgressState(true, log, today, rating)
}

/**
 * Lo que se ha subido de rango con el entreno [sessionId], ya guardado en [log]: se compara la
 * puntuación con él y sin él.
 */
fun sessionRankUps(
    log: TrainingLog,
    sessionId: Long,
    standards: Standards,
    catalog: ExerciseCatalog,
    today: LocalDate,
): List<RankUp> {
    val after = progressState(log, standards, catalog, today).rating ?: return emptyList()
    val previous = log.copy(exercises = log.exercises.filter { it.sessionId != sessionId })
    val before = progressState(previous, standards, catalog, today).rating ?: return emptyList()
    return rankUps(before, after)
}

class ProgressViewModel(
    private val repository: TrainingRepository,
    standards: Standards,
    catalog: ExerciseCatalog,
) : ViewModel() {

    /** El historial solo se lee mientras la pantalla está a la vista. */
    val state: StateFlow<ProgressState> = repository.trainingLog
        .map { progressState(it, standards, catalog, LocalDate.now()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressState())

    fun compareAs(sex: Sex) {
        viewModelScope.launch { repository.setCompareAs(sex) }
    }
}
