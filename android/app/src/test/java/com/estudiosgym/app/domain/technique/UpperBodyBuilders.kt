package com.estudiosgym.app.domain.technique

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

// Utilidades de las pruebas de los analizadores del tren superior (tareas 6 y 7).
// Plano del cuerpo: `fwd` hacia delante y `up` altura sobre el suelo, como en SyntheticLifter.
// Las direcciones se miden desde la vertical hacia arriba, positivas hacia delante.

/** El punto a [len] de [this] en la dirección [thetaDeg]. */
fun Vec.moved(thetaDeg: Float, len: Float): Vec {
    val r = Math.toRadians(thetaDeg.toDouble())
    return Vec(fwd + len * kotlin.math.sin(r).toFloat(), up + len * cos(r).toFloat())
}

/**
 * Codo y muñeca de un brazo: el brazo (hombro→codo) apunta a [thetaUpper] y el codo queda con el
 * ángulo interior [elbowDeg] (180 = recto); el antebrazo se dobla hacia el lado «de atrás» del brazo.
 */
fun armJoints(shoulder: Vec, thetaUpper: Float, elbowDeg: Float, ua: Float = 0.14f, fa: Float = 0.12f): Pair<Vec, Vec> {
    val elbow = shoulder.moved(thetaUpper, ua)
    val wrist = elbow.moved(thetaUpper - (180f - elbowDeg), fa)
    return elbow to wrist
}

/**
 * Codo de un brazo cuya muñeca está en [wrist]: la intersección de las circunferencias de radio
 * [ua] alrededor del hombro y [fa] alrededor de la muñeca, la de menor `fwd` si [back] y la de mayor si no.
 */
fun elbowFor(shoulder: Vec, wrist: Vec, ua: Float = 0.14f, fa: Float = 0.12f, back: Boolean = true): Vec {
    val dx = wrist.fwd - shoulder.fwd
    val dy = wrist.up - shoulder.up
    val d = sqrt(dx * dx + dy * dy).coerceIn(kotlin.math.abs(ua - fa) + 1e-4f, ua + fa - 1e-4f)
    val a = (ua * ua - fa * fa + d * d) / (2 * d)
    val h = sqrt(maxOf(0f, ua * ua - a * a))
    val ux = dx / d
    val uy = dy / d
    val px = shoulder.fwd + a * ux
    val py = shoulder.up + a * uy
    val c1 = Vec(px + h * -uy, py + h * ux)
    val c2 = Vec(px - h * -uy, py - h * ux)
    return if ((c1.fwd < c2.fwd) == back) c1 else c2
}

/** Posición intermedia entre dos puntos. */
fun mixVec(a: Vec, b: Vec, t: Float) = Vec(mix(a.fwd, b.fwd, t), mix(a.up, b.up, t))

/** Curva 0 → 1 de coseno para [t] en 0..1 (0 fuera por debajo, 1 fuera por encima). */
fun ease(t: Float): Float = when {
    t <= 0f -> 0f
    t >= 1f -> 1f
    else -> (0.5 - 0.5 * cos(PI * t)).toFloat()
}

/**
 * Perfil de una repetición con la fase `p` (0,5 = giro): baja en `descent` (fracción de la mitad de
 * la repetición, la última antes del giro) y vuelve en `ascent` (fracción de la segunda mitad, la primera
 * tras el giro). 0 = posición de reposo, 1 = giro. Con `descent = ascent = 1` es una campana.
 */
fun profile(p: Float, descent: Float = 1f, ascent: Float = 1f, linear: Boolean = false): Float {
    val curve: (Float) -> Float = if (linear) { t -> t.coerceIn(0f, 1f) } else ::ease
    return if (p < 0.5f) curve((p / 0.5f - (1f - descent)) / descent)
    else 1f - curve((p - 0.5f) / 0.5f / ascent)
}
