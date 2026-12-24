package com.estudiosgym.app.domain.anatomy

import kotlin.math.hypot

/** Lo más que puede meterse la mano o el antebrazo en las piernas, el tronco, la cabeza o el otro brazo sin que el clip lo declare. */
internal const val BODY_DEPTH_MM = 15f

/** Instantes en los que se mira. */
internal const val BODY_INSTANTS = 31

/** Lo más que se hunden en el muslo los dedos que rodean lo que va apoyado en él. */
private const val HELD_DIGITS_MM = 45f

/** Lo más que puede sobrar a un tope de `also` sin que falle por holgado. */
private const val SPARE_ARM_MM = 10f

private const val VOXEL_MM = 5f
private val DIGITS = listOf("fingers_", "fingertips_", "thumb_")
private val ARM = listOf("elbow_", "forearm_", "wrist_") + DIGITS
/** Lo que no cuenta como cuerpo contra el que chocar: el propio brazo. */
private val ARMS = ARM + "shoulder_"
/** El cuerpo: también las escápulas (mueven la piel de fuera del pecho y de la espalda), las espinillas y los pies. */
private val TARGETS = setOf("root", "lumbar", "thoracic", "neck", "head") +
    listOf("hip_", "knee_", "ankle_", "scapula_").flatMap { listOf(it + "R", it + "L") }
/** Lo del otro brazo contra lo que se mira. */
private val OTHER_ARM = listOf("shoulder_", "elbow_", "forearm_", "wrist_")

/** Cuánto entra un trozo de brazo (`arm`: R o L; `digits`: los dedos, aparte) en lo que mueve la articulación `into`, y cuándo. */
internal data class Buried(val arm: String, val digits: Boolean, val into: String, val mm: Float, val at: Float) {
    val what get() = (if (digits) "los dedos " else "el antebrazo o la mano ") + arm
}

/**
 * El cuerpo sin los brazos, en reposo, en cubitos de [VOXEL_MM]: de cada uno de dentro, cuánto le falta para salir y con qué
 * articulación se mueve. La piel se marca en la rejilla, se rellena desde fuera y lo que no se alcanza es dentro (así no
 * importa que las mallas se solapen o tengan huecos entre sí). La piel exterior es una sola malla cerrada: sin los triángulos del
 * brazo quedaría un agujero en el hombro por el que se vaciaría todo, así que se marca entera y lo que hay dentro del brazo pasa
 * a contar como fuera. Por eso junto a la axila, donde brazo y tronco son la misma bolsa, la profundidad se queda corta.
 */
private class Voxels(model: AnatomyModel, private val pieces: List<Triple<FloatArray, IntArray, IntArray>>, triangles: List<IntArray>, arm: (Int) -> Boolean) {
    private val lowX = model.min.x - 4 * VOXEL_MM
    private val lowY = model.min.y - 4 * VOXEL_MM
    private val lowZ = model.min.z - 4 * VOXEL_MM
    private val nx = ((model.max.x - lowX) / VOXEL_MM).toInt() + 5
    private val ny = ((model.max.y - lowY) / VOXEL_MM).toInt() + 5
    private val nz = ((model.max.z - lowZ) / VOXEL_MM).toInt() + 5
    private val label = ByteArray(nx * ny * nz) { -1 }
    private val depth = ShortArray(nx * ny * nz) { Short.MAX_VALUE }

    private fun cell(x: Float, y: Float, z: Float): Int {
        val i = ((x - lowX) / VOXEL_MM).toInt(); val j = ((y - lowY) / VOXEL_MM).toInt(); val k = ((z - lowZ) / VOXEL_MM).toInt()
        return if (x < lowX || y < lowY || z < lowZ || i >= nx || j >= ny || k >= nz) -1 else (k * ny + j) * nx + i
    }

    init {
        val whole = model.pieces.singleOrNull()?.kind == PieceKind.SKIN
        for ((n, piece) in pieces.withIndex()) {
            val (p, idx, w) = piece
            val tri = triangles[n]
            for (t in tri.indices step 3) {
                val joint = main(idx, w, tri[t])
                if (arm(joint) && !whole) continue
                val a = 3 * tri[t]; val b = 3 * tri[t + 1]; val c = 3 * tri[t + 2]
                val edge = maxOf(side(p, a, b), side(p, b, c), side(p, c, a))
                val steps = (edge / (VOXEL_MM / 2)).toInt() + 1
                for (u in 0..steps) for (v in 0..steps - u) {
                    val fu = u.toFloat() / steps; val fv = v.toFloat() / steps
                    val at = cell(
                        p[a] + fu * (p[b] - p[a]) + fv * (p[c] - p[a]),
                        p[a + 1] + fu * (p[b + 1] - p[a + 1]) + fv * (p[c + 1] - p[a + 1]),
                        p[a + 2] + fu * (p[b + 2] - p[a + 2]) + fv * (p[c + 2] - p[a + 2]),
                    )
                    if (at >= 0) label[at] = joint.toByte()
                }
            }
        }
        val step = intArrayOf(1, -1, nx, -nx, nx * ny, -nx * ny)
        val queue = IntArray(label.size)
        var end = 0
        // Desde fuera: todo lo vacío que se alcanza desde una esquina es profundidad 0.
        depth[0] = 0; queue[end++] = 0
        var at = 0
        while (at < end) {
            val c = queue[at++]
            for (d in step) {
                val o = c + d
                if (o < 0 || o >= label.size || depth[o] == 0.toShort() || label[o] >= 0) continue
                depth[o] = 0; queue[end++] = o
            }
        }
        // Las articulaciones, desde la piel hacia dentro.
        end = 0
        for (c in label.indices) if (label[c] >= 0) queue[end++] = c
        at = 0
        while (at < end) {
            val c = queue[at++]
            for (d in step) {
                val o = c + d
                if (o < 0 || o >= label.size || label[o] >= 0 || depth[o] == 0.toShort()) continue
                label[o] = label[c]; queue[end++] = o
            }
        }
        // Hacia dentro, un paso cada vez: la distancia hasta fuera.
        end = 0
        for (c in depth.indices) if (depth[c] == 0.toShort() || whole && label[c] >= 0 && arm(label[c].toInt())) { depth[c] = 0; queue[end++] = c }
        at = 0
        while (at < end) {
            val c = queue[at++]
            for (d in step) {
                val o = c + d
                if (o < 0 || o >= label.size || depth[o] != Short.MAX_VALUE) continue
                depth[o] = (depth[c] + 1).toShort(); queue[end++] = o
            }
        }
    }

    private fun side(p: FloatArray, a: Int, b: Int) = hypot(hypot(p[a] - p[b], p[a + 1] - p[b + 1]), p[a + 2] - p[b + 2])

    /** Lo hondo (mm) que está el punto, en reposo, dentro de lo que mueve `joint`; 0 si está fuera o en otra parte. */
    fun depth(joint: Int, x: Float, y: Float, z: Float): Float {
        val c = cell(x, y, z)
        return if (c < 0 || label[c].toInt() != joint) 0f else depth[c] * VOXEL_MM
    }
}

private fun main(idx: IntArray, w: IntArray, v: Int) = idx[4 * v + (0 until INFLUENCES).maxBy { w[4 * v + it] }]

private class Body(model: AnatomyModel) {
    val joints = model.skeleton.joints
    private val pieces = model.pieces.map { Triple(model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) }

    /** Los vértices de cada trozo de brazo (lado, y si son los dedos), con sus pesos, juntos. */
    val arms = listOf("R", "L").flatMap { side -> listOf(side to false, side to true) }.associateWith { (side, digits) ->
        val ids = (if (digits) DIGITS else ARM - DIGITS.toSet()).map { it + side }.toSet()
        val rest = ArrayList<Float>(); val idx = ArrayList<Int>(); val w = ArrayList<Int>()
        for ((p, i, weights) in pieces) for (v in 0 until p.size / 3) if (joints[main(i, weights, v)].id in ids) {
            for (c in 0..2) rest += p[3 * v + c]
            for (c in 0 until INFLUENCES) { idx += i[4 * v + c]; w += weights[4 * v + c] }
        }
        Triple(rest.toFloatArray(), idx.toIntArray(), w.toIntArray())
    }

    private val triangles = model.pieces.map { model.indices(it) }
    private val trunk = Voxels(model, pieces, triangles) { j -> ARMS.any { joints[j].id.startsWith(it) } }

    /** Contra qué se mira el brazo de cada lado: las articulaciones del cuerpo y las del otro brazo, con sus cubitos. */
    val targets = listOf("R" to "L", "L" to "R").associate { (side, other) ->
        val ids = OTHER_ARM.map { it + other }.toSet()
        val arm = Voxels(model, pieces, triangles) { j -> joints[j].id !in ids }
        side to joints.indices.mapNotNull { j ->
            when (joints[j].id) {
                in TARGETS -> j to trunk
                in ids -> j to arm
                else -> null
            }
        }
    }
}

private val bodies = java.util.WeakHashMap<AnatomyModel, Body>()

/** Lo más hondo que entra cada antebrazo y mano en cada parte, a lo largo del clip. Solo lo que pasa de 0. */
internal fun armsInBody(model: AnatomyModel, clip: Clip, instants: Int = BODY_INSTANTS): List<Buried> {
    val body = synchronized(bodies) { bodies.getOrPut(model) { Body(model) } }
    val scene = clip.scene()
    val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
    val worst = HashMap<Pair<Pair<String, Boolean>, String>, Buried>()
    for (i in 0 until instants) {
        val t = clip.durationS * i / (instants - 1)
        model.skeleton.solveInto(clip.poseAt(t, model.skeleton, scene), bones)
        val arms = body.arms.mapValues { (_, a) -> skinAll(a.first, a.second, a.third, bones) }
        for (j in body.joints.indices) {
            // La inversa de un cuaternión dual unitario: conjugar sus dos mitades.
            val back = FloatArray(FLOATS_PER_JOINT) { c -> if (c % 4 == 3) bones[8 * j + c] else -bones[8 * j + c] }
            for ((part, p) in arms) {
                val voxels = body.targets.getValue(part.first).firstOrNull { it.first == j }?.second ?: continue
                val n = p.size / 3
                val local = skinAll(p, IntArray(4 * n), IntArray(4 * n) { if (it % 4 == 0) 1 else 0 }, back)
                var deepest = 0f
                for (v in 0 until n) deepest = maxOf(deepest, voxels.depth(j, local[3 * v], local[3 * v + 1], local[3 * v + 2]))
                val into = body.joints[j].id
                if (deepest > (worst[part to into]?.mm ?: 0f)) worst[part to into] = Buried(part.first, part.second, into, deepest, t)
            }
        }
    }
    return worst.values.sortedByDescending { it.mm }
}

/**
 * Lo que [armsInBody] encuentra por encima de lo permitido: [BODY_DEPTH_MM] o, si es más, lo que diga un `contacts` de la pieza
 * `cuerpo`. Una excepción: los dedos de la mano que sujeta lo que va apoyado en ese muslo (una pieza de `closeToLegs`, o con un
 * `contacts` suyo con `hip_X`) quedan entre la pieza y el muslo y no caben sin hundirse en él, hasta [HELD_DIGITS_MM]; el
 * antebrazo y la muñeca se miran igual.
 *
 * `extra` (mm) se suma a cualquiera de esos topes y `also` da el tope de alguna articulación en vez de esa suma, si es más; un `also` que
 * no hace falta, o que pasa en más de [SPARE_ARM_MM] de lo que entra, es un fallo. Los usa la piel exterior ([skinProblems]).
 */
internal fun armProblems(model: AnatomyModel, clip: Clip, extra: Float = 0f, also: Map<String, Float> = emptyMap()): List<String> {
    val declared = clip.contacts.filter { it.piece == BODY_PIECE }.flatMap { c -> c.body.map { it to c.mm } }.toMap()
    fun allowed(joint: String) = maxOf(declared[joint] ?: 0f, BODY_DEPTH_MM) + extra

    /** Las piezas que coge la mano de ese lado: las que la llevan de objetivo o van unidas a ella. */
    fun held(side: String): Set<String> =
        clip.steps.mapNotNull { it.limb }.filter { it.limb.id == "hand_$side" }
            .flatMap { limb -> limb.track.values.mapNotNull { key -> key.ref?.let { clip.equipment[it.piece].id } } }.toSet() +
            clip.equipment.filter { it.attachTo == "hand_$side" }.map { it.id }

    fun resting(joint: String) = clip.closeToLegs + clip.contacts.filter { it.piece != BODY_PIECE && joint in it.body }.map { it.piece }

    val over = armsInBody(model, clip)
        .filterNot { it.digits && it.into.startsWith("hip_") && it.mm <= HELD_DIGITS_MM + extra && resting(it.into).any { piece -> piece in held(it.arm) } }
        .filter { it.mm > allowed(it.into) }
    fun most(joint: String) = maxOf(allowed(joint), also[joint] ?: 0f)
    return over.filter { it.mm > most(it.into) }
        .map { "brazo en el cuerpo: ${it.what} entra %.0f mm en ${it.into} en t=%.2f (hasta %.0f)".format(it.mm, it.at, most(it.into)) } +
        also.entries.mapNotNull { (joint, mm) ->
            val worst = over.filter { it.into == joint }.maxOfOrNull { it.mm }
            when {
                worst == null -> "sobra el permiso del brazo en $joint: ya no hace falta"
                mm - worst > SPARE_ARM_MM -> "permiso holgado: el brazo en $joint tiene %.0f mm y entra %.0f".format(mm, worst)
                else -> null
            }
        }
}
