package com.estudiosgym.app.ui.train

import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.domain.progress.parseStandards
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.profile
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.ui.routine.FakeRoutineStore
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrainViewModelTest {

    private val catalog = realCatalog()
    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun entry(id: String) = RoutineExercise(id, 3, 8, 12, 90)

    private val routines = Routine(
        listOf(
            RoutineDay("Torso A", listOf(entry("press-banca-barra"), entry("remo-barra")), 1),
            RoutineDay("Vacía", emptyList(), 2),
        ),
        lastId = 2,
    )

    private fun TestScope.viewModel(store: FakeRoutineStore) =
        TrainViewModel(store, standards, catalog).also { vm -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} } }

    @Test fun worksWithoutRoutinesAndWithoutProfile() = runTest {
        val vm = viewModel(FakeRoutineStore())
        val state = vm.state.value
        assertTrue(state.loaded)
        assertTrue(state.routines.isEmpty())
        assertFalse(state.hasProfile)
        assertTrue(state.startable.isEmpty())
    }

    @Test fun listsRoutinesAndOnlyOffersTheOnesWithExercisesToStart() = runTest {
        val vm = viewModel(FakeRoutineStore(routines, profile()))
        val state = vm.state.value
        assertEquals(listOf("Torso A", "Vacía"), state.routines.map { it.name })
        assertEquals(listOf("Torso A"), state.startable.map { it.name })
        assertTrue(state.hasProfile)
    }

    @Test fun reflectsTheOpenWorkout() = runTest {
        val store = FakeRoutineStore(routines)
        val vm = viewModel(store)
        store.header.value = SessionHeader(7, Instant.EPOCH, null, 0, "Torso A", null, 1)
        assertEquals(7L, vm.state.value.activeSessionId)
        assertEquals("Torso A", vm.state.value.activeDayName)
    }

    @Test fun startsARoutineAndAFreeWorkout() = runTest {
        val store = FakeRoutineStore(routines)
        val vm = viewModel(store)
        var opened = 0
        vm.start(1) { opened++ }
        vm.startFree { opened++ }
        assertEquals(listOf(1L), store.started)
        assertEquals(1, store.freeStarted)
        assertEquals(2, opened)
    }

    @Test fun discardsAWorkout() = runTest {
        val store = FakeRoutineStore(routines)
        viewModel(store).discard(5)
        assertEquals(listOf(5L), store.discarded)
    }

    @Test fun createsAnEmptyRoutineFromTheList() = runTest {
        val store = FakeRoutineStore()
        val vm = viewModel(store)
        var id = 0L
        assertTrue(vm.create("Brazo") { id = it })
        assertEquals(listOf("Brazo"), vm.state.value.routines.map { it.name })
        assertEquals(1L, id)
        assertFalse(vm.create("  ") {})
    }

    @Test fun failingToStartShowsAMessageInsteadOfSwallowingIt() = runTest {
        val store = FakeRoutineStore(routines).also { it.failStart = true }
        val vm = viewModel(store)
        var opened = false
        vm.start(1) { opened = true }
        assertFalse(opened)
        assertTrue(vm.message.value!!.contains("no tiene ejercicios"))
        vm.clearMessage()
        assertEquals(null, vm.message.value)
    }
}
