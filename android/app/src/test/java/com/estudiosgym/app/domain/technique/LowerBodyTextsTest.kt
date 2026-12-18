package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.DEADLIFT_CODES
import com.estudiosgym.app.domain.technique.analyzers.DeadliftAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.ROMANIAN_DEADLIFT_CODES
import com.estudiosgym.app.domain.technique.analyzers.RomanianDeadliftAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.SQUAT_CODES
import com.estudiosgym.app.domain.technique.analyzers.SquatAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Textos y registro de los analizadores de sentadilla y pesos muertos. */
class LowerBodyTextsTest {
    private val texts = parseTechniqueTexts(File("src/main/assets/technique_es.json").readText(Charsets.UTF_8))

    @Test
    fun everyCodeOfTheThreeAnalyzersHasAText() {
        val codes = SQUAT_CODES + DEADLIFT_CODES + ROMANIAN_DEADLIFT_CODES
        assertEquals(16, codes.size)
        for (code in codes) {
            val t = texts.findings[code]
            assertTrue("falta el texto de $code", t != null)
            assertTrue("título de $code", t!!.title.length in 4..60)
            assertTrue("detalle de $code", t.detail.length >= 40)
            assertTrue("qué hacer de $code", t.fix.length >= 20)
        }
    }

    @Test
    fun noTextClaimsToMeasureTheSpine() {
        // No hay puntos de la columna: ningún texto afirma que se redondee como medida.
        for (code in SQUAT_CODES + DEADLIFT_CODES + ROMANIAN_DEADLIFT_CODES) {
            val t = texts.findings.getValue(code)
            val all = "${t.title} ${t.detail} ${t.fix}".lowercase()
            assertTrue("$code: afirma redondeo", !all.contains("se redondea") && !all.contains("espalda redondeada"))
        }
    }

    @Test
    fun theAnalyzersAreRegistered() {
        assertTrue(SquatAnalyzer in ANALYZERS)
        for (id in listOf("sentadilla-barra", "peso-muerto", "peso-muerto-rumano")) {
            assertTrue(id, ANALYZERS.any { id in it.exerciseIds })
        }
        assertTrue(DeadliftAnalyzer in ANALYZERS)
        assertTrue(RomanianDeadliftAnalyzer in ANALYZERS)
    }

    @Test
    fun analyzersDeclareRulePointsAndAmplitude() {
        for (a in listOf(SquatAnalyzer, DeadliftAnalyzer, RomanianDeadliftAnalyzer)) {
            assertTrue(a.rulePoints.isNotEmpty())
            assertTrue(a.minAmplitude > 0f)
        }
    }
}
