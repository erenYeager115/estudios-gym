package com.estudiosgym.app.data

import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_LAST_VISIT
import com.estudiosgym.app.data.RoomCatalogStore.Companion.META_PREVIOUS_VISIT
import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.CatalogJson
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.data.remote.CatalogApi
import com.estudiosgym.app.domain.testStudy
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogRepositoryTest {

    private val server = MockWebServer().apply { start() }
    private val clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC)

    @After
    fun tearDown() = server.close()

    private fun engine(local: LocalCatalog) = SyncEngine(CatalogApi(OkHttpClient(), server.url("/")), local)

    @Test
    fun markVisitReturnsPrevious() = runTest {
        val local = FakeLocalCatalog().apply { meta[META_LAST_VISIT] = "2026-12-01T08:00:00Z" }
        val repo = CatalogRepository(local, engine(local), backgroundScope, clock, UnconfinedTestDispatcher(testScheduler))
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), repo.markVisit())
        assertEquals("2026-12-02T10:00:00Z", local.meta[META_LAST_VISIT])
        assertEquals("2026-12-01T08:00:00Z", local.meta[META_PREVIOUS_VISIT])
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), repo.previousVisit.value)
    }

    @Test
    fun firstVisitHasNoPrevious() = runTest {
        val local = FakeLocalCatalog()
        val repo = CatalogRepository(local, engine(local), backgroundScope, clock, UnconfinedTestDispatcher(testScheduler))
        assertEquals(null, repo.markVisit())
    }

    @Test
    fun syncUpdatedReloadsStudies() = runTest {
        val bytes = gzip(CatalogJson.json.encodeToString(CatalogFile(1, 4, listOf(testStudy("a")))))
        server.enqueue(MockResponse.Builder().body(
            """{"schema":1,"version":4,"generated_at":"2026-12-02T05:00:00+00:00",
               "snapshot":{"path":"snapshot-4.json.gz","sha256":"${sha(bytes)}","bytes":${bytes.size}}}""",
        ).build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())
        val local = FakeLocalCatalog()
        val repo = CatalogRepository(local, engine(local), backgroundScope, clock, UnconfinedTestDispatcher(testScheduler))
        repo.load()
        assertTrue(repo.studies.value.isEmpty())
        repo.syncInBackground().join()
        assertEquals(listOf("a"), repo.studies.value.map { it.id })
        assertEquals(SyncUiState.Done(SyncResult.Updated(4)), repo.syncState.value)
        assertEquals(Instant.parse("2026-12-02T05:00:00Z"), repo.generatedAt.value)
    }

    @Test
    fun toggleSavedFlipsState() = runTest {
        val local = FakeLocalCatalog()
        val repo = CatalogRepository(local, engine(local), backgroundScope, clock, UnconfinedTestDispatcher(testScheduler))
        repo.toggleSaved("a")
        assertEquals(setOf("a"), local.saved.value)
        repo.toggleSaved("a")
        assertTrue(local.saved.value.isEmpty())
    }

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        return out.toByteArray()
    }

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

class FakeLocalCatalog : LocalCatalog {
    val meta = mutableMapOf<String, String>()
    val saved = MutableStateFlow<Set<String>>(emptySet())
    private val studies = mutableMapOf<String, Study>()
    private val downloads = mutableListOf<String>()

    override suspend fun localVersion() = meta[RoomCatalogStore.META_VERSION]?.toIntOrNull()
    override suspend fun replaceAll(studies: List<Study>, version: Int, generatedAt: String) {
        this.studies.keys.retainAll(saved.value)
        studies.forEach { this.studies[it.id] = it }
        meta[RoomCatalogStore.META_VERSION] = version.toString()
        meta[RoomCatalogStore.META_GENERATED_AT] = generatedAt
    }
    override suspend fun applyDeltas(deltas: List<CatalogFile>, version: Int, generatedAt: String) {
        deltas.forEach { d -> d.studies.forEach { studies[it.id] = it }; d.removed.forEach { studies.remove(it) } }
        meta[RoomCatalogStore.META_VERSION] = version.toString()
        meta[RoomCatalogStore.META_GENERATED_AT] = generatedAt
    }
    override suspend fun setGeneratedAt(generatedAt: String) { meta[RoomCatalogStore.META_GENERATED_AT] = generatedAt }
    override suspend fun allStudies() = studies.values.toList()
    override fun savedIds() = saved
    override suspend fun savedIdList() = saved.value.toList()
    override suspend fun setSaved(id: String, saved: Boolean) {
        this.saved.value = if (saved) this.saved.value + id else this.saved.value - id
    }
    override suspend fun meta(key: String) = meta[key]
    override suspend fun setMeta(key: String, value: String) { meta[key] = value }
    override suspend fun addDownload(uri: String, studyId: String) { downloads += uri }
    override suspend fun downloads() = downloads.toList()
    override suspend fun clearDownloads() = downloads.clear()
}
