package com.estudiosgym.app.ui.train

import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.parseStandards
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.profile
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.ui.progress.progressState
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Test

class TrainRankTest {

    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())
    private val catalog = realCatalog()
    private val today = LocalDate.of(2026, 12, 11)

    private fun log(profile: UserProfile?, vararg ids: String) = TrainingLog(
        ids.map { LoggedExercise(1L, today, it, Measure.REPS, 80.0, listOf(SetLog(80.0, 5))) },
        emptyList(), profile,
    )

    private fun compute(log: TrainingLog) = progressState(log, standards, catalog, today)

    private fun card(log: TrainingLog) = cardRank(compute(log))

    private val unspecified = profile().copy(sex = Sex.UNSPECIFIED)
    private val noRank = CardRank("Tu rango: sin clasificar")
    private val failed = CardRank("Tu rango: no se pudo calcular")

    @Test fun withoutProfileTheCardAsksForTheQuestionnaire() {
        assertEquals(CardRank("Tu rango: contesta el cuestionario"), card(log(null, "press-banca-barra")))
    }

    @Test fun withoutTableTheCardAsksToChooseOne() {
        assertEquals(CardRank("Tu rango: elige con qué tabla compararte"), card(log(unspecified, "press-banca-barra")))
    }

    @Test fun withTooFewFamiliesItIsUnranked() {
        assertEquals(noRank, card(log(profile(), "press-banca-barra")))
        assertEquals(noRank, card(log(unspecified.copy(compareAs = Sex.FEMALE), "press-banca-barra")))
    }

    @Test fun withThreeFamiliesItShowsTheRank() {
        val log = log(profile(), "press-banca-barra", "sentadilla-barra", "peso-muerto")
        val rank = rankFor(compute(log).rating!!.overall!!)
        assertNotNull(rank)
        assertEquals(CardRank("Tu rango: ${rank.label}", rank), card(log))
    }

    @Test fun aFailureLeavesTheCardWithoutRankAndItKeepsListening() = runTest {
        var calls = 0
        val cards = cardRanks(flowOf(log(profile()), log(null))) {
            if (calls++ == 0) throw IllegalStateException("tabla rota") else compute(it)
        }.toList()
        assertEquals(listOf(failed, CardRank("Tu rango: contesta el cuestionario")), cards)
    }

    @Test fun aFailureReadingTheLogDoesNotReachTheScreen() = runTest {
        val cards = cardRanks(flow<TrainingLog> { throw IllegalStateException("base rota") }, ::compute).toList()
        assertEquals(listOf(failed), cards)
    }

    @Test fun cancellationIsNotSwallowed() = runTest {
        try {
            cardRanks(flowOf(log(profile()))) { throw CancellationException("fuera") }.toList()
            fail("tenía que cancelarse")
        } catch (e: CancellationException) {
            assertEquals("fuera", e.message)
        }
    }
}
