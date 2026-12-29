package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeTest {

    private val catalog = realCatalog()

    private fun entry(id: String, sets: Int, planned: List<PlannedSet> = emptyList()) =
        RoutineExercise(id, sets, 8, 12, 90, planned)

    private fun day(vararg entries: RoutineExercise) = RoutineDay("A", entries.toList(), 1)

    private fun total(day: RoutineDay) = day.exercises.sumOf { it.sets }

    private fun changed(result: VolumeResult): VolumeResult.Changed {
        assertTrue(result.toString(), result is VolumeResult.Changed)
        return result as VolumeResult.Changed
    }

    // 25 series en 5 ejercicios: 20 % = 5.
    private val base = day(
        entry("press-banca-barra", 5), entry("remo-barra", 5), entry("press-militar-barra", 5),
        entry("curl-barra", 5), entry("elevaciones-laterales", 5),
    )

    @Test fun upAddsTwentyPercentRounded() {
        val result = changed(adjustVolume(base, VolumeDirection.UP, profile(), catalog))
        assertEquals(30, total(result.routine))
        assertEquals(5, result.changes.sumOf { it.deltaSets })
        // Un ejercicio mas pequeño: 7 series * 20 % = 1,4 -> 1.
        val small = day(entry("press-banca-barra", 4), entry("remo-barra", 3))
        assertEquals(8, total(changed(adjustVolume(small, VolumeDirection.UP, profile(), catalog)).routine))
        // Minimo 1 aunque el 20 % sea menos de media serie.
        val tiny = day(entry("press-banca-barra", 2))
        assertEquals(3, total(changed(adjustVolume(tiny, VolumeDirection.UP, profile(), catalog)).routine))
    }

    @Test fun upPrefersPriorityGroups() {
        val two = day(entry("press-banca-barra", 3), entry("curl-barra", 3))
        val result = changed(adjustVolume(two, VolumeDirection.UP, profile(priorities = setOf(MuscleGroup.BICEPS)), catalog))
        // 6 series * 20 % = 1: la serie va al ejercicio de biceps.
        assertEquals(listOf(VolumeChange("curl-barra", 1, 1)), result.changes)
        assertEquals(4, result.routine.exercises[1].sets)
    }

    @Test fun upRespectsCaps() {
        // 6 series por ejercicio como maximo.
        val full = day(entry("press-banca-barra", 6), entry("remo-barra", 5))
        val up = changed(adjustVolume(full, VolumeDirection.UP, profile(), catalog))
        assertEquals(listOf(VolumeChange("remo-barra", 1, 1)), up.changes)
        assertTrue(up.routine.exercises.all { it.sets <= 6 })
        // 10 series directas de un grupo: dos ejercicios de pecho con 5 + 5 no pueden subir.
        val chest = day(entry("press-banca-barra", 5), entry("press-inclinado-barra", 5))
        assertEquals(VolumeResult.AtLimit, adjustVolume(chest, VolumeDirection.UP, profile(), catalog))
    }

    @Test fun upNeverTouchesAdaptedExercises() {
        val shoulder = setOf(PainZone.SHOULDER)
        val p = profile(3, 60, Level.BEGINNER, Gear.BASIC_GYM, pains = shoulder, mildPains = shoulder)
        val days = generateRoutine(p, catalog).days
        assertTrue(days.any { day -> day.exercises.any { it.adaptedFor.isNotEmpty() } })
        days.forEach { start ->
            var day = start
            repeat(10) {
                val result = adjustVolume(day, VolumeDirection.UP, p, catalog)
                if (result is VolumeResult.Changed) day = result.routine
            }
            day.exercises.filter { it.adaptedFor.isNotEmpty() }.forEach { assertEquals(it.exerciseId, 2, it.sets) }
        }
    }

    @Test fun onlyAdaptedExercisesGoDownButNotUp() {
        val gentle = entry("press-suelo-mancuernas", 2).copy(adaptedFor = setOf(PainZone.SHOULDER))
        val only = day(gentle, gentle.copy(exerciseId = "elevaciones-laterales"))
        assertEquals(VolumeResult.AtLimit, adjustVolume(only, VolumeDirection.UP, profile(), catalog))
        assertEquals(3, total(changed(adjustVolume(only, VolumeDirection.DOWN, profile(), catalog)).routine))
    }

    @Test fun downNeverBelowOneSet() {
        val result = changed(adjustVolume(base, VolumeDirection.DOWN, profile(), catalog))
        assertEquals(20, total(result.routine))
        assertTrue(result.changes.all { it.deltaSets < 0 })
        val ones = day(entry("press-banca-barra", 1), entry("remo-barra", 2))
        val down = changed(adjustVolume(ones, VolumeDirection.DOWN, profile(), catalog))
        assertTrue(down.routine.exercises.all { it.sets >= 1 })
        assertEquals(2, total(down.routine))
        // Todo a una serie: no hay nada que bajar.
        assertEquals(
            VolumeResult.AtLimit,
            adjustVolume(day(entry("press-banca-barra", 1), entry("remo-barra", 1)), VolumeDirection.DOWN, profile(), catalog),
        )
    }

    @Test fun atLimitWhenNothingFits() {
        val maxed = day(entry("curl-barra", 6), entry("elevaciones-laterales", 6))
        assertEquals(VolumeResult.AtLimit, adjustVolume(maxed, VolumeDirection.UP, null, catalog))
        assertEquals(VolumeResult.AtLimit, adjustVolume(day(), VolumeDirection.UP, null, catalog))
        assertEquals(VolumeResult.AtLimit, adjustVolume(day(), VolumeDirection.DOWN, null, catalog))
    }

    @Test fun withoutProfileSpreadsEvenly() {
        // 4 ejercicios de 3 series = 12; 20 % = 2,4 -> 2: uno cada uno en orden de la rutina.
        val four = day(entry("press-banca-barra", 3), entry("remo-barra", 3), entry("curl-barra", 3), entry("elevaciones-laterales", 3))
        val up = changed(adjustVolume(four, VolumeDirection.UP, null, catalog))
        assertEquals(listOf(4, 4, 3, 3), up.routine.exercises.map { it.sets })
        // Con 5 ejercicios de 5 (25 -> 5) cada uno sube una.
        val even = changed(adjustVolume(base, VolumeDirection.UP, null, catalog))
        assertEquals(listOf(6, 6, 6, 6, 6), even.routine.exercises.map { it.sets })
    }

    @Test fun plannedSetsFollowSetCount() {
        val planned = listOf(PlannedSet(10, 50.0), PlannedSet(8, 55.0), PlannedSet(6, 60.0))
        val d = day(entry("press-banca-barra", 3, planned))
        val up = changed(adjustVolume(d, VolumeDirection.UP, null, catalog)).routine.exercises.single()
        assertEquals(4, up.sets)
        assertEquals(planned + PlannedSet(6, 60.0), up.planned)
        val three = day(entry("press-banca-barra", 5, planned + planned.take(2)), entry("remo-barra", 5))
        val down = changed(adjustVolume(three, VolumeDirection.DOWN, null, catalog)).routine.exercises
        assertTrue(down.all { it.planned.isEmpty() || it.planned.size == it.sets })
        // Sin series previstas, se queda vacio.
        assertTrue(down[1].planned.isEmpty())
    }

    @Test fun alternativesWithoutProfileUseWholeCatalog() {
        val bench = catalog.find("press-banca-barra")!!
        val homeOnly = alternatives(bench, catalog, profile(gear = Gear.BODYWEIGHT))
        val withoutProfile = alternatives(bench, catalog, null)
        val all = alternativesAnyEquipment(bench, catalog)
        assertTrue(homeOnly.size < withoutProfile.size)
        assertEquals(withoutProfile, all)
        assertFalse(bench in all)
        assertTrue(all.all { it.primary.any(bench.primary::contains) })
        assertEquals(bench.pattern, all.first().pattern)
    }
}
