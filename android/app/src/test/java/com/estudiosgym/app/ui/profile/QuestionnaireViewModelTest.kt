package com.estudiosgym.app.ui.profile

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.QuestionnaireStore
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.profile
import com.estudiosgym.app.domain.training.realCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeQuestionnaireStore(saved: UserProfile?) : QuestionnaireStore {
    override val profile: Flow<UserProfile?> = MutableStateFlow(saved)
    override val bodyWeights: Flow<List<BodyWeight>> = MutableStateFlow(emptyList())
    val onlyProfiles = mutableListOf<UserProfile>()
    val appended = mutableListOf<Pair<UserProfile, List<RoutineDay>>>()
    override suspend fun saveProfileOnly(profile: UserProfile) { onlyProfiles += profile }
    override suspend fun saveProfileAndAppendRoutines(profile: UserProfile, generated: List<RoutineDay>) {
        appended += profile to generated
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionnaireViewModelTest {

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(store: FakeQuestionnaireStore, editing: Boolean) =
        QuestionnaireViewModel(store, realCatalog(), editing).also { vm ->
            vm.answer { it.copy(accepted = true) }
            var guard = 0
            while (vm.state.value.preview == null && guard++ < 40) vm.next()
            assertNotNull("no se llegó a la vista previa", vm.state.value.preview)
        }

    @Test fun answersOnlySavesTheProfileAndNoRoutines() = runTest {
        val store = FakeQuestionnaireStore(profile())
        var saved = false
        viewModel(store, editing = true).saveAnswersOnly { saved = true }
        assertEquals(1, store.onlyProfiles.size)
        assertTrue(store.appended.isEmpty())
        assertTrue(saved)
    }

    @Test fun saveAppendsTheGeneratedRoutinesAndTheProfile() = runTest {
        val store = FakeQuestionnaireStore(profile())
        var saved = false
        viewModel(store, editing = true).save { saved = true }
        assertTrue(store.onlyProfiles.isEmpty())
        assertEquals(1, store.appended.size)
        assertTrue(store.appended[0].second.isNotEmpty())
        assertTrue(saved)
    }

    @Test fun editingKeepsHowMuchEachZoneHurts() = runTest {
        val saved = profile(pains = setOf(PainZone.SHOULDER, PainZone.KNEE), mildPains = setOf(PainZone.SHOULDER))
        val store = FakeQuestionnaireStore(saved)
        viewModel(store, editing = true).saveAnswersOnly {}
        assertEquals(setOf(PainZone.SHOULDER), store.onlyProfiles.single().mildPains)
        assertEquals(setOf(PainZone.SHOULDER, PainZone.KNEE), store.onlyProfiles.single().pains)
    }

    @Test fun proposeRoutineKeepsAppendingStraightAway() = runTest {
        val store = FakeQuestionnaireStore(profile())
        val vm = viewModel(store, editing = false)
        assertEquals(false, vm.editingAnswers)
        vm.save {}
        assertEquals(1, store.appended.size)
        assertTrue(store.onlyProfiles.isEmpty())
    }
}
