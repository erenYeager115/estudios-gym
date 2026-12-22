package com.estudiosgym.app.ui.anatomy

import android.view.WindowManager.LayoutParams
import org.junit.Assert.assertEquals
import org.junit.Test

class SoftInputHoldTest {
    private val original = LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED // lo que tiene la ventana de la app
    private val resize = LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    private val pan = LayoutParams.SOFT_INPUT_ADJUST_PAN // lo que el modo automático elige para una ventana de Compose

    /** Como `ViewRootImpl.setLayoutParams`: un ajuste «sin especificar» deja en vigor el que había. */
    private val window = object : SoftInputWindow {
        var effective = pan
            private set
        override var softInputMode = original
            set(value) {
                field = value
                val mask = LayoutParams.SOFT_INPUT_MASK_ADJUST
                effective = if (value and mask != 0) value else (value and mask.inv()) or (effective and mask)
            }
    }
    private val mode get() = window.effective
    private val hold = SoftInputHold(resize)

    private fun enter() = hold.enter(window)
    private fun leave() = hold.leave(window)

    @Test fun aSinglePageRestoresTheOriginalMode() {
        enter(); assertEquals(resize, mode)
        leave(); assertEquals(pan, mode)
    }

    /** De un músculo a otro las dos fichas están compuestas durante la transición: la vieja se va después. */
    @Test fun theOldPageLeavingDoesNotUndoTheNewOne() {
        enter() // A
        enter() // B
        leave() // A
        assertEquals(resize, mode)
        leave() // B
        assertEquals(pan, mode)
    }

    /** Al volver atrás entra A otra vez antes de que se vaya B. */
    @Test fun goingBackAndThenForwardKeepsTheOriginal() {
        enter(); enter(); leave() // A -> B
        enter(); leave() // atrás: B -> A
        enter(); leave() // adelante: A -> B
        assertEquals(resize, mode)
        leave()
        assertEquals(pan, mode)
    }

    @Test fun afterEveryoneLeftTheNextPageReadsTheModeAgain() {
        enter(); leave()
        window.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        enter(); leave()
        assertEquals(LayoutParams.SOFT_INPUT_ADJUST_NOTHING, mode)
    }

    /** Al recrear la actividad se va la ficha y vuelve a entrar, en la misma ventana o en una nueva. */
    @Test fun recreationEndsWithTheOriginalMode() {
        enter(); leave(); enter()
        assertEquals(resize, mode)
        leave()
        assertEquals(pan, mode)
    }

    @Test fun theOtherBitsOfTheOriginalModeAreKept() {
        window.softInputMode = LayoutParams.SOFT_INPUT_STATE_HIDDEN
        enter(); leave()
        assertEquals(LayoutParams.SOFT_INPUT_STATE_HIDDEN or pan, window.softInputMode)
        enter(); leave() // y no se va moviendo con las siguientes visitas
        assertEquals(LayoutParams.SOFT_INPUT_STATE_HIDDEN or pan, window.softInputMode)
    }

    @Test fun leavingWithoutHoldersDoesNothing() {
        window.softInputMode = resize
        leave()
        assertEquals(resize, mode)
    }
}
