package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.bestMarks
import com.estudiosgym.app.domain.training.realCatalog
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordsTest {

    private val catalog = realCatalog()
    private val d1 = LocalDate.of(2026, 10, 1)
    private val d2 = LocalDate.of(2026, 10, 8)
    private val d3 = LocalDate.of(2026, 10, 15)

    private fun entry(id: String, date: LocalDate, measure: Measure = Measure.REPS, vararg sets: SetLog, session: Long = date.toEpochDay()) =
        LoggedExercise(session, date, id, measure, 80.0, sets.toList())

    private fun records(vararg log: LoggedExercise) = personalRecords(log.toList(), catalog)

    @Test fun barbellGivesTheBestEstimatedOneRmAndMostRepsWithTheirDay() {
        val r = records(
            entry("press-banca-barra", d1, Measure.REPS, SetLog(60.0, 8)),
            entry("press-banca-barra", d2, Measure.REPS, SetLog(80.0, 5)),
            entry("press-banca-barra", d3, Measure.REPS, SetLog(70.0, 5)),
        ).single()
        assertEquals("press-banca-barra", r.exerciseId)
        // 80 × 5 → 93,33 → 93,5 (se redondea a medio kilo, como «Tus marcas»).
        assertEquals(RecordMark(93.5, d2), r.oneRm)
        assertEquals(RecordMark(8, d1), r.maxReps)
        assertNull(r.bestSeconds)
    }

    @Test fun warmupsDoNotCount() {
        val r = records(
            entry("press-banca-barra", d1, Measure.REPS, SetLog(100.0, 10, warmup = true), SetLog(60.0, 5)),
        ).single()
        assertEquals(RecordMark(70.0, d1), r.oneRm)
        assertEquals(RecordMark(5, d1), r.maxReps)
    }

    @Test fun theSameMarkLaterKeepsTheFirstDay() {
        val r = records(
            entry("press-banca-barra", d1, Measure.REPS, SetLog(60.0, 8)),
            entry("press-banca-barra", d2, Measure.REPS, SetLog(60.0, 8)),
        ).single()
        assertEquals(d1, r.oneRm!!.date)
        assertEquals(d1, r.maxReps!!.date)
    }

    @Test fun theInputOrderOfTheLogDoesNotMatter() {
        val a = entry("press-banca-barra", d1, Measure.REPS, SetLog(60.0, 8))
        val b = entry("press-banca-barra", d2, Measure.REPS, SetLog(60.0, 8))
        assertEquals(records(a, b), records(b, a))
    }

    @Test fun timedExercisesGiveTheBestTime() {
        val r = records(
            entry("plancha", d1, Measure.SECONDS, SetLog(0.0, 45)),
            entry("plancha", d2, Measure.SECONDS, SetLog(0.0, 70), SetLog(0.0, 60)),
        ).single()
        assertEquals(RecordMark(70, d2), r.bestSeconds)
        assertNull(r.oneRm)
        assertNull(r.maxReps)
    }

    @Test fun bodyweightGivesOnlyReps() {
        val r = records(entry("flexiones", d1, Measure.REPS, SetLog(0.0, 20), SetLog(0.0, 25))).single()
        assertNull(r.oneRm)
        assertEquals(RecordMark(25, d1), r.maxReps)
    }

    @Test fun assistedExercisesHaveNoneOfThe() {
        // Con ayuda, ni el 1RM ni las repeticiones dicen nada: no aparece.
        assertTrue(records(entry("dominada-asistida", d1, Measure.REPS, SetLog(30.0, 8))).isEmpty())
    }

    @Test fun retiredExercisesAndOtherMeasuresAreLeftOut() {
        assertTrue(records(entry("ejercicio-que-ya-no-existe", d1, Measure.REPS, SetLog(50.0, 5))).isEmpty())
        // Un ejercicio que se medía de otra forma no se mezcla con la actual.
        assertTrue(records(entry("press-banca-barra", d1, Measure.SECONDS, SetLog(60.0, 30))).isEmpty())
    }

    @Test fun manyRepsGiveNoOneRmButStillCountAsReps() {
        val r = records(entry("press-banca-barra", d1, Measure.REPS, SetLog(40.0, 20))).single()
        assertNull(r.oneRm)
        assertEquals(RecordMark(20, d1), r.maxReps)
    }

    @Test fun listIsSortedByName() {
        val names = records(
            entry("plancha", d1, Measure.SECONDS, SetLog(0.0, 40)),
            entry("press-banca-barra", d1, Measure.REPS, SetLog(60.0, 8)),
            entry("flexiones", d1, Measure.REPS, SetLog(0.0, 20)),
        ).map { it.name }
        assertEquals(names.sortedBy { it.lowercase() }, names)
        assertEquals(3, names.size)
    }

    @Test fun usesTheSameBestMarksAsTheExerciseSheet() {
        // Misma definición que «Tus marcas»: bestMarks sobre todas las series de trabajo.
        val sets = listOf(SetLog(60.0, 8), SetLog(80.0, 5), SetLog(100.0, 1, warmup = true), SetLog(75.0, 6))
        val r = records(*sets.map { entry("press-banca-barra", d1, Measure.REPS, it, session = 1) }.toTypedArray()).single()
        val marks = bestMarks(Measure.REPS, LoadType.BARBELL, sets)
        assertEquals(Math.round(marks.oneRmKg!! * 2) / 2.0, r.oneRm!!.value, 0.0)
    }
}
