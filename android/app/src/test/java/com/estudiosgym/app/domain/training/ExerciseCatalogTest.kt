package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.MUSCLES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** Zonas que faltaban según la revisión del catálogo: si alguien dice que le molestan, no se le propone el ejercicio. */
    @Test fun reviewedStressesAreDeclared() {
        val reviewed = mapOf(
            PainZone.LOWER_BACK to listOf("sentadilla-frontal", "hip-thrust-mancuerna"),
            PainZone.SHOULDER to listOf(
                "dominada-negativa", "dominada-supinacion", "contractora-pecho", "flexiones-rodillas",
                "flexiones-inclinadas", "elevaciones-laterales", "elevaciones-laterales-polea",
                "elevaciones-laterales-maquina",
            ),
            PainZone.ELBOW to listOf("press-cerrado", "fondos-asistidos", "extension-polea-cuerda"),
            PainZone.HIP to listOf(
                "buenos-dias", "peso-muerto-rumano", "peso-muerto-rumano-mancuernas", "peso-muerto-piernas-rigidas",
                "zancada-inversa",
            ),
            PainZone.KNEE to listOf("peso-muerto", "peso-muerto-sumo"),
        )
        val missing = reviewed.flatMap { (zone, ids) ->
            ids.filterNot { zone in catalog.find(it)!!.stresses }.map { "$it: $zone" }
        }
        assertEquals(emptyList<String>(), missing)
    }

    /** Decisiones del usuario: los fondos entre bancos no son de principiante y el remo al mentón no se propone. */
    @Test fun benchDipsAreIntermediateAndUprightRowIsNeverProposed() {
        assertEquals(Level.INTERMEDIATE, catalog.find("fondos-banco")!!.level)
        val row = catalog.find("remo-menton")!!
        Level.entries.forEach { assertFalse(eligible(row, profile(level = it))) }
        // Sigue en el catálogo, para añadirlo a mano.
        assertTrue(row in catalog.all)
        val lateral = catalog.find("elevaciones-laterales")!!
        assertTrue(row in alternativesAnyEquipment(lateral, catalog))
        assertFalse(row in alternatives(lateral, catalog, null))
        assertEquals(listOf("remo-menton"), catalog.all.filter { it.libraryOnly }.map { it.id })
    }

    @Test fun gentleListIsTheApprovedOne() {
        val expected = mapOf(
            PainZone.SHOULDER to setOf("press-suelo-mancuernas", "press-pecho-maquina", "flexiones-inclinadas",
                "elevaciones-laterales", "elevaciones-laterales-polea", "elevaciones-laterales-maquina"),
            PainZone.ELBOW to setOf("curl-mancuernas", "extension-polea-cuerda"),
            PainZone.WRIST to setOf("flexiones-inclinadas"),
            PainZone.LOWER_BACK to setOf("hip-thrust-mancuerna", "pull-through"),
            PainZone.HIP to setOf("hip-thrust-maquina", "hip-thrust-mancuerna", "zancada-inversa"),
            PainZone.KNEE to setOf("prensa", "sentadilla-goblet", "sentadilla-aire", "sentadilla-pared"),
        )
        assertEquals(expected, PainZone.entries.associateWith { z -> catalog.all.filter { z in it.gentle }.map { it.id }.toSet() })
    }

    @Test fun gentleZonesAreAlsoStressedAndHaveText() = catalog.all.forEach { e ->
        assertTrue(e.id, e.stresses.containsAll(e.gentle.keys))
        assertTrue(e.id, e.gentle.values.none(String::isBlank))
    }

    @Test fun reviewedMusclesAreDeclared() {
        assertTrue(Muscle.ERECTORS in catalog.find("remo-t")!!.secondary)
        val copenhagen = catalog.find("plancha-copenhague")!!
        assertEquals(listOf(Muscle.OBLIQUES, Muscle.ADDUCTORS), copenhagen.primary)
        assertFalse(Muscle.ADDUCTORS in copenhagen.secondary)
        listOf("sentadilla-pared", "sentadilla-pared-una-pierna").forEach {
            assertEquals(it, Pattern.ISOLATION, catalog.find(it)!!.pattern)
        }
    }

    @Test fun supportIsDeclared() {
        fun with(support: Support) = catalog.all.filter { it.support == support }.map { it.id }.toSet()
        assertEquals(
            setOf(
                "fondos-banco", "sentadilla-bulgara-corporal", "flexiones-inclinadas", "flexiones-declinadas",
                "curl-concentrado", "curl-muneca", "curl-muneca-inverso", "hip-thrust-mancuerna",
                "remo-mancuerna-una-mano", "plancha-copenhague", "patada-triceps",
            ),
            with(Support.SEAT),
        )
        assertEquals(setOf("curl-nordico"), with(Support.ANCHOR))
        assertEquals(
            setOf("gemelos-peso-corporal", "gemelos-una-pierna", "dominada-negativa", "colgarse-barra"),
            with(Support.STEP),
        )
    }

    /** El apoyo solo informa: quien entrena en casa no pierde ejercicios por él. */
    @Test fun supportDoesNotChangeWhatIsEligible() {
        for (gear in Gear.entries) {
            val p = profile(level = Level.ADVANCED, gear = gear)
            catalog.all.forEach { assertEquals("${it.id} $gear", eligible(it.copy(support = null), p), eligible(it, p)) }
        }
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
