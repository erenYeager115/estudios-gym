package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Lo que necesita la pantalla del entreno (y el aviso de entrenos olvidados) del repositorio; permite probarlas sin Room. */
interface WorkoutStore {
    val activeSession: Flow<SessionDetail?>
    val activeHeader: Flow<SessionHeader?>
    val activeClock: Flow<ActiveClock?>
    val profile: Flow<UserProfile?>
    val routines: Flow<Routine>
    val trainingLog: Flow<TrainingLog>

    suspend fun performances(exerciseId: String, limit: Int = -1): List<Performance>
    suspend fun increment(exerciseId: String): Double

    /** Un entreno ya guardado (para el resumen). */
    suspend fun session(id: Long): SessionDetail?

    /** El entreno terminado anterior de la misma rutina (por id, no por nombre), o null si no lo hay. */
    suspend fun previousSessionOf(routineId: Long, before: Long): Long?

    suspend fun updateSet(setId: Long, weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean)
    suspend fun addSet(sessionExerciseId: Long)
    suspend fun removeSet(setId: Long)
    suspend fun setSkipped(sessionExerciseId: Long, skipped: Boolean)
    suspend fun setEffort(sessionExerciseId: Long, effort: Effort)
    suspend fun swapExercise(sessionExerciseId: Long, exerciseId: String)

    /** Guarda la nota del entreno (recortada; vacía la quita). */
    suspend fun setSessionNote(sessionId: Long, note: String?)

    /** Guarda la nota de un ejercicio del entreno (recortada; vacía la quita). */
    suspend fun setExerciseNote(sessionExerciseId: Long, note: String?)
    suspend fun addExerciseToSession(sessionId: Long, exerciseId: String): Long
    suspend fun removeExerciseFromSession(sessionExerciseId: Long)

    suspend fun pause(sessionId: Long)
    suspend fun resume(sessionId: Long)

    suspend fun finishSession(id: Long): SessionSummary?
    suspend fun saveWeightsToRoutine(sessionId: Long): Boolean
    suspend fun discardSession(id: Long)

    /** El entreno olvidado, si lo hay (escribe: cierra los abiertos más viejos). */
    suspend fun staleSession(now: Long, thresholdMs: Long = STALE_SESSION_MS): StaleSession?
    suspend fun closeAtLastSet(sessionId: Long): SessionSummary?
}

/**
 * Pausa el cronómetro del entreno en curso si corre y lo reanuda si estaba en pausa. Lo usan la cabecera del
 * entreno, el botón flotante, la notificación y la burbuja: una sola regla. No hace nada sin entreno en curso.
 */
suspend fun WorkoutStore.toggleClockPause() {
    val current = activeClock.first() ?: return
    if (current.pausedAt == null) pause(current.sessionId) else resume(current.sessionId)
}
