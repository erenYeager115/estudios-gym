package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratorTest {

    private val catalog = realCatalog()

    private fun names(p: UserProfile) = generateRoutine(p, catalog).days.map { it.name.substringAfter("· ") }

    @Test
    fun allCombinationsRespectConstraints() {
        val painSets = listOf(emptySet<PainZone>()) + PainZone.entries.map { setOf(it) } + setOf(PainZone.entries.toSet())
        for (days in 2..6) for (minutes in listOf(30, 45, 60, 75, 90)) for (level in Level.entries)
            for (gear in Gear.entries) for (goal in Goal.entries) for (pains in painSets) {
                val p = profile(days, minutes, level, gear, goal, pains)
                val routine = generateRoutine(p, catalog)
                assertEquals("$p", days, routine.days.size)
                routine.days.forEach { day ->
                    assertTrue("$p ${estimateMinutes(day, catalog)}", estimateMinutes(day, catalog) <= minutes)
                    assertTrue("$p", day.exercises.all { eligible(catalog.find(it.exerciseId)!!, p) })
                    assertEquals("$p", day.exercises.size, day.exercises.map { it.exerciseId }.toSet().size)
                }
                val planned = weeklySets(routine, catalog)
                val targets = weeklyTargets(p)
                routineWarnings(routine, p, catalog).forEach { warning ->
                    when (warning) {
                        is RoutineWarning.Shortfall ->
                            assertTrue("$p $warning", (planned[warning.group] ?: 0.0) < targets.getValue(warning.group) - 1)
                        is RoutineWarning.NoExercise ->
                            assertEquals("$p $warning", 0.0, planned[warning.group] ?: 0.0, 0.0)
                    }
                }
            }
    }

    @Test
    fun splitMatchesTable() {
        assertEquals(List(3) { "Cuerpo completo" }, names(profile(days = 3, level = Level.BEGINNER)))
        assertEquals(listOf("Torso", "Pierna", "Cuerpo completo"), names(profile(days = 3)))
        assertEquals(listOf("Torso", "Pierna", "Empuje", "Tirón", "Pierna"), names(profile(days = 5)))
        assertEquals(listOf("Empuje", "Tirón", "Pierna", "Empuje", "Tirón", "Pierna"), names(profile(days = 6)))
        assertTrue(generateRoutine(profile(days = 2), catalog).days[0].name.startsWith("Día A · "))
    }

    @Test
    fun sameProfileGivesSameRoutine() = assertEquals(generateRoutine(profile(), catalog), generateRoutine(profile(), catalog))

    private fun sets(p: UserProfile, group: MuscleGroup) = weeklySets(generateRoutine(p, catalog), catalog)[group] ?: 0.0

    @Test
    fun priorityGroupGetsAtLeastAsManySets() {
        val without = sets(profile(), MuscleGroup.BICEPS)
        val with = sets(profile(priorities = setOf(MuscleGroup.BICEPS)), MuscleGroup.BICEPS)
        assertTrue("$with < $without", with >= without)
        assertTrue("$with", with >= 12.0)
    }

    @Test
    fun shortSessionsStillFavourPriorities() {
        val p = profile(days = 2, minutes = 30, priorities = setOf(MuscleGroup.BICEPS))
        assertTrue("${sets(p, MuscleGroup.BICEPS)}", sets(p, MuscleGroup.BICEPS) >= 6.0)
        assertTrue(routineWarnings(generateRoutine(p, catalog), p, catalog).isNotEmpty())
    }

    @Test
    fun fourLongDaysCoverEveryGroup() {
        val planned = weeklySets(generateRoutine(profile(days = 4, minutes = 75), catalog), catalog)
        TARGET_GROUPS.forEach { assertTrue("$it ${planned[it]}", (planned[it] ?: 0.0) >= 6.0) }
    }

    @Test
    fun avoidsRepeatingExercisesWhenThereAreAlternatives() {
        val ids = generateRoutine(profile(days = 4, minutes = 60), catalog).days.flatMap { d -> d.exercises.map { it.exerciseId } }
        assertTrue("$ids", ids.size - ids.toSet().size <= ids.size / 5)
    }

    @Test
    fun strengthUsesLowReps() {
        val routine = generateRoutine(profile(goal = Goal.STRENGTH), catalog)
        routine.days.flatMap { it.exercises }
            .filter { catalog.find(it.exerciseId)!!.let { e -> e.compound && e.measure == Measure.REPS } }
            .forEach { assertEquals(Triple(3, 6, 180), Triple(it.repMin, it.repMax, it.restSeconds)) }
    }

    @Test
    fun timedExercisesUseSeconds() {
        assertEquals(RepScheme(20, 60, 60), repScheme(Goal.STRENGTH, false, Measure.SECONDS))
        val day = RoutineDay("x", listOf(RoutineExercise("plancha", 3, 20, 60, 60)))
        assertEquals(14, estimateMinutes(day, catalog))
        assertEquals(0, estimateMinutes(RoutineDay("x", emptyList()), catalog))
    }

    @Test
    fun impossibleAnswersGiveEmptyRoutine() {
        val onlyKnees = ExerciseCatalog(catalog.all.map { it.copy(stresses = listOf(PainZone.KNEE)) })
        val p = profile(pains = setOf(PainZone.KNEE))
        val routine = generateRoutine(p, onlyKnees)
        assertTrue(routine.isEmpty)
        assertEquals(TARGET_GROUPS.map { RoutineWarning.NoExercise(it) }, routineWarnings(routine, p, onlyKnees))
    }

    /** Con «bastante» no queda pecho directo y la app lo dice; las variantes suaves son para «un poco». */
    @Test
    fun strongShoulderPainLeavesNoChestAndSaysSo() = Gear.entries.forEach { gear ->
        val p = profile(gear = gear, pains = setOf(PainZone.SHOULDER))
        val routine = generateRoutine(p, catalog)
        assertTrue("$gear", routine.days.flatMap { it.exercises }
            .none { contribution(catalog.find(it.exerciseId)!!, MuscleGroup.CHEST) == 1.0 })
        // Si otro ejercicio lo trabaja de paso, el aviso es de pocas series; si no, de que no hay ninguno.
        assertTrue("$gear", routineWarnings(routine, p, catalog).any {
            it == RoutineWarning.NoExercise(MuscleGroup.CHEST) || (it as? RoutineWarning.Shortfall)?.group == MuscleGroup.CHEST
        })
    }

    // Calidad: que la rutina se parezca a la que pondría un entrenador.
    private fun patterns(day: RoutineDay) = day.exercises.map { catalog.find(it.exerciseId)!!.pattern }

    @Test
    fun gymLegDaysSquatAndHinge() {
        for (days in listOf(4, 6)) {
            val legs = generateRoutine(profile(days = days), catalog).days.filter { "Pierna" in it.name }
            legs.forEach { assertTrue("$it", Pattern.HINGE in patterns(it) || Pattern.SQUAT in patterns(it)) }
            val all = legs.flatMap(::patterns)
            assertTrue("$all", Pattern.SQUAT in all && Pattern.HINGE in all)
        }
    }

    @Test
    fun upperDaysPullBothWaysAndPress() {
        val all = generateRoutine(profile(), catalog).days.filter { "Torso" in it.name }.flatMap(::patterns)
        assertTrue("$all", Pattern.VERTICAL_PULL in all && Pattern.HORIZONTAL_PULL in all && Pattern.HORIZONTAL_PUSH in all)
    }

    @Test
    fun armsGetEnoughWork() {
        val p = profile()
        assertTrue("${sets(p, MuscleGroup.BICEPS)}", sets(p, MuscleGroup.BICEPS) >= 7.0)
        assertTrue("${sets(p, MuscleGroup.TRICEPS)}", sets(p, MuscleGroup.TRICEPS) >= 7.0)
    }

    @Test
    fun gymRoutinesPreferLoadedExercises() {
        for (level in Level.entries) {
            val used = generateRoutine(profile(level = level), catalog).days.flatMap { it.exercises }
                .map { catalog.find(it.exerciseId)!! }
            val unloaded = used.filter { it.equipment.isEmpty() && it.pattern != Pattern.CORE }
            assertTrue("$level ${unloaded.map { it.id }}", unloaded.isEmpty())
        }
    }

    @Test
    fun shortWeeksStillTrainTheBigMuscles() {
        val p = profile(days = 3, minutes = 45, level = Level.BEGINNER)
        listOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES)
            .forEach { assertTrue("$it ${sets(p, it)}", sets(p, it) >= 5.0) }
    }
}
