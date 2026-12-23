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

/**
 * Lo que se perdona a la mano que se apoya y al pie que pisa o lleva una pieza. A la muñeca y al antebrazo de la mano que agarra, nada: la
 * barra cruza la palma.
 */
internal const val SUPPORT_MM = 10f

/**
 * Lo que puede hundirse la mano que agarra (palma, dedos y pulgar) en el mango que rodea, y solo en ese. Aquí se mide cada vértice hasta
 * la cara más cercana y no [Solid.push]: con la mano cerrada hay piel por todos los lados y apartar el mango no la saca.
 *
 * Con la mano alineada con el mango los dedos entran 2 mm. Cuando la muñeca no da más (barra a la espalda) la mano queda torcida unos
 * 15° y el borde de la palma, a 40 mm del centro, entra 7. Un pulgar abierto a través de la barra entra 10 o más.
 */
internal const val HOLD_MM = 8f

/** Desde la muñeca hacia los dedos, donde empieza la palma. */
private const val PALM_STARTS_MM = 35f

/** Las 26 direcciones de un cubo: hacia dónde se prueba a sacar una pieza con muchas caras (una bola). */
private val AROUND = (0 until 27).filter { it != 13 }.map { k ->
    val v = floatArrayOf(k % 3 - 1f, k / 3 % 3 - 1f, k / 9 - 1f)
    val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    FloatArray(3) { v[it] / n }
}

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

    /** Distancia con signo a la cara que más lejos deja al punto (en las esquinas, algo menos que la real); para antes si pasa de `most`. */
    fun distance(x: Float, y: Float, z: Float, most: Float): Float {
        var far = -Float.MAX_VALUE
        for (k in planes.indices step 4) {
            val d = planes[k] * x + planes[k + 1] * y + planes[k + 2] * z - planes[k + 3]
            if (d > far) far = d
            if (far >= most) break
        }
        return far
    }

    /** Si el punto está dentro o a `mm` como mucho de sus caras. */
    fun within(x: Float, y: Float, z: Float, mm: Float): Boolean =
        (planes.indices step 4).all { planes[it + 3] - planes[it] * x - planes[it + 1] * y - planes[it + 2] * z >= -mm }

    private val ways = (planes.indices step 4).map { floatArrayOf(planes[it], planes[it + 1], planes[it + 2]) }.takeIf { it.size <= 40 } ?: AROUND

    /**
     * Lo menos que hay que mover la pieza, en la mejor dirección, para que no le quede dentro ninguno de esos puntos (x, y, z seguidos).
     * Apoyada en la piel basta con lo que se ha hundido. Si la atraviesa, tiene piel por todos los lados: sacarla cuesta al menos su
     * medio grosor (los 14 mm de una barra), por fina que sea, y la distancia de cada punto a la cara más cercana no lo vería.
     */
    fun push(points: FloatArray, count: Int): Float {
        var best = Float.MAX_VALUE
        for (u in ways) {
            var need = 0f
            for (i in 0 until 3 * count step 3) {
                var exit = Float.MAX_VALUE
                for (k in planes.indices step 4) {
                    val along = planes[k] * u[0] + planes[k + 1] * u[1] + planes[k + 2] * u[2]
                    if (along <= 1e-4f) continue
                    val d = planes[k + 3] - planes[k] * points[i] - planes[k + 1] * points[i + 1] - planes[k + 2] * points[i + 2]
                    if (d / along < exit) exit = d / along
                }
                if (exit > need) need = exit
                if (need >= best) break
            }
            if (need < best) best = need
        }
        return best
    }
}

/** Los puntos de la piel que quedan dentro de un sólido y se mueven con la misma articulación. */
private class Inside {
    var points = FloatArray(96)
    var count = 0
    var deepest = 0f
    var muscle = ""

    fun add(x: Float, y: Float, z: Float, depth: Float, from: String) {
        if (3 * count == points.size) points = points.copyOf(2 * points.size)
        points[3 * count] = x; points[3 * count + 1] = y; points[3 * count + 2] = z
        count++
        if (depth > deepest) { deepest = depth; muscle = from }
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

    /** Si el vértice que empieza en `rest[at]` es de la palma o los dedos, y no de la muñeca. */
    fun isPalm(at: Int, skeleton: Skeleton, limb: Limb): Boolean {
        if (skeleton.joints[main[at / 3]].id in limb.digits) return true
        val f = frames.getOrPut(limb) { EndFrame(skeleton, limb) }
        return (0..2).sumOf { (rest[at + it] - f.center[it]) * f.third[it] } > PALM_STARTS_MM
    }

    private val frames = HashMap<Limb, EndFrame>()
}

private val skins = java.util.WeakHashMap<AnatomyModel, List<SkinPiece>>()

private fun joined(anchor: String?, contact: String = ""): List<String> = when (val limb = anchor?.let(Limb::of)) {
    null -> emptyList()
    else -> if (contact in Contacts.SHANK) listOf(limb.joints[1]) else limb.digits + limb.joints.last()
}

/** Cuánto se sale el punto (en coordenadas de la malla) de la caja de la pieza, en el eje en que más. */
private fun EquipmentPart.outside(x: Float, y: Float, z: Float): Float =
    floatArrayOf(x, y, z).withIndex().maxOf { (k, v) -> maxOf(corner(0, k) - v, v - corner(1, k)) }

/** Lo más que puede separarse de las piernas una pieza de `closeToLegs`: más, y en el dibujo se ve el hueco. */
internal const val LEG_GAP_MM = 15f

/**
 * En cada instante (t, mm), lo que hay entre la piel de las piernas y la pelvis y la superficie de la pieza `id`: el vértice más cercano.
 * Negativo, la piel está dentro (de eso se ocupa [skinInGear]).
 */
internal fun gapToLegs(model: AnatomyModel, clip: Clip, id: String, instants: Int): List<Pair<Float, Float>> {
    val pieces = synchronized(skins) { skins.getOrPut(model) { model.pieces.map { SkinPiece(it.id, model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) } } }
    val legs = BooleanArray(model.skeleton.joints.size) { j -> model.skeleton.joints[j].id.let { it == "root" || it.startsWith("hip_") || it.startsWith("knee_") } }
    val scene = clip.scene()
    val gear = scene.pieces.single { it.id == id }
    val solids = gear.parts.map { solids(it.mesh) }
    val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
    return (0 until instants).map { i ->
        val t = clip.durationS * i / (instants - 1)
        model.skeleton.solveInto(clip.poseAt(t, model.skeleton, scene), bones)
        var best = Float.MAX_VALUE
        for (skin in pieces) {
            val p = skinAll(skin.rest, skin.idx, skin.w, bones)
            for ((k, part) in gear.parts.withIndex()) {
                val m = part.transform
                for (v in p.indices step 3) {
                    if (!legs[skin.main[v / 3]]) continue
                    val x = p[v] - m[12]; val y = p[v + 1] - m[13]; val z = p[v + 2] - m[14]
                    val a = m[0] * x + m[1] * y + m[2] * z; val b = m[4] * x + m[5] * y + m[6] * z; val c = m[8] * x + m[9] * y + m[10] * z
                    for (solid in solids[k]) best = minOf(best, solid.distance(a, b, c, best))
                }
            }
        }
        t to best
    }
}

/** A esta distancia del suelo o del material, la piel está apoyada en él. */
internal const val RESTS_MM = 8f

/**
 * Los instantes (s) en los que nada del cuerpo toca el suelo ni el material que no lleva puesto: ni un pie, ni la espalda en un banco, ni
 * las manos en una barra. Las piezas con `attachTo` (la mancuerna en la mano, la barra a la espalda) van con el cuerpo y no sostienen.
 */
internal fun unsupportedInstants(model: AnatomyModel, clip: Clip, instants: Int): List<Float> {
    val pieces = synchronized(skins) { skins.getOrPut(model) { model.pieces.map { SkinPiece(it.id, model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) } } }
        // Los pies casi siempre bastan para saberlo: van primero.
        .sortedByDescending { "foot" in it.id }
    val scene = clip.scene()
    val carried = clip.equipment.filter { it.attachTo != null }.map { it.id }.toSet()
    val solids = scene.pieces.filter { it.id !in carried }.flatMap { p -> p.parts.map { part -> part to solids(part.mesh) } }
    val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)

    fun rests(p: FloatArray): Boolean {
        for (v in p.indices step 3) {
            if (p[v + 2] <= RESTS_MM) return true
            for ((part, list) in solids) {
                val m = part.transform
                val x = p[v] - m[12]; val y = p[v + 1] - m[13]; val z = p[v + 2] - m[14]
                val a = m[0] * x + m[1] * y + m[2] * z; val b = m[4] * x + m[5] * y + m[6] * z; val c = m[8] * x + m[9] * y + m[10] * z
                if (list.any { it.within(a, b, c, RESTS_MM) }) return true
                // Una placa (`FLOOR`) no tiene sólidos: es un rectángulo sin grosor.
                if (list.isEmpty() && part.outside(a, b, c) <= RESTS_MM) return true
            }
        }
        return false
    }

    return (0 until instants).map { clip.durationS * it / (instants - 1) }.filter { t ->
        model.skeleton.solveInto(clip.poseAt(t, model.skeleton, scene), bones)
        pieces.none { rests(skinAll(it.rest, it.idx, it.w, bones)) }
    }
}

/**
 * Cuánto se mete la piel (todas las piezas de `model`, ya movidas) en el material a lo largo del clip, por pieza y articulación. Cada
 * caja, cilindro y bola del material es un sólido convexo: se buscan los vértices de la piel que tiene dentro y se mide cuánto habría que
 * apartarlo ([Solid.push]); en el mango que rodea una mano, cuánto entra la mano ([HOLD_MM]); el suelo es todo lo que hay bajo z = 0. Sale todo lo que pasa de [SKIN_TOLERANCE_MM], permitido o no
 * ([Overlap.ok]): lo permitido son las manos y los pies que agarran o llevan la pieza ([SUPPORT_MM]) y los `contacts` del clip. El cable en
 * sí no se mira (es más fino que la distancia entre vértices).
 */
internal fun skinInGear(model: AnatomyModel, clip: Clip, instants: Int = 25): List<Overlap> {
    val pieces = synchronized(skins) { skins.getOrPut(model) { model.pieces.map { SkinPiece(it.id, model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) } } }
    val skeleton = model.skeleton
    val joints = skeleton.joints
    val scene = clip.scene()
    val solids = scene.pieces.map { p -> p.parts.mapIndexed { k, part -> if (p.kind == EquipmentKind.CABLE && k == 1) emptyList() else solids(part.mesh) } }
    val floor = scene.pieces.firstOrNull { it.kind == EquipmentKind.FLOOR }?.id ?: "suelo"

    val allowed = HashMap<Pair<String, String>, Float>()
    fun allow(piece: String, ids: List<String>, mm: Float) = ids.forEach { allowed.merge(piece to it, mm, ::maxOf) }
    val hands = Limb.entries.filter { it.hand }.flatMap { h -> (h.digits + h.joints.last()).map { skeleton.requireJoint(it) to h } }.toMap()
    val grips = HashSet<Pair<String, Limb>>()
    fun hold(piece: String, limb: Limb, gripping: Boolean, contact: String = "") {
        if (gripping) grips += piece to limb else allow(piece, joined(limb.id, contact), SUPPORT_MM)
    }
    for (e in clip.equipment) e.attachTo?.let(Limb::of)?.let { hold(e.id, it, it.hand) }
    for (step in clip.steps) step.limb?.let { track ->
        for (key in track.track.values) key.ref?.let { hold(scene.pieces[it.piece].id, track.limb, track.limb.hand && track.orient != Orient.FLAT, track.contact) }
    }
    for (c in clip.contacts) allow(c.piece, c.body, c.mm)

    val worst = HashMap<Pair<String, String>, Overlap>()
    val bones = FloatArray(joints.size * FLOATS_PER_JOINT)
    val low = FloatArray(3); val high = FloatArray(3)
    for (i in 0 until instants) {
        val t = clip.durationS * i / (instants - 1)
        val pose = clip.poseAt(t, skeleton, scene)
        skeleton.solveInto(pose, bones)
        val world = if (grips.isEmpty()) null else skeleton.solve(pose)
        fun note(piece: String, joint: Int, muscle: String, mm: Float, vertices: Int, most: Float? = null) {
            val key = piece to joints[joint].id
            val old = worst[key]
            if (old == null || mm > old.mm) worst[key] = Overlap(piece, key.second, mm, most ?: allowed[key] ?: SKIN_TOLERANCE_MM, t, muscle, vertices)
        }
        val inside = HashMap<Triple<Int, Solid, Int>, Inside>() // pieza, sólido y articulación
        val gripping = HashMap<Triple<Int, Solid, Int>, Inside>()
        for (skin in pieces) {
            val p = skinAll(skin.rest, skin.idx, skin.w, bones)
            low.fill(Float.MAX_VALUE); high.fill(-Float.MAX_VALUE)
            for (k in p.indices) { val a = k % 3; if (p[k] < low[a]) low[a] = p[k]; if (p[k] > high[a]) high[a] = p[k] }
            if (low[2] < -SKIN_TOLERANCE_MM) for ((joint, all) in (2 until p.size step 3).filter { p[it] < -SKIN_TOLERANCE_MM }.groupBy { skin.main[it / 3] }) {
                note(floor, joint, skin.id, -all.minOf { p[it] }, all.size)
            }
            for ((g, gear) in scene.pieces.withIndex()) for ((k, part) in gear.parts.withIndex()) for (solid in solids[g][k]) {
                val m = part.transform
                if (!solid.near(m, low, high)) continue
                // Las manos cuyo agarre pasa por este sólido.
                val held = hands.filterValues { limb ->
                    (gear.id to limb) in grips && Contacts.rest(skeleton, limb, "grip").let { r ->
                        val c = world!![skeleton.requireJoint(limb.joints.last())].apply(Vec3(r[0].toFloat(), r[1].toFloat(), r[2].toFloat()))
                        val x = c.x - m[12]; val y = c.y - m[13]; val z = c.z - m[14]
                        solid.depth(m[0] * x + m[1] * y + m[2] * z, m[4] * x + m[5] * y + m[6] * z, m[8] * x + m[9] * y + m[10] * z) > 0f
                    }
                }
                for (v in p.indices step 3) {
                    val x = p[v] - m[12]; val y = p[v + 1] - m[13]; val z = p[v + 2] - m[14]
                    val a = m[0] * x + m[1] * y + m[2] * z; val b = m[4] * x + m[5] * y + m[6] * z; val c = m[8] * x + m[9] * y + m[10] * z
                    val depth = solid.depth(a, b, c)
                    if (depth <= 0f) continue
                    val joint = skin.main[v / 3]
                    val wraps = held[joint]?.let { skin.isPalm(v, skeleton, it) } == true
                    (if (wraps) gripping else inside).getOrPut(Triple(g, solid, joint), ::Inside).add(a, b, c, depth, skin.id)
                }
            }
        }
        for ((key, found) in inside) {
            val mm = key.second.push(found.points, found.count)
            if (mm > SKIN_TOLERANCE_MM) note(scene.pieces[key.first].id, key.third, found.muscle, mm, found.count)
        }
        for ((key, found) in gripping) if (found.deepest > 0.5) note(scene.pieces[key.first].id, key.third, found.muscle, found.deepest, found.count, HOLD_MM)
    }
    return worst.values.sortedByDescending { it.mm - it.allowed }
}
