package com.estudiosgym.app.ui.settings

import com.estudiosgym.app.data.training.InMemorySettingsStore
import com.estudiosgym.app.domain.training.TrainingSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrainingSettingsViewModelTest {

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun exposesDefaultsAndSavesEachChange() = runTest {
        val store = InMemorySettingsStore()
        val vm = TrainingSettingsViewModel(store)
        assertEquals(TrainingSettings(), vm.settings.value)

        vm.setAutoStartRest(false)
        vm.setRestVibrate(false)
        vm.setRestSound(true)
        vm.setKeepScreenOn(false)
        vm.setShowSuggestions(false)
        vm.setSmallestPlateKg(2.5)
        vm.setStaleHours(6)
        vm.setWeekStartsMonday(false)
        val expected = TrainingSettings(
            autoStartRest = false, restVibrate = false, restSound = true, keepScreenOn = false,
            showSuggestions = false, smallestPlateKg = 2.5, staleHours = 6, weekStartsMonday = false,
        )
        assertEquals(expected, store.current)
        assertEquals(expected, vm.settings.value)
    }

    @Test fun restStepsOf15SecondsStayBetween60And300() = runTest {
        val vm = TrainingSettingsViewModel(InMemorySettingsStore())
        vm.stepRest(1)
        assertEquals(135, vm.settings.value.defaultRestSeconds)
        repeat(30) { vm.stepRest(1) }
        assertEquals(300, vm.settings.value.defaultRestSeconds)
        repeat(30) { vm.stepRest(-1) }
        assertEquals(60, vm.settings.value.defaultRestSeconds)
    }
}
