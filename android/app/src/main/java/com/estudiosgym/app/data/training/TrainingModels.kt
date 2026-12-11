package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Suggestion
import java.time.Instant

data class SessionHeader(
    val id: Long,
    val startedAt: Instant,
    val endedAt: Instant?,
    val dayIndex: Int,
    val dayName: String,
    val bodyWeightKg: Double?,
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
)

data class SessionDetail(val header: SessionHeader, val exercises: List<SessionExercise>)

data class SessionSummary(val minutes: Int, val sets: Int, val volumeKg: Double, val recordExerciseIds: List<String>)

data class BodyWeight(val id: Long, val at: Instant, val kg: Double)
