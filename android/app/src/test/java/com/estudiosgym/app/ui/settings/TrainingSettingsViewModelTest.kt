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
        ).sanitized()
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

    @Test fun theBarCanBeChosen() = runTest {
        val store = InMemorySettingsStore()
        val vm = TrainingSettingsViewModel(store)
        vm.setBarKg(15.0)
        assertEquals(15.0, store.current.barKg, 0.0)
        // Una barra que no existe vuelve a la de fábrica.
        vm.setBarKg(17.0)
        assertEquals(20.0, vm.settings.value.barKg, 0.0)
    }

    @Test fun platesAreToggledAndKeptSortedWithAtLeastOne() = runTest {
        val store = InMemorySettingsStore()
        val vm = TrainingSettingsViewModel(store)
        vm.setPlateAvailable(25.0, false)
        vm.setPlateAvailable(0.5, true)
        assertEquals(listOf(20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 0.5), vm.settings.value.availablePlates)
        // Poner uno que ya está no lo duplica.
        vm.setPlateAvailable(20.0, true)
        assertEquals(7, vm.settings.value.availablePlates.size)
        // El último disco no se puede quitar: la calculadora siempre tiene alguno.
        listOf(20.0, 15.0, 10.0, 5.0, 2.5, 1.25).forEach { vm.setPlateAvailable(it, false) }
        vm.setPlateAvailable(0.5, false)
        assertEquals(listOf(0.5), vm.settings.value.availablePlates)
    }

    @Test fun theSmallestPlateYouHaveAlsoSetsTheRoundingPlate() = runTest {
        val store = InMemorySettingsStore()
        val vm = TrainingSettingsViewModel(store)
        assertEquals(1.25, store.current.smallestPlateKg, 0.0)
        vm.setPlateAvailable(1.25, false)
        assertEquals(2.5, store.current.smallestPlateKg, 0.0)
        vm.setPlateAvailable(1.0, true)
        assertEquals(1.0, store.current.smallestPlateKg, 0.0)
        // Si el más pequeño es de los grandes no hay disco de ajuste que cambiar: se queda el que había.
        listOf(1.0, 2.5).forEach { vm.setPlateAvailable(it, false) }
        assertEquals(5.0, vm.settings.value.availablePlates.last(), 0.0)
        assertEquals(2.5, store.current.smallestPlateKg, 0.0)
        // Lo que se enseña y lo que se usa para redondear es siempre el más pequeño de los discos marcados.
        assertEquals(5.0, vm.settings.value.smallestAvailableKg, 0.0)
        assertEquals(10.0, vm.settings.value.barbellStepKg, 0.0)
    }

    @Test fun theSettingsPlateChoiceAdjustsTheAvailablePlates() = runTest {
        val store = InMemorySettingsStore()
        val vm = TrainingSettingsViewModel(store)
        vm.setSmallestPlateKg(2.5)
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5), store.current.availablePlates)
        vm.setSmallestPlateKg(0.5)
        assertEquals(0.5, store.current.smallestAvailableKg, 0.0)
        assertEquals(0.5, store.current.smallestPlateKg, 0.0)
        vm.setSmallestPlateKg(1.25)
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25), store.current.availablePlates)
    }
}
