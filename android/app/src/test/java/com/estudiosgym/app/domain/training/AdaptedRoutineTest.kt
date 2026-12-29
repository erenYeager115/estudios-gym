package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.training.PainZone.ELBOW
import com.estudiosgym.app.domain.training.PainZone.HIP
import com.estudiosgym.app.domain.training.PainZone.KNEE
import com.estudiosgym.app.domain.training.PainZone.LOWER_BACK
import com.estudiosgym.app.domain.training.PainZone.SHOULDER
import com.estudiosgym.app.domain.training.PainZone.WRIST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las rutinas nuevas con zonas que molestan «un poco»: versión suave y nunca por encima del tope. */
class AdaptedRoutineTest {

    private val catalog = realCatalog()

    private fun zoneSets(routine: Routine, zone: PainZone) = routine.days.flatMap { it.exercises }
        .sumOf { if (zone in catalog.find(it.exerciseId)!!.stresses) it.sets else 0 }

    private fun check(zones: Set<PainZone>) {
        for (days in listOf(2, 4, 6)) for (minutes in listOf(30, 60, 90)) for (level in Level.entries)
            for (gear in Gear.entries) for (goal in listOf(Goal.MUSCLE, Goal.STRENGTH, Goal.FITNESS)) {
                val p = profile(days, minutes, level, gear, goal, zones, mildPains = zones)
                val routine = generateRoutine(p, catalog)
                val normal = generateRoutine(p.copy(pains = emptySet(), mildPains = emptySet()), catalog)
                zones.forEach { assertTrue("$p $it", zoneSets(routine, it) <= zoneSets(normal, it) * 2 / 3) }
                routine.days.forEach { day ->
                    assertTrue("$p", day.exercises.isNotEmpty() && estimateMinutes(day, catalog) <= minutes)
                    day.exercises.forEach { e ->
                        val exercise = catalog.find(e.exerciseId)!!
                        assertEquals("$p ${e.exerciseId}", adaptedZones(exercise, p), e.adaptedFor)
                        assertTrue("$p ${e.exerciseId}", painFit(exercise, p) != PainFit.EXCLUDED)
                        if (e.adaptedFor.isNotEmpty()) assertEquals(
                            adaptedScheme(exercise.compound, exercise.measure) to 2,
                            RepScheme(e.repMin, e.repMax, e.restSeconds) to e.sets,
                        )
                    }
                }
            }
    }

    @Test fun shoulder() = check(setOf(SHOULDER))
    @Test fun elbow() = check(setOf(ELBOW))
    @Test fun wrist() = check(setOf(WRIST))
    @Test fun lowerBack() = check(setOf(LOWER_BACK))
    @Test fun hip() = check(setOf(HIP))
    @Test fun knee() = check(setOf(KNEE))

    @Test fun pairs() {
        val zones = PainZone.entries
        for (i in zones.indices) for (j in i + 1 until zones.size) check(setOf(zones[i], zones[j]))
    }

    /** Decisión del usuario: con molestia de rodilla, tampoco el peso muerto desde el suelo. */
    @Test fun kneePainLeavesOutTheDeadlifts() {
        val deadlifts = setOf("peso-muerto", "peso-muerto-sumo")
        fun has(p: UserProfile) = generateRoutine(p, catalog).days.any { d -> d.exercises.any { it.exerciseId in deadlifts } }
        for (days in 2..6) for (minutes in listOf(30, 60, 90)) for (level in Level.entries) for (gear in Gear.entries)
            for (goal in Goal.entries) {
                val p = profile(days, minutes, level, gear, goal, setOf(KNEE))
                for (mild in listOf(emptySet(), setOf(KNEE))) {
                    val sore = p.copy(mildPains = mild)
                    assertTrue("$sore", !has(sore))
                    assertTrue("$sore", generateRoutine(sore, catalog).days.none { it.exercises.isEmpty() })
                }
            }
    }

    @Test fun mildShoulderAndStrongWrist() = Gear.entries.forEach { gear ->
        val p = profile(gear = gear, pains = setOf(SHOULDER, WRIST), mildPains = setOf(SHOULDER))
        val routine = generateRoutine(p, catalog)
        val normal = generateRoutine(p.copy(pains = emptySet(), mildPains = emptySet()), catalog)
        assertTrue("$gear", zoneSets(routine, SHOULDER) <= zoneSets(normal, SHOULDER) * 2 / 3)
        routine.days.flatMap { it.exercises }.forEach { e ->
            val stresses = catalog.find(e.exerciseId)!!.stresses
            assertTrue("$gear ${e.exerciseId}", WRIST !in stresses)
            assertEquals("$gear ${e.exerciseId}", if (SHOULDER in stresses) setOf(SHOULDER) else emptySet<PainZone>(), e.adaptedFor)
        }
    }

    @Test fun theExampleOfTheDesign() {
        val p = profile(3, 60, Level.BEGINNER, Gear.BASIC_GYM, pains = setOf(SHOULDER), mildPains = setOf(SHOULDER))
        val routine = generateRoutine(p, catalog)
        assertEquals(
            listOf("remo-mancuerna-una-mano", "jalon-pecho", "crunch-polea", "curl-barra",
                "peso-muerto-rumano-mancuernas", "press-suelo-mancuernas").toSet(),
            routine.days[0].exercises.map { it.exerciseId }.toSet(),
        )
        assertEquals(4.0, weeklySets(routine, catalog)[MuscleGroup.CHEST]!!, 0.0)
        val chest = routineWarnings(routine, p, catalog).filterIsInstance<RoutineWarning.Shortfall>().single { it.group == MuscleGroup.CHEST }
        assertTrue(chest.reducedByPain)
    }

    private fun shortfalls(routine: Routine, p: UserProfile) =
        routineWarnings(routine, p, catalog).filterIsInstance<RoutineWarning.Shortfall>()

    @Test fun aStrongPainAlsoExplainsTheShortfall() {
        val explained = PainZone.entries.filter { zone ->
            Gear.entries.any { gear ->
                val p = profile(gear = gear, pains = setOf(zone))
                shortfalls(generateRoutine(p, catalog), p).any { it.reducedByPain }
            }
        }
        assertTrue("$explained", explained.isNotEmpty())
    }

    @Test fun aStrongKneeLeavesNoQuadsExerciseAndSaysSo() = Gear.entries.forEach { gear ->
        val p = profile(gear = gear, pains = setOf(KNEE))
        assertTrue("$gear", RoutineWarning.NoExercise(MuscleGroup.QUADS) in routineWarnings(generateRoutine(p, catalog), p, catalog))
    }

    @Test fun reducedByPainMeansFewerSetsThanWithoutPain() {
        for (minutes in listOf(30, 60)) for (gear in listOf(Gear.BASIC_GYM, Gear.BODYWEIGHT))
            for (zone in PainZone.entries) for (mild in listOf(false, true)) {
                val p = profile(3, minutes, gear = gear, pains = setOf(zone), mildPains = if (mild) setOf(zone) else emptySet())
                val normal = weeklySets(generateRoutine(p.copy(pains = emptySet(), mildPains = emptySet()), catalog), catalog)
                shortfalls(generateRoutine(p, catalog), p).forEach {
                    assertEquals("$p ${it.group}", normal.getValue(it.group) > it.planned, it.reducedByPain)
                }
            }
        val healthy = profile(3, 30)
        assertTrue(shortfalls(generateRoutine(healthy, catalog), healthy).none { it.reducedByPain })
    }

    @Test fun noMuscleIsLeftOutAtHomeOrInTheGym() = Gear.entries.forEach { gear -> PainZone.entries.forEach { zone ->
        fun without(p: UserProfile) = TARGET_GROUPS.filter { g -> catalog.all.none { eligible(it, p) && contribution(it, g) == 1.0 } }
        val base = profile(level = Level.BEGINNER, gear = gear)
        val lost = without(base.copy(pains = setOf(zone), mildPains = setOf(zone))) - without(base).toSet()
        val expected = if (gear == Gear.BODYWEIGHT && zone == PainZone.WRIST) listOf(MuscleGroup.TRICEPS) else emptyList()
        assertEquals("$gear $zone", expected, lost)
    } }
}
