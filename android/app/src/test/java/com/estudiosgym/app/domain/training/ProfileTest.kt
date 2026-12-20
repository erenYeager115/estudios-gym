package com.estudiosgym.app.domain.training

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileTest {
    @Test fun ageGrowsByFullYearsSinceItWasAnswered() {
        val answered = LocalDate.of(2025, 12, 20)
        val p = profile().copy(age = 30, ageAnsweredAt = answered.toEpochDay())
        assertEquals(30, p.currentAge(answered))
        assertEquals(30, p.currentAge(LocalDate.of(2026, 12, 19)))
        assertEquals(31, p.currentAge(LocalDate.of(2026, 12, 20)))
        assertEquals(33, p.currentAge(LocalDate.of(2028, 12, 21)))
    }

    @Test fun stampingKeepsAnExistingDateUnlessForced() {
        val today = LocalDate.of(2026, 12, 20)
        val old = profile().copy(ageAnsweredAt = 100L)
        assertEquals(today.toEpochDay(), profile().stampedAt(today).ageAnsweredAt)
        assertEquals(100L, old.stampedAt(today).ageAnsweredAt)
        assertEquals(today.toEpochDay(), old.stampedAt(today, force = true).ageAnsweredAt)
    }

    @Test fun withoutAnAnswerDateTheAgeIsTheStoredOne() {
        assertEquals(30, profile().currentAge(LocalDate.of(2040, 1, 1)))
    }

    @Test fun anAnswerDateInTheFutureNeverLowersTheAge() {
        val p = profile().copy(age = 30, ageAnsweredAt = LocalDate.of(2027, 1, 1).toEpochDay())
        assertEquals(30, p.currentAge(LocalDate.of(2026, 1, 1)))
    }

    @Test fun targetCannotGoBelowHealthyBmi() = assertEquals(57.0, minTargetWeight(175, 70.0, 30), 0.0)
    @Test fun underweightCannotAimLower() = assertEquals(50.0, minTargetWeight(175, 50.0, 30), 0.0)
    @Test fun minorsCannotAimLower() = assertEquals(70.0, minTargetWeight(175, 70.0, 17), 0.0)

    @Test fun warnsWhenTargetContradictsGoal() {
        assertNotNull(targetNotice(Goal.MUSCLE, 80.0, 70.0))
        assertNotNull(targetNotice(Goal.FAT_LOSS, 80.0, 85.0))
        assertNull(targetNotice(Goal.MUSCLE, 80.0, 78.0))
        assertNull(targetNotice(Goal.STRENGTH, 80.0, 60.0))
    }

    @Test fun theComparisonTableIsNeverGuessed() {
        val man = profile()
        val unsaid = man.copy(sex = Sex.UNSPECIFIED)
        assertEquals(Sex.MALE, man.tableSex())
        assertEquals(Sex.MALE, man.copy(compareAs = Sex.FEMALE).tableSex())
        assertEquals(Sex.FEMALE, unsaid.copy(compareAs = Sex.FEMALE).tableSex())
        assertNull(unsaid.tableSex())
        assertNull(unsaid.copy(compareAs = Sex.UNSPECIFIED).tableSex())
    }

    @Test fun equipmentDependsOnGear() {
        assertEquals(Equipment.entries.toSet(), availableEquipment(Gear.FULL_GYM, false))
        assertEquals(setOf(Equipment.DUMBBELL), availableEquipment(Gear.HOME_DUMBBELLS, false))
        assertEquals(setOf(Equipment.PULLUP_BAR), availableEquipment(Gear.BODYWEIGHT, true))
        assertEquals(false, Equipment.MACHINE in availableEquipment(Gear.BASIC_GYM, false))
    }
}
