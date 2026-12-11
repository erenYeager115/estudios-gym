package com.estudiosgym.app.domain.anatomy

/** Cómo se dibuja una pieza. `HIDDEN` no se dibuja ni se puede tocar; `DIMMED` va desaturada, sin transparencia. */
enum class PieceStyle { NORMAL, SELECTED, SYNERGIST, ANTAGONIST, DIMMED, HIDDEN }

/** Lo que la vista debe dibujar: el estilo de cada pieza, en el orden de `AnatomyModel.pieces`. */
class SceneState(val styles: Array<PieceStyle>)
