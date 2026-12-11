package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionnaireTest {

    private val complete = Answers(
        accepted = true, sex = Sex.FEMALE, age = 28, heightCm = 165, weightKg = 62.0, goal = Goal.MUSCLE,
        level = Level.BEGINNER, days = 3, minutes = 45, gear = Gear.FULL_GYM,
        priorities = setOf(MuscleGroup.GLUTES), pains = emptySet(),
    )

    @Test fun pullupBarOnlyAtHome() {
        assertFalse(Step.PULLUP_BAR in steps(complete))
        assertTrue(Step.PULLUP_BAR in steps(complete.copy(gear = Gear.BODYWEIGHT)))
        assertTrue(Step.PULLUP_BAR in steps(complete.copy(gear = Gear.HOME_DUMBBELLS)))
    }

    @Test fun cannotAdvanceWithoutAnswer() {
        val empty = Answers()
        listOf(Step.NOTICE, Step.SEX, Step.GOAL, Step.LEVEL, Step.DAYS, Step.MINUTES, Step.GEAR, Step.PULLUP_BAR,
            Step.PRIORITIES, Step.PAINS).forEach { assertFalse(it.name, canAdvance(it, empty)) }
        listOf(Step.AGE, Step.HEIGHT, Step.WEIGHT, Step.TARGET_WEIGHT).forEach { assertTrue(it.name, canAdvance(it, empty)) }
    }

    @Test fun atMostThreePriorities() {
        var set = emptySet<MuscleGroup>()
        listOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.ABS, MuscleGroup.CALVES)
            .forEach { set = togglePriority(set, it) }
        assertEquals(setOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.ABS), set)
        assertEquals(setOf(MuscleGroup.CHEST, MuscleGroup.ABS), togglePriority(set, MuscleGroup.BACK))
    }

    @Test fun balancedAndNoPainsCountAsAnswered() {
        val a = Answers(priorities = emptySet(), pains = emptySet())
        assertTrue(canAdvance(Step.PRIORITIES, a))
        assertTrue(canAdvance(Step.PAINS, a))
    }

    @Test fun completeAnswersBuildProfile() {
        val profile = toProfile(complete)!!
        assertEquals(62.0, profile.targetWeightKg, 0.0)
        assertEquals(false, profile.pullupBar)
        assertEquals(setOf(MuscleGroup.GLUTES), profile.priorities)
    }

    @Test fun targetNeverBelowTheHealthyMinimum() {
        // Se eligió 60 kg y después se cambió la altura: el objetivo sube al mínimo sano.
        assertEquals(67.0, complete.copy(heightCm = 190, weightKg = 80.0, targetWeightKg = 60.0).target(), 0.0)
        assertEquals(80.0, complete.copy(age = 16, weightKg = 80.0, targetWeightKg = 60.0).target(), 0.0)
    }

    @Test fun incompleteAnswersBuildNothing() {
        assertEquals(null, toProfile(complete.copy(goal = null)))
        assertEquals(null, toProfile(complete.copy(pains = null)))
        assertEquals(null, toProfile(complete.copy(gear = Gear.BODYWEIGHT, pullupBar = null)))
    }

    @Test fun editingStartsFromSavedProfile() {
        val profile = toProfile(complete)!!
        val again = answersFrom(profile)
        assertFalse(again.accepted)
        assertEquals(profile, toProfile(again))
    }

    @Test fun editingUsesTheLatestBodyWeight() {
        val profile = toProfile(complete)!!
        assertEquals(77.5, answersFrom(profile, 77.4).weightKg, 0.0)
        assertEquals(250.0, answersFrom(profile, 300.0).weightKg, 0.0)
        assertEquals(62.0, answersFrom(profile, null).weightKg, 0.0)
    }
}
