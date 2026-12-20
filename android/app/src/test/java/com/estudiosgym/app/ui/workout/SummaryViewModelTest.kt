package com.estudiosgym.app.ui.workout

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.parseStandards
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.realCatalog
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModelTest {
    private val catalog = realCatalog()
    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())
    private val minute = 60_000L
    private val start = 1_000_000_000_000L

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun saved(
        id: Long, routineId: Long? = 1, name: String = "Torso A", startedAt: Long = start, reps: Int = 5, sets: Int = 2, endMin: Long = 60,
    ) = SessionDetail(
        SessionHeader(id, Instant.ofEpochMilli(startedAt), Instant.ofEpochMilli(startedAt + endMin * minute), 0, name, null, routineId, null, 0),
        listOf(
            SessionExercise(
                1, "press-banca-barra", Measure.REPS, 8, 12, sets, 90, null, false, null,
                List(sets) { SessionSet(it.toLong(), 100.0, reps, false, true) },
            ),
        ),
    )

    private fun store(vararg sessions: SessionDetail, routines: Routine = Routine(listOf(RoutineDay("Torso A", emptyList(), 1)), 1)) =
        FakeWorkoutStore(routine = routines).also { s -> sessions.forEach { s.saved[it.header.id] = it } }

    private fun TestScopeVm(store: FakeWorkoutStore, id: Long, fresh: Boolean = false) =
        SummaryViewModel(id, store, standards, catalog, fresh, dispatcher = Dispatchers.Unconfined)

    private fun SummaryViewModel.ready() = (state.value as SummaryState.Ready).content

    @Test fun summaryTakesItsNumbersFromWorkoutStats() = runTest {
        val s = store(saved(5, routineId = null))
        // El resumen básico del almacén dice 100 kg; las cifras buenas salen de las series guardadas: 2 × 100 kg × 5.
        val content = TestScopeVm(s, 5).ready()
        assertEquals(1000.0, content.stats.tonnageKg, 1e-9)
        assertEquals(2, content.stats.workSets)
        assertEquals(10, content.stats.reps)
        assertEquals(60 * minute, content.stats.activeMs)
        assertEquals(mapOf(MuscleGroup.CHEST to 1000.0), content.stats.tonnageByGroup)
        assertEquals("Torso A", content.title)
    }

    @Test fun summaryCarriesTheNotes() = runTest {
        val base = saved(5)
        val withNotes = base.copy(
            header = base.header.copy(note = "Dormí poco\nme molestó el hombro"),
            exercises = base.exercises.map { it.copy(note = "agarre cerrado") },
        )
        val content = TestScopeVm(store(withNotes), 5).ready()
        assertEquals("Dormí poco\nme molestó el hombro", content.sessionNote)
        assertEquals(listOf(ExerciseNote("press-banca-barra", "agarre cerrado")), content.exerciseNotes)
    }

    @Test fun summaryWithoutNotesHasNone() = runTest {
        val content = TestScopeVm(store(saved(5)), 5).ready()
        assertNull(content.sessionNote)
        assertEquals(emptyList<ExerciseNote>(), content.exerciseNotes)
    }

    @Test fun comparesWithThePreviousWorkoutOfTheSameRoutine() = runTest {
        val s = store(saved(5, startedAt = start), saved(2, startedAt = start - 7 * 24 * 60 * minute, sets = 1, endMin = 50))
        s.previous[1] = 2
        val comparison = TestScopeVm(s, 5).ready().comparison
        assertNotNull(comparison)
        assertEquals(500.0, comparison!!.tonnageDeltaKg, 1e-9)
        assertEquals(10 * minute, comparison.activeDeltaMs)
        assertEquals(1, comparison.setsDelta)
        assertTrue("previous:1" in s.calls)
    }

    @Test fun noComparisonWhenThereIsNoPreviousWorkout() = runTest {
        val s = store(saved(5))
        assertNull(TestScopeVm(s, 5).ready().comparison)
    }

    @Test fun freeWorkoutNeverLooksForAPreviousOne() = runTest {
        val s = store(saved(5, routineId = null, name = "Entreno libre"))
        s.previous[1] = 2
        val content = TestScopeVm(s, 5).ready()
        assertNull(content.comparison)
        assertEquals("Entreno libre", content.title)
        assertTrue(s.calls.none { it.startsWith("previous") })
    }

    @Test fun deletedRoutineHasNoComparisonButKeepsItsName() = runTest {
        val s = store(saved(5, name = "Torso viejo"), saved(2, name = "Torso viejo"), routines = Routine(emptyList(), 1))
        s.previous[1] = 2
        val content = TestScopeVm(s, 5).ready()
        assertNull(content.comparison)
        assertEquals("Torso viejo", content.title)
    }

    @Test fun bodyWeightUsedIsTheOneBeforeTheWorkout() = runTest {
        val pullUps = SessionExercise(1, "dominada-pronacion", Measure.REPS, 8, 12, 1, 90, null, false, null, listOf(SessionSet(1, null, 10, false, true)))
        val base = saved(5, routineId = null)
        val s = store(base.copy(exercises = listOf(pullUps)))
        s.log = TrainingLog(
            emptyList(),
            listOf(BodyWeight(2, Instant.ofEpochMilli(start + 3 * minute), 60.0), BodyWeight(1, Instant.ofEpochMilli(start - minute), 80.0)),
            null,
        )
        assertEquals(800.0, TestScopeVm(s, 5).ready().stats.tonnageKg, 1e-9)
    }

    @Test fun freshFlagComesFromHowTheSummaryWasOpened() = runTest {
        val s = store(saved(5))
        assertTrue(TestScopeVm(s, 5, fresh = true).ready().fresh)
        assertFalse(TestScopeVm(s, 5, fresh = false).ready().fresh)
        // Al reabrirlo desde el historial no se anuncian subidas de rango.
        assertTrue(TestScopeVm(s, 5, fresh = false).ready().rankUps.isEmpty())
    }

    @Test fun missingWorkoutIsReported() = runTest {
        val s = store()
        assertTrue(TestScopeVm(s, 77).state.value is SummaryState.NotFound)
    }

    @Test fun failuresAreReportedInsteadOfCrashing() = runTest {
        val s = store(saved(5))
        s.failLoading = true
        assertTrue(TestScopeVm(s, 5).state.value is SummaryState.NotFound)
    }
}
