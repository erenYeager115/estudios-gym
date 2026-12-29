package com.estudiosgym.app.domain.training

import java.time.LocalDate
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

    @Test fun everyMarkedZoneNeedsItsLevel() {
        val marked = complete.togglePain(PainZone.KNEE)
        assertFalse(canAdvance(Step.PAINS, marked))
        assertEquals(null, toProfile(marked))
        val answered = marked.withPainLevel(PainZone.KNEE, PainLevel.MILD)
        assertTrue(canAdvance(Step.PAINS, answered))
        assertEquals(setOf(PainZone.KNEE), toProfile(answered)!!.mildPains)
        // Volver a marcarla pregunta de nuevo.
        assertFalse(canAdvance(Step.PAINS, answered.togglePain(PainZone.KNEE).togglePain(PainZone.KNEE)))
        assertEquals(emptySet<PainZone>(), toProfile(answered.withoutPains())!!.pains)
    }

    @Test fun anOldProfileOpensAsStrong() {
        val old = toProfile(complete)!!.copy(pains = setOf(PainZone.SHOULDER))
        val again = answersFrom(old)
        assertEquals(mapOf(PainZone.SHOULDER to PainLevel.STRONG), again.painLevels)
        assertTrue(canAdvance(Step.PAINS, again))
        assertEquals(old, toProfile(again))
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

    @Test fun editingStartsFromTheCurrentAge() {
        val profile = toProfile(complete)!!.copy(age = 30, ageAnsweredAt = LocalDate.of(2025, 1, 1).toEpochDay())
        assertEquals(31, answersFrom(profile, today = LocalDate.of(2026, 6, 1)).age)
        // La rueda llega a 90: una edad calculada mayor no la rompe.
        assertEquals(90, answersFrom(profile.copy(age = 90), today = LocalDate.of(2030, 1, 1)).age)
    }

    @Test fun editingUsesTheLatestBodyWeight() {
        val profile = toProfile(complete)!!
        assertEquals(77.5, answersFrom(profile, 77.4).weightKg, 0.0)
        assertEquals(250.0, answersFrom(profile, 300.0).weightKg, 0.0)
        assertEquals(62.0, answersFrom(profile, null).weightKg, 0.0)
    }

    @Test fun rangeIsIntersectionOfPercentAndBmi() {
        // 70 kg y 175 cm: +-30 % = 49..91; IMC 16..40 = 49,0..122,5 -> 49..91.
        assertEquals(49.0, targetWeightRange(70.0, 175).start, 0.0)
        assertEquals(91.0, targetWeightRange(70.0, 175).endInclusive, 0.0)
        // 100 kg y 175 cm: el IMC 40 (122,5) no limita; el 30 % si: 70..130 -> 70..122,5.
        val big = targetWeightRange(100.0, 175)
        assertEquals(70.0, big.start, 0.0)
        assertEquals(122.5, big.endInclusive, 0.0)
        // 50 kg y 180 cm: el IMC 16 (51,84) sube el minimo sobre el 70 % (35).
        assertEquals(52.0, targetWeightRange(50.0, 180).start, 0.0)
        assertEquals(65.0, targetWeightRange(50.0, 180).endInclusive, 0.0)
    }

    @Test fun emptyIntersectionFallsBackToTenPercent() {
        // 30 kg y 230 cm: el IMC 16 empieza en 84,6 kg, fuera del 30 %.
        val range = targetWeightRange(30.0, 230)
        assertEquals(27.0, range.start, 0.0)
        assertEquals(33.0, range.endInclusive, 0.0)
    }

    @Test fun bmiIsKgOverSquaredMeters() {
        assertEquals(22.857, bmi(70.0, 175), 0.001)
    }

    @Test fun warningOutside17To35() {
        assertTrue(unusualBodyRatio(45.0, null, 175))
        assertTrue(unusualBodyRatio(115.0, null, 175))
        // El objetivo tambien cuenta.
        assertTrue(unusualBodyRatio(70.0, 110.0, 175))
        assertTrue(unusualBodyRatio(70.0, 48.0, 175))
    }

    @Test fun noWarningInsideRange() {
        assertFalse(unusualBodyRatio(70.0, null, 175))
        assertFalse(unusualBodyRatio(70.0, 65.0, 175))
        assertFalse(unusualBodyRatio(53.0, null, 175)) // IMC 17,3
    }

    @Test fun answersKeepTargetInsideTheRange() {
        val a = complete.copy(heightCm = 175, weightKg = 70.0, targetWeightKg = 200.0)
        assertEquals(91.0, a.target(), 0.0)
    }
}
