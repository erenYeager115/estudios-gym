package com.estudiosgym.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.WorkoutStore
import com.estudiosgym.app.domain.progress.RankUp
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.WorkoutComparison
import com.estudiosgym.app.domain.training.WorkoutStats
import com.estudiosgym.app.domain.training.compareWithPrevious
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.tableSex
import com.estudiosgym.app.domain.training.upToSessionDay
import com.estudiosgym.app.domain.training.workoutStats
import com.estudiosgym.app.ui.progress.sessionRankUps
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Todo lo que enseña el resumen de un entreno ya guardado. */
data class SummaryContent(
    val sessionId: Long,
    /** El nombre que tenía la rutina al hacerlo; «Entreno libre» si no salió de ninguna. */
    val title: String,
    val startedAt: Instant,
    val stats: WorkoutStats,
    /** Contra la última vez de esa rutina; null en un entreno libre, sin entreno anterior o con la rutina borrada. */
    val comparison: WorkoutComparison?,
    val rankUps: List<RankUp>,
    /** Qué figura del cuerpo enseñar: la de la tabla del perfil o, sin ella, la masculina como en Progreso. */
    val figureSex: Sex,
    /** Se abre justo al terminar el entreno (no desde el historial). */
    val fresh: Boolean,
    /** La nota del entreno, si la hay. */
    val sessionNote: String? = null,
    /** Las notas de los ejercicios, en el orden del entreno. */
    val exerciseNotes: List<ExerciseNote> = emptyList(),
)

/** La nota que el usuario escribió sobre un ejercicio de este entreno. */
data class ExerciseNote(val exerciseId: String, val note: String)

sealed interface SummaryState {
    data object Loading : SummaryState
    /** No existe (borrado) o no se ha podido leer. */
    data object NotFound : SummaryState
    data class Ready(val content: SummaryContent) : SummaryState
}

/**
 * El resumen de un entreno guardado: se calcula una vez con [workoutStats] a partir de las series guardadas
 * (el tonelaje cuenta el peso corporal como Progreso). [fresh]: recién terminado, con subidas de rango.
 */
class SummaryViewModel(
    private val sessionId: Long,
    private val store: WorkoutStore,
    private val standards: Standards,
    private val catalog: ExerciseCatalog,
    private val fresh: Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _state = MutableStateFlow<SummaryState>(SummaryState.Loading)
    val state: StateFlow<SummaryState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = try {
                load()?.let { SummaryState.Ready(it) } ?: SummaryState.NotFound
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SummaryState.NotFound
            }
        }
    }

    private suspend fun load(): SummaryContent? {
        val session = store.session(sessionId) ?: return null
        val log = store.trainingLog.first()
        val header = session.header
        // Un entreno antiguo se mide con lo que había hasta su día: las marcas no dependen de lo hecho después.
        val atTheTime = log.upToSessionDay(sessionId)
        val previous = previousOf(session)
        val figureSex = store.profile.first()?.tableSex() ?: Sex.MALE
        return withContext(dispatcher) {
            val stats = workoutStats(session, atTheTime, catalog, now())
            val comparison = previous?.let { compareWithPrevious(stats, workoutStats(it, log, catalog, now())) }
            val rankUps = if (fresh) rankUpsOf(log) else emptyList()
            SummaryContent(
                sessionId, summaryTitle(header.dayName), header.startedAt, stats, comparison, rankUps, figureSex, fresh,
                sessionNote = header.note,
                exerciseNotes = session.exercises.mapNotNull { e -> e.note?.let { ExerciseNote(e.exerciseId, it) } },
            )
        }
    }

    /** El entreno anterior de esa rutina, si la rutina sigue existiendo; en un entreno libre no hay. */
    private suspend fun previousOf(session: SessionDetail): SessionDetail? {
        val routineId = session.header.routineId ?: return null
        if (store.routines.first().find(routineId) == null) return null
        val id = store.previousSessionOf(routineId, session.header.startedAt.toEpochMilli()) ?: return null
        return store.session(id)
    }

    /** Las subidas de rango del entreno; si algo falla no se avisa de nada. */
    private fun rankUpsOf(log: TrainingLog): List<RankUp> = try {
        sessionRankUps(log, sessionId, standards, catalog, LocalDate.now())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
}
