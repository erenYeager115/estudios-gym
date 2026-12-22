package com.estudiosgym.app.ui.anatomy

/**
 * Cuántas fichas tienen puesto a la vez un modo de teclado en una ventana. El modo original se guarda al entrar la
 * primera y solo se devuelve cuando se va la última: al pasar de un músculo a otro las dos conviven un momento.
 */
internal class SoftInputHold(private val wanted: Int) {
    private var holders = 0
    private var original = 0

    /** El modo que hay que poner; [current] es el que tiene ahora la ventana. */
    fun acquire(current: Int): Int {
        if (holders++ == 0) original = current
        return wanted
    }

    /** El modo que hay que devolver, o null si aún queda alguna ficha. */
    fun release(): Int? {
        if (holders == 0) return null
        return if (--holders == 0) original else null
    }
}
