package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val infoFile = File("src/main/assets/exercise_info.json")

class ExerciseInfoTest {

    private val catalog = realCatalog()
    private val ids = catalog.all.map { it.id }.toSet()
    private fun infos() = parseExerciseInfo(infoFile.readText(), ids)

    @Test fun everyExerciseHasTextsAndNoneIsExtra() {
        // Se miran las claves del fichero, sin filtrar: un id de más también tiene que verse.
        val fileKeys = kotlinx.serialization.json.Json.parseToJsonElement(infoFile.readText())
            .let { (it as kotlinx.serialization.json.JsonObject).keys }
        assertEquals(148, ids.size)
        assertEquals(ids, fileKeys)
        assertEquals(ids, infos().keys)
    }

    @Test fun everyListHasItsSizeAndNothingIsBlank() = infos().forEach { (id, info) ->
        assertTrue("$id summary", info.summary.isNotBlank())
        assertTrue("$id steps ${info.steps.size}", info.steps.size in 3..6)
        assertTrue("$id tips ${info.tips.size}", info.tips.size in 2..4)
        assertTrue("$id mistakes ${info.mistakes.size}", info.mistakes.size in 2..4)
        assertTrue("$id cautions ${info.cautions.size}", info.cautions.size in 1..3)
        assertTrue("$id blank", (info.steps + info.tips + info.mistakes + info.cautions).none(String::isBlank))
    }

    @Test fun everyStressedJointIsNamedInTheCautions() {
        val infos = infos()
        val missing = catalog.all.flatMap { exercise ->
            val text = infos.getValue(exercise.id).cautions.joinToString(" ").lowercase()
            exercise.stresses.filterNot { zone ->
                (if (zone == PainZone.LOWER_BACK) "lumbar" else zone.label) in text
            }.map { "${exercise.id}: ${it.label}" }
        }
        assertEquals(emptyList<String>(), missing)
    }

    /** Con barra y discos, los cierres; y si va en un soporte, también los topes. El remo invertido usa la barra vacía y fija. */
    @Test fun barbellExercisesMentionCollarsAndSafeties() {
        val infos = infos()
        val barbell = catalog.all.filter { Equipment.BARBELL in it.equipment && it.id != "remo-invertido" }
        fun text(e: Exercise) = with(infos.getValue(e.id)) { (steps + tips + cautions).joinToString(" ").lowercase() }
        assertEquals(emptyList<String>(), barbell.filterNot { "cierre" in text(it) }.map { it.id })
        assertEquals(emptyList<String>(), barbell.filter { Equipment.RACK in it.equipment && "topes" !in text(it) }.map { it.id })
    }

    @Test fun textsAndClipsFitInTheBudget() =
        assertTrue(infoFile.length() + File("src/main/assets/exercise_clips.json").length() <= 1_500_000)

    private val one = """{"a":{"summary":"s","steps":["1"],"tips":["t"],"mistakes":["m"],"cautions":["c"]},""" +
        """"b":{"summary":"s","steps":[],"tips":[],"mistakes":[],"cautions":[]}}"""

    @Test fun unknownIdsAreLeftOut() = assertEquals(
        mapOf("a" to ExerciseInfo("s", listOf("1"), listOf("t"), listOf("m"), listOf("c"))),
        parseExerciseInfo(one, setOf("a", "c")),
    )

    private val exercises = File("src/main/assets/exercises.json").readText()

    @Test fun theCatalogueGivesTheTextOfAnExercise() {
        val withTexts = ExerciseCatalog.parse(exercises) { infoFile.readText() }
        assertNotNull(withTexts.info("press-banca-barra"))
        assertNull(withTexts.info("no-existe"))
    }

    @Test fun anUnreadableTextsFileDoesNotStopTheCatalogue() {
        val broken = listOf<() -> String>({ throw java.io.IOException("no está") }, { "esto no es json" }, { "{\"a\":1}" })
        broken.forEach { read ->
            val opened = ExerciseCatalog.parse(exercises, read)
            assertEquals(148, opened.all.size)
            assertNull(opened.info("press-banca-barra"))
        }
    }
}
