package com.estudiosgym.app.ui.library

import androidx.lifecycle.SavedStateHandle
import com.estudiosgym.app.domain.training.Equipment
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.LibraryOrder
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.MuscleGroup
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryViewModelTest {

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
}
