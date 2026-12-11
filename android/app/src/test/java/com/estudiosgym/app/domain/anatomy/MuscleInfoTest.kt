package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MuscleInfoTest {

    private val json = File("src/main/assets/anatomy_es.json").readText()
    private val info = parseMuscleInfo(json)

    @Test fun movementIdsAreExactlyTheTwentyEightOfTheContract() {
        val expected = listOf(
            "shoulder-flexion", "shoulder-extension", "shoulder-abduction", "shoulder-adduction",
            "shoulder-internal-rotation", "shoulder-external-rotation", "shoulder-horizontal-adduction",
            "shoulder-horizontal-abduction", "scapula-retraction", "scapula-protraction", "scapula-elevation",
            "scapula-depression", "elbow-flexion", "elbow-extension", "wrist-flexion", "wrist-extension",
            "trunk-flexion", "trunk-extension", "trunk-lateral-flexion", "trunk-rotation", "hip-flexion",
            "hip-extension", "hip-abduction", "hip-adduction", "hip-external-rotation", "knee-flexion",
            "knee-extension", "ankle-plantarflexion",
        )
        assertEquals(28, expected.size)
        assertEquals(expected.toSet(), MOVEMENT_IDS)
    }

    @Test fun realFileHasAllTwentySevenMuscles() {
        assertEquals(27, Muscle.entries.size)
        assertEquals(Muscle.entries.toSet(), info.keys)
    }

    @Test fun everyMuscleHasOneToThreeFunctionsWithKnownMovements() {
        for ((muscle, m) in info) {
            assertTrue("$muscle", m.functions.size in 1..3)
            for (f in m.functions) {
                assertTrue("$muscle ${f.movement}", f.movement in MOVEMENT_IDS)
                assertTrue("$muscle título", f.title.isNotBlank())
                assertTrue("$muscle texto", f.text.isNotBlank())
            }
            assertEquals("$muscle movimientos repetidos", m.functions.size, m.functions.map { it.movement }.toSet().size)
        }
    }

    @Test fun everyMuscleHasASummary() {
        for ((muscle, m) in info) assertTrue("$muscle", m.summary.isNotBlank())
    }

    @Test fun synergistsAndAntagonistsNeverListThemselvesNorRepeat() {
        for ((muscle, m) in info) {
            assertFalse("$muscle sinergista de sí mismo", muscle in m.synergists)
            assertFalse("$muscle antagonista de sí mismo", muscle in m.antagonists)
            assertEquals("$muscle sinergistas repetidos", m.synergists.size, m.synergists.toSet().size)
            assertEquals("$muscle antagonistas repetidos", m.antagonists.size, m.antagonists.toSet().size)
            assertTrue("$muscle sinergista y antagonista a la vez", m.synergists.intersect(m.antagonists.toSet()).isEmpty())
        }
    }

    @Test fun antagonismIsMutual() {
        for ((muscle, m) in info) for (other in m.antagonists) {
            assertTrue("$muscle -> $other no es recíproco", muscle in info.getValue(other).antagonists)
        }
    }

    @Test fun latsHasShoulderExtensionAndAdduction() {
        val movements = info.getValue(Muscle.LATS).functions.map { it.movement }
        assertEquals(2, movements.size)
        assertTrue("shoulder-extension" in movements)
        assertTrue("shoulder-adduction" in movements)
    }

    @Test fun onlyLatsAndRectusAbdominisCarryTheApproximateNote() {
        val withNote = info.filterValues { it.approximateNote != null }.keys
        assertEquals(setOf(Muscle.LATS, Muscle.RECTUS_ABDOMINIS), withNote)
        for (muscle in withNote) assertTrue(info.getValue(muscle).approximateNote!!.isNotBlank())
        assertNull(info.getValue(Muscle.BICEPS_BRACHII).approximateNote)
    }

    @Test fun textsDoNotUseMedicalWords() {
        // Comprobación burda: ninguna palabra de diagnóstico o tratamiento en las fichas.
        val forbidden = listOf("lesión", "lesion", "tratamiento", "diagnóstico", "curar", "terapia", "rehabilit")
        for ((muscle, m) in info) {
            val all = (listOf(m.summary, m.approximateNote.orEmpty()) + m.functions.flatMap { listOf(it.title, it.text) }).joinToString(" ").lowercase()
            for (word in forbidden) assertFalse("$muscle contiene «$word»", word in all)
        }
    }

    // --- el análisis rechaza lo que está mal ---

    @Test fun parsingTheRealFileTwiceGivesTheSameThing() {
        assertEquals(info, parseMuscleInfo(json))
        assertNotNull(info[Muscle.SOLEUS])
    }

    @Test fun brokenJsonIsRejected() {
        assertFormatError { parseMuscleInfo("{no es json") }
        assertFormatError { parseMuscleInfo("") }
        assertFormatError { parseMuscleInfo("[]") }
    }

    @Test fun unknownMuscleOrMovementIsRejected() {
        // Clave de nivel superior desconocida (no la mención de LATS como antagonista de otro músculo).
        assertTrue(json.contains("\"LATS\": {"))
        assertFormatError("«NO_EXISTE» no es un músculo") { parseMuscleInfo(json.replaceFirst("\"LATS\": {", "\"NO_EXISTE\": {")) }
        assertFormatError { parseMuscleInfo(json.replaceFirst("\"shoulder-extension\"", "\"no-existe\"")) }
        assertFormatError { parseMuscleInfo(json.replaceFirst("\"synergists\": [", "\"synergists\": [\"NO_EXISTE\", ")) }
    }

    @Test fun missingMuscleIsRejected() {
        assertFormatError { parseMuscleInfo("{}") }
    }

    @Test fun muscleThatListsItselfIsRejected() {
        assertFormatError { parseMuscleInfo(json.replaceFirst("\"synergists\": [", "\"synergists\": [\"CHEST_UPPER\", ")) }
    }

    /** Comprueba que falla con [AnatomyFormatException] y, si se da, que el mensaje contiene [reason]. */
    private fun assertFormatError(reason: String? = null, block: () -> Unit) {
        try {
            block()
            fail("debía lanzar AnatomyFormatException")
        } catch (e: AnatomyFormatException) {
            if (reason != null) assertTrue("mensaje: ${e.message}", e.message.orEmpty().contains(reason))
        }
    }
}
