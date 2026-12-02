package com.estudiosgym.app.ui.explore

import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.FakeLocalCatalog
import com.estudiosgym.app.data.SyncEngine
import com.estudiosgym.app.data.remote.CatalogApi
import com.estudiosgym.app.domain.Sort
import com.estudiosgym.app.domain.testStudy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun filtersByCategoryAndText() = runTest(dispatcher) {
        val local = FakeLocalCatalog()
        local.replaceAll(
            listOf(
                testStudy("a", title = "Seated leg curl", categories = listOf("isquiotibiales"), published = "2026-10-01"),
                testStudy("b", title = "Nordic curl", categories = listOf("isquiotibiales"), published = "2026-11-01"),
                testStudy("c", title = "Bench press", categories = listOf("pecho")),
            ),
            1, "2026-12-01T00:00:00Z",
        )
        val clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC)
        val engine = SyncEngine(CatalogApi(OkHttpClient(), "http://localhost/".toHttpUrl()), local)
        val repo = CatalogRepository(local, engine, backgroundScope, clock, dispatcher)
        repo.load()
        val vm = ExploreViewModel(repo, dispatcher)
        backgroundScope.launch { vm.results.collect {} }

        vm.open("isquiotibiales")
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), vm.results.value.map { it.id })

        vm.setText("seated")
        advanceTimeBy(100)
        assertEquals(listOf("b", "a"), vm.results.value.map { it.id }) // aún no: espera de 200 ms
        advanceUntilIdle()
        assertEquals(listOf("a"), vm.results.value.map { it.id })

        vm.setText("")
        vm.open(null)
        vm.setSort(Sort.SCORE)
        advanceUntilIdle()
        assertEquals(3, vm.results.value.size)
        assertEquals(null, vm.query.value.category)
    }
}
