package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.LoggedExercise
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStatsByDayTest {
    private val catalog = realCatalog()
    private val zone = ZoneId.of("Europe/Madrid")
    private val minute = 60_000L

    private fun startOf(date: LocalDate, hour: Int = 18) = date.atTime(hour, 0).atZone(zone).toInstant()

    private fun session(id: Long, date: LocalDate, exerciseId: String, kg: Double?, reps: Int, hour: Int = 18, bodyKg: Double? = null): SessionDetail {
        val start = startOf(date, hour)
        return SessionDetail(
            SessionHeader(id, start, start.plusMillis(60 * minute), 0, "Torso", bodyKg, 1),
            listOf(SessionExercise(0, exerciseId, Measure.REPS, 8, 12, 1, 90, null, false, null, listOf(SessionSet(0, kg, reps, false, true)))),
        )
    }

    private fun logged(id: Long, date: LocalDate, exerciseId: String, kg: Double, reps: Int) =
        LoggedExercise(id, date, exerciseId, Measure.REPS, 80.0, listOf(SetLog(kg, reps)))

    @Test fun eachSessionGetsItsDayAndItsOwnStats() {
        val a = session(1, LocalDate.of(2026, 12, 7), "press-banca-barra", 80.0, 5)
        val b = session(2, LocalDate.of(2026, 12, 15), "press-banca-barra", 90.0, 5)
        val log = TrainingLog(
            listOf(logged(1, a.header.startedAt.atZone(zone).toLocalDate(), "press-banca-barra", 80.0, 5), logged(2, LocalDate.of(2026, 12, 15), "press-banca-barra", 90.0, 5)),
            emptyList(), null,
        )
        val result = sessionStatsByDay(listOf(a, b), log, catalog, zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 15)), result.map { it.date })
        assertEquals(listOf(400.0, 450.0), result.map { it.stats.tonnageKg })
    }

    @Test fun theDayUsesTheDeviceZoneNotUtc() {
        // 00:30 en Madrid del día 8 es todavía el día 7 en UTC.
        val s = session(1, LocalDate.of(2026, 12, 8), "press-banca-barra", 80.0, 5, hour = 0)
        val result = sessionStatsByDay(listOf(s), TrainingLog(emptyList(), emptyList(), null), catalog, zone)
        assertEquals(LocalDate.of(2026, 12, 8), result.single().date)
    }

    @Test fun recordsOnlyLookAtWhatWasDoneUpToThatDay() {
        // El de enero fue marca respecto a nada; el de febrero no, aunque en octubre se hiciera más.
        val jan = session(1, LocalDate.of(2026, 1, 10), "press-banca-barra", 80.0, 5)
        val feb = session(2, LocalDate.of(2026, 2, 10), "press-banca-barra", 80.0, 5)
        val log = TrainingLog(
            listOf(
                logged(1, LocalDate.of(2026, 1, 10), "press-banca-barra", 80.0, 5),
                logged(2, LocalDate.of(2026, 2, 10), "press-banca-barra", 80.0, 5),
                logged(3, LocalDate.of(2026, 10, 10), "press-banca-barra", 120.0, 5),
            ),
            emptyList(), null,
        )
        val result = sessionStatsByDay(listOf(jan, feb), log, catalog, zone)
        assertTrue(result[0].stats.records.isEmpty())
        assertTrue(result[1].stats.records.isEmpty())
        // Con el historial completo el de febrero habría sido igual que el de enero: sin marca. Y uno mejor sí lo es.
        val better = session(4, LocalDate.of(2026, 3, 10), "press-banca-barra", 100.0, 5)
        val log2 = log.copy(exercises = log.exercises + logged(4, LocalDate.of(2026, 3, 10), "press-banca-barra", 100.0, 5))
        assertEquals(listOf("press-banca-barra"), sessionStatsByDay(listOf(better), log2, catalog, zone).single().stats.records)
    }

    @Test fun bodyweightUsesTheDayWeightThenTheLastNoted() {
        val date = LocalDate.of(2026, 12, 7)
        val withDay = session(1, date, "dominada-pronacion", null, 10, bodyKg = 80.0)
        val withoutDay = session(2, LocalDate.of(2026, 12, 9), "dominada-pronacion", null, 10)
        val weights = listOf(BodyWeight(1, startOf(LocalDate.of(2026, 12, 1)), 70.0))
        val result = sessionStatsByDay(listOf(withDay, withoutDay), TrainingLog(emptyList(), weights, null), catalog, zone)
        assertEquals(800.0, result[0].stats.tonnageKg, 1e-9)
        assertEquals(700.0, result[1].stats.tonnageKg, 1e-9)
    }

    @Test fun noSessionsNoStats() {
        assertTrue(sessionStatsByDay(emptyList(), TrainingLog(emptyList(), emptyList(), null), catalog, zone).isEmpty())
    }
}
