package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.MuscleGroup
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.Side

/**
 * Retoques de dibujo por pieza que aplica el sombreador de vértices (también en el pase de elección, que usa el mismo):
 * cerrar la rendija entre las dos mitades de un músculo y evitar que lo de debajo asome por las láminas finas.
 */
internal object PieceShaping {
    /** Hacia dónde queda la mitad (+1 izquierda, −1 derecha) en los músculos con dos mitades; 0 = no se toca. */
    fun weldSide(piece: Piece): Float = when {
        piece.kind != PieceKind.MUSCLE -> 0f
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

    private val HEAD = setOf("skull_C", "mandible_C")
    private val LONG_BONES = listOf("humerus_", "radius_", "ulna_", "femur_", "tibia_", "fibula_")
}
