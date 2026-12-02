package com.estudiosgym.app.data.db

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.data.RoomCatalogStore
import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.Links
import com.estudiosgym.app.data.model.Score
import com.estudiosgym.app.data.model.Study
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCatalogStoreTest {

    private lateinit var db: AppDatabase
    private lateinit var store: RoomCatalogStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        store = RoomCatalogStore(db)
    }

    @After
    fun tearDown() = db.close()

    private fun study(id: String, title: String = "T $id") = Study(
        id = id, source = "MED", sourceId = id, title = title, published = "2026-01-01",
        addedVersion = 1, addedAt = "2026-12-01T00:00:00+00:00", categories = listOf("general"),
        design = "rct", score = Score(total = 50), links = Links(web = "https://example.org/$id"),
    )

    private fun delta(version: Int, studies: List<Study> = emptyList(), removed: List<String> = emptyList()) =
        CatalogFile(schema = 1, version = version, studies = studies, removed = removed)

    @Test
    fun replaceAllStoresVersionAndStudies() = runTest {
        store.replaceAll(listOf(study("a"), study("b")), version = 3, generatedAt = "g3")
        assertEquals(3, store.localVersion())
        assertEquals(setOf("a", "b"), store.allStudies().map { it.id }.toSet())
        assertEquals("g3", store.meta(RoomCatalogStore.META_GENERATED_AT))
    }

    @Test
    fun replaceAllKeepsSavedStudies() = runTest {
        store.replaceAll(listOf(study("a"), study("b")), 1, "g1")
        store.setSaved("a", true)
        store.replaceAll(listOf(study("c")), 2, "g2")
        assertEquals(setOf("a", "c"), store.allStudies().map { it.id }.toSet())
    }

    @Test
    fun deltaRemovesButKeepsSaved() = runTest {
        store.replaceAll(listOf(study("a"), study("b")), 1, "g1")
        store.setSaved("a", true)
        store.applyDeltas(listOf(delta(2, removed = listOf("a", "b"))), 2, "g2")
        assertEquals(listOf("a"), store.allStudies().map { it.id })
        assertEquals(2, store.localVersion())
    }

    @Test
    fun deltasApplyInOrder() = runTest {
        store.replaceAll(listOf(study("x", "v4")), 4, "g4")
        store.applyDeltas(
            listOf(delta(5, listOf(study("x", "v5"))), delta(6, listOf(study("x", "v6")))), 6, "g6",
        )
        assertEquals("v6", store.allStudies().single().title)
        assertEquals(6, store.localVersion())
    }

    @Test
    fun failedDeltaLeavesNothing() = runTest {
        store.replaceAll(listOf(study("x", "v1")), 1, "g1")
        try {
            // El segundo cambio no es consecutivo: falla después de aplicar el primero.
            store.applyDeltas(listOf(delta(2, listOf(study("x", "v2"))), delta(4)), 4, "g4")
            fail("debía fallar")
        } catch (expected: IllegalArgumentException) {
        }
        assertEquals("v1", store.allStudies().single().title)
        assertEquals(1, store.localVersion())
        assertEquals("g1", store.meta(RoomCatalogStore.META_GENERATED_AT))
    }

    @Test
    fun savedIdsAndMeta() = runTest {
        store.setSaved("a", true)
        store.setSaved("b", true)
        store.setSaved("a", false)
        assertEquals(setOf("b"), store.savedIdList().toSet())
        store.setMeta("k", "v")
        assertEquals("v", store.meta("k"))
        store.addDownload("content://1", "b")
        assertEquals(listOf("content://1"), store.downloads())
        store.clearDownloads()
        assertTrue(store.downloads().isEmpty())
    }

    @Test
    fun insertsFiveThousandQuickly() = runTest {
        val studies = (1..5000).map { study("id$it") }
        val start = System.nanoTime()
        store.replaceAll(studies, 1, "g")
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(5000, store.allStudies().size)
        assertTrue("tardó $ms ms", ms < 5000)
    }
}
