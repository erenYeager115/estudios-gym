package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineEditTest {

    private val catalog = realCatalog()
    private val bench = catalog.find("press-banca-barra")!!
    private val dumbbells = catalog.find("press-banca-mancuernas")!!
    private val laterals = catalog.find("elevaciones-laterales")!!
    private val plank = catalog.find("plancha")!!

    private val benchEntry = RoutineExercise(bench.id, 4, 5, 8, 180)
    private val routine = Routine(listOf(RoutineDay("A", listOf(benchEntry), 1), RoutineDay("B", emptyList(), 2)))

    @Test fun addUsesGoalScheme() {
        val added = routine.addExercise(2L, laterals, Goal.MUSCLE).days[1].exercises.single()
        assertEquals(RoutineExercise(laterals.id, 3, 10, 15, repScheme(Goal.MUSCLE, false).restSeconds), added)
        val hold = routine.addExercise(2L, plank, Goal.MUSCLE).days[1].exercises.single()
        assertEquals(repScheme(Goal.MUSCLE, false, Measure.SECONDS).repMax, hold.repMax)
        assertEquals(routine, routine.addExercise(9L, laterals, Goal.MUSCLE))
    }

    @Test fun moveOutOfRangeDoesNothing() {
        val two = routine.addExercise(1L, laterals, Goal.MUSCLE)
        assertEquals(listOf(laterals.id, bench.id), two.moveExercise(1L, 1, 0).days[0].exercises.map { it.exerciseId })
        assertEquals(two, two.moveExercise(1L, 0, -1))
        assertEquals(two, two.moveExercise(1L, 1, 2))
        assertEquals(two, two.moveExercise(7L, 0, 1))
    }

    @Test fun replaceKeepsSets() {
        val same = routine.replaceExercise(1L, 0, dumbbells, Goal.MUSCLE, catalog).days[0].exercises.single()
        assertEquals(benchEntry.copy(exerciseId = dumbbells.id), same)
        val other = routine.replaceExercise(1L, 0, laterals, Goal.MUSCLE, catalog).days[0].exercises.single()
        assertEquals(4, other.sets)
        assertEquals(10, other.repMin)
        val hold = routine.replaceExercise(1L, 0, plank, Goal.MUSCLE, catalog).days[0].exercises.single()
        assertEquals(repScheme(Goal.MUSCLE, false, Measure.SECONDS).repMin, hold.repMin)
    }

    @Test fun updateClampsToLimits() {
        fun update(entry: RoutineExercise) = routine.updateExercise(1L, 0, entry, catalog).days[0].exercises.single()
        assertEquals(RoutineExercise(bench.id, 10, 50, 50, 600), update(RoutineExercise(bench.id, 99, 70, 3, 9000)))
        assertEquals(RoutineExercise(bench.id, 1, 1, 1, 0), update(RoutineExercise(bench.id, 0, -4, 0, -1)))
        val holds = routine.replaceExercise(1L, 0, plank, Goal.MUSCLE, catalog)
        val hold = holds.updateExercise(1L, 0, RoutineExercise(plank.id, 3, 0, 9999, 60), catalog).days[0].exercises.single()
        assertEquals(5, hold.repMin)
        assertEquals(600, hold.repMax)
    }

    @Test fun removingLastExerciseLeavesEmptyDay() {
        val empty = routine.removeExercise(1L, 0)
        assertEquals(2, empty.days.size)
        assertTrue(empty.days[0].exercises.isEmpty())
        assertEquals(routine, routine.removeExercise(1L, 5))
    }

    @Test fun alternativesShareAPrimaryMuscleAndRespectProfile() {
        val home = profile(gear = Gear.HOME_DUMBBELLS)
        val found = alternatives(bench, catalog, home)
        assertTrue(found.isNotEmpty())
        assertFalse(bench in found)
        assertTrue(found.all { eligible(it, home) && it.primary.any(bench.primary::contains) })
        assertEquals(bench.pattern, found.first().pattern)
        // Sin perfil (tras importar una copia) valen todos.
        assertTrue(alternatives(dumbbells, catalog, null).any { it.id == bench.id })
    }

    @Test fun newExercisesUseTheChosenDefaultRest() {
        // Sin descanso elegido (según objetivo) manda el del objetivo.
        val factory = routine.addExercise(2L, laterals, Goal.MUSCLE, null).days[1].exercises.single()
        assertEquals(repScheme(Goal.MUSCLE, false).restSeconds, factory.restSeconds)
        // Con otro, el elegido; el rango de repeticiones sigue el objetivo.
        val custom = routine.addExercise(2L, laterals, Goal.MUSCLE, 75).days[1].exercises.single()
        assertEquals(75, custom.restSeconds)
        assertEquals(repScheme(Goal.MUSCLE, false).repMax, custom.repMax)
        // Cambiar por otro tipo de ejercicio (de básico a aislamiento) también usa el elegido; el mismo tipo conserva el suyo.
        val other = routine.replaceExercise(1L, 0, laterals, Goal.MUSCLE, catalog, 75).days[0].exercises.single()
        assertEquals(75, other.restSeconds)
        val same = routine.replaceExercise(1L, 0, dumbbells, Goal.MUSCLE, catalog, 75).days[0].exercises.single()
        assertEquals(180, same.restSeconds)
    }

    private val gentleEntry =
        RoutineExercise("press-suelo-mancuernas", 2, 12, 15, 90, adaptedFor = setOf(PainZone.SHOULDER))
    private val gentleRoutine = Routine(listOf(RoutineDay("A", listOf(gentleEntry), 1)))

    private fun swapped(exercise: Exercise) =
        gentleRoutine.replaceExercise(1L, 0, exercise, Goal.MUSCLE, catalog).days[0].exercises.single()

    @Test fun swappingBetweenGentleExercisesKeepsTheAdaptation() =
        assertEquals(gentleEntry.copy(exerciseId = laterals.id, repMin = 15, repMax = 20), swapped(laterals))

    @Test fun swappingOutOfAGentleExerciseGoesBackToNormal() =
        assertEquals(RoutineExercise(dumbbells.id, 3, 6, 10, 150), swapped(dumbbells))

    private fun swappedFrom(id: String, zones: Set<PainZone>, to: String): RoutineExercise {
        val entry = RoutineExercise(id, 2, 12, 15, 90, adaptedFor = zones)
        return Routine(listOf(RoutineDay("A", listOf(entry), 1)))
            .replaceExercise(1L, 0, catalog.find(to)!!, Goal.MUSCLE, catalog).days[0].exercises.single()
    }

    @Test fun onlyTheZonesTheNewExerciseLoadsAreKept() {
        assertEquals(
            RoutineExercise("press-suelo-mancuernas", 2, 12, 15, 90, adaptedFor = setOf(PainZone.SHOULDER)),
            swappedFrom("flexiones-inclinadas", setOf(PainZone.SHOULDER, PainZone.WRIST), "press-suelo-mancuernas"),
        )
        assertEquals(
            setOf(PainZone.LOWER_BACK),
            swappedFrom("hip-thrust-mancuerna", setOf(PainZone.HIP, PainZone.LOWER_BACK), "pull-through").adaptedFor,
        )
    }

    @Test fun editingSetsAndRangeKeepsTheLabel() {
        val edited = gentleRoutine.updateExercise(1L, 0, gentleEntry.copy(sets = 3), catalog).days[0].exercises.single()
        assertEquals(gentleEntry.copy(sets = 3), edited)
    }
}
