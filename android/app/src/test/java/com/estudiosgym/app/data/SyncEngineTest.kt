package com.estudiosgym.app.data

import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.CatalogJson
import com.estudiosgym.app.data.model.Links
import com.estudiosgym.app.data.model.Score
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.data.remote.CatalogApi
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SyncEngineTest {

    private val server = MockWebServer()
    private val files = mutableMapOf<String, ByteArray>()
    private var manifest = ""
    private var manifestCode = 200
    private val store = FakeCatalogStore()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath.removePrefix("/")
                if (path == "manifest.json") {
                    return MockResponse.Builder().code(manifestCode).body(manifest).build()
                }
                val body = files[path] ?: return MockResponse.Builder().code(404).build()
                return MockResponse.Builder().body(Buffer().write(body)).build()
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun engine() = SyncEngine(CatalogApi(OkHttpClient(), server.url("/")), store)

    private fun study(id: String) = Study(
        id = id, source = "MED", sourceId = id, title = "T $id", published = "2026-01-01",
        addedVersion = 1, addedAt = "2026-12-01T00:00:00+00:00", score = Score(total = 50),
        links = Links(web = "https://example.org/$id"),
    )

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        return out.toByteArray()
    }

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Publica un fichero y devuelve su referencia JSON para el manifiesto. */
    private fun publish(path: String, catalog: CatalogFile, version: Int? = null, badSha: Boolean = false): String {
        val bytes = gzip(CatalogJson.json.encodeToString(catalog))
        files[path] = bytes
        val hash = if (badSha) "0".repeat(64) else sha(bytes)
        val v = version?.let { "\"version\":$it," } ?: ""
        return """{$v"path":"$path","sha256":"$hash","bytes":${bytes.size}}"""
    }

    private fun setManifest(version: Int, snapshot: String, deltas: List<String> = emptyList(), schema: Int = 1) {
        manifest = """{"schema":$schema,"version":$version,"generated_at":"g$version",
            "snapshot":$snapshot,"deltas":[${deltas.joinToString(",")}]}"""
    }

    private fun snapshot(version: Int, vararg ids: String, badSha: Boolean = false) =
        publish("snapshot-$version.json.gz", CatalogFile(1, version, ids.map(::study)), badSha = badSha)

    private fun delta(version: Int, vararg ids: String, badSha: Boolean = false) =
        publish("delta-$version.json.gz", CatalogFile(1, version, ids.map(::study)), version, badSha)

    @Test
    fun firstSyncDownloadsSnapshot() = runTest {
        setManifest(4, snapshot(4, "a", "b"))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertEquals(setOf("a", "b"), store.studies.keys)
        assertEquals(4, store.version)
        assertEquals("g4", store.generatedAt)
    }

    @Test
    fun sameVersionIsUpToDateAndUpdatesGeneratedAt() = runTest {
        store.version = 4
        store.generatedAt = "viejo"
        setManifest(4, snapshot(4, "a"))
        assertEquals(SyncResult.UpToDate, engine().sync())
        assertEquals("g4", store.generatedAt)
        assertEquals(0, store.writes)
    }

    @Test
    fun appliesConsecutiveDeltas() = runTest {
        store.version = 2
        setManifest(4, snapshot(4, "a"), listOf(delta(3, "x"), delta(4, "y")))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertEquals(listOf(3, 4), store.appliedDeltas)
        assertEquals(setOf("x", "y"), store.studies.keys)
    }

    @Test
    fun missingDeltaFallsBackToSnapshot() = runTest {
        store.version = 1
        setManifest(4, snapshot(4, "a"), listOf(delta(3, "x"), delta(4, "y")))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertTrue(store.appliedDeltas.isEmpty())
        assertEquals(setOf("a"), store.studies.keys)
    }

    @Test
    fun localNewerThanRemoteReloadsSnapshot() = runTest {
        store.version = 9
        setManifest(4, snapshot(4, "a"))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertEquals(4, store.version)
    }

    @Test
    fun wrongShaOnDeltaFallsBackToSnapshot() = runTest {
        store.version = 3
        setManifest(4, snapshot(4, "a"), listOf(delta(4, "y", badSha = true)))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertEquals(setOf("a"), store.studies.keys)
    }

    @Test
    fun wrongShaOnSnapshotFailsWithoutChanges() = runTest {
        setManifest(4, snapshot(4, "a", badSha = true))
        assertTrue(engine().sync() is SyncResult.Failed)
        assertEquals(0, store.writes)
    }

    @Test
    fun schemaTwoNeedsAppUpdate() = runTest {
        setManifest(4, snapshot(4, "a"), schema = 2)
        assertEquals(SyncResult.NeedsAppUpdate, engine().sync())
        assertEquals(0, store.writes)
    }

    @Test
    fun serverErrorFails() = runTest {
        manifestCode = 500
        assertTrue(engine().sync() is SyncResult.Failed)
        assertEquals(0, store.writes)
    }

    @Test
    fun deltaRejectedByStoreFallsBackToSnapshot() = runTest {
        // Un cambio cuyo contenido no casa con el manifiesto (p. ej. otra versión dentro).
        store.version = 3
        store.rejectDeltas = true
        setManifest(4, snapshot(4, "a"), listOf(delta(4, "y")))
        assertEquals(SyncResult.Updated(4), engine().sync())
        assertEquals(setOf("a"), store.studies.keys)
    }

    @Test
    fun corruptGzipFails() = runTest {
        files["snapshot-4.json.gz"] = "no es gzip".toByteArray()
        val bytes = files.getValue("snapshot-4.json.gz")
        setManifest(4, """{"path":"snapshot-4.json.gz","sha256":"${sha(bytes)}","bytes":${bytes.size}}""")
        assertTrue(engine().sync() is SyncResult.Failed)
        assertEquals(0, store.writes)
    }
}

/** Almacenamiento en memoria con el mismo contrato que RoomCatalogStore. */
class FakeCatalogStore : CatalogStore {
    var version: Int? = null
    var generatedAt: String? = null
    val studies = mutableMapOf<String, Study>()
    val appliedDeltas = mutableListOf<Int>()
    var writes = 0
    /** Simula que RoomCatalogStore rechaza los cambios por orden o versión incorrectos. */
    var rejectDeltas = false

    override suspend fun localVersion() = version

    override suspend fun replaceAll(studies: List<Study>, version: Int, generatedAt: String) {
        writes++
        this.studies.clear()
        studies.forEach { this.studies[it.id] = it }
        this.version = version
        this.generatedAt = generatedAt
    }

    override suspend fun applyDeltas(deltas: List<CatalogFile>, version: Int, generatedAt: String) {
        require(!rejectDeltas) { "cambio fuera de orden" }
        writes++
        deltas.forEach { delta ->
            appliedDeltas += delta.version
            delta.studies.forEach { studies[it.id] = it }
            delta.removed.forEach { studies.remove(it) }
        }
        this.version = version
        this.generatedAt = generatedAt
    }

    override suspend fun setGeneratedAt(generatedAt: String) {
        this.generatedAt = generatedAt
    }
}
