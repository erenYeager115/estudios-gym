package com.estudiosgym.app.ui.tools

import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.realCatalog
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModelTest {

    private val catalog = realCatalog()
    private val day = LocalDate.of(2026, 11, 2)

    private fun log(vararg entries: LoggedExercise) = TrainingLog(entries.toList(), emptyList(), null)

    private fun bench(weightKg: Double, reps: Int, date: LocalDate = day, session: Long = 1) =
        LoggedExercise(session, date, "press-banca-barra", Measure.REPS, 80.0, listOf(SetLog(weightKg, reps)))

    @Test fun startsUnloadedAndThenShowsTheRecords() = runTest(UnconfinedTestDispatcher()) {
        val source = MutableStateFlow(log(bench(80.0, 5)))
        val vm = RecordsViewModel(source, catalog)
        assertFalse(vm.state.value.loaded)
        backgroundScope.launch { vm.state.collect {} }
        val state = vm.state.first { it.loaded }
        assertEquals(1, state.records.size)
        assertEquals(93.5, state.records.single().oneRm!!.value, 0.0)
        assertEquals(state.records, state.withOneRm)
    }

    @Test fun anEmptyHistoryIsLoadedWithoutRecords() = runTest(UnconfinedTestDispatcher()) {
        val vm = RecordsViewModel(MutableStateFlow(log()), catalog)
        backgroundScope.launch { vm.state.collect {} }
        val state = vm.state.first { it.loaded }
        assertTrue(state.records.isEmpty())
    }

    @Test fun followsNewWorkouts() = runTest(UnconfinedTestDispatcher()) {
        val source = MutableStateFlow(log(bench(60.0, 8)))
        val vm = RecordsViewModel(source, catalog)
        backgroundScope.launch { vm.state.collect {} }
        assertEquals(76.0, vm.state.first { it.loaded }.records.single().oneRm!!.value, 0.0)
        source.value = log(bench(60.0, 8), bench(100.0, 3, day.plusDays(7), session = 2))
        val better = vm.state.first { it.records.singleOrNull()?.oneRm?.value == 110.0 }
        assertEquals(day.plusDays(7), better.records.single().oneRm!!.date)
    }

    @Test fun onlyExercisesWithAnEstimatedOneRmCanBePickedForPercentages() = runTest(UnconfinedTestDispatcher()) {
        val timed = LoggedExercise(1, day, "plancha", Measure.SECONDS, 80.0, listOf(SetLog(0.0, 60)))
        val vm = RecordsViewModel(MutableStateFlow(log(bench(80.0, 5), timed)), catalog)
        backgroundScope.launch { vm.state.collect {} }
        val state = vm.state.first { it.loaded }
        assertEquals(2, state.records.size)
        assertEquals(listOf("press-banca-barra"), state.withOneRm.map { it.exerciseId })
    }

    @Test fun machineExercisesAreNotOfferedForPercentages() = runTest(UnconfinedTestDispatcher()) {
        val machine = catalog.all.first { it.load == com.estudiosgym.app.domain.training.LoadType.MACHINE && it.measure == Measure.REPS }
        val entry = LoggedExercise(1, day, machine.id, Measure.REPS, 80.0, listOf(SetLog(100.0, 8)))
        val vm = RecordsViewModel(MutableStateFlow(log(bench(80.0, 5), entry)), catalog)
        backgroundScope.launch { vm.state.collect {} }
        val state = vm.state.first { it.loaded }
        assertEquals(2, state.records.size)
        assertEquals(listOf("press-banca-barra"), state.withOneRm.map { it.exerciseId })
    }
}
