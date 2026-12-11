package com.estudiosgym.app.domain.anatomy

/**
 * Identificadores para elegir una pieza tocando la pantalla: en el pase de elección cada pieza se
 * pinta de un color plano `0xRRGGBB = índice + 1`, y el 0 (negro) queda para el fondo.
 */
object PickIds {
    /** Con 24 bits caben 2^24 − 1 piezas (el 0 es el fondo). */
    const val MAX_PIECES = 0xFFFFFF

    fun encode(pieceIndex: Int): Int {
        require(pieceIndex in 0 until MAX_PIECES) { "índice de pieza fuera de rango: $pieceIndex" }
        return pieceIndex + 1
    }

    /** `rgb` es el píxel leído; el byte alto (alfa) se ignora. Devuelve `null` si es el fondo. */
    fun decode(rgb: Int): Int? {
        val id = rgb and 0xFFFFFF
        return if (id == 0) null else id - 1
    }
}
