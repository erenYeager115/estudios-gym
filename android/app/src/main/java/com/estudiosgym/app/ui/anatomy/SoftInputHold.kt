package com.estudiosgym.app.ui.anatomy

/** El modo de teclado de una ventana, leído y escrito en el atributo. */
internal interface SoftInputWindow {
    /**
     * `attributes.softInputMode`. Al escribirlo hay que tocar el atributo: `Window.setSoftInputMode(0)` no lo cambia,
     * y 0 (sin especificar) es justo lo que suele haber que devolver.
     */
    var softInputMode: Int
}

/**
 * Cuántas fichas tienen puesto a la vez un modo de teclado en una ventana. El modo original se guarda al entrar la
 * primera y solo se devuelve cuando se va la última: al pasar de un músculo a otro las dos conviven un momento.
 */
internal class SoftInputHold(private val wanted: Int) {
    private var holders = 0
    private var original = 0

    fun enter(window: SoftInputWindow) {
        if (holders++ == 0) original = window.softInputMode
        window.softInputMode = wanted
    }

    fun leave(window: SoftInputWindow) {
        if (holders == 0) return
        if (--holders == 0) window.softInputMode = original
    }
}
