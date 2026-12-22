package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.ZoneKind

/**
 * Colores de las piezas (RGB de 0 a 1), iguales con tema claro u oscuro. Hueso marfil; músculo rojizo
 * y más oscuro cuanto más profundo; los músculos que la app no lista (`muscle == null`) más apagados;
 * el cuerpo base, un tono de músculo oscuro.
 */
internal object PieceColors {
    private val BONE = floatArrayOf(0.93f, 0.89f, 0.78f)
    private val MUSCLE = floatArrayOf(0.74f, 0.27f, 0.25f)
    private val BASE_BODY = floatArrayOf(0.42f, 0.16f, 0.15f)
    val SELECTED = floatArrayOf(1.00f, 0.60f, 0.00f)
    val SYNERGIST = floatArrayOf(0.26f, 0.52f, 0.96f)
    val ANTAGONIST = floatArrayOf(0.62f, 0.36f, 0.84f)
    private val LAYER_SHADE = floatArrayOf(1.00f, 0.82f, 0.66f)

    /** Color de la pieza sin estilo: depende del tipo, la capa y si la app conoce el músculo. */
    fun base(piece: Piece): FloatArray {
        if (piece.kind == PieceKind.BONE) return BONE.copyOf()
        if (piece.kind == PieceKind.BASE) return BASE_BODY.copyOf()
        val shade = LAYER_SHADE[piece.layer.coerceIn(0, LAYER_SHADE.size - 1)]
        val color = FloatArray(3) { MUSCLE[it] * shade }
        return if (piece.muscle == null) mix(color, gray(color), 0.55f) else color
    }

    /** Color final según el estilo. `HIDDEN` no llega a pedirse: no se dibuja. */
    fun styled(piece: Piece, style: PieceStyle, base: FloatArray): FloatArray = when (style) {
        PieceStyle.NORMAL, PieceStyle.HIDDEN -> base
        PieceStyle.SELECTED -> SELECTED
        PieceStyle.SYNERGIST -> SYNERGIST
        PieceStyle.ANTAGONIST -> ANTAGONIST
        // Desaturado y algo más claro: se distingue de lo vivo sin hacerse transparente.
        PieceStyle.DIMMED -> mix(mix(base, gray(base), 0.85f), floatArrayOf(0.75f, 0.75f, 0.75f), 0.35f)
    }

    private fun gray(c: FloatArray): FloatArray {
        val l = 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2]
        return floatArrayOf(l, l, l)
    }

    private fun mix(a: FloatArray, b: FloatArray, t: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * t }
}

/** Colores fijos de las zonas de unión sobre el hueso (los mismos en el dibujo y en la leyenda). */
internal object ZoneColors {
    val ORIGIN = floatArrayOf(0.10f, 0.72f, 0.28f)
    val INSERTION = floatArrayOf(0.96f, 0.36f, 0.04f)

    /** No se debe modificar el arreglo devuelto. */
    fun of(kind: ZoneKind): FloatArray = if (kind == ZoneKind.ORIGIN) ORIGIN else INSERTION
}

/**
 * Color final de cada pieza y estilo, calculado una sola vez y guardado: `color` devuelve siempre la
 * misma instancia, así que el bucle de dibujo no asigna memoria (se llama por pieza y por cuadro).
 * Solo se usa desde el hilo de OpenGL.
 */
internal class PieceColorCache(private val pieces: List<Piece>) {
    private val base = Array(pieces.size) { PieceColors.base(pieces[it]) }
    private val styled = Array(PieceStyle.entries.size) { arrayOfNulls<FloatArray>(pieces.size) }

    /** No se debe modificar el arreglo devuelto: es compartido. */
    fun color(piece: Piece, style: PieceStyle): FloatArray {
        val slot = styled[style.ordinal]
        return slot[piece.index] ?: PieceColors.styled(piece, style, base[piece.index]).also { slot[piece.index] = it }
    }
}
