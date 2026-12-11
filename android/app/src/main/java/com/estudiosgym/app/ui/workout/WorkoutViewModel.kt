package com.estudiosgym.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.SessionSummary
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.progress.RankUp
import com.estudiosgym.app.domain.progress.Rating
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.rankUps
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.HoldTimer
import com.estudiosgym.app.domain.training.PREP_SECONDS
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.RestTimer
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.ui.progress.progressState
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class WorkoutState(
    val loaded: Boolean = false,
    val session: SessionDetail? = null,
    val profile: UserProfile? = null,
    val index: Int = 0,
) {
    val exercise: SessionExercise? get() = session?.exercises?.getOrNull(index)
}

data class RunningHold(val setId: Long, val target: Int, val timer: HoldTimer)

/** Resultado de terminar; `summary` es null si no había ninguna serie hecha. */
data class Finished(val summary: SessionSummary?, val rankUps: List<RankUp> = emptyList())

class WorkoutViewModel(
    private val repository: TrainingRepository,
    private val standards: Standards,
    private val catalog: ExerciseCatalog,
    private val vibrate: () -> Unit,
) : ViewModel() {

    private val position = MutableStateFlow<Int?>(null)

    val state: StateFlow<WorkoutState> =
        combine(repository.activeSession, repository.profile, position) { session, profile, chosen ->
            val exercises = session?.exercises.orEmpty()
            val index = chosen ?: exercises.indexOfFirst { e -> !e.skipped && e.sets.any { !it.done } }.coerceAtLeast(0)
            if (chosen == null && session != null) position.value = index
            WorkoutState(true, session, profile, index.coerceIn(0, (exercises.size - 1).coerceAtLeast(0)))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkoutState())

    private val _rest = MutableStateFlow<RestTimer?>(null)
    val rest: StateFlow<RestTimer?> = _rest.asStateFlow()
    private var restJob: Job? = null

    private val _hold = MutableStateFlow<RunningHold?>(null)
    val hold: StateFlow<RunningHold?> = _hold.asStateFlow()
    private var holdJob: Job? = null

    private val _finished = MutableStateFlow<Finished?>(null)
    val finished: StateFlow<Finished?> = _finished.asStateFlow()
    private var finishing = false

    // Las escrituras van en el orden en que se hacen: cada tecla guarda.
    private val writes = Mutex()

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    fun goTo(index: Int) {
        stopHold()
        position.value = index
    }

    suspend fun lastPerformance(exerciseId: String): Performance? = repository.performances(exerciseId, 1).firstOrNull()

    suspend fun increment(exerciseId: String): Double = repository.increment(exerciseId)

    /** Guarda una serie. Al marcarla por primera vez empieza el descanso. */
    fun save(exercise: SessionExercise, set: SessionSet, weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean) {
        val marking = done && !set.done
        if (marking && !warmup) startRest(exercise.restSeconds)
        write {
            repository.updateSet(set.id, weightKg, reps, warmup, done)
            // La primera vez no hay sugerencia: el peso usado se copia a las series que quedan.
            if (marking && !warmup) {
                exercise.sets.dropWhile { it.id != set.id }.drop(1)
                    .filter { !it.done && it.weightKg == null }
                    .forEach { repository.updateSet(it.id, weightKg, it.reps, it.warmup, false) }
            }
        }
    }

    fun addSet(exerciseRowId: Long) = write { repository.addSet(exerciseRowId) }

    fun removeSet(setId: Long) {
        if (_hold.value?.setId == setId) stopHold()
        write { repository.removeSet(setId) }
    }

    fun setSkipped(exerciseRowId: Long, skipped: Boolean) = write { repository.setSkipped(exerciseRowId, skipped) }

    fun setEffort(exerciseRowId: Long, effort: Effort) = write { repository.setEffort(exerciseRowId, effort) }

    fun swap(exercise: SessionExercise, exerciseId: String) {
        stopHold()
        write {
            repository.swapExercise(exercise.id, exerciseId)
            // Con series ya hechas el nuevo queda detrás: se salta a él.
            if (exercise.sets.any { it.done }) position.value = (position.value ?: 0) + 1
        }
    }

    private fun startRest(seconds: Int) {
        restJob?.cancel()
        if (seconds <= 0) {
            _rest.value = null
            return
        }
        _rest.value = RestTimer(Instant.now().plusSeconds(seconds.toLong()))
        restJob = viewModelScope.launch {
            delay(seconds * 1000L)
            vibrate()
            _rest.value = null
        }
    }

    fun skipRest() {
        restJob?.cancel()
        _rest.value = null
    }

    fun startHold(setId: Long, target: Int) {
        skipRest()
        holdJob?.cancel()
        _hold.value = RunningHold(setId, target, HoldTimer(Instant.now()))
        holdJob = viewModelScope.launch {
            delay(PREP_SECONDS * 1000)
            vibrate()
            if (target > 0) {
                delay(target * 1000L)
                vibrate()
            }
        }
    }

    /** Para el cronómetro y devuelve los segundos aguantados (0 si aún no había empezado). */
    fun stopHold(): Int {
        val running = _hold.value ?: return 0
        holdJob?.cancel()
        _hold.value = null
        return running.timer.heldSeconds(Instant.now()).toInt()
    }

    fun finish() {
        val id = state.value.session?.header?.id ?: return
        if (finishing) return
        finishing = true
        skipRest()
        stopHold()
        viewModelScope.launch {
            // Detrás de cualquier escritura pendiente.
            writes.withLock {
                val before = rating()
                val summary = repository.finishSession(id)
                // El resumen sale ya; las subidas de rango se añaden cuando estén calculadas.
                _finished.value = Finished(summary)
                if (summary == null || before == null) return@withLock
                val after = rating() ?: return@withLock
                _finished.value = Finished(summary, rankUps(before, after))
            }
        }
    }

    /** La puntuación de lo ya guardado. Si algo falla no se avisa de nada: el entreno es lo primero. */
    private suspend fun rating(): Rating? = try {
        val log = repository.trainingLog.first()
        withContext(Dispatchers.Default) { progressState(log, standards, catalog, LocalDate.now()).rating }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** La sesión ha desaparecido sin haberla terminado aquí. */
    suspend fun gone(): Boolean = !finishing && repository.activeHeader.first() == null
}
