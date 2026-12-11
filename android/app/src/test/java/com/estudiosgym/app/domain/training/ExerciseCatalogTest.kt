package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.MUSCLES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {

    private val catalog = realCatalog()

    private val basicGym = setOf(
        Equipment.BARBELL, Equipment.DUMBBELL, Equipment.BENCH, Equipment.RACK,
        Equipment.CABLE, Equipment.PULLUP_BAR, Equipment.DIP_BARS,
    )

    private fun beginnerCount(group: MuscleGroup, equipment: Set<Equipment>) = catalog.all.count { ex ->
        ex.level == Level.BEGINNER && ex.equipment.all { it in equipment } &&
            ex.primary.any { it.group == group && it.countsForVolume }
    }

    private fun assertCoverage(equipment: Set<Equipment>, min: Int, groups: List<MuscleGroup> = TARGET_GROUPS) {
        groups.forEach { assertTrue("$it: ${beginnerCount(it, equipment)} < $min", beginnerCount(it, equipment) >= min) }
    }

    @Test fun hasBetween120And150Exercises() = assertTrue("${catalog.all.size}", catalog.all.size in 120..150)

    @Test fun idsAndNamesAreUnique() {
        assertEquals(catalog.all.size, catalog.all.map { it.id }.toSet().size)
        assertEquals(catalog.all.size, catalog.all.map { it.name.lowercase() }.toSet().size)
    }

    @Test fun everyExerciseHasPrimaryAndThreeCues() = catalog.all.forEach {
        assertTrue(it.id, it.primary.isNotEmpty())
        assertEquals(it.id, 3, it.cues.count(String::isNotBlank))
    }

    @Test fun everyLoadedPressStressesTheShoulder() = catalog.all
        .filter { it.pattern == Pattern.HORIZONTAL_PUSH || it.pattern == Pattern.VERTICAL_PUSH }
        .filter { it.load != LoadType.BODYWEIGHT }
        .forEach { assertTrue(it.id, PainZone.SHOULDER in it.stresses) }

    @Test fun carriesAndAssistedPullUpsSayWhatTheyLoad() {
        assertTrue(catalog.find("paseo-granjero")!!.stresses.containsAll(listOf(PainZone.WRIST, PainZone.LOWER_BACK)))
        assertTrue(catalog.find("dominada-asistida")!!.stresses.containsAll(listOf(PainZone.SHOULDER, PainZone.ELBOW)))
    }

    @Test fun incrementIsPositive() = catalog.all.forEach { assertTrue(it.id, it.increment > 0) }

    @Test fun harderPointsToAnExistingExercise() = catalog.all.mapNotNull { it.harder }.forEach {
        assertTrue(it, catalog.find(it) != null)
    }

    @Test fun harderIsMeasuredTheSameWayAndNeedsNoExtraGear() = catalog.all.forEach { ex ->
        val harder = ex.harder?.let(catalog::find) ?: return@forEach
        assertEquals(ex.id, ex.measure, harder.measure)
        assertTrue(ex.id, ex.equipment.containsAll(harder.equipment))
    }

    @Test fun fullGymBeginnerHasThreePerGroup() = assertCoverage(Equipment.entries.toSet(), 3)

    @Test fun basicGymBeginnerHasTwoPerGroup() = assertCoverage(basicGym, 2)

    @Test fun dumbbellsOnlyBeginnerHasOnePerGroup() = assertCoverage(setOf(Equipment.DUMBBELL), 1)

    @Test fun bodyweightBeginnerCoversBasics() = assertCoverage(
        emptySet(), 1,
        listOf(
            MuscleGroup.CHEST, MuscleGroup.TRICEPS, MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS,
            MuscleGroup.GLUTES, MuscleGroup.CALVES, MuscleGroup.ABS,
        ),
    )

    @Test fun groupsMapToStudyCategories() = MuscleGroup.entries.forEach {
        assertTrue(it.name, it.studyCategory in MUSCLES)
    }

    @Test fun includesTimedExercises() {
        assertTrue(catalog.all.count { it.measure == Measure.SECONDS } >= 8)
        assertEquals(Measure.SECONDS, catalog.find("plancha")?.measure)
    }

    @Test fun loadMatchesEquipment() = catalog.all.forEach { ex ->
        when (ex.load) {
            LoadType.BARBELL -> assertTrue(ex.id, Equipment.BARBELL in ex.equipment)
            LoadType.DUMBBELL_PAIR, LoadType.DUMBBELL_SINGLE -> assertTrue(ex.id, Equipment.DUMBBELL in ex.equipment)
            LoadType.CABLE -> assertTrue(ex.id, Equipment.CABLE in ex.equipment)
            LoadType.MACHINE, LoadType.ASSISTED -> assertTrue(ex.id, Equipment.MACHINE in ex.equipment)
            LoadType.BODYWEIGHT -> Unit
        }
    }
}
