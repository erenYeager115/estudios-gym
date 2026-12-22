package com.estudiosgym.app.ui.anatomy

import kotlin.math.abs

/**
 * De quién es un arrastre que empieza sobre el cuerpo en 3D: del cuerpo o de la página en la que está. Suelto en su pantalla
 * (`embedded` falso), siempre del cuerpo. Dentro de una página que se desplaza, del cuerpo los de dos dedos y los que empiezan más
 * bien en horizontal; los de un dedo más bien en vertical son de la página. Lo decidido vale hasta levantar los dedos, con una excepción: un
 * segundo dedo se lo quita a la página, pero solo si esta aún no ha empezado a desplazarse; después el gesto ya no llega aquí. `slop`: píxeles que hay que moverse para que sea un arrastre (los del sistema).
 */
internal class GestureClaim(private val embedded: Boolean, slop: Int) {
    // La mitad: hay que decidir antes de que la página, con el margen entero, se quede el gesto.
    private val threshold = slop / 2f
    private var startX = 0f
    private var startY = 0f
    private var decided = false

    /** Si el arrastre es (ya) del cuerpo. */
    var isBody = false
        private set

    fun down(x: Float, y: Float) {
        startX = x
        startY = y
        isBody = !embedded
        decided = !embedded
    }

    fun move(x: Float, y: Float, fingers: Int) {
        if (fingers > 1) {
            isBody = true
            decided = true
        }
        if (decided) return
        val dx = abs(x - startX)
        val dy = abs(y - startY)
        if (maxOf(dx, dy) < threshold) return
        isBody = dx > dy
        decided = true
    }
}
