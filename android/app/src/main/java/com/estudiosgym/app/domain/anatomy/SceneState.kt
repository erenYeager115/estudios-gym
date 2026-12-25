package com.estudiosgym.app.domain.anatomy

/** Cómo se dibuja una pieza. `HIDDEN` no se dibuja ni se puede tocar; `DIMMED` va desaturada, sin transparencia. */
enum class PieceStyle { NORMAL, SELECTED, SYNERGIST, ANTAGONIST, DIMMED, HIDDEN, SECONDARY }

/**
 * Lo que la vista debe dibujar: el estilo de cada pieza, en el orden de `AnatomyModel.pieces`, y las zonas
 * de origen e inserción que se tiñen sobre los huesos (las primeras [MAX_PAINTED_ZONES]; vacío = ninguna).
 *
 * Con `animation` todas las piezas que se ven se dibujan en esa postura (piel y huesos; qué se ve lo dicen `styles`); sin
 * ella (lo normal), en reposo. La postura no se debe modificar: para cambiarla hay que poner otra escena.
 *
 * `highlightedZone` (índice en `zones`) es la zona elegida: las demás se apagan hacia el color del hueso.
 *
 * `equipment` es el material de gimnasio de ese mismo instante (`null` = ninguno): tapa lo que tiene detrás y no se puede
 * tocar. Las dos cosas a la vez salen de [Clip.sceneAt].
 */
class SceneState(
    val styles: Array<PieceStyle>,
    val zones: List<MuscleZone> = emptyList(),
    val animation: BodyPose? = null,
    val equipment: EquipmentFrame? = null,
    val highlightedZone: Int? = null,
)
