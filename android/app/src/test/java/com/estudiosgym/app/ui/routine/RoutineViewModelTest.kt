package com.estudiosgym.app.ui.routine

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.RoutineStore
import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.training.PlannedSet
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.VolumeDirection
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.plannedSets
import com.estudiosgym.app.domain.training.profile
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.domain.training.withIds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Un almacén en memoria: lo justo para probar los ViewModels sin base de datos. */
class FakeRoutineStore(initial: Routine = Routine(emptyList()), userProfile: UserProfile? = null) : RoutineStore {
    val routinesFlow = MutableStateFlow(initial)
    val profileFlow = MutableStateFlow(userProfile)
    val header = MutableStateFlow<SessionHeader?>(null)
    val started = mutableListOf<Long>()
    var freeStarted = 0
    var failStart = false
    val discarded = mutableListOf<Long>()

    override val routines: Flow<Routine> get() = routinesFlow
    override val profile: Flow<UserProfile?> get() = profileFlow
    override val activeHeader: Flow<SessionHeader?> get() = header
    override val history: Flow<List<SessionHeader>> = MutableStateFlow(emptyList())
    override val bodyWeights: Flow<List<BodyWeight>> = MutableStateFlow(emptyList())
    override val trainingLog: Flow<TrainingLog> = emptyFlow()

    override suspend fun editRoutine(change: (Routine) -> Routine) {
        routinesFlow.value = change(routinesFlow.value).withIds()
    }

    override suspend fun startSession(routineId: Long): Long {
        require(!failStart) { "la rutina no tiene ejercicios" }
        return routineId.also { started += it }
    }
    override suspend fun startFreeSession(): Long = 99L.also { freeStarted++ }
    override suspend fun discardSession(id: Long) { discarded += id }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RoutineViewModelTest {

    private val catalog = realCatalog()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun entry(id: String, sets: Int, planned: List<PlannedSet> = emptyList()) =
        RoutineExercise(id, sets, 8, 12, 90, planned)

    private fun routine() = Routine(
        listOf(
            RoutineDay("Torso A", listOf(entry("press-banca-barra", 3), entry("remo-barra", 3)), 1),
            RoutineDay("Pierna A", listOf(entry("sentadilla-barra", 3)), 2),
        ),
        lastId = 2,
    )

    private fun viewModel(store: FakeRoutineStore) = RoutineViewModel(store, catalog)

    private suspend fun FakeRoutineStore.current() = routines.first()

    @Test fun createsAnEmptyRoutineWithTheNameAndReportsItsId() = runTest {
        val store = FakeRoutineStore(routine())
        var created = 0L
        assertTrue(viewModel(store).create("  Pecho y tríceps  ") { created = it })
        val added = store.current().days.last()
        assertEquals("Pecho y tríceps", added.name)
        assertTrue(added.exercises.isEmpty())
        assertEquals(added.id, created)
        assertEquals(3, store.current().days.size)
    }

    @Test fun createsTheFirstRoutineWhenThereAreNone() = runTest {
        val store = FakeRoutineStore()
        assertTrue(viewModel(store).create("Mi día") {})
        assertEquals(listOf("Mi día"), store.current().days.map { it.name })
    }

    @Test fun blankOrTooLongNamesAreRejected() = runTest {
        val store = FakeRoutineStore(routine())
        val vm = viewModel(store)
        assertFalse(vm.create("   ") {})
        assertFalse(vm.create("x".repeat(MAX_NAME + 1)) {})
        assertFalse(vm.rename(1, ""))
        assertEquals(routine(), store.current())
    }

    @Test fun renamesWithoutChangingTheId() = runTest {
        val store = FakeRoutineStore(routine())
        assertTrue(viewModel(store).rename(2, "Pierna pesada"))
        assertEquals("Pierna pesada", store.current().find(2)?.name)
        assertEquals(listOf(1L, 2L), store.current().days.map { it.id })
    }

    @Test fun deletesOnlyThatRoutine() = runTest {
        val store = FakeRoutineStore(routine())
        viewModel(store).delete(1)
        assertEquals(listOf("Pierna A"), store.current().days.map { it.name })
    }

    @Test fun duplicatesWithACopyNameAndANewId() = runTest {
        val store = FakeRoutineStore(routine())
        var copyId = 0L
        viewModel(store).duplicate(1) { copyId = it }
        val days = store.current().days
        assertEquals(listOf("Torso A", "Torso A (copia)", "Pierna A"), days.map { it.name })
        assertEquals(3L, copyId)
        assertEquals(days[0].exercises, days[1].exercises)
    }

    @Test fun volumeUpAddsSetsAndSaysWhatChanged() = runTest {
        val store = FakeRoutineStore(routine(), profile())
        val vm = viewModel(store)
        vm.adjustVolume(1, VolumeDirection.UP)
        val sets = store.current().find(1)!!.exercises.sumOf { it.sets }
        assertEquals(7, sets) // 6 series + 20 % = 1,2 -> 1
        val notice = vm.notice.value
        assertNotNull(notice)
        assertTrue(notice!!.canUndo)
        assertTrue(notice.text, notice.text.contains("+1 serie en"))
    }

    @Test fun undoRestoresTheRoutineAsItWas() = runTest {
        val store = FakeRoutineStore(routine(), profile())
        val vm = viewModel(store)
        vm.adjustVolume(1, VolumeDirection.UP)
        vm.undoVolume()
        assertEquals(routine(), store.current())
        assertNull(vm.notice.value)
    }

    @Test fun undoAfterVolumeDownRestoresTheRemovedSets() = runTest {
        val planned = listOf(PlannedSet(8, 60.0), PlannedSet(8, 62.5), PlannedSet(6, 65.0))
        val base = Routine(listOf(RoutineDay("A", listOf(entry("press-banca-barra", 3, planned), entry("remo-barra", 3, planned)), 1)), 1)
        val store = FakeRoutineStore(base, profile())
        val vm = viewModel(store)
        vm.adjustVolume(1, VolumeDirection.DOWN)
        assertEquals(5, store.current().find(1)!!.exercises.sumOf { it.sets })
        vm.undoVolume()
        assertEquals(base, store.current())
    }

    @Test fun undoIsRefusedIfTheRoutineChangedMeanwhile() = runTest {
        val store = FakeRoutineStore(routine(), profile())
        val vm = viewModel(store)
        vm.adjustVolume(1, VolumeDirection.UP)
        vm.rename(1, "Otro nombre")
        val afterRename = store.current()
        vm.undoVolume()
        assertEquals(afterRename, store.current())
        assertFalse(vm.notice.value!!.canUndo)
    }

    @Test fun volumeAtTheLimitOnlySaysSo() = runTest {
        val single = Routine(listOf(RoutineDay("A", listOf(entry("press-banca-barra", 1)), 1)), 1)
        val store = FakeRoutineStore(single, profile())
        val vm = viewModel(store)
        vm.adjustVolume(1, VolumeDirection.DOWN)
        assertEquals(single, store.current())
        val notice = vm.notice.value!!
        assertFalse(notice.canUndo)
        assertTrue(notice.text, notice.text.contains("mínimo"))
    }

    @Test fun volumeWithoutProfileSplitsEvenly() = runTest {
        val store = FakeRoutineStore(routine(), null)
        viewModel(store).adjustVolume(1, VolumeDirection.UP)
        assertEquals(7, store.current().find(1)!!.exercises.sumOf { it.sets })
    }

    @Test fun editsARepetitionsValueOnlyWhenItIsValid() = runTest {
        val store = FakeRoutineStore(routine())
        val vm = viewModel(store)
        assertTrue(vm.setReps(1, 0, 1, "10"))
        assertEquals(10, store.current().find(1)!!.exercises[0].plannedSets()[1].reps)
        assertFalse(vm.setReps(1, 0, 1, "0"))
        assertFalse(vm.setReps(1, 0, 1, "51"))
        assertFalse(vm.setReps(1, 0, 1, "abc"))
        assertEquals(10, store.current().find(1)!!.exercises[0].plannedSets()[1].reps)
    }

    @Test fun secondsExercisesAcceptUpToTheHoldLimit() = runTest {
        val plank = Routine(listOf(RoutineDay("A", listOf(entry("plancha", 2)), 1)), 1)
        val store = FakeRoutineStore(plank)
        val vm = viewModel(store)
        assertTrue(vm.setReps(1, 0, 0, "90"))
        assertEquals(90, store.current().find(1)!!.exercises[0].plannedSets()[0].reps)
        assertFalse(vm.setReps(1, 0, 0, "3"))
        assertFalse(vm.setReps(1, 0, 0, "601"))
    }

    @Test fun editsWeightWithDecimalCommaAndBlankMeansNone() = runTest {
        val store = FakeRoutineStore(routine())
        val vm = viewModel(store)
        assertTrue(vm.setWeight(1, 0, 0, "62,5"))
        assertEquals(62.5, store.current().find(1)!!.exercises[0].plannedSets()[0].weightKg!!, 0.0)
        assertFalse(vm.setWeight(1, 0, 0, "501"))
        assertFalse(vm.setWeight(1, 0, 0, "6,"))
        assertEquals(62.5, store.current().find(1)!!.exercises[0].plannedSets()[0].weightKg!!, 0.0)
        assertTrue(vm.setWeight(1, 0, 0, ""))
        assertNull(store.current().find(1)!!.exercises[0].plannedSets()[0].weightKg)
    }

    @Test fun addsAndRemovesPlannedSets() = runTest {
        val store = FakeRoutineStore(routine())
        val vm = viewModel(store)
        vm.addSet(1, 0)
        assertEquals(4, store.current().find(1)!!.exercises[0].sets)
        vm.removeSet(1, 0, 0)
        vm.removeSet(1, 0, 0)
        vm.removeSet(1, 0, 0)
        // Siempre queda una.
        assertEquals(1, store.current().find(1)!!.exercises[0].sets)
    }

    @Test fun startingARoutineTellsTheStoreAndReports() = runTest {
        val store = FakeRoutineStore(routine())
        var started = false
        viewModel(store).start(2) { started = true }
        assertEquals(listOf(2L), store.started)
        assertTrue(started)
    }
}
