package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.training.TrainingSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    @Test fun theBodyLookIsAnatomyUntilAnotherIsChosen() = runTest {
        val store = InMemorySettingsStore()
        assertEquals(BodyLook.MUSCLES, store.current.bodyLook)
        store.update { it.copy(bodyLook = BodyLook.SKIN) }
        assertEquals(BodyLook.SKIN, store.current.bodyLook)
        assertEquals(BodyLook.SKIN, store.training.first().bodyLook)
    }

    @Test fun theBodyLookTravelsInTheSettingsOfTheBackup() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val saved = json.encodeToString(TrainingSettings(bodyLook = BodyLook.SKIN))
        assertEquals(BodyLook.SKIN, json.decodeFromString<TrainingSettings>(saved).bodyLook)
        // Una copia sin el ajuste, o con un valor que no se entiende, no se pierde entera: vuelve a «Anatomía».
        assertEquals(BodyLook.MUSCLES, json.decodeFromString<TrainingSettings>("{}").bodyLook)
        assertEquals(BodyLook.MUSCLES, json.decodeFromString<TrainingSettings>("""{"bodyLook":"HOLOGRAMA"}""").bodyLook)
        assertEquals(BodyLook.MUSCLES, json.decodeFromString<TrainingSettings>("""{"bodyLook":7}""").bodyLook)
    }
}
