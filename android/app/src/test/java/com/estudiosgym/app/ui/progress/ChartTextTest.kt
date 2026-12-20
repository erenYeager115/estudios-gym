package com.estudiosgym.app.ui.progress

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.domain.progress.ExerciseSeries
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.Point
import com.estudiosgym.app.domain.progress.SeriesKind
import com.estudiosgym.app.domain.training.Measure
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartTextTest {

    private val today = LocalDate.of(2026, 12, 11)
    private val zone = ZoneId.of("Europe/Madrid")

    @Test fun missingTextCountsTheHistoryBeforeThePeriod() {
        // Con 3 entrenos en total pero solo 1 en el periodo no «faltan 1»: hay que ampliar el periodo.
        assertEquals(
            "Hay más entrenos fuera de este periodo: elige uno más largo para ver la gráfica",
            missingWorkoutsText(1, total = 3),
        )
        // Si en total tampoco llegan, sigue diciendo cuántos faltan.
        assertEquals("Falta 1 entreno para ver la gráfica", missingWorkoutsText(1, total = 1))
        assertEquals("Faltan 2 entrenos para ver la gráfica", missingWorkoutsText(0, total = 0))
    }

    @Test fun asksForTheBodyWeightOnlyWhenBodyweightExercisesNeedIt() {
        val catalog = realCatalog()
        fun entry(id: String) = LoggedExercise(1, today, id, Measure.REPS, 80.0, emptyList())
        val weight = BodyWeight(1, today.atStartOfDay(zone).toInstant(), 80.0)
        val pullups = entry("dominada-pronacion")
        assertEquals("dominada-pronacion", catalog.find("dominada-pronacion")?.id)
        // Sin peso apuntado y con dominadas: hay que invitar a apuntarlo.
        assertEquals(true, needsBodyWeight(TrainingLog(listOf(pullups), emptyList(), null), catalog))
        // Con peso apuntado, no.
        assertEquals(false, needsBodyWeight(TrainingLog(listOf(pullups), listOf(weight), null), catalog))
        // Sin ejercicios de peso corporal, tampoco hace falta.
        assertEquals(false, needsBodyWeight(TrainingLog(listOf(entry("press-banca-barra")), emptyList(), null), catalog))
        assertEquals(false, needsBodyWeight(null, catalog))
    }

    @Test fun retiredExercisesAreNotListed() {
        val log = listOf(
            LoggedExercise(1, today, "sentadilla-barra", Measure.REPS, 80.0, emptyList()),
            LoggedExercise(2, today, "ejercicio-que-ya-no-esta", Measure.REPS, 80.0, emptyList()),
        )
        assertEquals(listOf("sentadilla-barra" to today), exercisesByRecency(log, isInCatalog = { it == "sentadilla-barra" }))
    }

    @Test fun saysHowManyAreMissing() {
        assertEquals("Faltan 2 entrenos para ver la gráfica", missingWorkoutsText(0))
        assertEquals("Falta 1 entreno para ver la gráfica", missingWorkoutsText(1))
        assertEquals(
            "Falta 1 entreno para ver la gráfica (cuentan las series de 12 repeticiones o menos)",
            missingWorkoutsText(1, onlyShortSets = true),
        )
        assertEquals("Faltan 2 días con el peso apuntado para ver la gráfica", missingWeighInsText(0))
        assertEquals("Falta 1 día con el peso apuntado para ver la gráfica", missingWeighInsText(1))
    }

    @Test fun valuesWithTheirUnit() {
        assertEquals("92,5 kg", valueText(92.5, "kg"))
        assertEquals("1 entreno", valueText(1.0, "entrenos"))
        assertEquals("0 entrenos", valueText(0.0, "entrenos"))
        assertEquals("45 s", valueText(45.0, "s"))
    }

    @Test fun descriptionNamesTheFirstAndTheLastValue() {
        val points = listOf(Point(LocalDate.of(2026, 10, 2), 60.0), Point(today, 72.5), Point(today, 75.0))
        assertEquals(
            "Gráfica. Primer valor: 60 kg (2 oct 2026). Último: 75 kg (11 dic 2026).",
            chartDescription(points, "kg", null),
        )
        assertEquals(
            "Gráfica. Primer valor: 60 kg (2 oct 2026). Último: 75 kg (11 dic 2026). Objetivo: 70 kg.",
            chartDescription(points, "kg", 70.0),
        )
    }

    @Test fun bodyWeightIsOnePointPerDayWithTheLastOne() {
        fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()
        // El repositorio los da del más reciente al más antiguo.
        val weights = listOf(
            BodyWeight(3, at(today, 21), 81.0),
            BodyWeight(2, at(today, 8), 80.0),
            BodyWeight(1, at(today.minusMonths(4), 8), 85.0),
        )
        assertEquals(
            listOf(Point(today.minusMonths(4), 85.0), Point(today, 81.0)),
            bodyWeightPoints(weights, null, zone),
        )
        assertEquals(listOf(Point(today, 81.0)), bodyWeightPoints(weights, today.minusMonths(3), zone))
    }

    @Test fun exercisesGoFromTheMostRecent() {
        fun entry(id: String, date: LocalDate, session: Long) =
            LoggedExercise(session, date, id, Measure.REPS, 80.0, emptyList())
        val log = listOf(
            entry("sentadilla-barra", today.minusDays(9), 1),
            entry("press-banca-barra", today.minusDays(9), 1),
            entry("sentadilla-barra", today, 3),
            entry("ejercicio-que-ya-no-esta", today.minusDays(2), 2),
        )
        assertEquals(
            listOf(
                "sentadilla-barra" to today,
                "ejercicio-que-ya-no-esta" to today.minusDays(2),
                "press-banca-barra" to today.minusDays(9),
            ),
            exercisesByRecency(log),
        )
    }

    @Test fun estimatesAreRoundedLikeTheMarks() {
        val estimate = ExerciseSeries(SeriesKind.ONE_RM, listOf(Point(today, 93.3333)))
        assertEquals(listOf(Point(today, 93.5)), shownPoints(estimate))
        val total = ExerciseSeries(SeriesKind.TOTAL_ONE_RM, listOf(Point(today, 112.1)))
        assertEquals(listOf(Point(today, 112.0)), shownPoints(total))
        val assisted = ExerciseSeries(SeriesKind.ASSISTANCE, listOf(Point(today, 11.25)))
        assertEquals(listOf(Point(today, 11.25)), shownPoints(assisted))
    }
}
