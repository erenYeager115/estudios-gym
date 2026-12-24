package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * Lo que tiene que pasar un clip, en un solo sitio: lo usan `ClipCatalogTest` (los de la app) y `ClipAuthorTest` (también un
 * borrador). Son [Clip.check], la piel fuera del material ([skinInGear]) y sin estirarse ([edgeStretch]), y tres cosas que se
 * colaron en una tanda de clips: manos cerradas en el aire y una rodilla muy por fuera del pie ([poseProblems]) y el cuerpo entero
 * en el aire ([unsupportedInstants]). Lo que depende de la forma del cuerpo se mira también con la piel exterior ([skinProblems]).
 */

private const val STRETCH_INSTANTS = 31
private const val POSE_INSTANTS = 101

/** Con los nudillos así de doblados (grados) la mano está agarrando algo; suelta se queda en 15 ([HandGrip.RELAXED]). */
private const val CLOSED_HAND_DEG = 40.0

/** Lo más lejos que puede quedar el material del punto de agarre de una mano cerrada. */
private const val GRIP_REACH_MM = 40.0

/** Lo más que puede caer una rodilla por fuera de la línea del pie plano, mire donde mire la punta. */
private const val KNEE_OUTSIDE_MM = 90.0

/** La planta pisa si el talón o la bola están a esto como mucho del suelo o de una superficie de apoyo... */
private const val SOLE_REACH_MM = 10.0

/** ...y mira hacia abajo (componente z de su perpendicular): ni de lado ni de puntillas. */
private const val SOLE_DOWN = -0.9f

/** Cada animación distinta de un archivo de clips: los de la lista y, si trae la tabla, las variantes que cambian algo. */
internal fun everyAnimation(json: String, skeleton: Skeleton): List<Clip> {
    if (Json.parseToJsonElement(json) !is JsonObject) return parseClips(json, skeleton)
    val library = parseClipLibrary(json, skeleton)
    return (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct()
}

/** De cada pieza de piel con aristas fuera de margen: cuántas en el peor de los 31 instantes, y cuál es ese instante. */
internal class Stretched(val edges: Int, val at: Float, val what: String)

internal fun stretched(model: AnatomyModel, clip: Clip): Map<String, Stretched> {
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
 * Lo que [Clip.check] no mira: una mano cerrada sin nada que agarrar (unas asas que faltan) y, con la planta apoyada, una rodilla
 * muy por fuera del pie, aunque la punta acompañe lo que puede. En un clip sin material un puño cerrado es un apoyo, no un fallo.
 */
private fun poseProblems(model: AnatomyModel, clip: Clip): List<String> {
    val skeleton = model.skeleton
    val gear = clip.scene()
    val hasGear = gear.pieces.any { it.kind != EquipmentKind.FLOOR }
    val carried = clip.equipment.filter { it.attachTo != null }.map { it.id }.toSet()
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
                if (!hasGear || closed < CLOSED_HAND_DEG) continue
                val gap = gripGap(gear, contact(limb, "grip")) { it.kind != EquipmentKind.FLOOR }
                report("${limb.id} agarre", gap - GRIP_REACH_MM) {
                    "t=%.2f: ${limb.id} se cierra en el aire: el material más cercano queda a %.0f mm del agarre".format(t, gap)
                }
            } else {
                val heel = contact(limb, "heel")
                val bone = world[skeleton.requireJoint(Contacts.joint(limb, "heel"))]
                val rest = Contacts.rest(skeleton, limb, "heel")
                val below = bone.apply(Vec3(rest[0].toFloat(), rest[1].toFloat(), rest[2].toFloat() - 1f))
                if (below.z - heel.z > SOLE_DOWN) continue
                val stepped = listOf(heel, contact(limb, "ball")).any { p ->
                    p.z <= SOLE_REACH_MM || gripGap(gear, p) { it.id !in carried } <= SOLE_REACH_MM
                }
                if (!stepped) continue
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

/** Distancia (mm) de un punto a la pieza de material más cercana de las que cumplen `counts`. */
private fun gripGap(gear: EquipmentScene, p: Vec3, counts: (EquipmentPiece) -> Boolean): Double {
    var best = Double.MAX_VALUE
    for (piece in gear.pieces) if (counts(piece)) for (part in piece.parts) {
        val m = part.transform
        val d = doubleArrayOf((p.x - m[12]).toDouble(), (p.y - m[13]).toDouble(), (p.z - m[14]).toDouble())
        val local = DoubleArray(3) { k ->
            val length = (m[4 * k] * m[4 * k] + m[4 * k + 1] * m[4 * k + 1] + m[4 * k + 2] * m[4 * k + 2]).toDouble()
            (d[0] * m[4 * k] + d[1] * m[4 * k + 1] + d[2] * m[4 * k + 2]) / length
        }
        // Una placa (`FLOOR`) no tiene sólidos: vale su caja, sin grosor.
        val boxes = part.solidBoxes.ifEmpty { listOf(FloatArray(6) { part.corner(it / 3, it % 3) }) }
        for (box in boxes) {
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

/** Lo más que puede girar (grados, visto desde arriba) una mano o un pie apoyados sin moverse del sitio. */
private const val PLANTED_TURN_DEG = 5.0

/**
 * Sigue apoyado en el mismo sitio mientras los nudillos o los dedos del pie no se vayan más de esto. Tiene que sobrar para un
 * giro sobre la muñeca o el tobillo: con 40 mm caben más de 15° antes de darlo por un apoyo nuevo.
 */
private const val PLANTED_SLIP_MM = 40.0

/** ...y algo de su piel esté a esto como mucho del suelo o de un material que no se mueve. */
private const val PLANTED_GAP_MM = 15.0

/** La piel de la mano (con los dedos) o del pie (con los dedos) de un miembro: los vértices que mueve sobre todo ella. */
private class EndSkin(val rest: FloatArray, val idx: IntArray, val w: IntArray)

private val endSkins = java.util.WeakHashMap<AnatomyModel, Map<Limb, List<EndSkin>>>()

private fun endSkins(model: AnatomyModel): Map<Limb, List<EndSkin>> = synchronized(endSkins) {
    endSkins.getOrPut(model) {
        val pieces = model.pieces.map { Triple(model.positions(it), model.segmentIndices(it), model.segmentWeights(it)) }
        Limb.entries.associateWith { limb ->
            val own = (limb.digits + limb.joints.last()).map { model.skeleton.requireJoint(it) }.toSet()
            pieces.mapNotNull { (rest, idx, w) ->
                val kept = (0 until rest.size / 3).filter { v -> idx[4 * v + (0 until 4).maxBy { w[4 * v + it] }] in own }
                if (kept.isEmpty()) null else EndSkin(
                    FloatArray(3 * kept.size) { rest[3 * kept[it / 3] + it % 3] },
                    IntArray(4 * kept.size) { idx[4 * kept[it / 4] + it % 4] },
                    IntArray(4 * kept.size) { w[4 * kept[it / 4] + it % 4] },
                )
            }
        }
    }
}

/**
 * Grados que se ha girado sobre la vertical un hueso cuyos ejes eran `from` y son `to`: la parte de giro (z) de la rotación que
 * lleva de unos a otros. Un cabeceo o un ladeo sobre un eje horizontal, sea cual sea, da cero.
 */
internal fun twistAboutVertical(from: List<Vec3>, to: List<Vec3>): Double {
    var xx = 0.0
    var yy = 0.0
    var xy = 0.0
    var yx = 0.0
    for (i in from.indices) {
        xx += to[i].x * from[i].x
        yy += to[i].y * from[i].y
        xy += to[i].x * from[i].y
        yx += to[i].y * from[i].x
    }
    return Math.toDegrees(kotlin.math.atan2(yx - xy, xx + yy))
}

/** Los ejes de un hueso en el mundo, con la postura ya resuelta. */
internal fun boneAxes(bone: DualQuat): List<Vec3> {
    val o = bone.apply(Vec3(0f, 0f, 0f))
    return listOf(Vec3(100f, 0f, 0f), Vec3(0f, 100f, 0f), Vec3(0f, 0f, 100f)).map {
        val e = bone.apply(it)
        Vec3((e.x - o.x) / 100f, (e.y - o.y) / 100f, (e.z - o.z) / 100f)
    }
}

/** La altura (mm) del punto más bajo de la piel de una mano o de un pie. */
internal fun lowestSkin(model: AnatomyModel, limb: Limb, pose: BodyPose): Float {
    val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
    model.skeleton.solveInto(pose, bones)
    return endSkins(model).getValue(limb).minOf { skin ->
        val p = skinAll(skin.rest, skin.idx, skin.w, bones)
        (2 until p.size step 3).minOf { p[it] }
    }
}

/** En qué instantes, de los [POSE_INSTANTS], se ha mirado cada miembro (apoyado) y lo que ha fallado. */
internal class Supports(val times: Map<String, List<Float>>, val problems: List<String>) {
    val instants get() = times.mapValues { it.value.size }
}

/**
 * Manos abiertas y pies de apoyo que giran sobre sí mismos, vistos desde arriba. Apoyado = algo de su piel está en el suelo o
 * en un material quieto. En la mano se mira la línea de la muñeca a los nudillos; en el pie, cuánto ha girado el hueso de los dedos sobre
 * la vertical desde que empezó el apoyo ([twistAboutVertical]): cabecear o ladearse sobre cualquier eje horizontal (levantar el
 * talón, rodar sobre los dedos) no cuenta. Cada apoyo empieza donde toca y acaba al levantarse o al irse los nudillos o los
 * dedos más de [PLANTED_SLIP_MM]; las manos cerradas (agarran) y el material que se mueve no se miran.
 *
 * `onPurpose` son las manos a las que la ficha manda girar: de ellas se descuenta el giro que piden sus `fingers`, y solo ese.
 * `turnMax` son los miembros que pivotan a propósito y hasta cuántos grados; los demás, [PLANTED_TURN_DEG]. Un permiso que ya no
 * hace falta también es un fallo.
 */
internal fun supports(
    model: AnatomyModel, clip: Clip, onPurpose: Set<String> = emptySet(), turnMax: Map<String, Double> = emptyMap(),
): Supports {
    val skeleton = model.skeleton
    val gear = clip.scene()
    val moving = clip.equipment.filter { it.attachTo != null }.map { it.id }.toSet() + clip.pieces.filter { it.position.values.size > 1 || it.turn.values.size > 1 || (it.lever?.values?.size ?: 0) > 1 }.map { clip.equipment[it.piece].id }
    val still = gear.pieces.any { it.kind != EquipmentKind.FLOOR && it.id !in moving }
    val skins = endSkins(model)
    val bones = FloatArray(skeleton.joints.size * FLOATS_PER_JOINT)
    val times = LinkedHashMap<String, List<Float>>()
    val problems = mutableListOf<String>()
    for (limb in Limb.entries) {
        val side = limb.id.substringAfter('_')
        val (base, tip) = if (limb.hand) "wrist_$side" to "fingers_$side" else "ankle_$side" to "toes_$side"
        val asked = clip.steps.mapNotNull { it.limb }.firstOrNull { it.limb == limb && limb.id in onPurpose }
        fun askedYaw(t: Float): Double {
            val track = asked?.track ?: return 0.0
            val span = Span()
            track.locate(clip.timeline.eased(t), span)
            val a = track.values[span.from].fingers ?: return 0.0
            val b = track.values[span.to].fingers ?: return 0.0
            return Math.toDegrees(kotlin.math.atan2(a[1] + (b[1] - a[1]) * span.mix, a[0] + (b[0] - a[0]) * span.mix))
        }
        val seen = mutableListOf<Float>()
        var anchor: Vec3? = null
        var start = emptyList<Vec3>()
        var first = 0.0
        var low = 0.0
        var high = 0.0
        var worst = 0.0
        var at = 0f
        for (i in 0 until POSE_INSTANTS) {
            val t = clip.durationS * i / (POSE_INSTANTS - 1)
            val pose = clip.poseAt(t, skeleton, gear)
            val world = skeleton.solve(pose)
            fun joint(name: String) = skeleton.requireJoint(name).let { world[it].apply(skeleton.joints[it].center) }
            fun angle(joint: String, axis: String) = pose.angles.filter { it.joint == joint && it.axis == axis }.sumOf { it.deg.toDouble() }
            val closed = limb.hand && angle("fingers_$side", "flex") >= CLOSED_HAND_DEG
            skeleton.solveInto(pose, bones)
            val planted = !closed && skins.getValue(limb).any { skin ->
                val p = skinAll(skin.rest, skin.idx, skin.w, bones)
                (2 until p.size step 3).any { p[it] <= PLANTED_GAP_MM } || still && (0 until p.size step 3).any {
                    gripGap(gear, Vec3(p[it], p[it + 1], p[it + 2])) { g -> g.kind != EquipmentKind.FLOOR && g.id !in moving } <= PLANTED_GAP_MM
                }
            }
            if (!planted) {
                anchor = null
                continue
            }
            val a = joint(base)
            val b = joint(tip)
            val from = anchor
            val new = from == null || hypot(hypot((b.x - from.x).toDouble(), (b.y - from.y).toDouble()), (b.z - from.z).toDouble()) > PLANTED_SLIP_MM
            val yaw = if (limb.hand) {
                val dx = (b.x - a.x).toDouble()
                val dy = (b.y - a.y).toDouble()
                // Casi vertical no hay dirección que mirar.
                if (hypot(dx, dy) <= 0.35 * hypot(hypot(dx, dy), (b.z - a.z).toDouble())) {
                    anchor = null
                    continue
                }
                Math.toDegrees(kotlin.math.atan2(dy, dx)) - askedYaw(t)
            } else {
                // El hueso de los dedos, que es el que queda en el suelo cuando el talón se levanta.
                val now = boneAxes(world[skeleton.requireJoint(tip)])
                if (new) start = now
                twistAboutVertical(start, now)
            }
            seen += t
            if (new) {
                anchor = b
                first = yaw
                low = 0.0
                high = 0.0
                continue
            }
            val turned = (yaw - first + 900.0) % 360.0 - 180.0
            low = minOf(low, turned)
            high = maxOf(high, turned)
            if (high - low > worst) {
                worst = high - low
                at = t
            }
        }
        times[limb.id] = seen
        val most = turnMax[limb.id] ?: PLANTED_TURN_DEG
        if (worst > most) problems += "apoyo que gira: ${limb.id} gira %.0f° sin moverse del sitio (como mucho %.0f) en t=%.2f".format(worst, most, at)
        else if (limb.id in turnMax && worst <= PLANTED_TURN_DEG) problems += "sobra el permiso de giro de ${limb.id}: solo gira %.0f°".format(worst)
    }
    return Supports(times, problems)
}

internal fun turnedSupports(
    model: AnatomyModel, clip: Clip, onPurpose: Set<String> = emptySet(), turnMax: Map<String, Double> = emptyMap(),
) = supports(model, clip, onPurpose, turnMax).problems

/** Instantes en los que se mide `closeToLegs`. */
internal const val LEG_GAP_INSTANTS = 61

/**
 * La palanca de una máquina se interpola en línea recta entre claves (a diferencia de los giros, que van por el camino corto): dos
 * claves seguidas a [LEVER_JUMP_DEG] o más, p. ej. de 177 a −167, la hacen dar la vuelta por el otro lado.
 */
internal fun leverJumps(clip: Clip): List<String> = clip.pieces.flatMap { piece ->
    val lever = piece.lever ?: return@flatMap emptyList()
    val n = lever.values.size
    // En un bucle, de la última clave se vuelve a la primera.
    val last = if (clip.pingpong) n - 2 else n - 1
    (0..last).mapNotNull { i ->
        val from = lever.values[i]
        val to = lever.values[(i + 1) % n]
        if (abs(to - from) < LEVER_JUMP_DEG) null
        else "la palanca de «%s» salta de %.0f° a %.0f° en t=%.2f".format(clip.equipment[piece.piece].id, from, to, lever.time(i))
    }
}

internal const val LEVER_JUMP_DEG = 180f

/**
 * Todo lo que falla en un clip; vacía = bien. `allowed` son las aristas que se le admiten fuera de margen, por pieza. `skin` es la piel
 * exterior; con null no se mira.
 */
internal fun clipProblems(
    model: AnatomyModel, clip: Clip, allowed: Map<String, Int> = emptyMap(), pivots: Set<String> = emptySet(),
    turnMax: Map<String, Double> = emptyMap(), skin: AnatomyModel? = MeasuredSkeleton.skin,
): List<String> {
    val stretch = stretched(model, clip)
    return clip.check(model.skeleton) +
        leverJumps(clip) +
        poseProblems(model, clip) +
        unsupportedInstants(model, clip, POSE_INSTANTS).let { air ->
            if (air.isEmpty()) emptyList()
            else listOf("en el aire: nada del cuerpo toca suelo ni material en %d de %d instantes, entre t=%.2f y %.2f".format(air.size, POSE_INSTANTS, air.first(), air.last()))
        } +
        skinInGear(model, clip).filterNot { it.ok }.map { "piel en el material: $it" } +
        armProblems(model, clip) +
        speedBursts(model, clip) +
        nearStops(model, clip) +
        turnedSupports(model, clip, pivots, turnMax) +
        clip.closeToLegs.mapNotNull { id ->
            val gaps = gapToLegs(model, clip, id, LEG_GAP_INSTANTS)
            val (t, mm) = gaps.maxBy { it.second }
            if (mm <= LEG_GAP_MM) null
            else "«%s» se separa de las piernas: hasta %.0f mm en t=%.2f (máximo %.0f; %d de %d instantes fuera)".format(id, mm, t, LEG_GAP_MM, gaps.count { it.second > LEG_GAP_MM }, gaps.size)
        } +
        stretchProblems(stretch.mapValues { it.value.edges }, allowed) { piece ->
            stretch.getValue(piece).let { " en t=%.2f (${it.what})".format(it.at) }
        } +
        skin?.let { skinProblems(it, clip) }.orEmpty()
}
