package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.Suggestion
import com.estudiosgym.app.domain.training.UserProfile
import java.time.Instant

data class SessionHeader(
    val id: Long,
    val startedAt: Instant,
    val endedAt: Instant?,
    val dayIndex: Int,
    val dayName: String,
    val bodyWeightKg: Double?,
    /** Null en un entreno libre. */
    val routineId: Long? = null,
    val pausedAt: Long? = null,
    val pausedMs: Long = 0,
    /** La nota del usuario sobre el entreno; null si no hay. */
    val note: String? = null,
)

data class HistoryEntry(val header: SessionHeader, val sets: Int)

data class SessionSet(val id: Long, val weightKg: Double?, val reps: Int, val warmup: Boolean, val done: Boolean)

data class SessionExercise(
    val id: Long,
    val exerciseId: String,
    val measure: Measure,
    val repMin: Int,
    val repMax: Int,
    val plannedSets: Int,
    val restSeconds: Int,
    val effort: Effort?,
    val skipped: Boolean,
    /** Solo en el entreno en curso. */
    val suggestion: Suggestion?,
    val sets: List<SessionSet>,
    /** Solo en el entreno en curso: el mayor peso (la menor ayuda) de entrenos anteriores y el escalón de peso. */
    val previousBestKg: Double? = null,
    val increment: Double = 0.0,
    /** La nota del usuario sobre este ejercicio en este entreno; null si no hay. */
    val note: String? = null,
    /** Solo en el entreno en curso: las zonas por las que la rutina lo trae en versión suave. */
    val adaptedFor: Set<PainZone> = emptySet(),
)

data class SessionDetail(val header: SessionHeader, val exercises: List<SessionExercise>)

/** [sessionId] es el entreno ya guardado: el resumen completo se calcula a partir de él. */
data class SessionSummary(
    val minutes: Int,
    val sets: Int,
    val volumeKg: Double,
    val recordExerciseIds: List<String>,
    val sessionId: Long = 0,
)

/** Lo que necesita el cronómetro flotante: todo se calcula con [com.estudiosgym.app.domain.training.WorkoutClock]. */
data class ActiveClock(val sessionId: Long, val startedAt: Long, val pausedAt: Long?, val pausedMs: Long, val title: String)

/** Un entreno que lleva abierto más del umbral: hay que preguntar al usuario, nunca cerrarlo sin más. */
data class StaleSession(
    val sessionId: Long,
    val title: String,
    val startedAt: Long,
    /** Hora de la última serie marcada; null si no marcó ninguna. */
    val lastSetAt: Long?,
    val openMs: Long,
    /** Tiempo desde el inicio o la última serie marcada, lo que sea más reciente. */
    val idleMs: Long = openMs,
)

data class BodyWeight(val id: Long, val at: Instant, val kg: Double)

/**
 * Lo que necesita la pantalla de progreso. [exercises] va del entreno más antiguo al más reciente
 * y [bodyWeights], como en el resto de la app, del más reciente al más antiguo.
 */
data class TrainingLog(val exercises: List<LoggedExercise>, val bodyWeights: List<BodyWeight>, val profile: UserProfile?)
