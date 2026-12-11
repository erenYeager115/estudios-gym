package com.estudiosgym.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("SELECT * FROM studies")
    suspend fun studies(): List<StudyEntity>

    @Upsert
    suspend fun upsertStudies(studies: List<StudyEntity>)

    @Query("DELETE FROM studies WHERE id IN (:ids) AND id NOT IN (SELECT id FROM saved)")
    suspend fun deleteUnsaved(ids: List<String>)

    @Query("DELETE FROM studies WHERE id NOT IN (SELECT id FROM saved)")
    suspend fun deleteAllUnsaved()

    @Query("SELECT id FROM saved ORDER BY savedAt DESC")
    fun savedIds(): Flow<List<String>>

    @Query("SELECT id FROM saved ORDER BY savedAt DESC")
    suspend fun savedIdList(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaved(saved: SavedEntity)

    @Query("DELETE FROM saved")
    suspend fun deleteAllSaved()

    @Query("DELETE FROM saved WHERE id = :id")
    suspend fun deleteSaved(id: String)

    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun meta(key: String): String?

    @Upsert
    suspend fun setMeta(meta: MetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadEntity)

    @Query("SELECT uri FROM downloads")
    suspend fun downloads(): List<String>

    @Query("DELETE FROM downloads")
    suspend fun clearDownloads()
}
