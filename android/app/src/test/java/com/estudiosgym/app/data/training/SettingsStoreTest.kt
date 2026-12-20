package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.TrainingSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {

    @Test fun startsWithDefaultsAndAppliesChangesOnTheLatestValue() = runTest {
        val store = InMemorySettingsStore()
        assertEquals(TrainingSettings(), store.training.first())
        store.update { it.copy(showSuggestions = false) }
        store.update { it.copy(staleHours = 6) }
        // El segundo cambio no pisa el primero.
        assertEquals(TrainingSettings(showSuggestions = false, staleHours = 6), store.current)
    }

    @Test fun invalidValuesNeverGetStored() = runTest {
        val store = InMemorySettingsStore()
        store.update { it.copy(defaultRestSeconds = 9999, smallestPlateKg = 3.3) }
        assertEquals(300, store.current.defaultRestSeconds)
        assertEquals(1.25, store.current.smallestPlateKg, 0.0)
    }
}
