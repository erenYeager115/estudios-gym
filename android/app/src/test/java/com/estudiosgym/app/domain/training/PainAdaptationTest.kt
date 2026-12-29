package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PainAdaptationTest {

    private val catalog = realCatalog()

    private fun fit(id: String, pains: Set<PainZone>, mild: Set<PainZone> = emptySet()) =
        painFit(catalog.find(id)!!, profile(pains = pains, mildPains = mild))

    @Test fun mildAllowsOnlyGentleExercises() {
        val shoulder = setOf(PainZone.SHOULDER)
        assertEquals(PainFit.ADAPTED, fit("press-suelo-mancuernas", shoulder, shoulder))
        assertEquals(PainFit.EXCLUDED, fit("press-banca-mancuernas", shoulder, shoulder))
        assertEquals(PainFit.NORMAL, fit("sentadilla-goblet", shoulder, shoulder))
        assertEquals(PainFit.EXCLUDED, fit("press-suelo-mancuernas", shoulder))
    }

    @Test fun aStrongZoneAlwaysWins() {
        val both = setOf(PainZone.SHOULDER, PainZone.WRIST)
        assertEquals(PainFit.ADAPTED, fit("flexiones-inclinadas", both, both))
        assertEquals(PainFit.EXCLUDED, fit("flexiones-inclinadas", both, setOf(PainZone.SHOULDER)))
    }

    @Test fun aMildZoneThatIsNotMarkedCountsForNothing() =
        assertEquals(PainFit.NORMAL, fit("press-suelo-mancuernas", emptySet(), setOf(PainZone.SHOULDER)))

    /** El historial se separa por rango: si coincidieran, los pesos suaves se mezclarían con los normales. */
    @Test fun adaptedRangesNeverMatchANormalOne() {
        assertEquals(RepScheme(12, 15, 90), adaptedScheme(true, Measure.REPS))
        assertEquals(RepScheme(15, 20, 90), adaptedScheme(false, Measure.REPS))
        assertEquals(RepScheme(20, 40, 90), adaptedScheme(false, Measure.SECONDS))
        val normal = Goal.entries.flatMap { g -> Measure.entries.flatMap { m -> listOf(true, false).map { repScheme(g, it, m) } } }
            .map { it.repMin to it.repMax }
        listOf(12 to 15, 15 to 20, 20 to 40).forEach { assertFalse("$it", it in normal) }
    }

    @Test fun adaptedZonesOnlyForAdaptedExercises() {
        val shoulder = setOf(PainZone.SHOULDER)
        val p = profile(pains = shoulder, mildPains = shoulder)
        assertEquals(shoulder, adaptedZones(catalog.find("press-suelo-mancuernas")!!, p))
        assertEquals(emptySet<PainZone>(), adaptedZones(catalog.find("press-banca-mancuernas")!!, p))
    }

    @Test fun labelWithOneAndThreeZones() {
        assertEquals("Adaptado: hombro", adaptedLabel(setOf(PainZone.SHOULDER)))
        assertEquals("Adaptado: hombro, muñeca y rodilla", adaptedLabel(setOf(PainZone.KNEE, PainZone.WRIST, PainZone.SHOULDER)))
    }

    @Test fun tipWithTwoZonesFollowsTheZoneOrder() = assertEquals(
        "Cuanto más alto el apoyo, más suave. Baja solo hasta donde no moleste. " +
            "Agarra el borde del apoyo para doblar menos la muñeca.",
        adaptedTip(catalog.find("flexiones-inclinadas"), setOf(PainZone.WRIST, PainZone.SHOULDER)),
    )

    @Test fun labelAndTip() {
        assertEquals("Adaptado: hombro y muñeca", adaptedLabel(setOf(PainZone.WRIST, PainZone.SHOULDER)))
        assertEquals(
            "Agarra el borde del apoyo para doblar menos la muñeca.",
            adaptedTip(catalog.find("flexiones-inclinadas"), setOf(PainZone.WRIST)),
        )
        assertEquals("", adaptedTip(null, setOf(PainZone.WRIST)))
    }

    @Test fun tagsTellGentleFromLoaded() {
        val shoulder = setOf(PainZone.SHOULDER)
        val mild = profile(pains = shoulder, mildPains = shoulder)
        val floor = catalog.find("press-suelo-mancuernas")!!
        val none = emptyList<PainZone>()
        val zone = listOf(PainZone.SHOULDER)
        assertEquals(zone to none, painTags(floor, mild))
        assertEquals(none to zone, painTags(catalog.find("press-banca-barra")!!, mild))
        assertEquals(none to zone, painTags(floor, profile(pains = shoulder)))
        assertEquals(none to none, painTags(floor, null))
    }
}
