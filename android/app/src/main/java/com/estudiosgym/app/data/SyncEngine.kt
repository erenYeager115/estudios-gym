package com.estudiosgym.app.data

import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.Manifest
import com.estudiosgym.app.data.remote.CatalogApi
import com.estudiosgym.app.data.remote.CatalogException
import kotlin.coroutines.cancellation.CancellationException

sealed interface SyncResult {
    data object UpToDate : SyncResult
    data class Updated(val version: Int) : SyncResult
    data object NeedsAppUpdate : SyncResult
    data class Failed(val message: String) : SyncResult
}

/** Sigue «Cómo sincroniza la app» de docs/formato-datos.md. Nunca lanza. */
class SyncEngine(private val api: CatalogApi, private val store: CatalogStore) {

    suspend fun sync(): SyncResult = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (e: CatalogException) {
        SyncResult.Failed(e.message ?: "error")
    } catch (e: Exception) {
        SyncResult.Failed(e.message ?: e.javaClass.simpleName)
    }

    private suspend fun run(): SyncResult {
        val manifest = api.manifest()
        if (manifest.schema != SCHEMA) return SyncResult.NeedsAppUpdate
        val local = store.localVersion()
        if (local == manifest.version) {
            store.setGeneratedAt(manifest.generatedAt)
            return SyncResult.UpToDate
        }
        if (local != null && local < manifest.version && applyDeltas(manifest, local)) {
            return SyncResult.Updated(manifest.version)
        }
        val snapshot = api.file(manifest.snapshot)
        store.replaceAll(snapshot.studies, manifest.version, manifest.generatedAt)
        return SyncResult.Updated(manifest.version)
    }

    /** Aplica los cambios si están todos y verifican; si no, devuelve false sin tocar nada. */
    private suspend fun applyDeltas(manifest: Manifest, local: Int): Boolean {
        val byVersion = manifest.deltas.filter { it.version != null }.associateBy { it.version!! }
        val needed = (local + 1)..manifest.version
        if (needed.any { it !in byVersion }) return false
        val files: List<CatalogFile> = try {
            needed.map { api.file(byVersion.getValue(it)) }
        } catch (e: CatalogException) {
            return false
        }
        return try {
            // El almacén rechaza (sin cambiar nada) cambios fuera de orden o de otra versión.
            store.applyDeltas(files, manifest.version, manifest.generatedAt)
            true
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    private companion object {
        const val SCHEMA = 1
    }
}
