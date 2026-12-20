package com.estudiosgym.app.ui.routine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.RoutineStore
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.HOLD_RANGE
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.PlannedSet
import com.estudiosgym.app.domain.training.REPS_RANGE
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.VolumeDirection
import com.estudiosgym.app.domain.training.VolumeResult
import com.estudiosgym.app.domain.training.addPlannedSet
import com.estudiosgym.app.domain.training.addRoutine
import com.estudiosgym.app.domain.training.adjustVolume
import com.estudiosgym.app.domain.training.deleteRoutine
import com.estudiosgym.app.domain.training.duplicateRoutine
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.nextId
import com.estudiosgym.app.domain.training.parseReps
import com.estudiosgym.app.domain.training.parseSeconds
import com.estudiosgym.app.domain.training.parseWeight
import com.estudiosgym.app.domain.training.plannedSets
import com.estudiosgym.app.domain.training.removePlannedSet
import com.estudiosgym.app.domain.training.renameRoutine
import com.estudiosgym.app.domain.training.setPlanned
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import com.estudiosgym.app.ui.launchSafely
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/** Longitud máxima del nombre de una rutina. */
const val MAX_NAME = 40

private const val COPY_SUFFIX = " (copia)"
private const val MAX_LISTED_CHANGES = 4

data class RoutineState(
    val loaded: Boolean = false,
    val routine: Routine = Routine(emptyList()),
    val profile: UserProfile? = null,
    val training: Boolean = false,
) {
    val goal: Goal get() = profile?.goal ?: Goal.MUSCLE
}

/** Un mensaje para el snackbar; con [canUndo] se ofrece «Deshacer». */
data class Notice(val text: String, val canUndo: Boolean = false)

/** Lo necesario para deshacer un cambio de volumen: solo vale mientras la rutina siga como la dejó el cambio. */
private data class VolumeUndo(val routineId: Long, val before: RoutineDay, val after: RoutineDay)

/** Limpia un nombre de rutina: sin espacios sobrantes; null si queda vacío o es demasiado largo. */
fun cleanRoutineName(name: String): String? = name.trim().takeIf { it.isNotEmpty() && it.length <= MAX_NAME }

/** Crea una rutina vacía con ese nombre; false si no vale. Compartido por la lista y la ficha. */
fun CoroutineScope.createEmptyRoutine(
    store: RoutineStore,
    name: String,
    onError: (Exception) -> Unit = {},
    onCreated: (Long) -> Unit,
): Boolean {
    val clean = cleanRoutineName(name) ?: return false
    launchSafely(onError) {
        var id = 0L
        store.editRoutine { routine -> routine.addRoutine(clean).also { id = it.nextId() - 1 } }
        onCreated(id)
    }
    return true
}

private fun Routine.replaceDay(id: Long, day: RoutineDay): Routine =
    copy(days = days.map { if (it.id == id) day.copy(id = id) else it })

class RoutineViewModel(private val store: RoutineStore, private val catalog: ExerciseCatalog) : ViewModel() {

    // Eagerly: las validaciones de lo que se escribe necesitan la rutina actual sin esperar a la pantalla.
    val state: StateFlow<RoutineState> =
        combine(store.routines, store.profile, store.activeHeader) { routine, profile, active ->
            RoutineState(true, routine, profile, active != null)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, RoutineState())

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    private var volumeUndo: VolumeUndo? = null

    fun clearNotice() { _notice.value = null }

    private fun failed(e: Exception) { _notice.value = Notice(SAVE_FAILED_TEXT) }

    fun edit(change: (Routine) -> Routine) {
        viewModelScope.launchSafely(::failed) { store.editRoutine(change) }
    }

    /** Crea una rutina vacía. false si el nombre no vale. [onCreated] recibe su id cuando ya está guardada. */
    fun create(name: String, onCreated: (Long) -> Unit): Boolean = viewModelScope.createEmptyRoutine(store, name, { _notice.value = Notice(SAVE_FAILED_TEXT) }, onCreated)

    fun rename(id: Long, name: String): Boolean {
        val clean = cleanRoutineName(name) ?: return false
        edit { it.renameRoutine(id, clean) }
        return true
    }

    /** El historial conserva el nombre con el que se hizo cada entreno. */
    fun delete(id: Long) = edit { it.deleteRoutine(id) }

    fun duplicate(id: Long, onDone: (Long) -> Unit = {}) {
        viewModelScope.launchSafely(::failed) {
            var copyId = 0L
            store.editRoutine { routine ->
                val original = routine.find(id) ?: return@editRoutine routine
                val copyName = original.name.take(MAX_NAME - COPY_SUFFIX.length) + COPY_SUFFIX
                routine.duplicateRoutine(id, copyName).also { copyId = it.nextId() - 1 }
            }
            if (copyId != 0L) onDone(copyId)
        }
    }

    /** Más o menos volumen: reparte según el perfil y dice qué ha cambiado; se puede deshacer. */
    fun adjustVolume(id: Long, direction: VolumeDirection) {
        viewModelScope.launchSafely(::failed) {
            val profile = store.profile.first()
            var before: RoutineDay? = null
            var result: VolumeResult? = null
            store.editRoutine { routine ->
                val day = routine.find(id) ?: return@editRoutine routine
                before = day
                val outcome = adjustVolume(day, direction, profile, catalog)
                result = outcome
                if (outcome is VolumeResult.Changed) routine.replaceDay(id, outcome.routine) else routine
            }
            when (val outcome = result) {
                is VolumeResult.Changed -> {
                    volumeUndo = VolumeUndo(id, before!!, outcome.routine)
                    _notice.value = Notice(changesText(outcome), canUndo = true)
                }
                VolumeResult.AtLimit -> {
                    volumeUndo = null
                    _notice.value = Notice(
                        if (direction == VolumeDirection.UP) "Esta rutina ya está en el máximo razonable de series."
                        else "Esta rutina ya está en el mínimo: todos los ejercicios tienen una serie.",
                    )
                }
                null -> Unit
            }
        }
    }

    /** Vuelve a como estaba antes del último cambio de volumen, si la rutina no ha cambiado desde entonces. */
    fun undoVolume() {
        val undo = volumeUndo ?: return
        volumeUndo = null
        viewModelScope.launchSafely(::failed) {
            var restored = false
            store.editRoutine { routine ->
                if (routine.find(undo.routineId) == undo.after) {
                    restored = true
                    routine.replaceDay(undo.routineId, undo.before)
                } else routine
            }
            _notice.value =
                if (restored) null else Notice("No se puede deshacer: la rutina ha cambiado desde entonces.")
        }
    }

    private fun changesText(result: VolumeResult.Changed): String {
        val parts = result.changes.take(MAX_LISTED_CHANGES).mapIndexed { i, change ->
            val sign = if (change.deltaSets > 0) "+" else "−"
            val count = abs(change.deltaSets)
            val noun = if (i == 0) (if (count == 1) " serie en " else " series en ") else " en "
            "$sign$count$noun${catalog.name(change.exerciseId)}"
        }
        val rest = result.changes.size - MAX_LISTED_CHANGES
        return parts.joinToString(", ") + if (rest > 0) " y $rest más" else ""
    }

    // ── Series previstas: repeticiones (o segundos) y peso, validados como en el resto de la app ──

    private fun measureAt(routineId: Long, position: Int): Measure? =
        state.value.routine.find(routineId)?.exercises?.getOrNull(position)?.let { catalog.find(it.exerciseId)?.measure }

    /** Fija las repeticiones (o segundos) de una serie. false si el texto no vale (no se guarda nada). */
    fun setReps(routineId: Long, position: Int, setIndex: Int, text: String): Boolean {
        val timed = measureAt(routineId, position) == Measure.SECONDS
        val value = (if (timed) parseSeconds(text) else parseReps(text)) ?: return false
        if (value !in (if (timed) HOLD_RANGE else REPS_RANGE)) return false
        changeSet(routineId, position, setIndex) { it.copy(reps = value) }
        return true
    }

    /** Fija el peso previsto de una serie; vacío = sin peso previsto. false si el texto no vale. */
    fun setWeight(routineId: Long, position: Int, setIndex: Int, text: String): Boolean {
        val weight = if (text.isBlank()) null else parseWeight(text) ?: return false
        changeSet(routineId, position, setIndex) { it.copy(weightKg = weight) }
        return true
    }

    private fun changeSet(routineId: Long, position: Int, setIndex: Int, change: (PlannedSet) -> PlannedSet) =
        edit { routine ->
            val entry = routine.find(routineId)?.exercises?.getOrNull(position) ?: return@edit routine
            val sets = entry.plannedSets()
            if (setIndex !in sets.indices) return@edit routine
            routine.setPlanned(routineId, position, sets.mapIndexed { i, set -> if (i == setIndex) change(set) else set })
        }

    fun addSet(routineId: Long, position: Int) = edit { it.addPlannedSet(routineId, position) }

    fun removeSet(routineId: Long, position: Int, setIndex: Int) = edit { it.removePlannedSet(routineId, position, setIndex) }

    fun start(routineId: Long, onStarted: () -> Unit) {
        viewModelScope.launchSafely(::failed) {
            try {
                store.startSession(routineId)
            } catch (e: IllegalArgumentException) {
                _notice.value = Notice("Esta rutina no tiene ejercicios todavía.")
                return@launchSafely
            }
            onStarted()
        }
    }
}
