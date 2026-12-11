package com.estudiosgym.app.ui.progress

import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.Rank
import com.estudiosgym.app.domain.progress.RankUp
import com.estudiosgym.app.domain.progress.Tier
import com.estudiosgym.app.domain.progress.nextThreshold
import com.estudiosgym.app.domain.progress.parseStandards
import com.estudiosgym.app.domain.progress.rate
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.profile
import com.estudiosgym.app.domain.training.realCatalog
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressStateTest {

    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())
    private val catalog = realCatalog()
    private val today = LocalDate.of(2026, 12, 11)

    private fun entry(id: String, weightKg: Double = 80.0, reps: Int = 5) =
        LoggedExercise(1L, today, id, Measure.REPS, 80.0, listOf(SetLog(weightKg, reps)))

    private fun state(profile: UserProfile?, vararg log: LoggedExercise) =
        progressState(TrainingLog(log.toList(), emptyList(), profile), standards, catalog, today)

    private val unspecified = profile().copy(sex = Sex.UNSPECIFIED)

    @Test fun nothingIsAskedBeforeLoading() {
        val state = ProgressState()
        assertFalse(state.needsProfile)
        assertFalse(state.needsTableChoice)
    }

    @Test fun noProfileAsksForIt() {
        val state = state(null, entry("press-banca-barra"))
        assertTrue(state.loaded)
        assertTrue(state.needsProfile)
        assertFalse(state.needsTableChoice)
        assertNull(state.profile)
        assertNull(state.rating)
    }

    @Test fun unspecifiedSexAsksForTheTableAndGivesNoRating() {
        for (profile in listOf(unspecified, unspecified.copy(compareAs = Sex.UNSPECIFIED))) {
            val state = state(profile, entry("press-banca-barra"))
            assertFalse(state.needsProfile)
            assertTrue(state.needsTableChoice)
            assertNull(state.rating)
        }
    }

    @Test fun compareAsEnablesTheRating() {
        val bench = entry("press-banca-barra")
        val state = state(unspecified.copy(compareAs = Sex.FEMALE), bench)
        assertFalse(state.needsTableChoice)
        assertEquals(rate(listOf(bench), standards, Sex.FEMALE, 30, today, catalog), state.rating)
        assertEquals(today, state.today)
    }

    @Test fun machinesOnlyLeaveThreeFamiliesToGo() {
        val rating = state(profile(), entry("prensa")).rating!!
        assertNull(rating.overall)
        assertEquals("Sin clasificar: te faltan 3", unrankedTitle(rating.families))
        assertEquals(
            "Necesitas ejercicios de 3 tipos: sentadilla, bisagra de cadera, empuje horizontal, empuje vertical, tirón.",
            neededText(rating.families),
        )
    }

    @Test fun theFamiliesAlreadyDoneAreToldApart() {
        val rating = state(profile(), entry("press-banca-barra")).rating!!
        assertEquals("Sin clasificar: te faltan 2", unrankedTitle(rating.families))
        assertEquals(
            "Necesitas ejercicios de 3 tipos: sentadilla, bisagra de cadera, empuje vertical, tirón.\n" +
                "Ya tienes: empuje horizontal.",
            neededText(rating.families),
        )
    }

    @Test fun strongerThanCountsPeopleOutOfTenAndOutOfAHundredAtTheTop() {
        assertEquals("Más fuerte que menos de 1 de cada 10 personas que entrenan", strongerThanText(0.0))
        assertEquals("Más fuerte que menos de 1 de cada 10 personas que entrenan", strongerThanText(9.99))
        assertEquals("Más fuerte que 1 de cada 10 personas que entrenan", strongerThanText(10.0))
        assertEquals("Más fuerte que 1 de cada 10 personas que entrenan", strongerThanText(19.99))
        assertEquals("Más fuerte que unas 2 de cada 10 personas que entrenan", strongerThanText(20.0))
        assertEquals("Más fuerte que unas 6 de cada 10 personas que entrenan", strongerThanText(69.9))
        assertEquals("Más fuerte que unas 8 de cada 10 personas que entrenan", strongerThanText(89.99))
        assertEquals("Más fuerte que unas 90 de cada 100 personas que entrenan", strongerThanText(90.0))
        assertEquals("Más fuerte que unas 99 de cada 100 personas que entrenan", strongerThanText(99.99))
    }

    private fun logged(session: Long, weightKg: Double) =
        LoggedExercise(session, today, "press-banca-barra", Measure.REPS, 80.0, listOf(SetLog(weightKg, 5)))

    private fun ups(profile: UserProfile?, vararg log: LoggedExercise) =
        sessionRankUps(TrainingLog(log.toList(), emptyList(), profile), 2L, standards, catalog, today)

    @Test fun aSessionThatImprovesALiftGivesTheRankUp() {
        val now = state(profile(), logged(2, 100.0)).rating!!.exercises.single()
        assertEquals(listOf(RankUp("press-banca-barra", now.rank)), ups(profile(), logged(1, 60.0), logged(2, 100.0)))
        assertEquals(1, ups(unspecified.copy(compareAs = Sex.MALE), logged(1, 60.0), logged(2, 100.0)).size)
    }

    @Test fun aSessionThatDoesNotImproveGivesNone() {
        assertEquals(emptyList<RankUp>(), ups(profile(), logged(1, 100.0), logged(2, 60.0)))
    }

    @Test fun aFirstEverMarkGivesNoRankUp() {
        assertEquals(emptyList<RankUp>(), ups(profile(), logged(2, 100.0)))
    }

    @Test fun withoutProfileOrTableThereAreNoRankUps() {
        assertEquals(emptyList<RankUp>(), ups(null, logged(1, 60.0), logged(2, 100.0)))
        assertEquals(emptyList<RankUp>(), ups(unspecified, logged(1, 60.0), logged(2, 100.0)))
    }

    @Test fun onlyATableChosenByHandCanBeChanged() {
        assertNull(chosenTable(null))
        assertNull(chosenTable(profile()))
        assertNull(chosenTable(unspecified))
        assertEquals(Sex.FEMALE, chosenTable(unspecified.copy(compareAs = Sex.FEMALE)))
        // Si se dice el sexo, manda él y no la elección antigua.
        assertNull(chosenTable(profile().copy(compareAs = Sex.FEMALE)))
        assertEquals("Comparando con la tabla de hombres", comparingText(Sex.MALE))
        assertEquals("Comparando con la tabla de mujeres", comparingText(Sex.FEMALE))
        assertEquals(Sex.FEMALE, otherTable(Sex.MALE))
        assertEquals(Sex.MALE, otherTable(Sex.FEMALE))
    }

    @Test fun missingTextSaysWhatTheKilosAre() {
        fun missing(id: String, weightKg: Double, reps: Int = 5): Pair<String?, String> {
            val rating = state(profile(), entry(id, weightKg, reps)).rating!!.exercises.single()
            val next = rating.missingKg?.let { rankFor(nextThreshold(rating.percentile)!!) }
            val expected = "faltan ${formatKg(rating.missingKg ?: 0.0)} kg para ${next?.label}"
            return missingText(rating, catalog) to expected
        }
        missing("press-banca-barra", 60.0).let { (text, expected) -> assertEquals(expected, text) }
        missing("press-banca-mancuernas", 20.0).let { (text, expected) -> assertEquals("$expected (por mancuerna)", text) }
        missing("dominada-pronacion", 0.0).let { (text, expected) -> assertEquals("$expected (cuerpo + lastre)", text) }
        // En Élite no falta nada.
        assertNull(missing("press-banca-barra", 400.0).first)
    }

    @Test fun theBarFillsWithinTheStep() {
        assertEquals(0f, stepProgress(60.0), 1e-6f)
        assertEquals(0.5f, stepProgress(61.875), 1e-6f)
        assertEquals(0f, stepProgress(63.75), 1e-6f)
        assertEquals(1f, stepProgress(99.9), 1e-6f)
        assertEquals(Rank(Tier.GOLD, 4), rankFor(60.0))
    }

    @Test fun withoutDataListsTheExactLiftsAndTheOverheadPress() {
        assertEquals(
            listOf("sentadilla-barra", "press-banca-barra", "peso-muerto", "press-militar-barra"),
            withoutData(state(profile()).rating!!),
        )
        assertEquals(
            listOf("peso-muerto", "press-militar-barra"),
            withoutData(state(profile(), entry("press-banca-barra"), entry("sentadilla-barra")).rating!!),
        )
    }
}
