package com.estudiosgym.app.ui.progress

import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.realCatalog
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class BodyTextTest {

    private val catalog = realCatalog()
    private val today = LocalDate.of(2026, 12, 11)

    private fun entry(id: String, daysAgo: Long = 0, warmup: Boolean = false) = LoggedExercise(
        1L, today.minusDays(daysAgo), id, Measure.REPS, 80.0, listOf(SetLog(60.0, 8, warmup)),
    )

    @Test fun strengthIsTheRankOrNoData() {
        assertEquals("Oro II", strengthText(67.5))
        assertEquals("sin datos", strengthText(null))
    }

    @Test fun workComparesTheSetsWithTheTarget() {
        assertEquals("6 de 12 series · Casi", workText(6.0, 12))
        assertEquals("4,5 de 12 series · Menos de la mitad", workText(4.5, 12))
        assertEquals("0 de 12 series · Nada", workText(0.0, 12))
        assertEquals("12 de 12 series · Cumplido", workText(12.0, 12))
    }

    @Test fun withoutTargetOnlyTheSetsAreTold() {
        assertEquals("sin datos", workText(0.0, null))
        assertEquals("1 serie", workText(1.0, null))
        assertEquals("2,5 series", workText(2.5, null))
    }

    @Test fun theWeekListsEachExerciseOfTheGroupOnce() {
        val log = listOf(
            entry("press-banca-barra", daysAgo = 6),
            entry("press-banca-barra"),
            entry("sentadilla-barra"),
            // Fuera de los siete días, solo calentamiento y retirado.
            entry("press-banca-mancuernas", daysAgo = 7),
            entry("press-inclinado-barra", warmup = true),
            entry("ya-no-existe"),
        )
        assertEquals(listOf("press-banca-barra"), doneThisWeek(MuscleGroup.CHEST, log, today, catalog))
        assertEquals(listOf("sentadilla-barra"), doneThisWeek(MuscleGroup.QUADS, log, today, catalog))
    }

    @Test fun theForearmListsItsExercisesThoughTheyAddNoSets() {
        val wrist = catalog.all.first { exercise -> exercise.primary.any { it.group == MuscleGroup.FOREARMS } }
        assertEquals(listOf(wrist.id), doneThisWeek(MuscleGroup.FOREARMS, listOf(entry(wrist.id)), today, catalog))
    }
}
