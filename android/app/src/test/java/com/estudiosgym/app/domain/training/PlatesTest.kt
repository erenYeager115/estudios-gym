package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatesTest {

    private val plates = DEFAULT_PLATES_KG

    @Test fun defaultPlatesAreTheUsualGymSet() {
        assertEquals(listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25), DEFAULT_PLATES_KG)
    }

    // ── Calculadora de discos ────────────────────────────────────────────

    // A igualdad de discos se prefiere el menor número de tipos distintos (40 → 20 + 20, no 25 + 15).
    @Test fun exactWeightsGiveThePlatesOfOneSideBiggestFirst() {
        assertEquals(PlateResult.Exact(listOf(20.0, 20.0)), platesPerSide(100.0, 20.0, plates))
        assertEquals(PlateResult.Exact(listOf(20.0)), platesPerSide(60.0, 20.0, plates))
        assertEquals(PlateResult.Exact(listOf(20.0, 1.25)), platesPerSide(62.5, 20.0, plates))
        // Los discos se repiten: no hay límite de existencias.
        assertEquals(PlateResult.Exact(listOf(25.0, 20.0, 20.0, 20.0)), platesPerSide(190.0, 20.0, plates))
    }

    @Test fun theBarAloneIsExactWithNoPlates() {
        assertEquals(PlateResult.Exact(emptyList()), platesPerSide(20.0, 20.0, plates))
        assertEquals(PlateResult.Exact(emptyList()), platesPerSide(10.0, 10.0, plates))
    }

    @Test fun otherBarsChangeWhatIsLeftForThePlates() {
        assertEquals(PlateResult.Exact(listOf(15.0, 15.0)), platesPerSide(75.0, 15.0, plates))
        assertEquals(PlateResult.Exact(listOf(15.0, 15.0)), platesPerSide(70.0, 10.0, plates))
    }

    @Test fun anUnreachableWeightGivesTheClosestOneWithItsTotal() {
        // 61 kg con barra de 20: 20,5 por lado; con 1,25 como mínimo salen 60 (−1) o 62,5 (+1,5): gana el más cercano.
        assertEquals(PlateResult.Closest(listOf(20.0), 60.0), platesPerSide(61.0, 20.0, plates))
        // 62 kg: 62,5 queda a 0,5 y 60 a 2.
        assertEquals(PlateResult.Closest(listOf(20.0, 1.25), 62.5), platesPerSide(62.0, 20.0, plates))
    }

    @Test fun aTieGoesToTheLighterWeight() {
        // 61,25 está justo a medio camino entre 60 y 62,5: se queda el más ligero.
        assertEquals(PlateResult.Closest(listOf(20.0), 60.0), platesPerSide(61.25, 20.0, plates))
    }

    @Test fun weightsBelowTheBarGiveTheBelowBarResult() {
        assertEquals(PlateResult.BelowBar, platesPerSide(15.0, 20.0, plates))
        assertEquals(PlateResult.BelowBar, platesPerSide(19.99, 20.0, plates))
        assertEquals(PlateResult.BelowBar, platesPerSide(0.0, 20.0, plates))
        assertEquals(PlateResult.BelowBar, platesPerSide(-5.0, 20.0, plates))
    }

    @Test fun nonNumbersNeverCrash() {
        assertEquals(PlateResult.BelowBar, platesPerSide(Double.NaN, 20.0, plates))
        assertEquals(PlateResult.BelowBar, platesPerSide(Double.NEGATIVE_INFINITY, 20.0, plates))
        assertTrue(platesPerSide(Double.POSITIVE_INFINITY, 20.0, plates) is PlateResult.Closest)
    }

    @Test fun absurdWeightsAreBoundedInsteadOfBuildingHugeLists() {
        // Más del tope nunca es «exacto»: se enseña hasta donde se llega.
        val huge = platesPerSide(1e12, 20.0, plates) as PlateResult.Closest
        assertTrue(huge.perSide.size <= MAX_PLATES_PER_SIDE)
        assertEquals(MAX_PLATE_TARGET_KG, huge.totalKg, 0.0)
        assertTrue(platesPerSide(1001.0, 20.0, plates) is PlateResult.Closest)
        // Discos diminutos tampoco hacen listas enormes.
        val tiny = platesPerSide(500.0, 20.0, listOf(0.001)) as PlateResult.Closest
        assertEquals(MAX_PLATES_PER_SIDE, tiny.perSide.size)
    }

    @Test fun exactSearchFindsLoadsThatGreedyMisses() {
        // 3 kg por lado con 2,5 y 1: tres discos de 1 (el voraz pondría 2,5 y se quedaría corto).
        assertEquals(PlateResult.Exact(listOf(1.0, 1.0, 1.0)), platesPerSide(26.0, 20.0, listOf(2.5, 1.0)))
        assertEquals(PlateResult.Exact(listOf(2.5, 1.0)), platesPerSide(27.0, 20.0, listOf(2.5, 1.0)))
        // 45 kg por lado con 20, 15 y 10: tres de 15.
        assertEquals(PlateResult.Exact(listOf(15.0, 15.0, 15.0)), platesPerSide(110.0, 20.0, listOf(20.0, 15.0, 10.0)))
    }

    @Test fun exactSearchUsesTheFewestPlates() {
        // 30 por lado: dos discos (nunca 10 + 10 + 10) y, a igualdad, de un solo tipo: 15 + 15.
        assertEquals(PlateResult.Exact(listOf(15.0, 15.0)), platesPerSide(80.0, 20.0, listOf(20.0, 15.0, 10.0)))
        assertEquals(PlateResult.Exact(listOf(20.0, 15.0)), platesPerSide(90.0, 20.0, listOf(25.0, 20.0, 15.0, 10.0)))
    }

    @Test fun nearestWhenEvenTheSearchCannotReachIt() {
        // 113 kg: 46,5 por lado; con 20, 15 y 10 el más cercano es 45 (110) o 50 (120): gana 110.
        val r = platesPerSide(113.0, 20.0, listOf(20.0, 15.0, 10.0))
        assertEquals(PlateResult.Closest(listOf(15.0, 15.0, 15.0), 110.0), r)
    }

    @Test fun noPlatesLeavesOnlyTheBar() {
        assertEquals(PlateResult.Closest(emptyList(), 20.0), platesPerSide(50.0, 20.0, emptyList()))
        assertEquals(PlateResult.Exact(emptyList()), platesPerSide(20.0, 20.0, emptyList()))
    }

    @Test fun badPlatesAreIgnoredAndOrderDoesNotMatter() {
        val messy = listOf(1.25, 0.0, -5.0, 25.0, Double.NaN, 25.0, 20.0)
        assertEquals(PlateResult.Exact(listOf(25.0, 20.0, 1.25)), platesPerSide(112.5, 20.0, messy))
    }

    @Test fun fewerPlatesMakeMoreWeightsUnreachable() {
        // Sin discos de 1,25 ni de 2,5 el paso es de 10 kg (5 por lado).
        val big = listOf(25.0, 20.0, 15.0, 10.0, 5.0)
        assertEquals(PlateResult.Exact(listOf(5.0)), platesPerSide(30.0, 20.0, big))
        assertEquals(PlateResult.Closest(listOf(5.0), 30.0), platesPerSide(32.5, 20.0, big))
    }

    @Test fun decimalTotalsStayClean() {
        assertEquals(PlateResult.Exact(listOf(20.0, 2.5, 1.25)), platesPerSide(67.5, 20.0, plates))
        // 66 kg: 23 por lado → 20 + 2,5 deja 0,5 sin cubrir; 65 (−1) gana a 67,5 (+1,5).
        assertEquals(PlateResult.Closest(listOf(20.0, 2.5), 65.0), platesPerSide(66.0, 20.0, plates))
    }

    // ── Tabla de porcentajes ─────────────────────────────────────────────

    @Test fun theTableGoesFrom50To95InFives() {
        val table = percentTable(100.0, 2.5)
        assertEquals((50..95 step 5).toList(), table.map { it.first })
        assertEquals(listOf(50.0, 55.0, 60.0, 65.0, 70.0, 75.0, 80.0, 85.0, 90.0, 95.0), table.map { it.second })
    }

    @Test fun valuesAreRoundedToTheStep() {
        val table = percentTable(102.0, 2.5).toMap()
        assertEquals(50.0, table.getValue(50), 0.0)   // 51 → 50
        assertEquals(55.0, table.getValue(55), 0.0)   // 56,1 → 55
        assertEquals(97.5, table.getValue(95), 0.0)   // 96,9 → 97,5
        // Con otro paso: de 5 en 5.
        assertEquals(95.0, percentTable(100.0, 5.0).toMap().getValue(95), 0.0)
        assertEquals(60.0, percentTable(124.0, 5.0).toMap().getValue(50), 0.0)
    }

    @Test fun theBarIsKeptOutOfTheRounding() {
        // Barra de 15 kg y paso de 2 kg (discos de 1 kg): 15 + 2n.
        val table = percentTable(100.0, 2.0, barKg = 15.0).toMap()
        assertEquals(51.0, table.getValue(50), 0.0)   // 50 → (50−15)/2 = 17,5 → 18 → 51
        assertEquals(61.0, table.getValue(60), 0.0)   // 60 → (60−15)/2 = 22,5 → 23 → 61
    }

    @Test fun valuesBelowTheBarShowTheBar() {
        val table = percentTable(30.0, 2.5, barKg = 20.0)
        assertEquals(20.0, table.first().second, 0.0)   // el 50 % (15 kg) no llega a la barra
        assertTrue(table.all { it.second >= 20.0 })
    }

    @Test fun absurdInputsGiveAnEmptyTable() {
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(0.0, 2.5))
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(-10.0, 2.5))
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(Double.NaN, 2.5))
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(Double.POSITIVE_INFINITY, 2.5))
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(100.0, 0.0))
        assertEquals(emptyList<Pair<Int, Double>>(), percentTable(100.0, -2.5))
    }

    @Test fun plateStepIsTwoSmallestPlates() {
        assertEquals(2.5, TrainingSettings(smallestPlateKg = 1.25).barbellStepKg, 0.0)
    }
}
