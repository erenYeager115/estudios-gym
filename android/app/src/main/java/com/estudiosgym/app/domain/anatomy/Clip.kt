package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sin
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// --- El archivo (`exercise_clips.json`: una lista de clips) ---

/**
 * Una animación escrita a mano. Unidades: mm, grados y segundos; mundo con x = izquierda del cuerpo de pie, y = espalda, z =
 * arriba y el suelo en z = 0. `loop`: `pingpong` (va y vuelve; `durationS` es solo la ida) o `loop` (vuelve a empezar, y del último
 * fotograma al primero también se interpola).
 */
@Serializable
data class ClipDto(
    val id: String,
    val nameEs: String,
    val loop: String = "pingpong",
    val durationS: Float,
    val equipment: List<EquipmentDto> = emptyList(),
    val keys: List<KeyDto>,
)

/**
 * Un fotograma clave. Cada eje, la raíz, cada miembro y cada pieza se interpolan **por separado** entre los fotogramas que los
 * nombran. En el primero (`t` = 0), lo que no se nombra vale su reposo: 0°, de pie, miembro libre y material en su sitio.
 *
 * - `angles`: `"knee_L.flex": 90`.
 * - `move`: material que se mueve, por id.
 * - `ease`: cómo se va de aquí al siguiente: `smooth` (arranca y frena), `linear`, `in` (solo arranca despacio) u `out` (solo frena).
 */
@Serializable
data class KeyDto(
    val t: Float,
    val root: RootDto? = null,
    val angles: Map<String, Float> = emptyMap(),
    val ik: List<IkDto> = emptyList(),
    val move: Map<String, MoveDto> = emptyMap(),
    val ease: String = "smooth",
)

/**
 * La pelvis: `position` es el sitio **en el mundo** del punto medio de las caderas (no un desplazamiento, como en [BodyPose]);
 * sin ella, de pie en el origen. `rotationDeg`, ver [eulerDegrees].
 */
@Serializable
data class RootDto(val position: List<Float>? = null, val rotationDeg: List<Float>? = null)

/** Sitio nuevo de una pieza (como en [EquipmentDto]) o ángulo de la palanca de una `MACHINE`. */
@Serializable
data class MoveDto(val position: List<Float>? = null, val rotationDeg: List<Float>? = null, val leverDeg: Float? = null)

/**
 * Fija una mano o un pie.
 *
 * - `target`: `world:x,y,z`, `<pieza>.<punto>` o `free` (suelta el miembro: valen sus ángulos).
 * - `pole`: dirección del mundo hacia la que sale el codo o la rodilla. Vacía = la del fotograma anterior o la natural.
 * - `contact`: qué parte toca el objetivo (ver [Contacts]). Mano: `grip`, `palm` o `wrist`; pie: `sole`, `heel`, `ball` o
 *   `ankle`. Por defecto `grip` (`palm` si va plana) y `sole`.
 * - `orient`: mano `over` (el pulgar hacia el eje del punto), `under` (al revés), `flat` (la palma contra la superficie) o `none`
 *   (la muñeca y el antebrazo según los ángulos); pie `flat` o `none`. Por defecto, la mano según lo que tenga el punto (eje →
 *   `over`, normal → `flat`, nada → `none`) y el pie `flat`.
 * - `dir`: el eje (`over`/`under`) o la normal (`flat`) en el mundo, si el punto no lo tiene o se quiere otro.
 * - `fingers`: hacia dónde apuntan los dedos de una mano `flat`; sin ella, hacia la cabeza.
 *
 * `contact` y `orient` son del miembro para todo el clip. `pole`, `dir` y `fingers` siguen valiendo hasta que se cambien.
 */
@Serializable
data class IkDto(
    val limb: String,
    val target: String,
    val pole: List<Float> = emptyList(),
    val contact: String? = null,
    val orient: String? = null,
    val dir: List<Float>? = null,
    val fingers: List<Float>? = null,
)

// --- El clip preparado ---

internal enum class Ease { SMOOTH, LINEAR, IN, OUT;

    fun at(x: Double) = when (this) {
        SMOOTH -> x * x * (3 - 2 * x)
        LINEAR -> x
        IN -> x * x
        OUT -> x * (2 - x)
    }
}

/** Entre qué dos valores de una pista se está y cuánto del segundo. */
internal class Span {
    var from = 0
    var to = 0
    var mix = 0.0
}

/** Los valores de una sola cosa (un eje, la raíz, un miembro…) en los fotogramas que la nombran, el primero en t = 0. */
internal class Track<T>(private val times: FloatArray, private val eases: Array<Ease>, val values: List<T>, private val wrapAt: Float?) {
    fun locate(t: Float, out: Span) {
        var i = values.size - 1
        while (i > 0 && times[i] > t) i--
        val last = i == values.size - 1
        val end = if (last) wrapAt else times[i + 1]
        out.from = i
        if (end == null || end <= times[i] || values.size == 1) {
            out.to = i
            out.mix = 0.0
            return
        }
        out.to = if (last) 0 else i + 1
        out.mix = eases[i].at(((t - times[i]) / (end - times[i])).toDouble().coerceIn(0.0, 1.0))
    }
}

internal class AngleTrack(val joint: String, val axis: String, val track: Track<Float>)

/** Objetivo de un miembro en un fotograma; sin `ref` ni `world`, libre. `aim` nulo = el eje o la normal del punto. */
internal class LimbKey(
    val name: String, val ref: PointRef?, val world: DoubleArray?, val pole: DoubleArray?, val aim: DoubleArray?, val fingers: DoubleArray?,
) {
    val free get() = ref == null && world == null
}

/** `flip` = −1 en `under`: el pulgar al revés que el eje. */
internal class LimbTrack(val limb: Limb, val contact: String, val orient: Orient, val flip: Double, val track: Track<LimbKey>)

internal class PieceTrack(val piece: Int, val position: Track<DoubleArray>, val turn: Track<Quat>, val lever: Track<Float>?)

/** Un paso de la colocación, en su orden: o un miembro o una pieza unida al cuerpo. */
internal class Step(val limb: LimbTrack?, val piece: Int)

/** Un clip listo para reproducir. Es inmutable; lo que cambia en cada cuadro vive en su [EquipmentScene]. */
class Clip internal constructor(
    val id: String,
    val nameEs: String,
    /** Va y vuelve (`pingpong`) en vez de empezar otra vez. */
    val pingpong: Boolean,
    val durationS: Float,
    val equipment: List<EquipmentDto>,
    internal val position: Track<DoubleArray>,
    internal val turn: Track<Quat>,
    internal val angles: List<AngleTrack>,
    internal val pieces: List<PieceTrack>,
    internal val steps: List<Step>,
) {
    /** Lo que tarda en repetirse: el doble de `durationS` en los de ida y vuelta. */
    val periodS: Float get() = if (pingpong) 2 * durationS else durationS

    /** El material de este clip; hace falta uno por vista. */
    fun scene() = EquipmentScene(equipment)

    /** Momento de la ida que corresponde a `seconds`. */
    private fun phase(seconds: Float): Float {
        if (!seconds.isFinite() || seconds <= 0) return 0f
        val t = seconds % periodS
        return if (pingpong && t > durationS) periodS - t else t
    }

    /**
     * La postura en ese segundo (cualquiera desde 0: el clip se repite solo). Deja `equipment`, que tiene que ser el de este
     * clip ([scene]), colocado para ese mismo instante.
     *
     * Orden: raíz y ángulos, material suelto, y después cada mano o pie fijado y cada pieza que cuelga del cuerpo, cada
     * uno detrás de lo que necesita; los cables, al final.
     */
    fun poseAt(seconds: Float, skeleton: Skeleton, equipment: EquipmentScene): BodyPose {
        val player = player(skeleton, equipment)
        player.place(phase(seconds))
        return player.body.toPose()
    }

    /** Cómo de bien queda fijado cada miembro en ese segundo (los sueltos no salen). */
    fun limbResults(seconds: Float, skeleton: Skeleton, equipment: EquipmentScene): List<LimbResult> {
        val player = player(skeleton, equipment)
        player.place(phase(seconds))
        return player.results()
    }

    private fun player(skeleton: Skeleton, scene: EquipmentScene): ClipPlayer {
        scene.player?.let { if (it.clip === this && it.body.skeleton === skeleton) return it }
        require(scene.equipment == equipment) { "el material no es el del clip «$id»" }
        return ClipPlayer(this, skeleton, scene).also { scene.player = it }
    }

    /**
     * Caja (mín., máx.) de todo el recorrido, cuerpo y material (menos el suelo), para encuadrar. El cuerpo se aproxima con
     * bolas en las articulaciones, algo más grandes que él.
     */
    fun bounds(skeleton: Skeleton, equipment: EquipmentScene, samples: Int = 24): Pair<Vec3, Vec3> {
        val player = player(skeleton, equipment)
        val box = Box()
        for (k in 0..samples) {
            player.place(durationS * k / samples)
            player.addBody(box)
            for (piece in equipment.pieces) if (piece.kind != EquipmentKind.FLOOR) for (part in piece.parts) box.add(part)
        }
        return Vec3(box.min[0].toFloat(), box.min[1].toFloat(), box.min[2].toFloat()) to Vec3(box.max[0].toFloat(), box.max[1].toFloat(), box.max[2].toFloat())
    }

    /**
     * Repaso para quien escribe el clip, en `samples` instantes: manos o pies que no llegan a su sitio o no quedan como se
     * pidió, codos y rodillas que no pueden ir hacia su polo, límites, y pies, manos o rodillas bajo el suelo. Además recorre
     * el clip entero en pasos de 1/120 s buscando saltos (un codo que cambia de lado). Vacía = bien. De cada problema sale solo
     * el peor momento.
     */
    fun check(skeleton: Skeleton, samples: Int = 31): List<String> {
        val player = player(skeleton, scene())
        val worst = LinkedHashMap<String, Pair<Double, String>>()
        fun report(what: String, size: Double, text: String) {
            if (size > (worst[what]?.first ?: 0.0)) worst[what] = size to text
        }
        for (k in 0 until samples) {
            val t = if (samples == 1) 0f else durationS * k / (samples - 1)
            player.place(t)
            val at = "clip $id, t = %.2f s".format(java.util.Locale.ROOT, t)
            for (r in player.results()) {
                if (r.residualMm > MAX_RESIDUAL_MM) report("${r.limb} mm", r.residualMm.toDouble(), "$at: ${r.limb.id} se queda a ${r.residualMm.toInt() + 1} mm de su objetivo")
                if (r.orientationErrorDeg > if (r.limb.hand) MAX_HAND_TILT_DEG else MAX_FOOT_TILT_DEG) {
                    report("${r.limb} giro", r.orientationErrorDeg.toDouble(), "$at: ${r.limb.id} queda girado ${r.orientationErrorDeg.toInt()}° respecto a lo pedido (límites de muñeca, antebrazo o tobillo)")
                }
                if (abs(r.swivelDeg) > MAX_SWIVEL_DEG) {
                    report("${r.limb} polo", abs(r.swivelDeg).toDouble(), "$at: el codo o la rodilla de ${r.limb.id} se aparta ${abs(r.swivelDeg).toInt()}° del polo para respetar los límites")
                }
            }
            for (problem in skeleton.checkLimits(player.body.toPose())) report(problem.substringBefore(':'), 1.0, "$at: $problem")
            player.underFloor { what, depth -> report("$what suelo", depth, "$at: $what queda ${depth.toInt()} mm bajo el suelo") }
        }
        val joints = skeleton.joints
        val before = Array(joints.size) { Rigid() }
        val steps = (periodS * 120).toInt() + 1
        for (k in 0..steps) {
            val t = phase(periodS * k / steps)
            player.place(t)
            for (i in joints.indices) {
                val now = player.body.world[i]
                val turned = now.degreesTo(before[i])
                if (k > 0 && turned > MAX_STEP_DEG) {
                    report("${joints[i].id} salto", turned, "clip $id, t = %.2f s: ${joints[i].id} salta ${turned.toInt()}° de un cuadro a otro (prueba otro polo)".format(java.util.Locale.ROOT, t))
                }
                before[i].set(now)
            }
        }
        return worst.values.map { it.second }
    }
}

private const val MAX_RESIDUAL_MM = 2f

/** Una barra cruza la palma en diagonal y, apoyada, la muñeca se dobla unos 20° más que por sí sola: hasta aquí se da por bueno. */
private const val MAX_HAND_TILT_DEG = 30f
private const val MAX_FOOT_TILT_DEG = 5f
private const val MAX_SWIVEL_DEG = 45f

/** Giro máximo de una parte del cuerpo en 1/120 s: 1440° por segundo, más que cualquier ejercicio. */
private const val MAX_STEP_DEG = 12.0

/** Hasta dónde puede bajar de z = 0 la planta del pie (criterio del plan) y lo demás, cuyo grosor es aproximado. */
private const val FOOT_UNDER_FLOOR_MM = 5.0
private const val BODY_UNDER_FLOOR_MM = 25.0

// --- Reproducción ---

/** Bola que envuelve una parte del cuerpo: `x` hacia fuera (en las de lado), `y` y `z` desde el centro de la articulación. */
private class Ball(val joint: String, val x: Double, val y: Double, val z: Double, val radius: Double, val checkFloor: String? = null)

private val BALLS = listOf(
    Ball("root", 0.0, 0.0, 0.0, 130.0), Ball("lumbar", 0.0, 0.0, 0.0, 110.0), Ball("thoracic", 0.0, 0.0, 180.0, 140.0),
    Ball("neck", 0.0, -13.0, 180.0, 110.0, "cabeza"),
    Ball("shoulder", 0.0, 0.0, 0.0, 75.0), Ball("elbow", 0.0, 0.0, 0.0, 45.0, "codo"),
    Ball("hip", 0.0, 0.0, 0.0, 110.0), Ball("knee", 0.0, 0.0, 0.0, 55.0, "rodilla"),
)

/** Los puntos de la mano y el pie que cuentan para la caja, con el radio alrededor. */
private val END_BALLS = mapOf("grip" to 60.0, "palm" to 45.0, "heel" to 15.0, "ball" to 15.0, "toe" to 15.0)

internal class Box {
    val min = DoubleArray(3) { Double.MAX_VALUE }
    val max = DoubleArray(3) { -Double.MAX_VALUE }

    fun add(p: DoubleArray, radius: Double) {
        for (k in 0..2) {
            min[k] = minOf(min[k], p[k] - radius)
            max[k] = maxOf(max[k], p[k] + radius)
        }
    }

    /** Las ocho esquinas de la caja de una malla, ya en el mundo. */
    fun add(part: EquipmentPart) {
        val m = part.transform
        for (corner in 0..7) {
            val x = part.corner(corner and 1, 0); val y = part.corner(corner shr 1 and 1, 1); val z = part.corner(corner shr 2, 2)
            for (k in 0..2) {
                val w = (m[k] * x + m[4 + k] * y + m[8 + k] * z + m[12 + k]).toDouble()
                min[k] = minOf(min[k], w)
                max[k] = maxOf(max[k], w)
            }
        }
    }
}

/** Un clip con un esqueleto y un material concretos, y todos los números intermedios ya reservados. */
internal class ClipPlayer(val clip: Clip, skeleton: Skeleton, private val scene: EquipmentScene) {
    val body = BodyState(skeleton)
    private val slots = IntArray(clip.angles.size) { k ->
        val a = clip.angles[k]
        body.slot(a.joint, a.axis).also { require(it >= 0) { "«${a.joint}.${a.axis}» no existe en este esqueleto" } }
    }
    private val solvers = arrayOfNulls<LimbSolver>(Limb.entries.size)
    private val pinned = BooleanArray(Limb.entries.size)
    private val span = Span()
    private val restRoot = skeleton.joints[0].center
    private val standing = standingRoot(skeleton)
    private val target = DoubleArray(3)
    private val pole = DoubleArray(3)
    private val aim = DoubleArray(3)
    private val fingers = DoubleArray(3)
    private val other = DoubleArray(3)
    private val restPoints = ArrayList<RestPoint>()

    /** `radius` es para la caja. Con `name` cuenta también para el suelo: baja `floorRadius` del punto y se le pasan `allowed` mm. */
    private class RestPoint(val joint: Int, val rest: DoubleArray, val radius: Double, val name: String?, val floorRadius: Double, val allowed: Double)

    init {
        for (step in clip.steps) step.limb?.let { solvers[it.limb.ordinal] = LimbSolver(body, it.limb, it.contact) }
        for (ball in BALLS) for (side in listOf("", "_L", "_R")) {
            val i = skeleton.indexOf(ball.joint + side)
            if (i < 0) continue
            val c = skeleton.joints[i].center.toArray()
            c[0] += if (side == "_R") -ball.x else ball.x
            c[1] += ball.y; c[2] += ball.z
            restPoints += RestPoint(i, c, ball.radius, ball.checkFloor?.let { it + side.replace('_', ' ') }, ball.radius, BODY_UNDER_FLOOR_MM)
        }
        for (limb in Limb.entries) for (contact in if (limb.hand) Contacts.HAND else Contacts.FOOT + "toe") {
            val radius = END_BALLS[contact] ?: continue
            // La palma y la planta son superficies: valen tal cual. El centro del agarre no dice nada del suelo.
            val name = if (contact == "grip") null else "${limb.id}.$contact"
            val allowed = if (limb.hand) BODY_UNDER_FLOOR_MM else FOOT_UNDER_FLOOR_MM
            val joint = if (contact == "toe") "toes_${limb.side}" else limb.joints.last()
            restPoints += RestPoint(skeleton.requireJoint(joint), Contacts.rest(skeleton, limb, contact), radius, name, 0.0, allowed)
        }
    }

    /** Coloca el cuerpo y el material en el momento `t` (0 a `durationS`). */
    fun place(t: Float) {
        for (track in clip.pieces) {
            track.position.locate(t, span)
            mix(track.position.values[span.from], track.position.values[span.to], span.mix, other)
            track.turn.locate(t, span)
            scene.place(track.piece, other[0], other[1], other[2], slerp(track.turn.values[span.from], track.turn.values[span.to], span.mix))
            track.lever?.let {
                it.locate(t, span)
                scene.setLever(track.piece, (it.values[span.from] + (it.values[span.to] - it.values[span.from]) * span.mix).toFloat())
            }
        }
        clip.position.locate(t, span)
        val from = clip.position.values[span.from]; val to = clip.position.values[span.to]
        mix(if (from.isEmpty()) standing else from, if (to.isEmpty()) standing else to, span.mix, other)
        val move = Vec3((other[0] - restRoot.x).toFloat(), (other[1] - restRoot.y).toFloat(), (other[2] - restRoot.z).toFloat())
        clip.turn.locate(t, span)
        body.setRoot(move, slerp(clip.turn.values[span.from], clip.turn.values[span.to], span.mix))
        body.angles.fill(0.0)
        for (k in slots.indices) {
            val track = clip.angles[k].track
            track.locate(t, span)
            val a = track.values[span.from].toDouble()
            body.angles[slots[k]] = a + (track.values[span.to] - a) * span.mix
        }
        body.updateAll()
        for (k in clip.steps.indices) {
            val step = clip.steps[k]
            if (step.limb != null) pin(step.limb, t) else scene.attach(step.piece, body)
        }
        scene.stretchCables(body)
    }

    private fun pin(track: LimbTrack, t: Float) {
        track.track.locate(t, span)
        var a = track.track.values[span.from]
        var b = track.track.values[span.to]
        val weight = (if (a.free) 0.0 else 1 - span.mix) + if (b.free) 0.0 else span.mix
        pinned[track.limb.ordinal] = weight > 0
        if (weight <= 0) return
        // Al soltarse, el objetivo se queda donde estaba y lo que cambia es cuánto cuenta.
        if (a.free) a = b else if (b.free) b = a
        val solver = solvers[track.limb.ordinal]!!
        position(a, other)
        position(b, target)
        mix(other, target, span.mix, target)
        polePart(a, solver, other)
        polePart(b, solver, pole)
        mix(other, pole, span.mix, pole)
        if (track.orient != Orient.NONE) {
            // La palma va contra la normal; el empeine, a favor.
            val sign = if (track.orient == Orient.FLAT && track.limb.hand) -1.0 else track.flip
            aimPart(a, track.orient, other)
            aimPart(b, track.orient, aim)
            mix(other, aim, span.mix, aim)
            for (k in 0..2) aim[k] *= sign
        }
        if (a.fingers != null) mix(a.fingers, b.fingers!!, span.mix, fingers)
        solver.solve(target, pole, track.orient, aim, if (a.fingers != null) fingers else null)
        solver.write(weight)
    }

    private fun position(key: LimbKey, out: DoubleArray) {
        if (key.ref != null) scene.pointInto(key.ref, out) else key.world!!.copyInto(out)
    }

    private fun polePart(key: LimbKey, solver: LimbSolver, out: DoubleArray) {
        if (key.pole != null) key.pole.copyInto(out) else solver.defaultPole(out)
        normalize(out)
    }

    private fun aimPart(key: LimbKey, orient: Orient, out: DoubleArray) {
        if (key.aim != null) key.aim.copyInto(out) else scene.directionInto(key.ref!!, orient == Orient.FLAT, out)
        normalize(out)
    }

    fun results(): List<LimbResult> = clip.steps.mapNotNull { it.limb }.filter { pinned[it.limb.ordinal] }.map {
        val s = solvers[it.limb.ordinal]!!
        LimbResult(it.limb, s.residualMm, s.orientationErrorDeg, s.swivelDeg)
    }

    fun addBody(box: Box) {
        for (p in restPoints) {
            body.world[p.joint].apply(p.rest, other)
            box.add(other, p.radius)
        }
    }

    fun underFloor(report: (String, Double) -> Unit) {
        for (p in restPoints) {
            if (p.name == null) continue
            body.world[p.joint].apply(p.rest, other)
            val depth = p.floorRadius - other[2]
            if (depth > p.allowed) report(p.name, depth)
        }
    }
}

/** Dónde está la pelvis de pie, centrada en x = y = 0 y con las plantas en z = 0. */
private fun standingRoot(skeleton: Skeleton): DoubleArray {
    val ankle = skeleton.joints[skeleton.requireJoint("ankle_L")].center
    return doubleArrayOf(0.0, 0.0, skeleton.joints[0].center.z - (ankle.z - Contacts.SOLE_MM))
}

private fun mix(a: DoubleArray, b: DoubleArray, s: Double, out: DoubleArray) {
    for (k in 0..2) out[k] = a[k] + (b[k] - a[k]) * s
}

/** Interpolación esférica por el camino corto. */
private fun slerp(a: Quat, b: Quat, s: Double): Quat {
    if (s <= 0 || a == b) return a
    var d = a.x.toDouble() * b.x + a.y * b.y + a.z * b.z + a.w * b.w
    val sign = if (d < 0) -1.0 else 1.0
    d = abs(d)
    val angle = acos(d.coerceAtMost(1.0))
    val (p, q) = if (angle < 1e-4) (1 - s) to s * sign else sin((1 - s) * angle) / sin(angle) to sin(s * angle) / sin(angle) * sign
    return Quat((a.x * p + b.x * q).toFloat(), (a.y * p + b.y * q).toFloat(), (a.z * p + b.z * q).toFloat(), (a.w * p + b.w * q).toFloat())
}

// --- Lectura ---

private val clipJson = Json { ignoreUnknownKeys = false }

/**
 * Lee la lista de clips y comprueba con el esqueleto todo lo que se puede sin reproducirlos: articulaciones, límites, puntos de
 * agarre, tiempos y dependencias circulares. Cualquier fallo es una [AnatomyFormatException] que nombra el clip. Lo que depende
 * del movimiento (si las manos llegan, si un pie atraviesa el suelo) lo dice [Clip.check].
 */
fun parseClips(json: String, skeleton: Skeleton): List<Clip> {
    val list = try {
        clipJson.decodeFromString<List<JsonObject>>(json)
    } catch (e: Exception) {
        throw AnatomyFormatException("clips ilegibles: ${e.message}")
    }
    val ids = HashSet<String>()
    return list.mapIndexed { k, item ->
        val name = (item["id"] as? JsonPrimitive)?.content ?: "n.º ${k + 1}"
        try {
            val dto = clipJson.decodeFromJsonElement(ClipDto.serializer(), item)
            if (!ids.add(dto.id)) throw AnatomyFormatException("id repetido")
            ClipCompiler(dto, skeleton).compile()
        } catch (e: Exception) {
            throw AnatomyFormatException("clip «$name»: ${e.message}")
        }
    }
}

private fun bad(message: String): Nothing = throw AnatomyFormatException(message)

private class ClipCompiler(private val dto: ClipDto, private val skeleton: Skeleton) {
    private val scene: EquipmentScene
    private val eases: List<Ease>
    private val loops = dto.loop == "loop"

    init {
        if (dto.loop != "loop" && dto.loop != "pingpong") bad("loop «${dto.loop}»: tiene que ser loop o pingpong")
        if (!(dto.durationS > 0) || !dto.durationS.isFinite()) bad("durationS tiene que ser mayor que 0")
        if (dto.keys.isEmpty()) bad("no tiene ningún fotograma")
        if (dto.keys[0].t != 0f) bad("el primer fotograma tiene que estar en t = 0")
        dto.keys.zipWithNext { a, b -> if (!(b.t > a.t)) bad("los fotogramas no van en orden: ${a.t} y ${b.t}") }
        if (dto.keys.last().t > dto.durationS) bad("hay un fotograma en ${dto.keys.last().t} s y el clip dura ${dto.durationS}")
        eases = dto.keys.map { key -> Ease.entries.firstOrNull { it.name.lowercase() == key.ease } ?: bad("t = ${key.t}: ease «${key.ease}» no es ${Ease.entries.map { it.name.lowercase() }}") }
        scene = EquipmentScene(dto.equipment)
    }

    fun compile(): Clip {
        for (i in scene.pieces.indices) scene.anchor(i)?.joint?.let { if (skeleton.indexOf(it) < 0) bad("material «${scene.pieces[i].id}»: attachTo «$it» no es una mano, un pie ni una articulación") }
        val limbs = limbs()
        return Clip(
            dto.id, dto.nameEs, !loops, dto.durationS, dto.equipment,
            position = track("la raíz", DoubleArray(0)) { key -> key.root?.position?.let { triple(it, "root.position") } },
            turn = track("el giro de la raíz", Quat.IDENTITY) { key -> key.root?.rotationDeg?.let { euler(it, "root.rotationDeg") } },
            angles = angles(limbs), pieces = pieces(), steps = steps(limbs),
        )
    }

    private fun triple(v: List<Float>, what: String): DoubleArray {
        if (v.size != 3 || v.any { !it.isFinite() }) bad("$what: se esperaban tres números y hay $v")
        return DoubleArray(3) { v[it].toDouble() }
    }

    private fun direction(v: List<Float>, what: String): DoubleArray = triple(v, what).also { if (normalize(it) < 1e-6) bad("$what: la dirección no puede ser cero") }

    private fun euler(v: List<Float>, what: String): Quat {
        triple(v, what)
        return eulerDegrees(v[0], v[1], v[2])
    }

    /** Reúne los fotogramas que nombran una cosa; si el primero no lo hace, ahí vale `rest`. */
    private fun <T : Any> track(what: String, rest: T, same: (T, T) -> Boolean = ::sameValue, value: (KeyDto) -> T?): Track<T> {
        val times = ArrayList<Float>()
        val ease = ArrayList<Ease>()
        val values = ArrayList<T>()
        dto.keys.forEachIndexed { k, key ->
            val x = try { value(key) } catch (e: AnatomyFormatException) { bad("t = ${key.t}: ${e.message}") } ?: if (k == 0) rest else return@forEachIndexed
            times += key.t; ease += eases[k]; values += x
        }
        if (loops && times.last() == dto.durationS && values.size > 1 && !same(values.first(), values.last())) {
            bad("$what salta al repetir: el fotograma de t = ${dto.durationS} no es igual que el primero (quítalo o iguálalos)")
        }
        return Track(times.toFloatArray(), ease.toTypedArray(), values, if (loops) dto.durationS else null)
    }

    private fun sameValue(a: Any, b: Any) = if (a is DoubleArray && b is DoubleArray) a.contentEquals(b) else a == b

    private fun angles(limbs: List<LimbTrack>): List<AngleTrack> {
        for (key in dto.keys) for ((name, deg) in key.angles) {
            val i = skeleton.indexOf(name.substringBefore('.'))
            if (i < 0) bad("t = ${key.t}: la articulación de «$name» no existe")
            val range = skeleton.joints[i].limits[name.substringAfter('.', "")] ?: bad("t = ${key.t}: «$name» no existe; los ejes de ${skeleton.joints[i].id} son ${skeleton.joints[i].axes.keys}")
            if (deg !in range) bad("t = ${key.t}: $name = $deg fuera de ${range.start} a ${range.endInclusive}")
        }
        val names = dto.keys.flatMap { it.angles.keys }.distinct()
        for (limb in limbs) if (limb.track.values.none { it.free }) for (name in names) {
            if (name in decided(limb)) bad("$name no pinta nada: la decide ${limb.limb.id}, que está fijado todo el clip")
        }
        return names.map { name -> AngleTrack(name.substringBefore('.'), name.substringAfter('.'), track(name, 0f) { it.angles[name] }) }
    }

    /** Los ejes que la cinemática inversa sobrescribe. */
    private fun decided(t: LimbTrack): Set<String> {
        val ids = t.limb.joints
        val out = hashSetOf("${ids[0]}.flex", "${ids[0]}.abd", "${ids[0]}.rot", "${ids[1]}.flex")
        if (t.orient != Orient.NONE) {
            if (t.limb.hand) {
                out += listOf("${ids[2]}.pron", "${ids[3]}.abd")
                if (t.orient == Orient.FLAT) out += "${ids[3]}.flex"
            } else {
                out += listOf("${ids[2]}.flex", "${ids[2]}.inv")
            }
        }
        return out
    }

    private fun pieces(): List<PieceTrack> {
        for (key in dto.keys) for ((id, move) in key.move) {
            val i = scene.indexOf(id)
            if (i < 0) bad("t = ${key.t}: move nombra la pieza «$id», que no existe")
            if (move.leverDeg != null) {
                if (scene.pieces[i].kind != EquipmentKind.MACHINE) bad("t = ${key.t}: «$id» no es una MACHINE y no tiene leverDeg")
                if (move.leverDeg !in LEVER_RANGE) bad("t = ${key.t}: leverDeg ${move.leverDeg} fuera de $LEVER_RANGE")
            }
        }
        return dto.equipment.mapIndexed { i, e ->
            PieceTrack(
                i,
                track("«${e.id}»", triple(e.position, "position")) { key -> key.move[e.id]?.position?.let { triple(it, "position de ${e.id}") } },
                track("el giro de «${e.id}»", euler(e.rotationDeg, "rotationDeg")) { key -> key.move[e.id]?.rotationDeg?.let { euler(it, "rotationDeg de ${e.id}") } },
                if (scene.pieces[i].kind == EquipmentKind.MACHINE) track("la palanca de «${e.id}»", scene.pieces[i].leverDeg) { it.move[e.id]?.leverDeg } else null,
            )
        }
    }

    private fun limbs(): List<LimbTrack> {
        for (key in dto.keys) {
            key.ik.forEach { if (Limb.of(it.limb) == null) bad("t = ${key.t}: «${it.limb}» no es ${Limb.entries.map { l -> l.id }}") }
            key.ik.groupBy { it.limb }.forEach { (id, all) -> if (all.size > 1) bad("t = ${key.t}: $id sale dos veces") }
        }
        return Limb.entries.filter { limb -> dto.keys.any { key -> key.ik.any { it.limb == limb.id } } }.map(::limb)
    }

    private fun limb(limb: Limb): LimbTrack {
        val all = dto.keys.flatMap { it.ik }.filter { it.limb == limb.id }
        fun only(what: String, values: List<String>): String? {
            if (values.distinct().size > 1) bad("${limb.id}: $what tiene que ser el mismo en todo el clip y hay ${values.distinct()}")
            return values.firstOrNull()
        }
        val firstPoint = all.firstOrNull { it.target != FREE }?.target?.takeIf { !it.startsWith(WORLD) }?.let { scene.ref(it).point }
        val asked = only("orient", all.mapNotNull { it.orient })
        val orientName = asked ?: when {
            !limb.hand -> "flat"
            firstPoint?.axis != null -> "over"
            firstPoint?.normal != null -> "flat"
            else -> "none"
        }
        val allowed = if (limb.hand) listOf("over", "under", "flat", "none") else listOf("flat", "none")
        if (orientName !in allowed) bad("${limb.id}: orient «$orientName» no es $allowed")
        val orient = when (orientName) { "over", "under" -> Orient.GRIP; "flat" -> Orient.FLAT; else -> Orient.NONE }
        val contacts = if (limb.hand) Contacts.HAND else Contacts.FOOT
        val contact = only("contact", all.mapNotNull { it.contact }) ?: if (!limb.hand) "sole" else if (orient == Orient.FLAT) "palm" else "grip"
        if (contact !in contacts) bad("${limb.id}: contact «$contact» no es $contacts")

        var pole: DoubleArray? = null
        var dir: DoubleArray? = null
        var fingers: DoubleArray? = null
        var started = false
        val track = track(limb.id, LimbKey(FREE, null, null, null, null, null), { a, b -> a.name == b.name }) { key ->
            val ik = key.ik.firstOrNull { it.limb == limb.id } ?: return@track null
            if (ik.pole.isNotEmpty()) pole = direction(ik.pole, "${limb.id}: pole")
            ik.dir?.let { dir = direction(it, "${limb.id}: dir") }
            ik.fingers?.let {
                if (started && fingers == null) bad("${limb.id}: fingers tiene que darse desde el primer objetivo")
                fingers = direction(it, "${limb.id}: fingers")
            }
            if (ik.target == FREE) return@track LimbKey(FREE, null, null, null, null, null)
            started = true
            val world = if (ik.target.startsWith(WORLD)) {
                val numbers = ik.target.removePrefix(WORLD).split(',').map { it.trim().toFloatOrNull() }
                if (numbers.size != 3 || numbers.any { it == null || !it.isFinite() }) bad("${limb.id}: «${ik.target}» no es world:x,y,z")
                DoubleArray(3) { numbers[it]!!.toDouble() }
            } else null
            val ref = if (world == null) scene.ref(ik.target) else null
            // Lo escrito en este fotograma manda; si no, lo del punto; si no, lo del fotograma anterior.
            val own = if (orient == Orient.FLAT) ref?.point?.normal else ref?.point?.axis
            var aim = if (ik.dir != null || own == null) dir else null
            if (orient != Orient.NONE && aim == null && own == null) {
                if (limb.hand) bad("${limb.id}: orient $orientName necesita dir, porque «${ik.target}» no tiene ${if (orient == Orient.FLAT) "normal" else "eje"}")
                aim = doubleArrayOf(0.0, 0.0, 1.0) // un pie, sobre el suelo
            }
            LimbKey(ik.target, ref, world, pole, aim, fingers)
        }
        return LimbTrack(limb, contact, orient, if (orientName == "under") -1.0 else 1.0, track)
    }

    /**
     * Ordena miembros y piezas unidas al cuerpo para que cada uno vaya detrás de lo que necesita: una mano, de la pieza a la
     * que se agarra; una pieza, del miembro del que cuelga.
     */
    private fun steps(limbs: List<LimbTrack>): List<Step> {
        val out = ArrayList<Step>()
        val done = HashSet<Any>()
        val open = ArrayList<Any>()

        fun name(node: Any) = if (node is Limb) node.id else scene.pieces[node as Int].id
        fun visit(node: Any) {
            if (node in done) return
            if (node in open) bad("dependencia en círculo: ${(open.drop(open.indexOf(node)) + node).joinToString(" → ", transform = ::name)}")
            open += node
            if (node is Limb) {
                val track = limbs.firstOrNull { it.limb == node }
                track?.track?.values?.forEach { key -> key.ref?.let { if (scene.isAttached(it.piece)) visit(it.piece) } }
                if (track != null) out += Step(track, -1)
            } else {
                val anchor = scene.anchor(node as Int)!!
                val limb = anchor.limb ?: Limb.entries.firstOrNull { anchor.joint in it.joints || !it.hand && anchor.joint == "toes_${it.side}" }
                limb?.let(::visit)
                out += Step(null, node)
            }
            open.removeAt(open.size - 1)
            done += node
        }
        limbs.forEach { visit(it.limb) }
        scene.pieces.indices.filter(scene::isAttached).forEach { visit(it) }
        return out
    }

    private companion object {
        const val FREE = "free"
        const val WORLD = "world:"
    }
}
