package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.pow

/** Una vista de la [OrbitCamera]: orientación (radianes), distancia al centro y centro (mm). */
class CameraView(val yaw: Float, val pitch: Float, val distance: Float, val target: Vec3)

/** Un rayo desde el ojo: `direction` es unitaria. */
class Ray(val origin: Vec3, val direction: Vec3)

/**
 * La vista a la fracción `t` (de 0 a 1) del camino entre `from` y `to`: gira por el lado corto, el centro va en línea
 * recta y la distancia en progresión geométrica (así el acercamiento se ve a ritmo constante).
 */
fun lerp(from: CameraView, to: CameraView, t: Float): CameraView {
    if (!(t > 0f)) return from
    if (t >= 1f) return to
    fun mix(a: Float, b: Float) = a + (b - a) * t
    return CameraView(
        yaw = wrapAngle(from.yaw + wrapAngle(to.yaw - from.yaw) * t),
        pitch = mix(from.pitch, to.pitch),
        distance = from.distance * (to.distance / from.distance).pow(t),
        target = Vec3(mix(from.target.x, to.target.x), mix(from.target.y, to.target.y), mix(from.target.z, to.target.z)),
    )
}

/** El mismo ángulo entre −π y π. */
internal fun wrapAngle(a: Float): Float {
    val twoPi = (2 * PI).toFloat()
    var r = a % twoPi
    if (r > PI) r -= twoPi
    if (r < -PI) r += twoPi
    return r
}
