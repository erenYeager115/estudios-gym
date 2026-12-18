package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BENCH_CODES
import com.estudiosgym.app.domain.technique.analyzers.BarbellCurlAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.CURL_CODES
import com.estudiosgym.app.domain.technique.analyzers.DEADLIFT_CODES
import com.estudiosgym.app.domain.technique.analyzers.LAT_PULLDOWN_CODES
import com.estudiosgym.app.domain.technique.analyzers.LatPulldownAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.OHP_CODES
import com.estudiosgym.app.domain.technique.analyzers.ROMANIAN_DEADLIFT_CODES
import com.estudiosgym.app.domain.technique.analyzers.ROW_CODES
import com.estudiosgym.app.domain.technique.analyzers.SQUAT_CODES
import com.estudiosgym.app.domain.technique.analyzers.TRICEPS_PUSHDOWN_CODES
import com.estudiosgym.app.domain.technique.analyzers.TricepsPushdownAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Textos y registro de jalón, extensión de tríceps en polea y curl, y comprobación global de la fase. */
class ArmsTextsTest {
    private val texts = parseTechniqueTexts(File("src/main/assets/technique_es.json").readText(Charsets.UTF_8))
    private val newCodes = LAT_PULLDOWN_CODES + TRICEPS_PUSHDOWN_CODES + CURL_CODES
    private val allCodes = SQUAT_CODES + DEADLIFT_CODES + ROMANIAN_DEADLIFT_CODES + BENCH_CODES +
        OHP_CODES + ROW_CODES + newCodes

    @Test
    fun everyNewCodeHasAText() {
        assertEquals(15, newCodes.size)
        for (code in newCodes) {
            val t = texts.findings[code]
            assertTrue("falta el texto de $code", t != null)
            assertTrue("título de $code", t!!.title.length in 4..60)
            assertTrue("detalle de $code", t.detail.length >= 40)
            assertTrue("qué hacer de $code", t.fix.length >= 20)
        }
    }

    @Test
    fun everyCodeHasATextAndEveryExerciseHasAnAnalyzer() {
        for (id in TECHNIQUE_EXERCISES) {
            assertTrue("sin analizador: $id", ANALYZERS.any { id in it.exerciseIds })
            assertTrue("sin textos de ejercicio: $id", id in texts.exercises)
        }
        for (code in allCodes) assertTrue("falta el texto de $code", code in texts.findings)
        // Y al revés: ningún texto de fallo huérfano.
        assertEquals(allCodes, texts.findings.keys)
    }

    @Test
    fun noTextMakesCausalHealthClaimsOrUnmeasuredClaims() {
        for (code in newCodes) {
            val t = texts.findings.getValue(code)
            val all = "${t.title} ${t.detail} ${t.fix}".lowercase()
            for (word in listOf("lesi", "lumbar", "peligro", "dolor", "se redondea", "espalda redondeada", "más peso", "mas peso")) {
                assertTrue("$code contiene «$word»", !all.contains(word))
            }
        }
    }

    @Test
    fun theAnalyzersAreRegistered() {
        for ((id, a) in listOf(
            "jalon-pecho" to LatPulldownAnalyzer,
            "extension-polea-cuerda" to TricepsPushdownAnalyzer,
            "extension-polea-barra" to TricepsPushdownAnalyzer,
            "curl-barra" to BarbellCurlAnalyzer,
        )) {
            assertTrue(id, a in ANALYZERS)
            assertTrue(id, id in a.exerciseIds)
            assertTrue(a.rulePoints.isNotEmpty())
            assertTrue(a.minAmplitude > 0f)
            assertEquals(BodyUnit.UPPER_ARM, a.amplitudeUnit)
        }
    }

    @Test
    fun noExerciseIsServedByTwoAnalyzers() {
        for (id in TECHNIQUE_EXERCISES) assertEquals(id, 1, ANALYZERS.count { id in it.exerciseIds })
    }
}
