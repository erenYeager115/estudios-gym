package com.estudiosgym.app.domain.anatomy

/** Cómo se dibuja una pieza. `HIDDEN` no se dibuja ni se puede tocar; `DIMMED` va desaturada, sin transparencia. */
enum class PieceStyle { NORMAL, SELECTED, SYNERGIST, ANTAGONIST, DIMMED, HIDDEN }

/**
 * Lo que la vista debe dibujar: el estilo de cada pieza, en el orden de `AnatomyModel.pieces`, y las zonas
 * de origen e inserción que se tiñen sobre los huesos (las primeras [MAX_PAINTED_ZONES]; vacío = ninguna).
 *
 * Con `animation` el dibujador muestra solo los huesos del lado derecho y del centro (cada uno con la matriz de
 * su segmento) y el músculo protagonista deformado, con los estilos de `styles`; lo demás queda oculto. Sin
 * `animation` (lo normal) se dibuja el cuerpo en reposo, sin cambios.
 */
class SceneState(
    val styles: Array<PieceStyle>,
    val zones: List<MuscleZone> = emptyList(),
    val animation: AnimatedScene? = null,
)
