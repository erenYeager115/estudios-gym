package com.estudiosgym.app.domain.anatomy

import kotlin.math.sqrt

/**
 * Lo que se estiran o encogen las aristas del cuerpo en una postura, como veces su longitud en reposo.
 *
 * `worst` es la razón que más se aparta de 1 (`×0,1` se aparta tanto como `×10`), `violations` lo que incumple la regla y
 * `exceptions` lo que solo pasa por estar junto al hombro o la cadera: así cada excepción queda a la vista.
 */
internal data class StretchReport(val worst: Float, val violations: List<String>, val exceptions: List<String> = emptyList())

private val STRETCH = 0.2f..3f
private val STRETCH_NEAR_BALL = 0.1f..5f
private const val NEAR_BALL_MM = 40f

/** Aristas más cortas que esto en reposo: la razón no significa nada. */
private const val MIN_EDGE_MM = 1e-3f

/** Las aristas de una pieza que se puede estirar (las de peso 1 a un solo segmento no pueden). */
private class SkinnedPiece(val id: String, val rest: FloatArray, val idx: IntArray, val w: IntArray, val edges: IntArray, val near: BooleanArray)

private val prepared = java.util.WeakHashMap<AnatomyModel, List<SkinnedPiece>>()

private fun edge(p: FloatArray, a: Int, b: Int): Float {
    val x = p[3 * a] - p[3 * b]; val y = p[3 * a + 1] - p[3 * b + 1]; val z = p[3 * a + 2] - p[3 * b + 2]
    return sqrt(x * x + y * y + z * z)
}

private fun prepare(model: AnatomyModel): List<SkinnedPiece> {
    val balls = model.skeleton.joints.filter { it.id.startsWith("shoulder_") || it.id.startsWith("hip_") }.map { it.center }
    return model.pieces.mapNotNull { piece ->
        val idx = model.segmentIndices(piece)
        val w = model.segmentWeights(piece)
        if ((0 until piece.vertexCount).all { w[4 * it] == 255 && idx[4 * it] == idx[0] }) return@mapNotNull null
        val rest = model.positions(piece)
        val t = model.indices(piece)
        val seen = HashSet<Long>(t.size)
        val edges = ArrayList<Int>(t.size)
        for (k in t.indices step 3) for (e in 0..2) {
            val a = minOf(t[k + e], t[k + (e + 1) % 3]); val b = maxOf(t[k + e], t[k + (e + 1) % 3])
            if (seen.add(a.toLong() shl 32 or b.toLong()) && edge(rest, a, b) > MIN_EDGE_MM) { edges += a; edges += b }
        }
        val near = BooleanArray(piece.vertexCount) { v ->
            balls.any { c ->
                val x = rest[3 * v] - c.x; val y = rest[3 * v + 1] - c.y; val z = rest[3 * v + 2] - c.z
                x * x + y * y + z * z < NEAR_BALL_MM * NEAR_BALL_MM
            }
        }
        SkinnedPiece(piece.id, rest, idx, w, edges.toIntArray(), near)
    }
}

/** Todos los vértices de una pieza en una postura: lo mismo que [skinVertex], de golpe. */
internal fun skinAll(rest: FloatArray, idx: IntArray, w: IntArray, bones: FloatArray): FloatArray {
    val out = FloatArray(rest.size)
    val q = FloatArray(8)
    for (v in 0 until rest.size / 3) {
        q.fill(0f)
        for (k in 0 until INFLUENCES) {
            val weight = w[4 * v + k]
            if (weight != 0) for (c in 0..7) q[c] += weight * bones[8 * idx[4 * v + k] + c]
        }
        val n = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        for (c in 0..7) q[c] /= n
        val x = rest[3 * v]; val y = rest[3 * v + 1]; val z = rest[3 * v + 2]
        val cx = q[1] * z - q[2] * y + q[3] * x + q[4]
        val cy = q[2] * x - q[0] * z + q[3] * y + q[5]
        val cz = q[0] * y - q[1] * x + q[3] * z + q[6]
        out[3 * v] = x + 2 * (q[1] * cz - q[2] * cy + q[3] * q[4] - q[7] * q[0])
        out[3 * v + 1] = y + 2 * (q[2] * cx - q[0] * cz + q[3] * q[5] - q[7] * q[1])
        out[3 * v + 2] = z + 2 * (q[0] * cy - q[1] * cx + q[3] * q[6] - q[7] * q[2])
    }
    return out
}

/** Aplica el criterio de estirado de la piel (diseño, §4.3.2) a todas las piezas del modelo en esa postura. */
internal fun edgeStretch(model: AnatomyModel, pose: BodyPose): StretchReport {
    val pieces = synchronized(prepared) { prepared.getOrPut(model) { prepare(model) } }
    val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
    model.skeleton.solveInto(pose, bones)
    var worst = 1f
    val violations = ArrayList<String>()
    val exceptions = ArrayList<String>()
    for (piece in pieces) {
        val moved = skinAll(piece.rest, piece.idx, piece.w, bones)
        var bad = 0; var excused = 0; var low = 1f; var high = 1f
        for (e in piece.edges.indices step 2) {
            val a = piece.edges[e]; val b = piece.edges[e + 1]
            val ratio = edge(moved, a, b) / edge(piece.rest, a, b)
            if (!ratio.isFinite()) { bad++; worst = Float.POSITIVE_INFINITY; continue }
            if (away(ratio) > away(worst)) worst = ratio
            if (ratio in STRETCH) continue
            low = minOf(low, ratio); high = maxOf(high, ratio)
            if ((piece.near[a] || piece.near[b]) && ratio in STRETCH_NEAR_BALL) excused++ else bad++
        }
        val range = "×%.2f–×%.2f".format(low, high)
        if (bad > 0) violations += "${piece.id}: $bad aristas $range"
        if (excused > 0) exceptions += "${piece.id}: $excused aristas $range"
    }
    return StretchReport(worst, violations, exceptions)
}

/** Cuánto se aparta de 1 una razón, igual al encoger que al estirar. */
private fun away(ratio: Float) = maxOf(ratio, 1 / maxOf(ratio, 1e-6f))
