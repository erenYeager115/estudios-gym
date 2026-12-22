package com.estudiosgym.app.domain.anatomy

/**
 * Identificadores para elegir una pieza tocando la pantalla: en el pase de elección cada pieza se
 * pinta de un color plano `0xRRGGBB = índice + 1`, y el 0 (negro) queda para «nada»: el fondo y lo que no
 * se puede elegir (ver [pickId]).
 */
object PickIds {
    /** El identificador de «nada»: [decode] devuelve `null`. */
    const val NONE = 0

    /** Con 24 bits caben 2^24 − 1 piezas (el 0 es «nada»). */
    const val MAX_PIECES = 0xFFFFFF

    fun encode(pieceIndex: Int): Int {
        require(pieceIndex in 0 until MAX_PIECES) { "índice de pieza fuera de rango: $pieceIndex" }
        return pieceIndex + 1
    }

    /** `rgb` es el píxel leído; el byte alto (alfa) se ignora. Devuelve `null` si no hay pieza. */
    fun decode(rgb: Int): Int? {
        val id = rgb and 0xFFFFFF
        return if (id == NONE) null else id - 1
    }
}

/**
 * Con qué identificador se pinta una pieza en el pase de elección. Las no elegibles se pintan también, con
 * [PickIds.NONE]: así tapan lo que tienen detrás y un toque sobre ellas no elige nada.
 */
fun pickId(piece: Piece): Int = if (piece.isPickable()) PickIds.encode(piece.index) else PickIds.NONE
