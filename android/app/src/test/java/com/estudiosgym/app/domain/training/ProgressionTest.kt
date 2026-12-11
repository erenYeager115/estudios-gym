package com.estudiosgym.app.domain.training

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val catalog = realCatalog()
    private val bench = catalog.find("press-banca-barra")!!
    private val plank = catalog.find("plancha")!!
    private val assisted = catalog.find("dominada-asistida")!!
    private val airSquat = catalog.find("sentadilla-aire")!!

    private fun perf(
        weight: Double, vararg reps: Int, effort: Effort? = Effort.SOME, daysAgo: Long = 3,
        min: Int = 6, max: Int = 10, planned: Int = 3,
    ) = Performance(today.minusDays(daysAgo), min, max, planned, reps.map { SetLog(weight, it) }, effort)

    private fun next(vararg history: Performance, exercise: Exercise = bench, min: Int = 6, max: Int = 10,
                     increment: Double = exercise.increment, harder: String? = null) =
        suggest(exercise, increment, history.toList(), min, max, 3, today, harder)

    @Test fun firstTimeProposesNoWeight() {
        val s = next()
        assertEquals(null, s.weightKg)
        assertEquals(listOf(6, 6, 6), s.reps)
        assertEquals(null, next(perf(80.0, 5, 5, 5, min = 3, max = 6)).weightKg)
    }

    @Test fun topOfRangeAddsExactlyOneIncrement() {
        assertEquals(62.5, next(perf(60.0, 10, 10, 10)).weightKg!!, 0.0)
        assertEquals(listOf(6, 6, 6), next(perf(60.0, 10, 10, 10)).reps)
        assertEquals(62.5, next(perf(60.0, 20, 20, 20)).weightKg!!, 0.0)
    }

    @Test fun missingPlannedSetsDoesNotProgress() = assertEquals(60.0, next(perf(60.0, 10, 10)).weightKg!!, 0.0)

    @Test fun otherwiseSameWeightAndMoreRepsByEffort() {
        fun reps(effort: Effort?) = next(perf(60.0, 8, 7, 6, effort = effort)).reps
        assertEquals(listOf(8, 7, 6), reps(Effort.LOW_RESERVE_NONE))
        assertEquals(listOf(9, 8, 7), reps(Effort.SOME))
        assertEquals(listOf(9, 8, 7), reps(null))
        assertEquals(listOf(10, 9, 8), reps(Effort.PLENTY))
        assertEquals(60.0, next(perf(60.0, 8, 7, 6)).weightKg!!, 0.0)
    }

    @Test fun threeWeeksOffGoesLighter() {
        assertEquals(52.5, next(perf(60.0, 10, 10, 10, daysAgo = 22)).weightKg!!, 0.0)
        assertEquals(62.5, next(perf(60.0, 10, 10, 10, daysAgo = 21)).weightKg!!, 0.0)
    }

    @Test fun twoBadSessionsGoLighterButOneDoesNot() {
        assertEquals(52.5, next(perf(60.0, 5, 5, 4), perf(60.0, 5, 5, 4, daysAgo = 7)).weightKg!!, 0.0)
        assertEquals(60.0, next(perf(60.0, 5, 5, 4)).weightKg!!, 0.0)
    }

    @Test fun lighterNeverDropsBelowOneIncrement() =
        assertEquals(5.0, next(perf(5.0, 10, daysAgo = 30), increment = 5.0).weightKg!!, 0.0)

    @Test fun warmupsDoNotCountAsWorkingWeight() {
        val history = Performance(today.minusDays(3), 6, 10, 3,
            listOf(SetLog(80.0, 10, warmup = true)) + List(3) { SetLog(60.0, 10) }, null)
        assertEquals(62.5, next(history).weightKg!!, 0.0)
    }

    @Test fun assistedExercisesReduceTheHelp() {
        assertEquals(25.0, next(perf(30.0, 10, 10, 10), exercise = assisted).weightKg!!, 0.0)
        assertEquals(35.0, next(perf(30.0, 10, 10, 10, daysAgo = 30), exercise = assisted).weightKg!!, 0.0)
    }

    @Test fun bodyweightSuggestsHarderVariation() {
        val s = next(perf(0.0, 10, 10, 10), exercise = airSquat, harder = "Zancadas hacia atrás")
        assertEquals(0.0, s.weightKg!!, 0.0)
        assertEquals(listOf(10, 10, 10), s.reps)
        assertTrue(s.reason, "Zancadas hacia atrás" in s.reason)
        assertEquals(0.0, next(exercise = airSquat).weightKg!!, 0.0)
    }

    @Test fun timedExercisesAddSecondsThenWeight() {
        fun hold(vararg seconds: Int) = next(perf(0.0, *seconds, min = 20, max = 60), exercise = plank, min = 20, max = 60)
        assertEquals(0.0, hold(40, 35, 30).weightKg!!, 0.0)
        assertEquals(listOf(45, 40, 35), hold(40, 35, 30).reps)
        assertEquals(2.5, hold(60, 60, 60).weightKg!!, 0.0)
        assertEquals(listOf(20, 20, 20), hold(60, 60, 60).reps)
    }
}
