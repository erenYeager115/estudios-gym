package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Lo que necesitan las pantallas de rutinas del repositorio. Existe para poder probar los ViewModels
 * sin base de datos; `TrainingRepository` es la implementación real.
 */
interface RoutineStore {
    /** Las rutinas del usuario; sin ninguna, una lista vacía. */
    val routines: Flow<Routine>
    val profile: Flow<UserProfile?>
    val activeHeader: Flow<SessionHeader?>
    val history: Flow<List<SessionHeader>>
    val bodyWeights: Flow<List<BodyWeight>>
    val trainingLog: Flow<TrainingLog>

    /** Cambia las rutinas en una sola operación (parte de una lista vacía si aún no había ninguna). */
    suspend fun editRoutine(change: (Routine) -> Routine)

    suspend fun startSession(routineId: Long): Long
    suspend fun startFreeSession(): Long
    suspend fun discardSession(id: Long)
}

/** Lo que necesita el cuestionario del repositorio. */
interface QuestionnaireStore {
    val profile: Flow<UserProfile?>
    val bodyWeights: Flow<List<BodyWeight>>

    /** Guarda las respuestas (y el peso corporal si cambió) sin tocar las rutinas. */
    suspend fun saveProfileOnly(profile: UserProfile)

    /** Guarda las respuestas y AÑADE las rutinas generadas a las que ya hay. */
    suspend fun saveProfileAndAppendRoutines(profile: UserProfile, generated: List<RoutineDay>)
}
