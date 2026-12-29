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

    // ── Redondeo a los discos ─────────────────────────────────────────────

    @Test fun roundingUpGoesUpToTheNextLoadableWeight() {
        // Subir 2,5 kg desde 60 con discos de 2,5 (se carga de 5 en 5): 65, nunca 62,5.
        assertEquals(65.0, roundToPlates(62.5, 60.0, 2.5), 0.0)
        // Con 1,25 (de 2,5 en 2,5) no cambia nada.
        assertEquals(62.5, roundToPlates(62.5, 60.0, 1.25), 0.0)
        // Con 1 kg se carga de 2 en 2: 62,5 sube a 64; con 0,5 (de 1 en 1) a 63.
        assertEquals(64.0, roundToPlates(62.5, 60.0, 1.0), 0.0)
        assertEquals(63.0, roundToPlates(62.5, 60.0, 0.5), 0.0)
    }

    @Test fun roundingDownGoesDown() {
        assertEquals(50.0, roundToPlates(52.5, 60.0, 2.5), 0.0)
        assertEquals(52.5, roundToPlates(53.0, 60.0, 1.25), 0.0)
        assertEquals(52.0, roundToPlates(53.0, 60.0, 1.0), 0.0)
        assertEquals(53.0, roundToPlates(53.0, 60.0, 0.5), 0.0)
    }

    @Test fun roundingDownNeverReachesZero() {
        // 4 kg bajando con discos de 2,5 (paso de 5) daría 0: se conserva la sugerencia.
        assertEquals(4.0, roundToPlates(4.0, 10.0, 2.5), 0.0)
        assertEquals(2.0, roundToPlates(2.0, 5.0, 1.25), 0.0)
        // Justo un paso sí vale.
        assertEquals(5.0, roundToPlates(5.0, 10.0, 2.5), 0.0)
        assertEquals(4.0, Suggestion(4.0, listOf(8), "x").roundedToPlates(10.0, 2.5).weightKg!!, 0.0)
    }

    @Test fun theSameWeightAsLastTimeIsLeftAlone() {
        // Ya se cargó la última vez (quizá con otros discos): no se mueve.
        assertEquals(62.5, roundToPlates(62.5, 62.5, 2.5), 0.0)
    }

    @Test fun withoutALastWeightRoundsToTheNearest() {
        assertEquals(65.0, roundToPlates(63.0, null, 2.5), 0.0)
        assertEquals(60.0, roundToPlates(61.0, null, 2.5), 0.0)
        assertEquals(0.0, roundToPlates(0.0, null, 2.5), 0.0)
    }

    @Test fun roundedSuggestionKeepsRepsAndReason() {
        val s = Suggestion(62.5, listOf(6, 6, 6), "sube el peso")
        val r = s.roundedToPlates(60.0, 2.5)
        assertEquals(Suggestion(65.0, listOf(6, 6, 6), "sube el peso"), r)
        // Sin peso (primera vez) no hay nada que redondear.
        val none = Suggestion(null, listOf(6), "primera vez")
        assertEquals(none, none.roundedToPlates(null, 2.5))
    }

    // ── Redondeo contando la barra ───────────────────────────────────────

    @Test fun theBarIsNotRoundedOnlyThePlates() {
        // Barra de 15 kg y disco de 1 kg (se carga de 2 en 2 sobre la barra): 15 + 2n.
        assertEquals(17.0, roundToPlates(16.5, 15.0, 1.0, barKg = 15.0), 0.0)
        assertEquals(63.0, roundToPlates(62.5, 61.0, 1.0, barKg = 15.0), 0.0)
        // Sin contar la barra saldría 62 o 64: no se podría cargar.
        assertEquals(64.0, roundToPlates(62.5, 60.0, 1.0), 0.0)
        assertEquals(63.0, roundToPlates(62.5, 60.0, 1.0, barKg = 15.0), 0.0)
        // Barra de 20 kg con discos de 1,25: 20 + 2,5n.
        assertEquals(62.5, roundToPlates(62.0, null, 1.25, barKg = 20.0), 0.0)
        assertEquals(60.0, roundToPlates(61.0, null, 1.25, barKg = 20.0), 0.0)
        assertEquals(65.0, roundToPlates(63.0, 60.0, 1.25, barKg = 20.0), 0.0)
        assertEquals(60.0, roundToPlates(61.0, 65.0, 1.25, barKg = 20.0), 0.0)
    }

    @Test fun roundingWithABarNeverGoesBelowTheBarPlusAPair() {
        // Bajar desde 25 con barra de 20 y discos de 2,5 (paso 5) daría 20: se conserva la sugerencia.
        assertEquals(22.0, roundToPlates(22.0, 40.0, 2.5, barKg = 20.0), 0.0)
        // Un paso justo sobre la barra sí vale.
        assertEquals(25.0, roundToPlates(25.0, 40.0, 2.5, barKg = 20.0), 0.0)
        // Una sugerencia por debajo de la barra no se toca (no hay nada que cargar).
        assertEquals(15.0, roundToPlates(15.0, 40.0, 2.5, barKg = 20.0), 0.0)
        assertEquals(20.0, roundToPlates(20.0, null, 2.5, barKg = 20.0), 0.0)
    }

    @Test fun theSameWeightAsLastTimeStaysEvenWithABar() {
        assertEquals(62.5, roundToPlates(62.5, 62.5, 2.5, barKg = 20.0), 0.0)
        assertEquals(63.0, Suggestion(62.5, listOf(8), "x").roundedToPlates(60.0, 1.0, barKg = 15.0).weightKg!!, 0.0)
    }

    @Test fun everyBarAndPlateGivesLoadableWeights() {
        listOf(10.0, 15.0, 20.0).forEach { bar ->
            PLATE_OPTIONS_KG.forEach { plate ->
                listOf(41.0, 57.5, 62.5, 100.0, 103.0).forEach { w ->
                    listOf(40.0, 80.0, null).forEach { last ->
                        val r = roundToPlates(w, last, plate, barKg = bar)
                        val units = (r - bar) / (2 * plate)
                        assertEquals("$w con barra $bar y disco $plate", Math.rint(units), units, 1e-9)
                    }
                }
            }
        }
    }

    @Test fun everyPlateProducesLoadableWeights() {
        PLATE_OPTIONS_KG.forEach { plate ->
            val step = 2 * plate
            listOf(41.0, 57.5, 62.5, 100.0, 103.0).forEach { w ->
                listOf(40.0, 80.0).forEach { last ->
                    val r = roundToPlates(w, last, plate)
                    val units = r / step
                    assertEquals("$w con $plate", Math.rint(units), units, 1e-9)
                }
            }
        }
    }

    private val floorPress = catalog.find("press-suelo-mancuernas")!!
    private fun adapted(exercise: Exercise, vararg history: Performance) =
        suggest(exercise, exercise.increment, history.toList(), 12, 15, 2, today, adapted = true)

    @Test fun adaptedKeepsTheWeightAndLetsTheUserDecide() {
        val s = adapted(floorPress, perf(10.0, 15, 15, min = 12, max = 15, planned = 2))
        assertEquals(10.0, s.weightKg!!, 0.0)
        assertEquals(listOf(15, 15), s.reps)
        assertEquals("Completaste todas las series. Súbelo solo si no te ha molestado, tampoco al día siguiente.", s.reason)
    }

    @Test fun ifTheUserRaisesTheWeightItCarriesOnFromThere() =
        assertEquals(12.0, adapted(floorPress, perf(12.0, 12, 12, min = 12, max = 15, planned = 2)).weightKg!!, 0.0)

    @Test fun adaptedFirstTimeProposesNoWeight() {
        val s = adapted(floorPress, perf(30.0, 10, 10, 10))
        assertEquals(null, s.weightKg)
        assertEquals("Elige un peso con el que llegues a 15 repeticiones sin que moleste y pudiendo hacer 3 o 4 más.", s.reason)
    }

    @Test fun adaptedFirstTimeWithoutWeightOrByTime() {
        assertEquals("Haz hasta 15 sin que moleste y sin llegar al límite.", adapted(airSquat).reason)
        assertEquals(
            "Aguanta hasta 40 segundos mientras no moleste.",
            suggest(plank, plank.increment, emptyList(), 20, 40, 2, today, adapted = true).reason,
        )
    }

    @Test fun adaptedHalfwayNeverPushesThroughPain() {
        assertEquals(
            "Mismo peso que la última vez: intenta sumar repeticiones, mientras no moleste.",
            adapted(floorPress, perf(10.0, 13, 13, min = 12, max = 15, planned = 2)).reason,
        )
        assertEquals(
            "Mismo peso que la última vez: intenta aguantar un poco más, mientras no moleste.",
            suggest(plank, plank.increment, listOf(perf(0.0, 25, 25, min = 20, max = 40, planned = 2)), 20, 40, 2, today, adapted = true).reason,
        )
    }

    @Test fun adaptedNeverSuggestsAHarderVariant() =
        assertEquals("Completaste todas las series. Sigue así mientras no moleste.",
            adapted(airSquat, perf(0.0, 15, 15, min = 12, max = 15, planned = 2)).reason)

    @Test fun adaptedLeavesAssistanceAndBallastToTheUser() {
        val help = adapted(assisted, perf(20.0, 15, 15, min = 12, max = 15, planned = 2))
        assertEquals(20.0, help.weightKg!!, 0.0)
        assertEquals("Completaste todas las series. Reduce la ayuda solo si no te ha molestado, tampoco al día siguiente.", help.reason)
        val pushUp = catalog.all.first { it.load == LoadType.BODYWEIGHT && it.loadable && it.measure == Measure.REPS }
        val ballast = adapted(pushUp, perf(0.0, 15, 15, min = 12, max = 15, planned = 2))
        assertEquals(0.0, ballast.weightKg!!, 0.0)
        assertEquals("Completaste todas las series. Añade lastre solo si no te ha molestado, tampoco al día siguiente.", ballast.reason)
    }
}
