package com.estudiosgym.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.InMemorySettingsStore
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.SessionSummary
import com.estudiosgym.app.data.training.SettingsStore
import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.data.training.WorkoutStore
import com.estudiosgym.app.data.training.toggleClockPause
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.HoldTimer
import com.estudiosgym.app.domain.training.PREP_SECONDS
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.RestTimer
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.WorkoutClock
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import com.estudiosgym.app.ui.launchSafely
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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

data class WorkoutState(
    val loaded: Boolean = false,
    val session: SessionDetail? = null,
    val profile: UserProfile? = null,
    /** La rutina de la que sale el entreno, si sigue existiendo. */
    val routine: RoutineDay? = null,
    val index: Int = 0,
) {
    val exercise: SessionExercise? get() = session?.exercises?.getOrNull(index)
}

data class RunningHold(val setId: Long, val target: Int, val timer: HoldTimer)

/**
 * Resultado de terminar; `summary` es null si no había ninguna serie hecha. El resumen se abre aparte
 * (`SummaryViewModel`) a partir de `summary.sessionId`. [weightsNotSaved]: se pidió guardar los pesos en la rutina y falló.
 */
data class Finished(
    val summary: SessionSummary?,
    val weightsNotSaved: Boolean = false,
)

class WorkoutViewModel(
    private val repository: WorkoutStore,
    private val vibrate: () -> Unit,
    /** Los ajustes se leen en el momento de usarlos: cambiarlos en mitad del entreno afecta solo a lo que viene después. */
    private val settings: SettingsStore = InMemorySettingsStore(),
    /** El tono de notificación del sistema (sin archivos nuevos); respeta el modo silencio como el resto de avisos. */
    private val playSound: () -> Unit = {},
) : ViewModel() {

    private val position = MutableStateFlow<Int?>(null)

    val state: StateFlow<WorkoutState> =
        combine(repository.activeSession, repository.profile, repository.routines, position) { session, profile, routines, chosen ->
            val exercises = session?.exercises.orEmpty()
            val index = chosen ?: exercises.indexOfFirst { e -> !e.skipped && e.sets.any { !it.done } }.coerceAtLeast(0)
            if (chosen == null && session != null) position.value = index
            val routine = session?.header?.routineId?.let { routines.find(it) }
            // Un entreno libre empieza sin ejercicios: el índice nunca se sale de la lista.
            WorkoutState(true, session, profile, routine, index.coerceIn(0, (exercises.size - 1).coerceAtLeast(0)))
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

    private val _error = MutableStateFlow<String?>(null)
    /** Un aviso cuando algo no se ha podido guardar; la pantalla lo enseña y lo borra con [clearError]. */
    val error: StateFlow<String?> = _error.asStateFlow()

    fun clearError() { _error.value = null }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launchSafely(onError = { _error.value = SAVE_FAILED_TEXT }) { writes.withLock { block() } }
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
        if (marking && !warmup && settings.current.autoStartRest) startRest(exercise.restSeconds)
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

    /** El cronómetro del entreno en curso; el tiempo se calcula con [elapsedMs]. */
    val clock: StateFlow<ActiveClock?> = repository.activeClock
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun elapsedMs(clock: ActiveClock, nowMs: Long): Long =
        WorkoutClock.elapsedMs(clock.startedAt, clock.pausedAt, clock.pausedMs, nowMs)

    /** Pausa el cronómetro si corre y lo reanuda si estaba en pausa. */
    fun togglePause() {
        write { repository.toggleClockPause() }
    }

    /** Añade un ejercicio del catálogo al final y salta a él. */
    fun addExercise(exerciseId: String) {
        val session = state.value.session ?: return
        val newIndex = session.exercises.size
        stopHold()
        write {
            repository.addExerciseToSession(session.header.id, exerciseId)
            position.value = newIndex
        }
    }

    /** Quita un ejercicio con sus series; la posición se queda en el siguiente (o en el último que quede). */
    fun removeExercise(exercise: SessionExercise) {
        stopHold()
        val size = state.value.session?.exercises?.size ?: return
        val keep = state.value.index.coerceAtMost(size - 2).coerceAtLeast(0)
        write {
            repository.removeExerciseFromSession(exercise.id)
            position.value = keep
        }
    }

    fun addSet(exerciseRowId: Long) = write { repository.addSet(exerciseRowId) }

    fun removeSet(setId: Long) {
        if (_hold.value?.setId == setId) stopHold()
        write { repository.removeSet(setId) }
    }

    fun setSkipped(exerciseRowId: Long, skipped: Boolean) = write { repository.setSkipped(exerciseRowId, skipped) }

    fun setEffort(exerciseRowId: Long, effort: Effort) = write { repository.setEffort(exerciseRowId, effort) }

    /** La nota del entreno en curso; el almacén la recorta y, vacía, la quita. */
    fun setSessionNote(note: String) {
        val id = state.value.session?.header?.id ?: return
        write { repository.setSessionNote(id, note) }
    }

    fun setExerciseNote(exerciseRowId: Long, note: String) = write { repository.setExerciseNote(exerciseRowId, note) }

    fun swap(exercise: SessionExercise, exerciseId: String) {
        stopHold()
        write {
            repository.swapExercise(exercise.id, exerciseId)
            // Con series ya hechas el nuevo queda detrás: se salta a él.
            if (exercise.sets.any { it.done }) position.value = (position.value ?: 0) + 1
        }
    }

    /** «Empezar descanso» a mano (con el descanso automático desactivado): usa el descanso del ejercicio. */
    fun startRestFor(exercise: SessionExercise) = startRest(exercise.restSeconds)

    private fun startRest(seconds: Int) {
        restJob?.cancel()
        if (seconds <= 0) {
            _rest.value = null
            return
        }
        _rest.value = RestTimer(Instant.now().plusSeconds(seconds.toLong()))
        restJob = viewModelScope.launch {
            delay(seconds * 1000L)
            // Los avisos que valgan cuando acaba, no cuando empezó.
            val now = settings.current
            if (now.restVibrate) vibrate()
            if (now.restSound) playSound()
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

    /** [saveWeights]: copiar los pesos de hoy a la rutina (la UI avisa antes si la dejaría con menos series). */
    fun finish(saveWeights: Boolean = false) {
        val id = state.value.session?.header?.id ?: return
        if (finishing) return
        finishing = true
        skipRest()
        stopHold()
        viewModelScope.launchSafely(onError = {
            // Si no se pudo guardar, el entreno sigue abierto y se puede volver a intentar.
            finishing = false
            _error.value = "No se ha podido terminar el entreno. Sigue abierto: inténtalo de nuevo."
        }) {
            // Detrás de cualquier escritura pendiente.
            // Primero se guarda: salir mientras se puntúa no puede dejar el entreno abierto.
            var weightsNotSaved = false
            // NonCancellable: pulsar «atrás» (que cancela este ámbito) no deja el guardado a medias.
            val summary = withContext(NonCancellable) { writes.withLock {
                repository.finishSession(id).also {
                    if (saveWeights && it != null) {
                        // El entreno ya está guardado: si la rutina no se puede actualizar se avisa, no se cierra la app.
                        try {
                            repository.saveWeightsToRoutine(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            weightsNotSaved = true
                        }
                    }
                }
            } }
            _finished.value = Finished(summary, weightsNotSaved)
        }
    }

    /** La sesión ha desaparecido sin haberla terminado aquí. */
    suspend fun gone(): Boolean = !finishing && repository.activeHeader.first() == null
}
