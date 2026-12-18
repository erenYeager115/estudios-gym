package com.estudiosgym.app.domain.technique

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class TextsTest {
    private val json = File("src/main/assets/technique_es.json").readText(Charsets.UTF_8)

    @Test
    fun noFindingTextMakesCausalHealthOrUnmeasuredClaims() {
        // Lo que se mide son ángulos y alturas en el vídeo: nada de lesiones, zona lumbar ni causas sobre el cuerpo.
        val forbidden = listOf(
            "lesi", "lumbar", "peligro", "dolor", "riesgo", "daña", "dañ", "sobrecarg", "carga la", "cargar la",
            "puede cargar", "reparte el esfuerzo", "se redondea", "espalda redondeada", "más peso", "mas peso",
        )
        for ((code, t) in parseTechniqueTexts(json).findings) {
            val all = "${t.title} ${t.detail} ${t.fix}".lowercase()
            for (word in forbidden) assertTrue("$code contiene «$word»", !all.contains(word))
        }
    }

    @Test
    fun textsParseAndEveryExerciseHasNameAndGuide() {
        val texts = parseTechniqueTexts(json)
        assertEquals(TECHNIQUE_EXERCISES.toSet(), texts.exercises.keys)
        val catalog = Json.parseToJsonElement(File("src/main/assets/exercises.json").readText(Charsets.UTF_8))
            .jsonArray.associate {
                val o = it.jsonObject
                o["id"]!!.jsonPrimitive.content to o["name"]!!.jsonPrimitive.content
            }
        for (id in TECHNIQUE_EXERCISES) {
            val t = texts.exercises.getValue(id)
            assertEquals("nombre de $id", catalog[id], t.name)
            assertTrue("guía de $id", t.guide.size >= 5 && t.guide.all { it.isNotBlank() })
        }
    }

    @Test
    fun everyRejectionHasAText() {
        val texts = parseTechniqueTexts(json)
        for (r in Rejection.entries) {
            assertTrue("falta $r", !texts.rejections[r].isNullOrBlank())
        }
    }

    @Test
    fun exerciseListHasTenInOrder() {
        assertEquals(10, TECHNIQUE_EXERCISES.size)
        assertEquals("sentadilla-barra", TECHNIQUE_EXERCISES.first())
        assertEquals("curl-barra", TECHNIQUE_EXERCISES.last())
    }

    @Test
    fun emptyFindingsAreAccepted() {
        val texts = parseTechniqueTexts("""{"exercises":{},"findings":{},"rejections":{}}""")
        assertTrue(texts.findings.isEmpty())
    }

    @Test
    fun findingTextsAreParsed() {
        val texts = parseTechniqueTexts(
            """{"exercises":{},"findings":{"A":{"title":"t","detail":"d","fix":"f"}},"rejections":{"NO_REPS":"x"}}""",
        )
        assertEquals(FindingText("t", "d", "f"), texts.findings["A"])
        assertEquals("x", texts.rejections[Rejection.NO_REPS])
    }

    @Test
    fun badTextsAreRejected() {
        val bad = listOf(
            "no es json",
            """{"exercises":{"a":{"name":"","guide":["x"]}},"findings":{},"rejections":{}}""",
            """{"exercises":{"a":{"name":"n","guide":[]}},"findings":{},"rejections":{}}""",
            """{"exercises":{},"findings":{"A":{"title":"","detail":"d","fix":"f"}},"rejections":{}}""",
            """{"exercises":{},"findings":{},"rejections":{"INVENTADO":"x"}}""",
            """{"exercises":{},"findings":{},"rejections":{"NO_REPS":" "}}""",
        )
        for (b in bad) {
            try {
                parseTechniqueTexts(b)
                fail("debería fallar: $b")
            } catch (e: TechniqueFormatException) {
                // esperado
            }
        }
    }
}
