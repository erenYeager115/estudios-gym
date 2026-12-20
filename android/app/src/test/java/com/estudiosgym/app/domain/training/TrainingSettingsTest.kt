package com.estudiosgym.app.domain.training

import java.time.DayOfWeek
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingSettingsTest {

    @Test fun defaultsMatchTheDesign() {
        val s = TrainingSettings()
        assertEquals(120, s.defaultRestSeconds)
        assertEquals(true, s.autoStartRest)
        assertEquals(true, s.restVibrate)
        assertEquals(false, s.restSound)
        assertEquals(true, s.keepScreenOn)
        assertEquals(true, s.showSuggestions)
        assertEquals(1.25, s.smallestPlateKg, 0.0)
        assertEquals(3, s.staleHours)
        assertEquals(true, s.weekStartsMonday)
        assertEquals(DayOfWeek.MONDAY, s.firstDayOfWeek)
        assertEquals(3L * 60 * 60 * 1000, s.staleMs)
        assertEquals(2.5, s.barbellStepKg, 0.0)
    }

    @Test fun sundayStart() = assertEquals(DayOfWeek.SUNDAY, TrainingSettings(weekStartsMonday = false).firstDayOfWeek)

    @Test fun staleMsFollowsTheHours() {
        assertEquals(6L * 3_600_000, TrainingSettings(staleHours = 6).staleMs)
        assertEquals(2L * 3_600_000, TrainingSettings(staleHours = 2).staleMs)
    }

    @Test fun sanitizedFixesOutOfRangeValues() {
        val fixed = TrainingSettings(defaultRestSeconds = 5000, smallestPlateKg = 7.0, staleHours = 99).sanitized()
        assertEquals(300, fixed.defaultRestSeconds)
        assertEquals(1.25, fixed.smallestPlateKg, 0.0)
        assertEquals(3, fixed.staleHours)
        assertEquals(60, TrainingSettings(defaultRestSeconds = -10).sanitized().defaultRestSeconds)
        // Un descanso que no cae en un paso de 15 s se acerca al más próximo.
        assertEquals(135, TrainingSettings(defaultRestSeconds = 133).sanitized().defaultRestSeconds)
    }

    @Test fun validValuesAreKept() {
        val s = TrainingSettings(defaultRestSeconds = 90, smallestPlateKg = 1.25, staleHours = 6, weekStartsMonday = false)
        assertEquals(s, s.sanitized())
        PLATE_OPTIONS_KG.forEach { assertEquals(it, TrainingSettings(smallestPlateKg = it).sanitized().smallestPlateKg, 0.0) }
        STALE_HOURS_OPTIONS.forEach { assertEquals(it, TrainingSettings(staleHours = it).sanitized().staleHours) }
    }

    @Test fun serializationRoundTripsAndToleratesMissingFields() {
        val json = Json { ignoreUnknownKeys = true }
        val s = TrainingSettings(defaultRestSeconds = 180, restSound = true, weekStartsMonday = false)
        assertEquals(s, json.decodeFromString<TrainingSettings>(json.encodeToString(s)))
        // Una copia de otra versión: faltan campos (valen los de fábrica) y sobra uno.
        assertEquals(TrainingSettings(staleHours = 4), json.decodeFromString<TrainingSettings>("""{"staleHours":4,"futuro":1}"""))
    }

    @Test fun theBarDefaultsTo20AndOnlyKnownBarsAreKept() {
        assertEquals(20.0, TrainingSettings().barKg, 0.0)
        BAR_OPTIONS_KG.forEach { assertEquals(it, TrainingSettings(barKg = it).sanitized().barKg, 0.0) }
        assertEquals(listOf(10.0, 15.0, 20.0), BAR_OPTIONS_KG)
        assertEquals(20.0, TrainingSettings(barKg = 17.0).sanitized().barKg, 0.0)
        assertEquals(20.0, TrainingSettings(barKg = Double.NaN).sanitized().barKg, 0.0)
        // Una copia sin el campo trae la barra de 20 kg.
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(20.0, json.decodeFromString<TrainingSettings>("""{"staleHours":4}""").barKg, 0.0)
    }

    @Test fun availablePlatesDefaultToTheUsualSetAndAreCleaned() {
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25), TrainingSettings().availablePlates)
        // Desordenados, repetidos o desconocidos: se queda lo válido, de mayor a menor.
        val messy = TrainingSettings(availablePlates = listOf(5.0, 20.0, 3.3, 5.0, -1.0, 1.25)).sanitized()
        assertEquals(listOf(20.0, 5.0, 1.25), messy.availablePlates)
        // Sin ninguno válido, los de fábrica.
        assertEquals(DEFAULT_PLATES_KG, TrainingSettings(availablePlates = listOf(3.3, 0.0)).sanitized().availablePlates)
        assertEquals(DEFAULT_PLATES_KG, TrainingSettings(availablePlates = emptyList()).sanitized().availablePlates)
        // Lo ya válido no cambia.
        val ok = TrainingSettings(availablePlates = listOf(20.0, 10.0, 1.0, 0.5), smallestPlateKg = 0.5)
        assertEquals(ok, ok.sanitized())
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(ok, json.decodeFromString<TrainingSettings>(json.encodeToString(ok)))
        // Una copia sin el campo trae los de fábrica.
        assertEquals(DEFAULT_PLATES_KG, json.decodeFromString<TrainingSettings>("""{"staleHours":4}""").availablePlates)
    }

    @Test fun oldSettingsWithOnlyTheSmallestPlateKeepTheirStep() {
        // Una copia o unas preferencias viejas: solo traen el disco más pequeño.
        val old = TrainingSettings(smallestPlateKg = 2.5).sanitized()
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5), old.availablePlates)
        assertEquals(5.0, old.barbellStepKg, 0.0)
        assertEquals(2.5, old.smallestAvailableKg, 0.0)
        val fine = TrainingSettings(smallestPlateKg = 0.5).sanitized()
        assertEquals(0.5, fine.smallestAvailableKg, 0.0)
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 0.5), fine.availablePlates)
        // Ya sanitizado no cambia más.
        assertEquals(old, old.sanitized())
        assertEquals(fine, fine.sanitized())
    }

    @Test fun theSmallestPlateAlwaysFollowsTheAvailableOnes() {
        val s = TrainingSettings(availablePlates = listOf(20.0, 10.0, 1.0), smallestPlateKg = 2.5).sanitized()
        assertEquals(1.0, s.smallestPlateKg, 0.0)
        assertEquals(2.0, s.barbellStepKg, 0.0)
        // Si el más pequeño es de los grandes, el paso sale de él.
        val big = TrainingSettings(availablePlates = listOf(25.0, 20.0, 5.0)).sanitized()
        assertEquals(10.0, big.barbellStepKg, 0.0)
    }

    @Test fun followingTheGoalIsTheDefaultAndOffUsesTheValueLiterally() {
        val s = TrainingSettings()
        assertEquals(true, s.restFollowsGoal)
        assertEquals(null, s.newExerciseRestSeconds)
        // Con el interruptor apagado, 120 s es 120 s (no «según objetivo»).
        assertEquals(120, s.copy(restFollowsGoal = false).newExerciseRestSeconds)
        assertEquals(90, s.copy(restFollowsGoal = false, defaultRestSeconds = 90).newExerciseRestSeconds)
        // Una copia sin el campo lo trae encendido.
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(true, json.decodeFromString<TrainingSettings>("""{"defaultRestSeconds":90}""").restFollowsGoal)
    }

    @Test fun restOverridesTheGoalSchemeOnlyWhenChosen() {
        val strength = repScheme(Goal.STRENGTH, compound = true)
        assertEquals(180, strength.withDefaultRest(null).restSeconds)
        assertEquals(120, strength.withDefaultRest(120).restSeconds)
        assertEquals(90, strength.withDefaultRest(90).restSeconds)
        assertEquals(strength.repMin, strength.withDefaultRest(90).repMin)
    }
}
