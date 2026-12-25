package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Cuánto puede estar girada la cámara respecto del lado por el que se ve algo para acercarse sin girarla. */
private val KEPT_TURN = (75.0 * PI / 180.0).toFloat()

/**
 * La caja (en reposo) que encuadra «Acercar»: las piezas del músculo del lado `side` y las del centro (sin lado, el derecho),
 * o la pieza suelta `piece` (hueso o músculo sin ficha). `null` si no hay nada elegido.
 */
fun focusBox(model: AnatomyModel, muscle: Muscle?, side: Side?, piece: Piece?): Pair<Vec3, Vec3>? {
    if (muscle == null) return piece?.let { it.min to it.max }
    val all = model.piecesOf(muscle)
    val wanted = side ?: Side.RIGHT
    // Sin piezas de ese lado, todas: mejor encuadrar el músculo entero que nada.
    val own = all.filter { it.side == wanted || it.side == Side.CENTER }.ifEmpty { all }
    if (own.isEmpty()) return null
    var low = own.first().min
    var high = own.first().max
    for (p in own) {
        low = Vec3(min(low.x, p.min.x), min(low.y, p.min.y), min(low.z, p.min.z))
        high = Vec3(max(high.x, p.max.x), max(high.y, p.max.y), max(high.z, p.max.z))
    }
    return low to high
}

/** El giro con el que acercarse a algo que se ve desde `facing`: el de ahora (`current`) si ya lo deja a la vista. */
fun focusYaw(facing: Float, current: Float): Float =
    if (abs(wrapAngle(current - facing)) <= KEPT_TURN) current else facing
