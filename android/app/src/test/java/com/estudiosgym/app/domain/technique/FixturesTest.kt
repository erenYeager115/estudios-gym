package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.data.technique.PoseTrackFile
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Calibración con puntos extraídos de vídeos reales (Wikimedia Commons; los vídeos no están en el
 * repositorio). Cada fixture lleva a mano lo que se vio: rechazo esperado o repeticiones, fallos
 * evidentes (`mustHave`) y fallos que no deben salir en vídeos de buena técnica (`mustNotHave`).
 */
class FixturesTest {
    private val dir = File("src/test/resources/technique")

    private fun strings(a: kotlinx.serialization.json.JsonElement?): Set<String> =
        (a as? JsonArray)?.map { it.jsonPrimitive.content }?.toSet() ?: emptySet()

    @Test
    fun everyFixtureHasAttribution() {
        val fixtures = Json.parseToJsonElement(File(dir, "fixtures.json").readText()).jsonObject
            .getValue("fixtures").jsonArray
        assertTrue(fixtures.isNotEmpty())
        for (f in fixtures.map { it.jsonObject }) {
            for (key in listOf("file", "exerciseId", "expect", "licence", "source", "author", "title")) {
                assertTrue("falta $key en ${f["file"]}", f[key]?.jsonPrimitive?.content?.isNotBlank() == true)
            }
            assertTrue(File(dir, f.getValue("file").jsonPrimitive.content).exists())
            // CC BY exige nombrar al autor: nada de textos provisionales.
            val author = f.getValue("author").jsonPrimitive.content.lowercase()
            assertTrue("autor provisional en ${f["file"]}",
                listOf("ver la página", "desconocido", "pendiente", "todo").none { it in author })
        }
    }

    @Test
    fun cutsAreDetectedOnlyInEditedVideos() {
        // El orden de rechazos (FRONTAL antes que cortes) esconde esto en analyze(): se comprueba aparte.
        val fixtures = Json.parseToJsonElement(File(dir, "fixtures.json").readText()).jsonObject
            .getValue("fixtures").jsonArray.map { it.jsonObject }
        for (f in fixtures) {
            val file = f.getValue("file").jsonPrimitive.content
            val edited = f["edited"]?.jsonPrimitive?.boolean ?: false
            val cuts = countCuts(selectPerson(PoseTrackFile.read(File(dir, file))))
            assertEquals("$file: cortes ($cuts)", edited, cuts >= CUTS_TO_REJECT)
        }
    }

    @Test
    fun everyFixtureMatchesItsLabels() {
        val fixtures = Json.parseToJsonElement(File(dir, "fixtures.json").readText()).jsonObject
            .getValue("fixtures").jsonArray.map { it.jsonObject }
        for (f in fixtures) {
            val file = f.getValue("file").jsonPrimitive.content
            val expect = f.getValue("expect").jsonPrimitive.content
            val track = PoseTrackFile.read(File(dir, file))
            val outcome = analyze(f.getValue("exerciseId").jsonPrimitive.content, track, ANALYZERS)
            if (expect != "OK") {
                assertEquals("$file: rechazo", Rejection.valueOf(expect), (outcome as? AnalysisOutcome.Rejected)?.reason)
                continue
            }
            assertTrue("$file: rechazo inesperado $outcome", outcome is AnalysisOutcome.Ok)
            outcome as AnalysisOutcome.Ok
            val reps = f.getValue("reps").jsonPrimitive.int
            val tol = f["tolerance"]?.jsonPrimitive?.int ?: 0
            assertTrue("$file: repeticiones ${outcome.reps.size}, esperadas $reps ±$tol",
                outcome.reps.size in (reps - tol)..(reps + tol))
            f["reliable"]?.let { assertEquals("$file: fiable", it.jsonPrimitive.boolean, outcome.score.reliable) }
            f["noScore"]?.let { assertEquals("$file: sin nota", it.jsonPrimitive.boolean, outcome.score.value == null) }
            val codes = outcome.markers.map { it.code }.toSet()
            val missing = strings(f["mustHave"]) - codes
            assertTrue("$file: faltan $missing (salió $codes)", missing.isEmpty())
            val unexpected = strings(f["mustNotHave"]) intersect codes
            assertTrue("$file: no debían salir $unexpected", unexpected.isEmpty())
        }
    }
}
