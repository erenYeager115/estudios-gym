package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BENCH_CODES
import com.estudiosgym.app.domain.technique.analyzers.BarbellRowAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.BenchAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.OHP_CODES
import com.estudiosgym.app.domain.technique.analyzers.OverheadPressAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.ROW_CODES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Textos y registro de los analizadores de press banca, press militar y remo. */
class PressAndRowTextsTest {
    private val texts = parseTechniqueTexts(File("src/main/assets/technique_es.json").readText(Charsets.UTF_8))
    private val codes = BENCH_CODES + OHP_CODES + ROW_CODES

    @Test
    fun everyCodeHasAText() {
        assertEquals(13, codes.size)
        for (code in codes) {
            val t = texts.findings[code]
            assertTrue("falta el texto de $code", t != null)
            assertTrue("título de $code", t!!.title.length in 4..60)
            assertTrue("detalle de $code", t.detail.length >= 40)
            assertTrue("qué hacer de $code", t.fix.length >= 20)
        }
    }

    @Test
    fun noTextMakesCausalHealthClaimsOrUnmeasuredClaims() {
        // Lo que se mide son ángulos y alturas en el vídeo: nada de lesiones, zona lumbar ni columna.
        for (code in codes) {
            val t = texts.findings.getValue(code)
            val all = "${t.title} ${t.detail} ${t.fix}".lowercase()
            for (word in listOf("lesi", "lumbar", "peligro", "dolor", "se redondea", "espalda redondeada", "más peso", "mas peso")) {
                assertTrue("$code contiene «$word»", !all.contains(word))
            }
        }
    }

    @Test
    fun legDriveTextTalksAboutStrictPress() {
        val t = texts.findings.getValue("OHP_LEG_DRIVE")
        assertTrue("${t.detail} ${t.fix}".contains("press estricto"))
    }

    @Test
    fun hipsUpTextDoesNotCallItDangerous() {
        val t = texts.findings.getValue("BP_HIPS_UP")
        assertTrue(t.detail.contains("banco"))
    }

    @Test
    fun theAnalyzersAreRegistered() {
        for ((id, a) in listOf(
            "press-banca-barra" to BenchAnalyzer,
            "press-militar-barra" to OverheadPressAnalyzer,
            "remo-barra" to BarbellRowAnalyzer,
        )) {
            assertTrue(id, a in ANALYZERS)
            assertTrue(id, ANALYZERS.any { id in it.exerciseIds })
            assertTrue(a.rulePoints.isNotEmpty())
            assertTrue(a.minAmplitude > 0f)
            assertEquals(BodyUnit.UPPER_ARM, a.amplitudeUnit)
        }
    }
}
