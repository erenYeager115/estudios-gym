package com.estudiosgym.app.domain.progress

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** Función de distribución de la normal estándar (aproximación de erfc, error relativo ~1e-7). */
fun normalCdf(z: Double): Double {
    val x = -z / sqrt(2.0)
    val t = 1 / (1 + 0.5 * abs(x))
    val poly = -1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418 + t * (-0.18628806 +
        t * (0.27886807 + t * (-1.13520398 + t * (1.48851587 + t * (-0.82215223 + t * 0.17087277))))))))
    val tail = t * exp(-x * x + poly)
    val erfc = if (x >= 0) tail else 2 - tail
    return erfc / 2
}

/** Inversa de [normalCdf] por bisección; [p] debe estar en (0,1). */
fun normalQuantile(p: Double): Double {
    require(p > 0 && p < 1) { "p fuera de (0,1): $p" }
    var low = -10.0
    var high = 10.0
    repeat(60) {
        val middle = (low + high) / 2
        if (normalCdf(middle) < p) low = middle else high = middle
    }
    return (low + high) / 2
}
