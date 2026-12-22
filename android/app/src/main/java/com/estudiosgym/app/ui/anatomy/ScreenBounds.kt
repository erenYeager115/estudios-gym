package com.estudiosgym.app.ui.anatomy

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Rectángulo de la ventana (píxeles, con el origen abajo a la izquierda, como `glScissor`) que ocupa lo que se dibuja:
 * [reset], un [add] por caja y [finish]. No usa OpenGL ni reserva memoria, así que sirve en cada cuadro y en las pruebas.
 * Es siempre prudente: si alguna esquina queda detrás del ojo o hay un número raro, sale la ventana entera.
 */
internal class ScreenBounds {
    var x = 0
        private set
    var y = 0
        private set
    var width = 0
        private set
    var height = 0
        private set
    val isEmpty: Boolean get() = width == 0 || height == 0

    private var minX = 0f
    private var minY = 0f
    private var maxX = 0f
    private var maxY = 0f
    private var everything = false

    fun reset() {
        minX = Float.POSITIVE_INFINITY; minY = Float.POSITIVE_INFINITY
        maxX = Float.NEGATIVE_INFINITY; maxY = Float.NEGATIVE_INFINITY
        everything = false
    }

    /** Añade una caja en milímetros, colocada con `model` y proyectada con `viewProjection` (16 floats, columna a columna). */
    fun add(viewProjection: FloatArray, model: FloatArray, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        if (everything) return
        for (corner in 0 until 8) {
            val px = if (corner and 1 == 0) x0 else x1
            val py = if (corner and 2 == 0) y0 else y1
            val pz = if (corner and 4 == 0) z0 else z1
            val wx = model[0] * px + model[4] * py + model[8] * pz + model[12]
            val wy = model[1] * px + model[5] * py + model[9] * pz + model[13]
            val wz = model[2] * px + model[6] * py + model[10] * pz + model[14]
            val vp = viewProjection
            val w = vp[3] * wx + vp[7] * wy + vp[11] * wz + vp[15]
            val sx = (vp[0] * wx + vp[4] * wy + vp[8] * wz + vp[12]) / w
            val sy = (vp[1] * wx + vp[5] * wy + vp[9] * wz + vp[13]) / w
            // Detrás del ojo la proyección no vale. Entre el ojo y el plano cercano sí: solo sale más grande.
            if (!(w > MIN_W) || !sx.isFinite() || !sy.isFinite()) {
                everything = true
                return
            }
            minX = minOf(minX, sx); maxX = maxOf(maxX, sx)
            minY = minOf(minY, sy); maxY = maxOf(maxY, sy)
        }
    }

    /** Pasa a píxeles, añade `margin` por cada lado y recorta a la ventana. Sin cajas, o si todo cae fuera, queda vacío. */
    fun finish(windowWidth: Int, windowHeight: Int, margin: Int) {
        x = 0; y = 0; width = 0; height = 0
        if (everything) {
            width = windowWidth
            height = windowHeight
            return
        }
        if (minX > maxX) return
        val left = low(minX, windowWidth, margin)
        val right = high(maxX, windowWidth, margin)
        val bottom = low(minY, windowHeight, margin)
        val top = high(maxY, windowHeight, margin)
        if (right <= left || top <= bottom) return
        x = left; y = bottom
        width = right - left; height = top - bottom
    }

    private fun low(ndc: Float, size: Int, margin: Int) =
        (floor((ndc * 0.5f + 0.5f) * size) - margin).coerceIn(0f, size.toFloat()).toInt()

    private fun high(ndc: Float, size: Int, margin: Int) =
        (ceil((ndc * 0.5f + 0.5f) * size) + margin).coerceIn(0f, size.toFloat()).toInt()

    private companion object {
        const val MIN_W = 1e-3f
    }
}
