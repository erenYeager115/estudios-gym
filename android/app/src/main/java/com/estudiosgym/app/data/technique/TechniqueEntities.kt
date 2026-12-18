package com.estudiosgym.app.data.technique

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Un análisis de técnica guardado. [hasMedia] es false si viene de una importación (sin vídeo ni puntos). */
@Entity(tableName = "technique_analysis")
data class AnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseId: String,
    /** Epoch en milisegundos. */
    val createdAt: Long,
    val durationMs: Long,
    val repCount: Int,
    val score: Int,
    val reliable: Boolean,
    val side: String,
    val view: String,
    val unseenFraction: Float,
    val rulesVersion: Int,
    val videoBytes: Long,
    val hasMedia: Boolean,
)

/** Una marca del análisis; las repeticiones en las que se repite van en [alsoInReps] separadas por comas. */
@Entity(
    tableName = "technique_marker",
    foreignKeys = [ForeignKey(AnalysisEntity::class, ["id"], ["analysisId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("analysisId")],
)
data class MarkerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val analysisId: Long,
    val code: String,
    val verdict: String,
    val severity: Int,
    val rep: Int,
    val frameIndex: Int,
    val timeMs: Long,
    val alsoInReps: String,
)

data class AnalysisWithMarkers(
    @Embedded val analysis: AnalysisEntity,
    @Relation(parentColumn = "id", entityColumn = "analysisId") val markers: List<MarkerEntity>,
)
