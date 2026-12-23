package com.estudiosgym.app.domain.anatomy

import kotlin.math.hypot
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * Lo que tiene que pasar un clip, en un solo sitio: lo usan `ClipCatalogTest` (los de la app) y `ClipAuthorTest` (también un
 * borrador). Son [Clip.check], la piel fuera del material ([skinInGear]) y sin estirarse ([edgeStretch]), y dos cosas que se
 * colaron en una tanda de clips: manos cerradas en el aire y una rodilla muy por fuera del pie ([poseProblems]).
 */

private const val STRETCH_INSTANTS = 31
private const val POSE_INSTANTS = 101

/** Con los nudillos así de doblados (grados) la mano está agarrando algo; suelta se queda en 15 ([HandGrip.RELAXED]). */
private const val CLOSED_HAND_DEG = 40.0

/** Lo más lejos que puede quedar el material del punto de agarre de una mano cerrada. */
private const val GRIP_REACH_MM = 40.0

/** Lo más que puede caer una rodilla por fuera de la línea del pie plano, mire donde mire la punta. */
private const val KNEE_OUTSIDE_MM = 90.0

/** El talón y la bola a esta diferencia de altura como mucho: el pie está plano. */
private const val FLAT_FOOT_MM = 6f

/** Cada animación distinta de un archivo de clips: los de la lista y, si trae la tabla, las variantes que cambian algo. */
internal fun everyAnimation(json: String, skeleton: Skeleton): List<Clip> {
    if (Json.parseToJsonElement(json) !is JsonObject) return parseClips(json, skeleton)
    val library = parseClipLibrary(json, skeleton)
    return (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct()
}

/** De cada pieza de piel con aristas fuera de margen: cuántas en el peor de los 31 instantes, y cuál es ese instante. */
private class Stretched(val edges: Int, val at: Float, val what: String)

private fun stretched(model: AnatomyModel, clip: Clip): Map<String, Stretched> {
    val gear = clip.scene()
    val worst = LinkedHashMap<String, Stretched>()
    for (i in 0 until STRETCH_INSTANTS) {
        val t = clip.durationS * i / (STRETCH_INSTANTS - 1)
        for (what in edgeStretch(model, clip.poseAt(t, model.skeleton, gear)).violations) {
            val piece = what.substringBefore(':')
            val edges = what.substringAfter(": ").substringBefore(' ').toInt()
            if (edges > (worst[piece]?.edges ?: 0)) worst[piece] = Stretched(edges, t, what)
        }
    }
    return worst
}

/** `found` (pieza → aristas fuera) contra lo que se le admite: falla lo que pasa y el permiso que ya no hace falta. */
internal fun stretchProblems(found: Map<String, Int>, allowed: Map<String, Int>, detail: (String) -> String = { "" }): List<String> =
    found.filter { (piece, edges) -> edges > (allowed[piece] ?: 0) }
        .map { (piece, edges) -> "piel estirada: $piece: $edges aristas (se admiten ${allowed[piece] ?: 0})${detail(piece)}" } +
        allowed.keys.filter { it !in found }.map { "sobra el permiso de $it: ya no se estira ninguna arista" }

/**
 * Lo que [Clip.check] no mira: una mano cerrada sin nada que agarrar (unas asas que faltan) y, con el pie plano, una rodilla muy
 * por fuera de él, aunque la punta acompañe lo que puede.
 */
private fun poseProblems(model: AnatomyModel, clip: Clip): List<String> {
    val skeleton = model.skeleton
    val gear = clip.scene()
    val worst = LinkedHashMap<String, Pair<Double, String>>()
    fun report(key: String, amount: Double, text: () -> String) {
        if (amount > (worst[key]?.first ?: 0.0)) worst[key] = amount to text()
    }
    for (i in 0 until POSE_INSTANTS) {
        val t = clip.durationS * i / (POSE_INSTANTS - 1)
        val pose = clip.poseAt(t, skeleton, gear)
        val world = skeleton.solve(pose)
        fun joint(name: String) = skeleton.requireJoint(name).let { world[it].apply(skeleton.joints[it].center) }
        fun contact(limb: Limb, name: String): Vec3 {
            val p = Contacts.rest(skeleton, limb, name)
            val rest = Vec3(p[0].toFloat(), p[1].toFloat(), p[2].toFloat())
            return world[skeleton.requireJoint(Contacts.joint(limb, name))].apply(rest)
        }
        for (limb in Limb.entries) {
            val side = limb.id.substringAfter('_')
            if (limb.hand) {
                val closed = pose.angles.filter { it.joint == "fingers_$side" && it.axis == "flex" }.sumOf { it.deg.toDouble() }
                if (closed < CLOSED_HAND_DEG) continue
                val gap = gripGap(gear, contact(limb, "grip"))
                report("${limb.id} agarre", gap - GRIP_REACH_MM) {
                    "t=%.2f: ${limb.id} se cierra en el aire: el material más cercano queda a %.0f mm del agarre".format(t, gap)
                }
            } else {
                if (kotlin.math.abs(contact(limb, "heel").z - contact(limb, "ball").z) > FLAT_FOOT_MM) continue
                val ankle = joint("ankle_$side")
                val toe = joint("toes_$side")
                val knee = joint("knee_$side")
                val dx = (toe.x - ankle.x).toDouble()
                val dy = (toe.y - ankle.y).toDouble()
                val left = (dx * (knee.y - ankle.y) - dy * (knee.x - ankle.x)) / hypot(dx, dy)
                val outside = if (side == "R") -left else left
                report("${limb.id} rodilla", outside - KNEE_OUTSIDE_MM) {
                    "t=%.2f: la rodilla de ${limb.id} cae %.0f mm por fuera del pie (como mucho %.0f)".format(t, outside, KNEE_OUTSIDE_MM)
                }
            }
        }
    }
    return worst.values.map { it.second }
}

/** Distancia (mm) de un punto a la pieza de material más cercana, sin contar el suelo. */
private fun gripGap(gear: EquipmentScene, p: Vec3): Double {
    var best = Double.MAX_VALUE
    for (piece in gear.pieces) if (piece.kind != EquipmentKind.FLOOR) for (part in piece.parts) {
        val m = part.transform
        val d = doubleArrayOf((p.x - m[12]).toDouble(), (p.y - m[13]).toDouble(), (p.z - m[14]).toDouble())
        val local = DoubleArray(3) { k ->
            val length = (m[4 * k] * m[4 * k] + m[4 * k + 1] * m[4 * k + 1] + m[4 * k + 2] * m[4 * k + 2]).toDouble()
            (d[0] * m[4 * k] + d[1] * m[4 * k + 1] + d[2] * m[4 * k + 2]) / length
        }
        for (box in part.solidBoxes) {
            var square = 0.0
            for (k in 0..2) {
                val out = maxOf(box[k] - local[k], 0.0, local[k] - box[k + 3])
                square += out * out
            }
            best = minOf(best, sqrt(square))
        }
    }
    return best
}

/** Todo lo que falla en un clip; vacía = bien. `allowed` son las aristas que se le admiten fuera de margen, por pieza. */
internal fun clipProblems(model: AnatomyModel, clip: Clip, allowed: Map<String, Int> = emptyMap()): List<String> {
    val stretch = stretched(model, clip)
    return clip.check(model.skeleton) +
        poseProblems(model, clip) +
        skinInGear(model, clip).filterNot { it.ok }.map { "piel en el material: $it" } +
        stretchProblems(stretch.mapValues { it.value.edges }, allowed) { piece ->
            stretch.getValue(piece).let { " en t=%.2f (${it.what})".format(it.at) }
        }
}
