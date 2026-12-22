package com.estudiosgym.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Las respuestas del cuestionario y la rutina activa: una fila cada una, en JSON. */
@Entity(tableName = "profile")
data class ProfileEntity(@PrimaryKey val id: Int, val json: String)

@Entity(tableName = "routine")
data class RoutineEntity(@PrimaryKey val id: Int, val json: String)

/** Un entreno. Sin `endedAt` está en curso. */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long?,
    val dayIndex: Int,
    val dayName: String,
    val bodyWeightKg: Double?,
    /** Rutina con la que se empezó; null en un entreno libre (y en los de antes de la versión 4 sin rutina). */
    val routineId: Long? = null,
    /** Si el cronómetro está en pausa: desde cuándo. */
    val pausedAt: Long? = null,
    /** Milisegundos de pausas ya cerradas. */
    @ColumnInfo(defaultValue = "0") val pausedMs: Long = 0,
    /** Nota de texto del usuario sobre el entreno (hasta 500 caracteres); null si no hay. */
    val note: String? = null,
)

@Entity(
    tableName = "session_exercises",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class SessionExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val position: Int,
    val measure: String,
    val repMin: Int,
    val repMax: Int,
    val plannedSets: Int,
    val restSeconds: Int,
    val effort: String?,
    val skipped: Boolean,
    /** Nota de texto del usuario sobre este ejercicio en este entreno; null si no hay. */
    val note: String? = null,
)

/** Una serie. Sin `doneAt` es solo lo previsto y no cuenta. */
@Entity(
    tableName = "sets",
    foreignKeys = [ForeignKey(SessionExerciseEntity::class, ["id"], ["sessionExerciseId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionExerciseId")],
)
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionExerciseId: Long,
    val position: Int,
    val weightKg: Double?,
    val reps: Int,
    val warmup: Boolean,
    val doneAt: Long?,
)

@Entity(tableName = "body_weights")
data class BodyWeightEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val kg: Double)

/** Incremento de peso que el usuario ha cambiado para un ejercicio. */
@Entity(tableName = "increments")
data class IncrementEntity(@PrimaryKey val exerciseId: String, val kg: Double)

/** Las estrellas (1 a 5) que el usuario ha puesto a un ejercicio. */
@Entity(tableName = "exercise_rating")
data class ExerciseRatingEntity(@PrimaryKey val exerciseId: String, val stars: Int, val updatedAt: Long)

data class SessionExerciseWithSets(
    @Embedded val exercise: SessionExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionExerciseId") val sets: List<SetEntity>,
)

/** Un entreno con el número de series de trabajo hechas. */
data class SessionWithCount(@Embedded val session: SessionEntity, val workingSets: Int)

data class SessionWithExercises(
    @Embedded val session: SessionEntity,
    @Relation(entity = SessionExerciseEntity::class, parentColumn = "id", entityColumn = "sessionId")
    val exercises: List<SessionExerciseWithSets>,
)
