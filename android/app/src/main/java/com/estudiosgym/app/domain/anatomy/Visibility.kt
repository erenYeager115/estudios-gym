package com.estudiosgym.app.domain.anatomy

/**
 * Si una pieza se dibuja. Los músculos salen desde la capa elegida hacia dentro
 * (`layer >= visibleFromLayer`: 0 superficial, 2 profunda); los huesos solo con el esqueleto activado.
 */
fun isVisible(piece: Piece, visibleFromLayer: Int, skeleton: Boolean): Boolean =
    when (piece.kind) {
        PieceKind.MUSCLE -> piece.layer >= visibleFromLayer
        PieceKind.BONE -> skeleton
    }
