package com.estudiosgym.app.domain.anatomy

import kotlin.math.sqrt

/**
 * Dónde queda cada pieza al mover el esqueleto, sin tocar sus vértices en cada cuadro: por cada segmento que mueve algo de la
 * pieza, la caja en reposo de los vértices que lo siguen (aunque sea en parte).
 *
 * Un vértice que sigue a un solo segmento cae en la caja de ese segmento movida con él. Uno mezclado entre dos se mueve por un
 * arco entre sus dos sitios y puede abombarse fuera de las dos cajas; [bulge] calcula cuánto crecerlas. No es una cota
 * demostrada: es una estimación holgada que `SkinStretchTest` comprueba en las animaciones y en posturas al azar dentro de los
 * límites. Si alguna vez se queda corta, a una línea le falta un trozo en el borde del recorte. Inmutable: se comparte entre
 * las vistas 3D.
 */
class SkinBoxes internal constructor(model: AnatomyModel) {
    private val skeleton = model.skeleton
    private val segments: Array<IntArray>

    /** Seis números por segmento de la pieza: mínimo (x, y, z) y máximo (x, y, z), en mm del reposo. */
    private val boxes: Array<FloatArray>

    /** Por cada segmento de la pieza, lo más lejos de su articulación que hay un vértice repartido entre él y otros (0 = ninguno). */
    private val radii: Array<FloatArray>

    init {
        val n = skeleton.joints.size
        val box = FloatArray(6 * n)
        val radius = FloatArray(n)
        val all = model.pieces.map { piece ->
            for (i in box.indices) box[i] = if (i % 6 < 3) Float.MAX_VALUE else -Float.MAX_VALUE
            radius.fill(0f)
            val p = model.positions(piece)
            for (v in 0 until piece.vertexCount) {
                val x = p[3 * v]; val y = p[3 * v + 1]; val z = p[3 * v + 2]
                for (k in 0 until INFLUENCES) {
                    val weight = model.segmentWeight(piece, v, k)
                    if (weight == 0) continue
                    val s = model.segmentIndex(piece, v, k)
                    val o = 6 * s
                    box[o] = minOf(box[o], x); box[o + 1] = minOf(box[o + 1], y); box[o + 2] = minOf(box[o + 2], z)
                    box[o + 3] = maxOf(box[o + 3], x); box[o + 4] = maxOf(box[o + 4], y); box[o + 5] = maxOf(box[o + 5], z)
                    if (weight < 255) {
                        val c = skeleton.joints[s].center
                        val dx = x - c.x; val dy = y - c.y; val dz = z - c.z
                        radius[s] = maxOf(radius[s], sqrt(dx * dx + dy * dy + dz * dz))
                    }
                }
            }
            val used = (0 until n).filter { box[6 * it] <= box[6 * it + 3] }.toIntArray()
            Triple(used, FloatArray(6 * used.size) { box[6 * used[it / 6] + it % 6] }, FloatArray(used.size) { radius[used[it]] })
        }
        segments = Array(all.size) { all[it].first }
        boxes = Array(all.size) { all[it].second }
        radii = Array(all.size) { all[it].third }
    }

    /** Cuántos segmentos mueven la pieza `piece` (su posición en `AnatomyModel.pieces`). */
    fun count(piece: Int): Int = segments[piece].size

    /** El segmento número `k` de la pieza, como posición en `skeleton.joints`. */
    fun segment(piece: Int, k: Int): Int = segments[piece][k]

    /** Un lado de la caja de ese segmento: 0 a 2 son el mínimo en x, y, z y 3 a 5 el máximo. */
    fun edge(piece: Int, k: Int, side: Int): Float = boxes[piece][6 * k + side]

    /**
     * Cuántos mm crecer las cajas de la pieza por cada lado con los movimientos `bones` de [solveInto]. Al girar un ángulo θ
     * alrededor de una articulación, un arco se separa de su cuerda `radio · (1 − cos(θ/2))` como mucho, y `cos(θ/2)` es el
     * producto de los dos cuaterniones. Eso vale para un vértice repartido entre un segmento y su padre; para los repartidos entre
     * más segmentos (hombro, cadera) se **suman** los de cada articulación, que es una aproximación. No reserva memoria.
     */
    fun bulge(piece: Int, bones: FloatArray): Float {
        var sum = 0f
        val own = segments[piece]
        for (k in own.indices) {
            val radius = radii[piece][k]
            val parent = skeleton.parents[own[k]]
            if (radius == 0f || parent < 0) continue
            val a = own[k] * FLOATS_PER_JOINT
            val b = parent * FLOATS_PER_JOINT
            val cos = bones[a] * bones[b] + bones[a + 1] * bones[b + 1] + bones[a + 2] * bones[b + 2] + bones[a + 3] * bones[b + 3]
            sum += radius * (1 - cos).coerceIn(0f, 2f)
        }
        return sum
    }
}
