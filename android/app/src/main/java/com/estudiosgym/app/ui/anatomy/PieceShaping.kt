package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.MuscleGroup
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Side

/**
 * Retoques de dibujo por pieza que aplica el sombreador de vértices (también en el pase de elección, que usa el mismo):
 * cerrar la rendija entre las dos mitades de un músculo y evitar que lo de debajo asome por las láminas finas.
 */
internal object PieceShaping {
    /** Los vértices de una mitad a menos de esto del plano central se llevan a él... */
    const val WELD_REACH_MM = 5.5f

    /** ...pasándose esto, para que las dos mitades se solapen. */
    const val WELD_OVERLAP_MM = 0.3f

    /** Ancho de la franja, a cada lado del centro, en la que la normal va pasando a mirar de frente. */
    const val WELD_SHADE_MM = 45f

    /**
     * Hacia dónde queda la mitad (+1 izquierda, −1 derecha) en los músculos cuyas mitades se tocan en el centro; 0 = no se
     * une. Los glúteos, los pectorales y los oblicuos no están: entre sus mitades hay un hueco de verdad (el surco, el
     * esternón, el recto abdominal).
     */
    fun weldSide(piece: Piece): Float = when {
        piece.id.dropLast(2) !in MEETS_AT_THE_CENTRE -> 0f
        piece.side == Side.LEFT -> 1f
        piece.side == Side.RIGHT -> -1f
        else -> 0f
    }

    /** Hacia dónde mira la piel en el centro del cuerpo (−1 delante, +1 detrás) en los músculos del tronco; 0 en los demás. */
    fun weldNormal(piece: Piece): Float = when (piece.group) {
        MuscleGroup.CORE, MuscleGroup.CHEST -> -1f
        MuscleGroup.SCAP_RETRACTORS, MuscleGroup.LATS, MuscleGroup.ERECTORS -> 1f
        else -> 0f
    }

    /**
     * Cuántos milímetros se aleja la pieza solo en profundidad (no cambia de sitio en pantalla). Las láminas del modelo
     * se cruzan un poco y lo de debajo asomaba a trocitos. Solo cuenta la diferencia entre piezas: primero las capas de
     * músculo, detrás los huesos que van por dentro y al final el cuerpo base. Los huesos que se ven en la superficie se
     * hunden poco, y nada las piezas rehechas (cabeza, manos y pies), que tienen que tapar los tendones que llevan dentro.
     */
    fun sinkMm(piece: Piece): Float = when (piece.kind) {
        PieceKind.MUSCLE -> piece.layer * 3f
        PieceKind.BASE -> 10f
        PieceKind.SKIN -> 0f
        PieceKind.BONE -> {
            val name = piece.id
            when {
                name in HEAD || name.startsWith("hand_") || name.startsWith("foot_") -> 0f
                name.startsWith("rib_") || (piece.side == Side.CENTER && name != "sternum_C") -> 8f
                LONG_BONES.any { name.startsWith(it) } -> 6f
                else -> 2f
            }
        }
    }

    /**
     * Lo que se hunde de verdad al dibujar. Con zonas teñidas (origen e inserción, en las fichas) no se hunden ni los
     * huesos teñidos, que tienen que verse enteros, ni el músculo elegido, porque el hueso le taparía el borde.
     */
    fun drawnSinkMm(sink: Float, style: PieceStyle, zonesPainted: Boolean, hasZone: Boolean): Float =
        if (zonesPainted && (hasZone || style == PieceStyle.SELECTED)) 0f else sink

    private val MEETS_AT_THE_CENTRE = setOf(
        "rectus_abdominis", "lats", "traps_upper", "traps_mid", "rhomboids", "erectors",
        "splenius_capitis", "splenius_cervicis", "semispinalis_capitis", "semispinalis_cervicis", "semispinalis_thoracis",
        "serratus_posterior_superior", "serratus_posterior_inferior",
    )
    private val HEAD = setOf("skull_C", "mandible_C")
    private val LONG_BONES = listOf("humerus_", "radius_", "ulna_", "femur_", "tibia_", "fibula_")
}
