package com.estudiosgym.app.data

import androidx.room.withTransaction
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.db.DownloadEntity
import com.estudiosgym.app.data.db.MetaEntity
import com.estudiosgym.app.data.db.SavedEntity
import com.estudiosgym.app.data.db.StudyEntity
import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.CatalogJson
import com.estudiosgym.app.data.model.Study
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Lo que la sincronización necesita del almacenamiento local. */
interface CatalogStore {
    suspend fun localVersion(): Int?
    suspend fun replaceAll(studies: List<Study>, version: Int, generatedAt: String)
    suspend fun applyDeltas(deltas: List<CatalogFile>, version: Int, generatedAt: String)
    suspend fun setGeneratedAt(generatedAt: String)
}

/** Todo lo que la app usa del almacenamiento local. */
interface LocalCatalog : CatalogStore {
    suspend fun allStudies(): List<Study>
    fun savedIds(): Flow<Set<String>>
    suspend fun savedIdList(): List<String>
    suspend fun setSaved(id: String, saved: Boolean)
    suspend fun meta(key: String): String?
    suspend fun setMeta(key: String, value: String)
    suspend fun addDownload(uri: String, studyId: String)
    suspend fun downloads(): List<String>
    suspend fun clearDownloads()
}

class RoomCatalogStore(private val db: AppDatabase) : LocalCatalog {
    private val dao = db.dao()
    private val json = CatalogJson.json

    override suspend fun localVersion(): Int? = dao.meta(META_VERSION)?.toIntOrNull()

    override suspend fun replaceAll(studies: List<Study>, version: Int, generatedAt: String) {
        val entities = studies.map(::toEntity)
        db.withTransaction {
            dao.deleteAllUnsaved()
            entities.chunked(CHUNK).forEach { dao.upsertStudies(it) }
            setVersion(version, generatedAt)
        }
    }

    override suspend fun applyDeltas(deltas: List<CatalogFile>, version: Int, generatedAt: String) {
        val prepared = deltas.map { it to it.studies.map(::toEntity) }
        db.withTransaction {
            var expected = (localVersion() ?: 0) + 1
            for ((delta, entities) in prepared) {
                require(delta.version == expected) { "cambio ${delta.version} fuera de orden (se esperaba $expected)" }
                entities.chunked(CHUNK).forEach { dao.upsertStudies(it) }
                delta.removed.chunked(CHUNK).forEach { dao.deleteUnsaved(it) }
                expected++
            }
            require(expected - 1 == version) { "faltan cambios hasta la versión $version" }
            setVersion(version, generatedAt)
        }
    }

    override suspend fun setGeneratedAt(generatedAt: String) =
        dao.setMeta(MetaEntity(META_GENERATED_AT, generatedAt))

    override suspend fun allStudies(): List<Study> = dao.studies().map { json.decodeFromString<Study>(it.json) }

    override fun savedIds(): Flow<Set<String>> = dao.savedIds().map { it.toSet() }

    override suspend fun savedIdList(): List<String> = dao.savedIdList()

    override suspend fun setSaved(id: String, saved: Boolean) {
        if (saved) dao.insertSaved(SavedEntity(id, System.currentTimeMillis())) else dao.deleteSaved(id)
    }

    override suspend fun meta(key: String): String? = dao.meta(key)

    override suspend fun setMeta(key: String, value: String) = dao.setMeta(MetaEntity(key, value))

    override suspend fun addDownload(uri: String, studyId: String) = dao.insertDownload(DownloadEntity(uri, studyId))

    override suspend fun downloads(): List<String> = dao.downloads()

    override suspend fun clearDownloads() = dao.clearDownloads()

    private suspend fun setVersion(version: Int, generatedAt: String) {
        dao.setMeta(MetaEntity(META_VERSION, version.toString()))
        dao.setMeta(MetaEntity(META_GENERATED_AT, generatedAt))
    }

    private fun toEntity(study: Study) = StudyEntity(study.id, json.encodeToString(study))

    companion object {
        const val META_VERSION = "version"
        const val META_GENERATED_AT = "generated_at"
        /** Versión y hora del catálogo que había al pasar la app a segundo plano. */
        const val META_SEEN_VERSION = "seen_version"
        const val META_SEEN_GENERATED_AT = "seen_generated_at"
        /** Lo visto antes de la visita actual: con esto se calculan las novedades. */
        const val META_PREVIOUS_SEEN_VERSION = "previous_seen_version"
        const val META_PREVIOUS_SEEN_GENERATED_AT = "previous_seen_generated_at"
        const val META_LAST_SYNC = "last_sync"
        private const val CHUNK = 500
    }
}
