package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.Sex
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StandardsTest {

    private val standards = parseStandards(File("src/main/assets/rank_standards.json").readText())
    private val sexes = listOf(Sex.MALE, Sex.FEMALE)

    @Test fun sanityCheckFromTheDesign() {
        val median = standards.weightAt(Lift.BENCH, Sex.MALE, 30, 80.0, 50.0)
        assertTrue("$median", median in 65.0..90.0)
    }

    /** Sentadilla y peso muerto van rebajados: quien entrena no los trabaja como un competidor. */
    @Test fun squatAndDeadliftStayInProportionToTheBench() {
        val squat = standards.weightAt(Lift.SQUAT, Sex.MALE, 30, 80.0, 50.0)
        val deadlift = standards.weightAt(Lift.DEADLIFT, Sex.MALE, 30, 80.0, 50.0)
        assertTrue("$squat", squat in 100.0..115.0)
        assertTrue("$deadlift", deadlift in 125.0..140.0)
    }

    @Test fun quantileAndCdfAreInverses() {
        for (i in 10..999) {
            val p = i / 1000.0
            assertEquals(p, normalCdf(normalQuantile(p)), 1e-4)
        }
        assertEquals(1.6449, normalQuantile(0.95), 1e-3)
    }

    @Test fun weightAtAndPercentileAreInverses() {
        for (lift in Lift.entries) for (sex in sexes) for (p in listOf(5.0, 40.0, 60.0, 92.0, 99.7)) {
            val kg = standards.weightAt(lift, sex, 30, 72.0, p)
            assertEquals("$lift $sex $p", p, standards.percentile(lift, sex, 30, 72.0, kg), 0.05)
        }
    }

    @Test fun heavierBodyNeedsMoreWeight() {
        for (lift in Lift.entries) for (sex in sexes) for (age in listOf(18, 30, 45, 60)) {
            val medians = (50..130).map { standards.weightAt(lift, sex, age, it.toDouble(), 50.0) }
            medians.zipWithNext().forEach { (lighter, heavier) ->
                assertTrue("$lift $sex $age: $lighter > $heavier", heavier >= lighter - 1e-6)
            }
        }
    }

    @Test fun extremesStayInRange() {
        for (lift in Lift.entries) for (sex in sexes) for (body in listOf(35.0, 250.0)) {
            for (age in listOf(14, 90)) for (oneRm in listOf(0.0, 600.0)) {
                val result = standards.percentile(lift, sex, age, body, oneRm)
                assertTrue("$lift $sex $body $age $oneRm: $result", result.isFinite())
                assertTrue("$lift $sex $body $age $oneRm: $result", result in 0.0..99.99)
            }
        }
        assertEquals(0.0, standards.percentile(Lift.BENCH, Sex.MALE, 30, 80.0, -5.0), 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unspecifiedSexIsRejected() {
        standards.percentile(Lift.BENCH, Sex.UNSPECIFIED, 30, 80.0, 100.0)
    }

    @Test fun sourceNamesOpenPowerlifting() =
        assertTrue(standards.source, standards.source.startsWith("OpenPowerlifting (openipf, "))
}
