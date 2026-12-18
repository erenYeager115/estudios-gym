package com.estudiosgym.app.data.technique

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TechniqueDao {
    @Query("SELECT * FROM technique_analysis ORDER BY createdAt DESC, id DESC")
    abstract fun analyses(): Flow<List<AnalysisEntity>>

    @Transaction
    @Query("SELECT * FROM technique_analysis ORDER BY createdAt ASC, id ASC")
    abstract suspend fun allWithMarkers(): List<AnalysisWithMarkers>

    @Transaction
    @Query("SELECT * FROM technique_analysis WHERE id = :id")
    abstract suspend fun withMarkers(id: Long): AnalysisWithMarkers?

    @Query("SELECT id FROM technique_analysis")
    abstract suspend fun ids(): List<Long>

    @Query("SELECT id FROM technique_analysis WHERE hasMedia = 1")
    abstract suspend fun idsWithMedia(): List<Long>

    /** El análisis se queda sin vídeo (archivos que ya no están): sigue en la lista, como «sin vídeo». */
    @Query("UPDATE technique_analysis SET hasMedia = 0, videoBytes = 0 WHERE id = :id")
    abstract suspend fun markWithoutMedia(id: Long)

    @Query("SELECT COUNT(*) FROM technique_analysis WHERE exerciseId = :exerciseId AND createdAt = :createdAt")
    abstract suspend fun countSame(exerciseId: String, createdAt: Long): Int

    @Query("SELECT COALESCE(SUM(videoBytes), 0) FROM technique_analysis WHERE hasMedia = 1")
    abstract fun totalBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM technique_analysis")
    abstract fun count(): Flow<Int>

    @Insert
    abstract suspend fun insertAnalysis(analysis: AnalysisEntity): Long

    @Insert
    abstract suspend fun insertMarkers(markers: List<MarkerEntity>)

    /** El análisis y sus marcas, en una sola transacción. Devuelve el id nuevo. */
    @Transaction
    open suspend fun insertWithMarkers(analysis: AnalysisEntity, markers: List<MarkerEntity>): Long {
        val id = insertAnalysis(analysis)
        insertMarkers(markers.map { it.copy(analysisId = id) })
        return id
    }

    @Query("DELETE FROM technique_analysis WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM technique_analysis")
    abstract suspend fun deleteAll()
}
