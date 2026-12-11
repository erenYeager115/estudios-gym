package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.realCatalog
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingTest {

    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())
    private val catalog = realCatalog()
    private val today = LocalDate.of(2026, 12, 11)

    private fun entry(
        id: String,
        vararg sets: SetLog,
        date: LocalDate = today,
        body: Double = 80.0,
        measure: Measure = Measure.REPS,
    ) = LoggedExercise(1L, date, id, measure, body, sets.toList())

    private fun rating(vararg log: LoggedExercise, sex: Sex = Sex.MALE, age: Int = 30) =
        rate(log.toList(), standards, sex, age, today, catalog)

    private fun assertEmpty(result: Rating) {
        assertNull(result.overall)
        assertTrue(result.families.isEmpty())
        assertTrue(result.exercises.isEmpty())
        assertTrue(result.groups.isEmpty())
    }

    @Test fun everyRankedIdExistsInTheCatalog() {
        assertEquals(20, RANKED_EXERCISES.size)
        for ((id, ranked) in RANKED_EXERCISES) {
            val exercise = catalog.find(id)
            assertNotNull(id, exercise)
            assertEquals(id, Measure.REPS, exercise!!.measure)
            assertEquals(id, exercise.load == LoadType.BODYWEIGHT, ranked.bodyweight)
        }
        val exact = RANKED_EXERCISES.filterValues { !it.approximate }.keys
        assertEquals(setOf("sentadilla-barra", "peso-muerto", "press-banca-barra"), exact)
    }

    @Test fun liftingTheMissingKilosReallyRanksUp() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE)) for (weight in listOf(5.0, 20.0, 42.5, 60.0, 80.0, 100.0, 120.0)) {
            val before = rating(entry("press-banca-barra", SetLog(weight, 1)), sex = sex).exercises.single()
            val missing = before.missingKg ?: continue
            assertTrue("$missing", missing >= 0.5)
            assertEquals("$missing", 0.0, missing % 0.5, 1e-9)
            val heavier = (before.oneRmKg + missing) / (1 + 1 / 30.0)
            val after = rating(entry("press-banca-barra", SetLog(heavier, 1)), sex = sex).exercises.single()
            assertTrue("$sex $weight: ${before.rank.label} -> ${after.rank.label}", after.rank > before.rank)
        }
    }

    @Test fun noHistoryOrOnlyMachinesGivesNothing() {
        assertEmpty(rating())
        assertEmpty(rating(entry("prensa", SetLog(150.0, 8)), entry("press-pecho-maquina", SetLog(60.0, 8))))
    }

    @Test fun overallNeedsThreeFamilies() {
        val squat = entry("sentadilla-barra", SetLog(100.0, 5))
        val bench = entry("press-banca-barra", SetLog(80.0, 5))
        // Otro empuje horizontal más flojo: no cambia la media ni cuenta como otra familia.
        val dumbbells = entry("press-banca-mancuernas", SetLog(12.0, 8))
        val two = rating(squat, bench, dumbbells)
        assertEquals(setOf(Family.SQUAT, Family.HORIZONTAL_PUSH), two.families)
        assertNull(two.overall)

        val three = rating(squat, bench, dumbbells, entry("peso-muerto", SetLog(140.0, 3)))
        assertEquals(setOf(Family.SQUAT, Family.HORIZONTAL_PUSH, Family.HINGE), three.families)
        val percentiles = three.exercises.associate { it.exerciseId to it.percentile }
        val mean = listOf("sentadilla-barra", "press-banca-barra", "peso-muerto").map(percentiles::getValue).average()
        assertEquals(mean, three.overall!!, 1e-9)
        assertEquals(three.exercises.map { it.percentile }.sortedDescending(), three.exercises.map { it.percentile })
    }

    @Test fun ignoresOldWarmupTimedAndRetired() {
        assertEmpty(
            rating(
                entry("press-banca-barra", SetLog(100.0, 5), date = today.minusMonths(7)),
                entry("sentadilla-barra", SetLog(100.0, 5, warmup = true)),
                entry("peso-muerto", SetLog(100.0, 30), measure = Measure.SECONDS),
                entry("no-existe", SetLog(100.0, 5)),
                entry("remo-barra", SetLog(0.0, 8), SetLog(60.0, 15), SetLog(60.0, 0)),
            ),
        )
        val limit = rating(entry("press-banca-barra", SetLog(100.0, 5), date = today.minusMonths(6)))
        assertEquals(1, limit.exercises.size)
    }

    @Test fun keepsTheBestMarkWithTheBodyWeightAndDateOfThatDay() {
        val best = today.minusDays(30)
        val result = rating(
            entry("press-banca-barra", SetLog(100.0, 1), date = best, body = 70.0),
            entry("press-banca-barra", SetLog(90.0, 1), SetLog(140.0, 1, warmup = true), body = 100.0),
        ).exercises.single()
        assertEquals(100.0 * (1 + 1 / 30.0), result.oneRmKg, 1e-9)
        assertEquals(best, result.date)
        assertEquals(standards.percentile(Lift.BENCH, Sex.MALE, 30, 70.0, result.oneRmKg), result.percentile, 1e-9)
        assertEquals(false, result.approximate)
    }

    @Test fun pullUpsAddBodyWeightAndCapReps() {
        val result = rating(entry("dominada-pronacion", SetLog(0.0, 20), body = 70.0)).exercises.single()
        assertEquals(98.0, result.oneRmKg, 1e-9)
        assertTrue(result.bodyweight)
        assertTrue(result.approximate)
        assertEquals(standards.percentile(Lift.BENCH, Sex.MALE, 30, 70.0, 98.0 / 1.20), result.percentile, 1e-9)

        val female = rating(entry("fondos-triceps", SetLog(0.0, 20), body = 70.0), sex = Sex.FEMALE).exercises.single()
        assertEquals(standards.percentile(Lift.BENCH, Sex.FEMALE, 30, 70.0, 98.0 / 1.55), female.percentile, 1e-9)

        assertEquals(98.0, bodyweightOneRm(60.0, SetLog(10.0, 12))!!, 1e-9)
        assertEquals(98.0, bodyweightOneRm(70.0, SetLog(0.0, 30))!!, 1e-9)
        assertNull(bodyweightOneRm(70.0, SetLog(10.0, 0)))
        assertNull(bodyweightOneRm(0.0, SetLog(0.0, 8)))
    }

    @Test fun dumbbellPressAndCurlGoToTheirGroups() {
        val curl = rating(entry("curl-barra", SetLog(30.0, 8)))
        assertEquals(setOf(MuscleGroup.BICEPS), curl.groups.keys)
        assertTrue(curl.families.isEmpty())
        assertEquals(curl.exercises.single().percentile, curl.groups.getValue(MuscleGroup.BICEPS), 1e-9)

        val press = rating(entry("press-banca-mancuernas", SetLog(30.0, 8)), entry("press-banca-barra", SetLog(40.0, 5)))
        assertEquals(setOf(MuscleGroup.CHEST), press.groups.keys)
        assertEquals(press.exercises.first().percentile, press.groups.getValue(MuscleGroup.CHEST), 1e-9)
        assertEquals("press-banca-mancuernas", press.exercises.first().exerciseId)
    }

    @Test fun extremesGiveNoNanAndTheTopHasNothingMissing() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE)) for (body in listOf(1.0, 35.0, 250.0)) for (age in listOf(14, 90)) {
            for (weight in listOf(0.5, 1000.0)) {
                val result = rating(
                    entry("press-banca-barra", SetLog(weight, 5), body = body),
                    entry("sentadilla-barra", SetLog(weight, 5), body = body),
                    entry("dominada-pronacion", SetLog(weight, 5), body = body),
                    sex = sex,
                    age = age,
                )
                assertEquals(3, result.exercises.size)
                assertTrue(result.overall!!.isFinite())
                for (exercise in result.exercises) {
                    assertTrue("$exercise", exercise.percentile.isFinite() && exercise.oneRmKg.isFinite())
                    assertTrue("$exercise", exercise.missingKg?.isFinite() != false)
                    if (weight == 1000.0) {
                        assertEquals("Élite", exercise.rank.label)
                        assertNull(exercise.missingKg)
                    }
                }
            }
        }
    }

    @Test fun rankUpsOnlyForExercisesAlreadyRanked() {
        val weak = entry("press-banca-barra", SetLog(40.0, 5))
        val strong = entry("press-banca-barra", SetLog(100.0, 5))
        val squat = entry("sentadilla-barra", SetLog(100.0, 5))
        val before = rating(weak)
        val after = rating(weak, strong, squat)
        val newRank = after.exercises.single { it.exerciseId == "press-banca-barra" }.rank
        assertEquals(listOf(RankUp("press-banca-barra", newRank)), rankUps(before, after))
        assertTrue(rankUps(before, before).isEmpty())
        assertTrue(rankUps(after, before).isEmpty())
        assertTrue(rankUps(rating(), after).isEmpty())
    }
}
