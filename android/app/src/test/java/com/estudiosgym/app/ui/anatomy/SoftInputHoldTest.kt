package com.estudiosgym.app.ui.anatomy

import org.junit.Assert.assertEquals
import org.junit.Test

class SoftInputHoldTest {
    private val original = 0 // «sin especificar», lo que tiene la ventana de la app
    private val resize = 16
    private val window = object : SoftInputWindow { override var softInputMode = original }
    private val mode get() = window.softInputMode
    private val hold = SoftInputHold(resize)

    private fun enter() = hold.enter(window)
    private fun leave() = hold.leave(window)

    @Test fun aSinglePageRestoresTheOriginalMode() {
        enter(); assertEquals(resize, mode)
        leave(); assertEquals(original, mode)
    }

    /** De un músculo a otro las dos fichas están compuestas durante la transición: la vieja se va después. */
    @Test fun theOldPageLeavingDoesNotUndoTheNewOne() {
        enter() // A
        enter() // B
        leave() // A
        assertEquals(resize, mode)
        leave() // B
        assertEquals(original, mode)
    }

    /** Al volver atrás entra A otra vez antes de que se vaya B. */
    @Test fun goingBackAndThenForwardKeepsTheOriginal() {
        enter(); enter(); leave() // A -> B
        enter(); leave() // atrás: B -> A
        enter(); leave() // adelante: A -> B
        assertEquals(resize, mode)
        leave()
        assertEquals(original, mode)
    }

    @Test fun afterEveryoneLeftTheNextPageReadsTheModeAgain() {
        enter(); leave()
        window.softInputMode = 48
        enter(); leave()
        assertEquals(48, mode)
    }

    /** Al recrear la actividad se va la ficha y vuelve a entrar, en la misma ventana o en una nueva. */
    @Test fun recreationEndsWithTheOriginalMode() {
        enter(); leave(); enter()
        assertEquals(resize, mode)
        leave()
        assertEquals(original, mode)
    }

    @Test fun leavingWithoutHoldersDoesNothing() {
        window.softInputMode = 48
        leave()
        assertEquals(48, mode)
    }
}
