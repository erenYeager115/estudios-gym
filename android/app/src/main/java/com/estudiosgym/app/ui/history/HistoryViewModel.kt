package com.estudiosgym.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.HistoryEntry
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.TrainingRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.forLanguageTag("es-ES"))

/** «vie 11 dic 2026». */
fun dayText(instant: Instant): String = DAY.format(instant.atZone(ZoneId.systemDefault()))

class HistoryViewModel(repository: TrainingRepository) : ViewModel() {
    /** null mientras carga. */
    val entries: StateFlow<List<HistoryEntry>?> =
        repository.historyEntries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

data class SessionState(val loaded: Boolean = false, val session: SessionDetail? = null)

class SessionViewModel(id: Long, private val repository: TrainingRepository) : ViewModel() {

    val state: StateFlow<SessionState> = repository.sessionUpdates(id)
        .map { SessionState(true, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionState())

    private val writes = Mutex()

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    suspend fun increment(exerciseId: String): Double = repository.increment(exerciseId)

    fun save(setId: Long, weightKg: Double?, reps: Int, warmup: Boolean) =
        write { repository.updateSet(setId, weightKg, reps, warmup, done = true) }

    fun removeSet(setId: Long) = write { repository.removeSet(setId) }

    fun setSessionNote(id: Long, note: String) = write { repository.setSessionNote(id, note) }

    fun setExerciseNote(exerciseRowId: Long, note: String) = write { repository.setExerciseNote(exerciseRowId, note) }

    fun delete(id: Long) = write { repository.deleteSession(id) }
}
