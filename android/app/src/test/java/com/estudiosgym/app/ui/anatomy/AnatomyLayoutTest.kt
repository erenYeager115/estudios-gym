package com.estudiosgym.app.ui.anatomy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuándo la pantalla de Anatomía en vertical deja de caber y pasa a desplazarse. Todo en dp. */
class AnatomyLayoutTest {

    // Los huecos entre las partes suman 44: con 500 de alto y 100 + 76 + 60 de controles, tarjeta y créditos quedan 220.
    @Test fun aBodyOf220FitsWithoutScrolling() = assertFalse(pageMustScroll(500f, 100f, 76f, 60f))

    @Test fun aSmallerBodyMakesThePageScroll() = assertTrue(pageMustScroll(499f, 100f, 76f, 60f))

    @Test fun creditsCountOnlyUpToTheirCap() {
        assertFalse(pageMustScroll(552f, 100f, 76f, 400f))
        assertTrue(pageMustScroll(551f, 100f, 76f, 400f))
    }
}
