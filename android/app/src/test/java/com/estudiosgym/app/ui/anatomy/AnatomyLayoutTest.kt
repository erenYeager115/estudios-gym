package com.estudiosgym.app.ui.anatomy

import org.junit.Assert.assertEquals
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

    // La tarjeta reserva su texto más largo (título y detalle de dos líneas) para no cambiar de alto al elegir.

    @Test fun theCardReservesTwoLinesOfTitleAndDetail() {
        assertEquals(88f, selectionCardHeight(24f, 16f, buttonsBlock = 0f), 0f)
        assertEquals("nunca menos que la de siempre", 76f, selectionCardHeight(12f, 8f, buttonsBlock = 0f), 0f)
    }

    @Test fun buttonsOnTheirOwnLinesAddTheirHeight() {
        // A 200 %: 2 × 48 + 2 × 32 de texto, 8 de relleno y dos líneas de botones de 56.
        assertEquals(280f, selectionCardHeight(48f, 32f, buttonsBlock = 112f), 0f)
    }

    @Test fun buttonsGoBelowWithBigTextOrANarrowCard() {
        assertFalse(cardButtonsBelow(screenWidth = 340f, fontScale = 1.3f))
        assertTrue(cardButtonsBelow(screenWidth = 339f, fontScale = 1f))
        assertTrue(cardButtonsBelow(screenWidth = 400f, fontScale = 1.31f))
    }
}
