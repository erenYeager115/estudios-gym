package com.estudiosgym.app.ui.library

import androidx.lifecycle.SavedStateHandle
import com.estudiosgym.app.domain.training.Equipment
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.LibraryOrder
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val chosen = LibraryFilter(
        query = "press ", groups = setOf(MuscleGroup.CHEST, MuscleGroup.BACK), equipment = setOf(Equipment.BARBELL),
        noEquipment = true, levels = setOf(Level.BEGINNER), ratedOnly = true, order = LibraryOrder.RATING,
    )

    @Test fun theSearchSurvivesRecreation() {
        val saved = SavedStateHandle()
        val first = LibraryViewModel(emptyFlow(), saved)
        assertEquals(LibraryFilter(), first.filter)
        first.update(chosen)
        assertEquals(chosen, LibraryViewModel(emptyFlow(), saved).filter)
    }

    @Test fun clearingRemovesQueryAndFiltersButKeepsTheOrder() {
        val viewModel = LibraryViewModel(emptyFlow(), SavedStateHandle())
        viewModel.update(chosen)
        viewModel.clear()
        assertEquals(LibraryFilter(order = LibraryOrder.RATING), viewModel.filter)
    }

    /** Al volver a la lista las notas ya están: no se vuelve a pasar por «sin cargar» (se perdería la posición). */
    @Test fun theRatingsAreStillThereWhenTheScreenComesBack() = runTest {
        val source = MutableSharedFlow<Map<String, Int>>()
        val viewModel = LibraryViewModel(source, SavedStateHandle())
        assertNull(viewModel.ratings.value)
        val screen = launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.ratings.filterNotNull().first { false } }
        source.emit(mapOf("curl-barra" to 4))
        screen.cancelAndJoin()
        testScheduler.advanceUntilIdle()
        assertEquals(mapOf("curl-barra" to 4), viewModel.ratings.value)
    }
}
