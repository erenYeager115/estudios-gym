package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.sqrt

/** Lo más hondo que entra en una pieza la piel que se mueve con una articulación, en todo el recorrido. */
internal data class Overlap(val piece: String, val joint: String, val mm: Float, val allowed: Float, val at: Float, val muscle: String, val vertices: Int) {
    val ok get() = mm <= allowed
    override fun toString() = "t=%.2f: $muscle ($joint) entra %.0f mm en «$piece» (hasta %.0f); %d vértices a la vez como mucho".format(at, mm, allowed, vertices)
}

/** Lo que puede entrar la piel en una pieza sin que el clip lo diga: menos que esto no se ve y la piel tampoco es más exacta. */
internal const val SKIN_TOLERANCE_MM = 5f

/** Lo que se hunde el material en la mano o el pie que lo agarra o lo lleva. */
internal const val GRIP_MM = 20f

/** Un sólido convexo de una malla, como planos hacia fuera (nx, ny, nz, d) y su caja, en coordenadas de la malla. */
private class Solid(val planes: FloatArray, val low: FloatArray, val high: FloatArray) {
    /** Si su caja, colocada por `m`, toca la caja del mundo `min`..`max`. */
    fun near(m: FloatArray, min: FloatArray, max: FloatArray): Boolean {
        for (a in 0..2) {
            var lo = m[12 + a]; var hi = m[12 + a]
            for (b in 0..2) {
                val x = m[4 * b + a] * low[b]; val y = m[4 * b + a] * high[b]
                lo += minOf(x, y); hi += maxOf(x, y)
            }
            if (lo > max[a] || hi < min[a]) return false
        }
        return true
    }

    /** Milímetros desde el punto hasta la cara más cercana si está dentro; negativo o cero, fuera. */
    fun depth(x: Float, y: Float, z: Float): Float {
        var least = Float.MAX_VALUE
        for (k in planes.indices step 4) {
            val d = planes[k + 3] - planes[k] * x - planes[k + 1] * y - planes[k + 2] * z
            if (d <= 0f) return 0f
            if (d < least) least = d
        }
        return least
    }
}

private fun solids(mesh: EquipmentMesh): List<Solid> = mesh.solids.mapIndexed { s, start ->
    val end = mesh.solids.getOrElse(s + 1) { mesh.indices.size }
    val planes = ArrayList<FloatArray>()
    val low = FloatArray(3) { Float.MAX_VALUE }
    val high = FloatArray(3) { -Float.MAX_VALUE }
    fun point(i: Int) = FloatArray(3) { mesh.positions[3 * (mesh.indices[i].toInt() and 0xFFFF) + it] }
    for (i in start until end step 3) {
        val a = point(i); val b = point(i + 1); val c = point(i + 2)
        for (p in listOf(a, b, c)) for (k in 0..2) { low[k] = minOf(low[k], p[k]); high[k] = maxOf(high[k], p[k]) }
        val u = FloatArray(3) { b[it] - a[it] }; val v = FloatArray(3) { c[it] - a[it] }
        val n = floatArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
        val length = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        if (length < 1e-6f) continue
        for (k in 0..2) n[k] /= length
        val d = n[0] * a[0] + n[1] * a[1] + n[2] * a[2]
        if (planes.none { abs(it[0] - n[0]) + abs(it[1] - n[1]) + abs(it[2] - n[2]) < 1e-3f && abs(it[3] - d) < 0.05f }) planes += floatArrayOf(n[0], n[1], n[2], d)
    }
    Solid(planes.flatMap { it.asIterable() }.toFloatArray(), low, high)
}

/** Lo que no cambia entre clips de un modelo: la piel en reposo y con qué articulación se mueve más cada vértice. */
private class SkinPiece(val id: String, val rest: FloatArray, val idx: IntArray, val w: IntArray) {
    val main = IntArray(rest.size / 3) { v -> idx[4 * v + (0 until INFLUENCES).maxBy { w[4 * v + it] }] }
}

private val skins = java.util.WeakHashMap<AnatomyModel, List<SkinPiece>>()

private fun joined(anchor: String?): List<String> = when (val limb = anchor?.let(Limb::of)) {
    null -> emptyList()
    else -> listOf(limb.joints.last()) + if (limb.hand) emptyList() else listOf("toes_${limb.side}")
}

/**
 * Cuánto se mete la piel (todas las piezas de `model`, ya movidas) en el material a lo largo del clip, por pieza y articulación. Cada
 * caja, cilindro y bola del material es un sólido convexo y se mira cada vértice de la piel contra él; el suelo es todo lo que hay
 * bajo z = 0. Sale todo lo que pasa de [SKIN_TOLERANCE_MM], permitido o no ([Overlap.ok]): lo permitido es lo que agarra o lleva cada
 * mano y pie ([GRIP_MM]) y los `contacts` del clip. El cable en sí no se mira (es más fino que la distancia entre vértices).
 */
internal fun skinInGear(model: AnatomyModel, clip: Clip, instants: Int = 25): List<Overlap> {
    val pieces = synchronized(skins) { skins.getOrPut(model) { model.pieces.map { SkinPiece(it.id, model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) } } }
    val joints = model.skeleton.joints
    val scene = clip.scene()
    val solids = scene.pieces.map { p -> p.parts.mapIndexed { k, part -> if (p.kind == EquipmentKind.CABLE && k == 1) emptyList() else solids(part.mesh) } }
    val floor = scene.pieces.firstOrNull { it.kind == EquipmentKind.FLOOR }?.id ?: "suelo"

    val allowed = HashMap<Pair<String, String>, Float>()
    fun allow(piece: String, ids: List<String>, mm: Float) = ids.forEach { allowed.merge(piece to it, mm, ::maxOf) }
    for (e in clip.equipment) allow(e.id, joined(e.attachTo), GRIP_MM)
    for (step in clip.steps) step.limb?.let { track ->
        for (key in track.track.values) key.ref?.let { allow(scene.pieces[it.piece].id, joined(track.limb.id), GRIP_MM) }
    }
    for (c in clip.contacts) allow(c.piece, c.body, c.mm)

    val worst = HashMap<Pair<String, String>, Overlap>()
    val bones = FloatArray(joints.size * FLOATS_PER_JOINT)
    val low = FloatArray(3); val high = FloatArray(3)
    val counts = HashMap<Pair<String, String>, Int>()
    for (i in 0 until instants) {
        val t = clip.durationS * i / (instants - 1)
        model.skeleton.solveInto(clip.poseAt(t, model.skeleton, scene), bones)
        counts.clear()
        fun note(piece: String, joint: Int, muscle: String, mm: Float) {
            val key = piece to joints[joint].id
            val n = counts.merge(key, 1, Int::plus)!!
            val old = worst[key]
            worst[key] = if (old == null || mm > old.mm) Overlap(piece, key.second, mm, allowed[key] ?: SKIN_TOLERANCE_MM, t, muscle, maxOf(n, old?.vertices ?: 0))
            else if (n > old.vertices) old.copy(vertices = n) else old
        }
        for (skin in pieces) {
            val p = skinAll(skin.rest, skin.idx, skin.w, bones)
            low.fill(Float.MAX_VALUE); high.fill(-Float.MAX_VALUE)
            for (k in p.indices) { val a = k % 3; if (p[k] < low[a]) low[a] = p[k]; if (p[k] > high[a]) high[a] = p[k] }
            if (low[2] < -SKIN_TOLERANCE_MM) for (v in p.indices step 3) if (p[v + 2] < -SKIN_TOLERANCE_MM) note(floor, skin.main[v / 3], skin.id, -p[v + 2])
            for ((g, gear) in scene.pieces.withIndex()) for ((k, part) in gear.parts.withIndex()) for (solid in solids[g][k]) {
                val m = part.transform
                if (!solid.near(m, low, high)) continue
                for (v in p.indices step 3) {
                    val x = p[v] - m[12]; val y = p[v + 1] - m[13]; val z = p[v + 2] - m[14]
                    val mm = solid.depth(m[0] * x + m[1] * y + m[2] * z, m[4] * x + m[5] * y + m[6] * z, m[8] * x + m[9] * y + m[10] * z)
                    if (mm > SKIN_TOLERANCE_MM) note(gear.id, skin.main[v / 3], skin.id, mm)
                }
            }
        }
    }
    return worst.values.sortedByDescending { it.mm - it.allowed }
}
