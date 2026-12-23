package com.estudiosgym.app.domain.anatomy

import kotlin.math.sqrt

/** Miembros que se pueden fijar a un punto; `id` es el nombre que usan los clips. */
enum class Limb(val id: String, internal val hand: Boolean, internal val side: String) {
    HAND_L("hand_L", true, "L"), HAND_R("hand_R", true, "R"), FOOT_L("foot_L", false, "L"), FOOT_R("foot_R", false, "R");

    /** Articulaciones que decide la cinemática inversa, de la raíz a la punta. */
    internal val joints: List<String> =
        (if (hand) listOf("shoulder", "elbow", "forearm", "wrist") else listOf("hip", "knee", "ankle")).map { "${it}_$side" }

    /** Las de los dedos, que van detrás de la punta: en la mano se cierran solas al agarrar ([HandGrip]). */
    internal val digits: List<String> = (if (hand) HandGrip.JOINTS else listOf("toes")).map { "${it}_$side" }

    companion object {
        fun of(id: String): Limb? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Puntos de contacto de la mano y del pie, medidos en las mallas de `anatomy.bin` (mm) desde la muñeca y el tobillo.
 *
 * Mano: `grip` = centro de un mango apoyado en la palma, que depende de su grosor, `palm` = superficie de la palma, `wrist` = la
 * articulación. Pie: `sole` = planta justo debajo del tobillo, `heel` = talón, `ball` = bola del pie (donde se apoya de
 * puntillas), `ankle` = la articulación; y en la pierna, 70 mm por encima, `shin` = la piel de delante de la espinilla y `calf` = la de
 * detrás, donde aprieta un rodillo. `toe` (la punta) no se puede fijar: se mueve con los dedos y solo sirve para el suelo.
 */
internal object Contacts {
    const val SOLE_MM = 71.4
    val HAND = listOf("grip", "palm", "wrist")
    val FOOT = listOf("sole", "heel", "ball", "ankle", "shin", "calf")

    /** Los que están en la pierna y no en el pie: no los mueve el tobillo. */
    val SHANK = setOf("shin", "calf")

    /** La articulación que mueve ese punto. */
    fun joint(limb: Limb, contact: String) = when (contact) {
        in SHANK -> limb.joints[1]
        "toe" -> "toes_${limb.side}"
        else -> limb.joints.last()
    }

    /** (hacia el pulgar, hacia fuera de la palma, hacia los dedos) en la mano; (hacia fuera, hacia delante, arriba) en el pie. */
    private fun offset(contact: String, handleMm: Double): DoubleArray = when (contact) {
        "grip" -> doubleArrayOf(0.0, 11.0 + handleMm / 2, 66.0)
        "palm" -> doubleArrayOf(0.0, 24.0, 55.0)
        "sole" -> doubleArrayOf(0.0, 0.0, -SOLE_MM)
        "heel" -> doubleArrayOf(0.0, -40.0, -SOLE_MM)
        "ball" -> doubleArrayOf(13.0, 110.0, -SOLE_MM)
        "toe" -> doubleArrayOf(5.0, 165.0, -SOLE_MM)
        "shin" -> doubleArrayOf(0.0, 21.0, 70.0)
        "calf" -> doubleArrayOf(0.0, -33.0, 70.0)
        else -> DoubleArray(3)
    }

    /** El punto de contacto en coordenadas de reposo. `handleMm`: diámetro de lo que se agarra (solo cuenta en `grip`). */
    fun rest(skeleton: Skeleton, limb: Limb, contact: String, handleMm: Double = HandGrip.BAR_MM): DoubleArray {
        val o = offset(contact, handleMm)
        val a = EndFrame(skeleton, limb)
        val c = a.center
        return DoubleArray(3) { c[it] + a.first[it] * o[0] + a.second[it] * o[1] + a.third[it] * o[2] }
    }
}

/**
 * Direcciones propias de la mano o del pie en reposo, sacadas de los ejes de su articulación. Mano: `first` hacia el pulgar (a
 * lo largo de una barra agarrada), `second` hacia fuera de la palma, `third` hacia los dedos. Pie: hacia fuera, delante y arriba.
 */
internal class EndFrame(skeleton: Skeleton, limb: Limb) {
    val center: DoubleArray
    val first: DoubleArray
    val second: DoubleArray
    val third: DoubleArray

    init {
        val i = skeleton.requireJoint(limb.joints.last())
        center = skeleton.joints[i].center.toArray()
        val side = if (limb.side == "R") 1.0 else -1.0
        val names = skeleton.axisNames[i]
        fun axis(name: String): DoubleArray {
            val k = names.indexOf(name)
            require(k >= 0) { "la articulación «${limb.joints.last()}» no tiene el eje «$name»" }
            return DoubleArray(3) { skeleton.axisVectors[i][3 * k + it] * side }
        }
        if (limb.hand) {
            first = axis("flex")
            second = perpendicular(axis("abd"), first).also { v -> for (k in 0..2) v[k] = -v[k] }
            // Los dedos: flex × abd en la derecha; en la izquierda, el espejo.
            third = cross(second, first).also { v -> for (k in 0..2) v[k] *= side }
        } else {
            second = axis("inv")
            third = perpendicular(doubleArrayOf(0.0, 0.0, 1.0), second)
            first = cross(second, third).also { v -> for (k in 0..2) v[k] *= side }
        }
    }
}

internal fun Vec3.toArray() = doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble())
internal fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
internal fun cross(a: DoubleArray, b: DoubleArray, out: DoubleArray = DoubleArray(3)): DoubleArray {
    val x = a[1] * b[2] - a[2] * b[1]; val y = a[2] * b[0] - a[0] * b[2]; val z = a[0] * b[1] - a[1] * b[0]
    out[0] = x; out[1] = y; out[2] = z
    return out
}

/** Pasa `v` a longitud 1 y devuelve la que tenía (si es casi nula no la toca). */
internal fun normalize(v: DoubleArray): Double {
    val n = sqrt(dot(v, v))
    if (n > 1e-9) for (k in 0..2) v[k] /= n
    return n
}

/** Parte de `v` perpendicular al unitario `to`, normalizada. */
private fun perpendicular(v: DoubleArray, to: DoubleArray): DoubleArray {
    val d = dot(v, to)
    return DoubleArray(3) { v[it] - d * to[it] }.also { normalize(it) }
}

internal fun Skeleton.requireJoint(id: String): Int {
    val i = indexOf(id)
    require(i >= 0) { "articulación «$id» desconocida" }
    return i
}

/**
 * El cuerpo en un instante, para calcular un cuadro sin reservar memoria: un ángulo por eje y el movimiento de cada
 * articulación respecto al reposo (el mismo que [solveInto], en doble precisión).
 */
internal class BodyState(val skeleton: Skeleton) {
    private val count = skeleton.joints.size

    /** Primer hueco de cada articulación en [angles]; sus ejes van en el orden de [AXIS_ORDER]. */
    val slots = IntArray(count + 1).also { s -> for (i in 0 until count) s[i + 1] = s[i] + skeleton.axisNames[i].size }
    val angles = DoubleArray(slots[count])
    val world = Array(count) { Rigid() }
    private val root = Rigid()
    private var rootMove = Vec3(0f, 0f, 0f)
    private var rootTurn = Quat.IDENTITY
    private val centers = Array(count) { skeleton.joints[it].center.toArray() }
    private val a = Rigid()
    private val b = Rigid()

    /** Hueco de `articulación.eje`, o −1 si no existe. */
    fun slot(joint: String, axis: String): Int {
        val i = skeleton.indexOf(joint)
        val k = if (i < 0) -1 else skeleton.axisNames[i].indexOf(axis)
        return if (k < 0) -1 else slots[i] + k
    }

    /** `move` es un desplazamiento desde el reposo, como `BodyPose.rootPosition`. */
    fun setRoot(move: Vec3, turn: Quat) {
        rootMove = move
        rootTurn = turn
        val c = centers[0]
        root.set(turn, 0.0, 0.0, 0.0)
        root.turn(c, root.t)
        root.t[0] = c[0] - root.t[0] + move.x
        root.t[1] = c[1] - root.t[1] + move.y
        root.t[2] = c[2] - root.t[2] + move.z
    }

    fun set(pose: BodyPose) {
        setRoot(pose.rootPosition, pose.rootRotation)
        angles.fill(0.0)
        for (x in pose.angles) {
            val s = slot(x.joint, x.axis)
            require(s >= 0) { "«${x.joint}.${x.axis}» no existe" }
            if (x.deg.isFinite()) angles[s] += x.deg.toDouble()
        }
        updateAll()
    }

    fun updateAll() {
        for (i in 0 until count) update(i)
    }

    /** Recalcula una articulación; su padre tiene que estar al día. */
    fun update(i: Int) {
        val parent = skeleton.parents[i]
        val out = world[i]
        out.set(if (parent < 0) root else world[parent])
        val axes = skeleton.axisVectors[i]
        for (k in 0 until slots[i + 1] - slots[i]) {
            val deg = angles[slots[i] + k]
            if (deg == 0.0) continue
            a.setTurn(axes, 3 * k, deg, centers[i])
            b.setProduct(out, a)
            out.set(b)
        }
    }

    fun toPose(): BodyPose {
        val list = ArrayList<JointAngle>(angles.size)
        for (i in 0 until count) {
            val names = skeleton.axisNames[i]
            for (k in names.indices) {
                val deg = angles[slots[i] + k].toFloat()
                if (deg != 0f) list += JointAngle(skeleton.joints[i].id, names[k], deg)
            }
        }
        return BodyPose(rootMove, rootTurn, list)
    }
}
