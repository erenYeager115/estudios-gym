package com.estudiosgym.app.domain.anatomy

/**
 * Si una pieza se dibuja. Los músculos salen desde la capa elegida hacia dentro
 * (`layer >= visibleFromLayer`: 0 superficial, 2 profunda); los huesos siempre; del cuerpo base
 * solo el de la capa elegida (`layer == visibleFromLayer`), para que no tape los músculos de esa capa.
 */
fun isVisible(piece: Piece, visibleFromLayer: Int): Boolean =
    when (piece.kind) {
        PieceKind.MUSCLE -> piece.layer >= visibleFromLayer
        PieceKind.BONE, PieceKind.SKIN -> true
        PieceKind.BASE -> piece.layer == visibleFromLayer
    }

/** Si un toque puede elegir la pieza; el cuerpo base es solo relleno y la piel no es ningún músculo. */
fun Piece.isPickable(): Boolean = kind != PieceKind.BASE && kind != PieceKind.SKIN
