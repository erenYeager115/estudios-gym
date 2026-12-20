package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.SetLog
import java.time.Instant
import java.time.LocalDate

/** Las series de un ejercicio en un entreno, con el peso corporal de ese día. */
data class LoggedExercise(
    val sessionId: Long,
    val date: LocalDate,
    val exerciseId: String,
    val measure: Measure,
    val bodyWeightKg: Double,
    val sets: List<SetLog>,
    /** El peso corporal apuntado en el propio entreno (sin respaldos); null si no se apuntó. */
    val sessionBodyKg: Double? = null,
    /** Cuándo empezó el entreno; con él el tonelaje elige el peso corporal igual que el resumen. */
    val startedAt: Instant? = null,
)
