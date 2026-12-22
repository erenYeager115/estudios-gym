package com.estudiosgym.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingDao {
    @Query("SELECT json FROM profile WHERE id = 1")
    fun profile(): Flow<String?>

    @Query("SELECT json FROM profile WHERE id = 1")
    suspend fun profileJson(): String?

    @Upsert
    suspend fun setProfile(profile: ProfileEntity)

    @Query("SELECT json FROM routine WHERE id = 1")
    fun routine(): Flow<String?>

    @Query("SELECT json FROM routine WHERE id = 1")
    suspend fun routineJson(): String?

    @Upsert
    suspend fun setRoutine(routine: RoutineEntity)

    @Transaction
    @Query("SELECT * FROM sessions WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    fun activeSession(): Flow<SessionWithExercises?>

    @Query("SELECT id FROM sessions WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun activeSessionId(): Long?

    @Query("SELECT * FROM sessions WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    fun activeHeader(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE endedAt IS NOT NULL ORDER BY startedAt DESC")
    fun history(): Flow<List<SessionEntity>>

    @Query(
        "SELECT sessions.*, (SELECT COUNT(*) FROM sets JOIN session_exercises e ON sets.sessionExerciseId = e.id " +
            "WHERE e.sessionId = sessions.id AND sets.doneAt IS NOT NULL AND sets.warmup = 0) AS workingSets " +
            "FROM sessions WHERE endedAt IS NOT NULL ORDER BY startedAt DESC",
    )
    fun historyWithCounts(): Flow<List<SessionWithCount>>

    @Transaction
    @Query("SELECT * FROM sessions WHERE id = :id")
    fun sessionFlow(id: Long): Flow<SessionWithExercises?>

    @Query("SELECT endedAt IS NOT NULL FROM sessions WHERE id = :id")
    suspend fun isFinished(id: Long): Boolean?

    @Query("SELECT COUNT(*) FROM session_exercises WHERE sessionId = :sessionId")
    suspend fun exerciseCount(sessionId: Long): Int

    @Transaction
    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: Long): SessionWithExercises?

    @Transaction
    @Query("SELECT * FROM sessions ORDER BY startedAt")
    suspend fun allSessions(): List<SessionWithExercises>

    @Transaction
    @Query("SELECT * FROM sessions WHERE endedAt IS NOT NULL ORDER BY startedAt, id")
    fun finishedSessions(): Flow<List<SessionWithExercises>>

    /** Sesiones terminadas que incluyen el ejercicio, la más reciente primero. `limit` -1: todas. */
    @Transaction
    @Query(
        "SELECT * FROM sessions WHERE endedAt IS NOT NULL AND id IN " +
            "(SELECT sessionId FROM session_exercises WHERE exerciseId = :exerciseId) ORDER BY startedAt DESC LIMIT :limit",
    )
    suspend fun sessionsWith(exerciseId: String, limit: Int): List<SessionWithExercises>

    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    /** Cierra el entreno; la pausa en curso, si la había, ya viene sumada en `pausedMs`. */
    @Query("UPDATE sessions SET endedAt = :endedAt, pausedAt = NULL, pausedMs = :pausedMs WHERE id = :id")
    suspend fun endSession(id: Long, endedAt: Long, pausedMs: Long)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun sessionRow(id: Long): SessionEntity?

    @Query("UPDATE sessions SET note = :note WHERE id = :id")
    suspend fun setSessionNote(id: Long, note: String?)

    @Query("UPDATE session_exercises SET note = :note WHERE id = :id")
    suspend fun setExerciseNote(id: Long, note: String?)

    /** Los entrenos sin terminar, el más reciente primero. */
    @Query("SELECT * FROM sessions WHERE endedAt IS NULL ORDER BY id DESC")
    suspend fun openSessions(): List<SessionEntity>

    /** El entreno terminado más reciente de una rutina que empezó antes de `before`. */
    @Query("SELECT id FROM sessions WHERE endedAt IS NOT NULL AND routineId = :routineId AND startedAt < :before ORDER BY startedAt DESC, id DESC LIMIT 1")
    suspend fun previousSessionOf(routineId: Long, before: Long): Long?

    /** Hora de la última serie marcada de un entreno. */
    @Query(
        "SELECT MAX(sets.doneAt) FROM sets JOIN session_exercises e ON sets.sessionExerciseId = e.id " +
            "WHERE e.sessionId = :sessionId AND sets.doneAt IS NOT NULL",
    )
    suspend fun lastDoneAt(sessionId: Long): Long?

    @Query("UPDATE sessions SET pausedAt = :at WHERE id = :id AND endedAt IS NULL AND pausedAt IS NULL")
    suspend fun pause(id: Long, at: Long)

    @Query(
        "UPDATE sessions SET pausedMs = pausedMs + MAX(0, :at - pausedAt), pausedAt = NULL " +
            "WHERE id = :id AND endedAt IS NULL AND pausedAt IS NOT NULL",
    )
    suspend fun resume(id: Long, at: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM session_exercises WHERE sessionId = :sessionId")
    suspend fun lastExercisePosition(sessionId: Long): Int

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("DELETE FROM sessions")
    suspend fun deleteSessions()

    @Insert
    suspend fun insertExercise(exercise: SessionExerciseEntity): Long

    @Update
    suspend fun updateExercise(exercise: SessionExerciseEntity)

    @Query("SELECT * FROM session_exercises WHERE id = :id")
    suspend fun exercise(id: Long): SessionExerciseEntity?

    @Query("DELETE FROM session_exercises WHERE id = :id")
    suspend fun deleteExercise(id: Long)

    @Query("UPDATE session_exercises SET position = position + 1 WHERE sessionId = :sessionId AND position > :after")
    suspend fun shiftExercises(sessionId: Long, after: Int)

    @Query("SELECT * FROM sets WHERE id = :id")
    suspend fun set(id: Long): SetEntity?

    @Query("SELECT * FROM sets WHERE sessionExerciseId = :exerciseId ORDER BY position")
    suspend fun setsOf(exerciseId: Long): List<SetEntity>

    @Insert
    suspend fun insertSet(set: SetEntity): Long

    @Update
    suspend fun updateSet(set: SetEntity)

    @Query("DELETE FROM sets WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("SELECT * FROM body_weights ORDER BY at DESC, id DESC")
    fun bodyWeights(): Flow<List<BodyWeightEntity>>

    @Query("SELECT * FROM body_weights ORDER BY at DESC, id DESC")
    suspend fun bodyWeightList(): List<BodyWeightEntity>

    @Insert
    suspend fun insertBodyWeight(weight: BodyWeightEntity)

    @Query("DELETE FROM body_weights WHERE id = :id")
    suspend fun deleteBodyWeight(id: Long)

    @Query("SELECT kg FROM increments WHERE exerciseId = :exerciseId")
    suspend fun increment(exerciseId: String): Double?

    @Query("SELECT * FROM increments")
    suspend fun increments(): List<IncrementEntity>

    @Upsert
    suspend fun setIncrement(increment: IncrementEntity)

    @Query("DELETE FROM profile")
    suspend fun deleteProfile()

    @Query("DELETE FROM routine")
    suspend fun deleteRoutine()

    @Query("DELETE FROM body_weights")
    suspend fun deleteBodyWeights()

    @Query("DELETE FROM increments")
    suspend fun deleteIncrements()

    @Query("SELECT * FROM exercise_rating")
    fun ratings(): Flow<List<ExerciseRatingEntity>>

    @Query("SELECT * FROM exercise_rating")
    suspend fun ratingList(): List<ExerciseRatingEntity>

    @Upsert
    suspend fun setRating(rating: ExerciseRatingEntity)

    @Query("DELETE FROM exercise_rating WHERE exerciseId = :exerciseId")
    suspend fun deleteRating(exerciseId: String)

    @Query("DELETE FROM exercise_rating")
    suspend fun deleteRatings()
}
