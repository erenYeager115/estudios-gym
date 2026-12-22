package com.estudiosgym.app.domain.anatomy

import kotlin.math.cos
import kotlin.math.sin

/**
 * Postura del cuerpo entero. Los ejes que no salen en `angles` valen 0 y los repetidos se suman. `rootPosition` (mm) es
 * cuánto se **desplaza** la raíz desde el reposo, y `rootRotation` gira el cuerpo alrededor del centro de la raíz: con los dos
 * por defecto el cuerpo queda como en el archivo.
 */
data class BodyPose(
    val rootPosition: Vec3 = Vec3(0f, 0f, 0f),
    val rootRotation: Quat = Quat.IDENTITY,
    val angles: List<JointAngle> = emptyList(),
)

/** Números por articulación en [solveInto]: dos `vec4`. */
const val FLOATS_PER_JOINT = 8

/**
 * Movimiento de cada segmento respecto al reposo, en el orden de [Skeleton.joints]: `T = T_padre · L`, con los giros de `L`
 * encadenados en el orden de [AXIS_ORDER]. Ver [solveInto], que hace lo mismo sin reservar memoria.
 */
fun Skeleton.solve(pose: BodyPose): Array<DualQuat> {
    val m = FloatArray(joints.size * FLOATS_PER_JOINT)
    solveInto(pose, m)
    return Array(joints.size) { i ->
        val o = i * FLOATS_PER_JOINT
        DualQuat(Quat(m[o], m[o + 1], m[o + 2], m[o + 3]), Quat(m[o + 4], m[o + 5], m[o + 6], m[o + 7]))
    }
}

/**
 * Escribe en `out` el cuaternión dual de cada segmento, listo para un `uniform vec4[2 · n]`: `out[8i..8i+3]` es la parte real
 * `(x, y, z, w)` del segmento `i` y `out[8i+4..8i+7]` la dual `(x, y, z, w)`, con la traslación en mm. No reserva memoria.
 *
 * **Signo:** cada giro entra con parte real `cos(ángulo/2)` y al signo del producto no se le toca nunca, así que el signo de
 * cada segmento dice por qué lado ha llegado hasta ahí. Por eso el sombreador suma `peso · q` tal cual y normaliza, **sin**
 * corregir el signo por vértice (como [skinVertex] y `tools/anatomia/pesos.py`).
 *
 * Un ángulo no finito cuenta como 0; un giro de la raíz nulo o no finito es la identidad, y una posición no finita, 0. Los
 * ángulos fuera de límites se aplican igual (ver [checkLimits]). Una articulación o un eje que no existe, o un `out` pequeño,
 * es un `IllegalArgumentException`.
 */
fun Skeleton.solveInto(pose: BodyPose, out: FloatArray) {
    require(out.size >= joints.size * FLOATS_PER_JOINT) { "hacen falta ${joints.size * FLOATS_PER_JOINT} números y hay ${out.size}" }
    requireKnownAxes(pose)
    for (i in joints.indices) {
        val center = joints[i].center
        val cx = center.x.toDouble(); val cy = center.y.toDouble(); val cz = center.z.toDouble()
        // Parte real (x, y, z, w) y dual (dx, dy, dz, dw) acumuladas
        var x = 0.0; var y = 0.0; var z = 0.0; var w = 1.0
        var dx = 0.0; var dy = 0.0; var dz = 0.0; var dw = 0.0
        val parent = parents[i]
        if (parent >= 0) {
            val o = parent * FLOATS_PER_JOINT
            x = out[o].toDouble(); y = out[o + 1].toDouble(); z = out[o + 2].toDouble(); w = out[o + 3].toDouble()
            dx = out[o + 4].toDouble(); dy = out[o + 5].toDouble(); dz = out[o + 6].toDouble(); dw = out[o + 7].toDouble()
        } else {
            val q = pose.rootRotation
            val n = q.length()
            if (n.isFinite() && n > 1e-6) { x = q.x / n; y = q.y / n; z = q.z / n; w = q.w / n }
            val p = pose.rootPosition
            val moves = p.x.isFinite() && p.y.isFinite() && p.z.isFinite()
            val tx = if (moves) p.x / 2.0 else 0.0
            val ty = if (moves) p.y / 2.0 else 0.0
            val tz = if (moves) p.z / 2.0 else 0.0
            // Giro alrededor del centro (c × q) y después la traslación (½·t·q)
            dx = cy * z - cz * y + tx * w + ty * z - tz * y
            dy = cz * x - cx * z + ty * w + tz * x - tx * z
            dz = cx * y - cy * x + tz * w + tx * y - ty * x
            dw = -(tx * x + ty * y + tz * z)
        }
        val names = axisNames[i]
        val vectors = axisVectors[i]
        for (k in names.indices) {
            val deg = pose.sum(joints[i].id, names[k])
            if (deg == 0.0) continue
            val half = halfAngle(deg)
            val s = sin(half)
            // Giro del eje: real (a, b, c, e), dual (centro × parte vectorial, 0)
            val a = vectors[3 * k] * s; val b = vectors[3 * k + 1] * s; val c = vectors[3 * k + 2] * s; val e = cos(half)
            val f = cy * c - cz * b; val g = cz * a - cx * c; val h = cx * b - cy * a
            // dual = real · dual del giro + dual · real del giro
            val nx = w * f + y * h - z * g + dw * a + e * dx + dy * c - dz * b
            val ny = w * g + z * f - x * h + dw * b + e * dy + dz * a - dx * c
            val nz = w * h + x * g - y * f + dw * c + e * dz + dx * b - dy * a
            val nw = -(x * f + y * g + z * h) + dw * e - (dx * a + dy * b + dz * c)
            dx = nx; dy = ny; dz = nz; dw = nw
            val rx = w * a + e * x + y * c - z * b
            val ry = w * b + e * y + z * a - x * c
            val rz = w * c + e * z + x * b - y * a
            w = w * e - x * a - y * b - z * c
            x = rx; y = ry; z = rz
        }
        val o = i * FLOATS_PER_JOINT
        out[o] = x.toFloat(); out[o + 1] = y.toFloat(); out[o + 2] = z.toFloat(); out[o + 3] = w.toFloat()
        out[o + 4] = dx.toFloat(); out[o + 5] = dy.toFloat(); out[o + 6] = dz.toFloat(); out[o + 7] = dw.toFloat()
    }
}

/**
 * Los movimientos de [solveInto] como matrices 4×4 columna a columna (una por segmento, ya reservadas en `out`): para mover
 * cajas en la CPU. No reserva memoria.
 */
fun boneMatrices(bones: FloatArray, out: Array<FloatArray>) {
    for (i in out.indices) {
        val o = i * FLOATS_PER_JOINT
        val x = bones[o]; val y = bones[o + 1]; val z = bones[o + 2]; val w = bones[o + 3]
        val a = bones[o + 4]; val b = bones[o + 5]; val c = bones[o + 6]; val d = bones[o + 7]
        val m = out[i]
        m[0] = 1 - 2 * (y * y + z * z); m[1] = 2 * (x * y + z * w); m[2] = 2 * (x * z - y * w); m[3] = 0f
        m[4] = 2 * (x * y - z * w); m[5] = 1 - 2 * (x * x + z * z); m[6] = 2 * (y * z + x * w); m[7] = 0f
        m[8] = 2 * (x * z + y * w); m[9] = 2 * (y * z - x * w); m[10] = 1 - 2 * (x * x + y * y); m[11] = 0f
        m[12] = 2 * (w * a - d * x + y * c - z * b)
        m[13] = 2 * (w * b - d * y + z * a - x * c)
        m[14] = 2 * (w * c - d * z + x * b - y * a)
        m[15] = 1f
    }
}

/**
 * Los ejes que se salen de sus límites (p. ej. `knee_R.flex: 170° fuera de [0°, 150°]`), contando la suma de los ángulos
 * repetidos, y los ángulos que no son un número. Vacía = todo bien. Solo avisa: nada se recorta.
 */
fun Skeleton.checkLimits(pose: BodyPose): List<String> {
    requireKnownAxes(pose)
    val problems = ArrayList<String>()
    for ((i, joint) in joints.withIndex()) for (axis in axisNames[i]) {
        if (pose.angles.any { it.joint == joint.id && it.axis == axis && !it.deg.isFinite() }) problems += "${joint.id}.$axis: ángulo no válido"
        val deg = pose.sum(joint.id, axis).toFloat()
        val range = joint.limits.getValue(axis)
        if (pose.angles.any { it.joint == joint.id && it.axis == axis } && deg !in range) {
            problems += "${joint.id}.$axis: ${deg.es()} fuera de [${range.start.es()}, ${range.endInclusive.es()}]"
        }
    }
    return problems
}

private fun Float.es(): String = toString().removeSuffix(".0").replace('.', ',') + "°"

/** Suma (en grados) de los ángulos finitos de un eje. Recorre la lista por índice para no reservar memoria. */
private fun BodyPose.sum(joint: String, axis: String): Double {
    var sum = 0.0
    for (k in angles.indices) {
        val a = angles[k]
        if (a.deg.isFinite() && a.axis == axis && a.joint == joint) sum += a.deg
    }
    return sum
}

private fun Skeleton.requireKnownAxes(pose: BodyPose) {
    for (k in pose.angles.indices) {
        val a = pose.angles[k]
        val i = indexOf(a.joint)
        require(i >= 0) { "articulación «${a.joint}» desconocida" }
        require(joints[i].axes.containsKey(a.axis)) { "la articulación «${a.joint}» no tiene el eje «${a.axis}»" }
    }
}

/** El vértice número `vertex` de una pieza. */
data class PieceVertex(val piece: Piece, val vertex: Int)

/**
 * Dónde queda (mm) un vértice con los movimientos de [solve]: la referencia en CPU de lo que hace el sombreador, para las
 * pruebas. Mezcla con el signo de la cadena, sin corregirlo: con el brazo arriba (hombro 180° + escápula 60°) el camino corto
 * entre el tórax y el brazo es el que no es, y el pectoral y el dorsal se doblarían al revés.
 */
fun skinVertex(model: AnatomyModel, pieceVertex: PieceVertex, dqs: Array<DualQuat>): Vec3 {
    val (piece, vertex) = pieceVertex
    val idx = IntArray(INFLUENCES) { model.segmentIndex(piece, vertex, it) }
    val w = FloatArray(INFLUENCES) { model.segmentWeight(piece, vertex, it).toFloat() }
    return blend(dqs, idx, w, fixSigns = false).apply(model.position(piece, vertex))
}
