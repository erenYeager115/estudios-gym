package com.estudiosgym.app.domain.technique

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generador de secuencias sintéticas de una persona de lado para las pruebas de los analizadores
 * (tareas 5 a 7). Construye el esqueleto a partir de ángulos y lo convierte en un [PoseTrack].
 *
 * Plano del cuerpo: `fwd` = hacia delante (en alturas de imagen, 0 en el tobillo) y `up` = altura
 * sobre el suelo. Los ángulos de dirección se miden desde la vertical hacia arriba, positivos
 * hacia delante (0 = arriba, 90 = delante, 180 = abajo).
 */
data class Vec(val fwd: Float, val up: Float)

/** Longitudes de los segmentos, en alturas de imagen. */
data class Segments(
    val thigh: Float = 0.22f,
    val shank: Float = 0.22f,
    val torso: Float = 0.28f,
    val upperArm: Float = 0.14f,
    val forearm: Float = 0.12f,
    val foot: Float = 0.10f,
    /** Del suelo al tobillo (el pie queda con talón y punta a ras de suelo). */
    val ankleHeight: Float = 0.03f,
    /** Cuánto queda el talón por detrás del tobillo. */
    val heelBack: Float = 0.03f,
    /** Del hombro a la oreja, a lo largo del torso. */
    val ear: Float = 0.10f,
)

/**
 * Ángulos de un fotograma, todos en grados.
 * - [knee]: rodilla interior (cadera-rodilla-tobillo), 180 = recta.
 * - [ankle]: inclinación de la espinilla respecto a la vertical, + = rodilla por delante del tobillo.
 * - [hip]: cadera interior (hombro-cadera-rodilla), 180 = recta. O bien [torso]: inclinación del
 *   torso (cadera→hombro) respecto a la vertical, 0 erguido, + = hombro por delante. Se da uno
 *   solo; el otro se deduce.
 * - [shoulder]: ángulo del brazo (hombro→codo) respecto a colgar hacia abajo, + = hacia delante
 *   (0 cuelga, 90 horizontal, 180 vertical hacia arriba).
 * - [elbow]: codo interior (hombro-codo-muñeca), 180 = recto.
 */
data class Angles(
    val knee: Float,
    val ankle: Float = 0f,
    val hip: Float? = null,
    val torso: Float? = null,
    val shoulder: Float = 0f,
    val elbow: Float = 180f,
) {
    init {
        require((hip == null) != (torso == null)) { "da hip o torso, no los dos ni ninguno" }
    }
}

/** Información de un fotograma generado, para colocar fallos a mano. */
class FrameInfo(val index: Int, val phase: Float, val rep: Int)

/** Secuencia de ángulos con su fase (0..1 dentro de la repetición) y su número de repetición (0 = reposo). */
class Sequence(val angles: List<Angles>, val info: List<FrameInfo>)

class SyntheticLifter(
    /** +1 si la persona mira a la derecha de la imagen, −1 si mira a la izquierda. */
    val facing: Int = 1,
    /** Lado que da a la cámara (el visible). */
    val side: Side = Side.LEFT,
    val fps: Int = 30,
    val segments: Segments = Segments(),
    val nearVisibility: Float = 0.95f,
    val farVisibility: Float = 0.7f,
    val width: Int = 1000,
    val height: Int = 1000,
    /** Altura del suelo en la imagen (y hacia abajo). */
    val floorY: Float = 0.93f,
    /** +1: el antebrazo se dobla hacia delante al cerrar el codo; −1: hacia atrás (p. ej. press tumbado). */
    val elbowDirection: Int = 1,
    /** false: talón y punta del pie no se ven (la máquina o el encuadre los tapan). */
    val feetVisible: Boolean = true,
    /** Distancia de la nariz por delante de la oreja (en alturas de imagen); 0 = no se ve la nariz. */
    val nose: Float = 0f,
    /** true: la rodilla no se ve (sin ella no hay pista de hacia dónde mira la persona). */
    val kneeHidden: Boolean = false,
) {
    private val aspect = width.toFloat() / height

    private fun dir(thetaDeg: Float): Vec {
        val r = Math.toRadians(thetaDeg.toDouble())
        return Vec(sin(r).toFloat(), cos(r).toFloat())
    }

    private operator fun Vec.plus(o: Vec) = Vec(fwd + o.fwd, up + o.up)
    private operator fun Vec.times(k: Float) = Vec(fwd * k, up * k)

    /** Las articulaciones de un fotograma. Las claves son SHOULDER, ELBOW, WRIST, HIP, KNEE, ANKLE, HEEL, FOOT_INDEX y EAR. */
    fun joints(a: Angles): MutableMap<BodyPart, Vec> {
        val s = segments
        val ankle = Vec(0f, s.ankleHeight)
        val knee = ankle + dir(a.ankle) * s.shank
        val hipToKnee = a.ankle + a.knee
        val kneeToHip = hipToKnee + 180f
        val hip = knee + dir(kneeToHip) * s.thigh
        val hipToShoulder = a.torso ?: (hipToKnee - a.hip!!)
        val shoulder = hip + dir(hipToShoulder) * s.torso
        val arm = 180f - a.shoulder
        val elbow = shoulder + dir(arm) * s.upperArm
        val wrist = elbow + dir(arm + 180f + elbowDirection * a.elbow) * s.forearm
        val heel = Vec(-s.heelBack, 0f)
        val toe = Vec(-s.heelBack + s.foot, 0f)
        return mutableMapOf(
            BodyPart.SHOULDER to shoulder, BodyPart.ELBOW to elbow, BodyPart.WRIST to wrist,
            BodyPart.HIP to hip, BodyPart.KNEE to knee, BodyPart.ANKLE to ankle,
            BodyPart.HEEL to heel, BodyPart.FOOT_INDEX to toe,
            BodyPart.EAR to shoulder + dir(hipToShoulder) * s.ear,
        )
    }

    /**
     * Una serie de [count] repeticiones: [restMs] quieto al principio, [pauseMs] entre repeticiones y
     * [endRestMs] al final, todos en la pose `pose(0f)`. Cada repetición dura [repMs] más [turnHoldMs]
     * parado en el giro (`p = 0,5`); [pose] recibe la fase `p` de 0 a 1 (0 y 1 = posición inicial).
     */
    fun sequence(
        count: Int,
        repMs: Int,
        restMs: Int = 1500,
        pauseMs: Int = 400,
        endRestMs: Int = 600,
        turnHoldMs: Int = 0,
        pose: (Float) -> Angles,
    ): Sequence {
        val angles = ArrayList<Angles>()
        val info = ArrayList<FrameInfo>()
        fun rest(ms: Int) {
            repeat(ms * fps / 1000) {
                info.add(FrameInfo(angles.size, 0f, 0))
                angles.add(pose(0f))
            }
        }
        rest(restMs)
        for (k in 1..count) {
            val frames = (repMs + turnHoldMs) * fps / 1000
            val half = repMs / 2f
            for (j in 0 until frames) {
                val tau = j * 1000f / fps
                val p = when {
                    tau < half -> tau / repMs
                    tau < half + turnHoldMs -> 0.5f
                    else -> (tau - turnHoldMs) / repMs
                }
                info.add(FrameInfo(angles.size, p, k))
                angles.add(pose(p))
            }
            if (k < count) rest(pauseMs)
        }
        rest(endRestMs)
        return Sequence(angles, info)
    }

    /**
     * Convierte la secuencia en puntos. [tweak] puede cambiar las articulaciones de un fotograma
     * (en el plano del cuerpo) para provocar fallos; [hidden] marca puntos no vistos en un fotograma.
     */
    fun track(
        seq: Sequence,
        tweak: ((FrameInfo, MutableMap<BodyPart, Vec>) -> Unit)? = null,
        hidden: ((FrameInfo, BodyPart) -> Boolean)? = null,
    ): PoseTrack {
        val farSide = if (side == Side.LEFT) Side.RIGHT else Side.LEFT
        val frames = seq.angles.indices.map { i ->
            val info = seq.info[i]
            val j = joints(seq.angles[i])
            tweak?.invoke(info, j)
            val pts = Array(33) { Point(0f, 0f, 0f, 0f) }
            for ((part, v) in j) {
                val x = 0.5f + facing * v.fwd / aspect
                val y = floorY - v.up
                val hide = hidden?.invoke(info, part) == true ||
                    (!feetVisible && (part == BodyPart.HEEL || part == BodyPart.FOOT_INDEX)) ||
                    (kneeHidden && part == BodyPart.KNEE)
                pts[landmark(side, part).index] = Point(x, y, 0f, if (hide) 0f else nearVisibility)
                pts[landmark(farSide, part).index] = Point(x, y, 0f, if (hide) 0f else farVisibility)
            }
            if (nose != 0f) {
                val ear = j.getValue(BodyPart.EAR)
                pts[Landmark.NOSE.index] = Point(0.5f + facing * (ear.fwd + nose) / aspect, floorY - ear.up, 0f, nearVisibility)
            }
            PoseFrame(Math.round(i * 1000.0 / fps), listOf(pts))
        }
        return PoseTrack(width, height, frames)
    }

    private fun landmark(s: Side, part: BodyPart): Landmark =
        Landmark.valueOf("${s.name}_${part.name}")
}

/** Curva suave 0 → 1 → 0 con un ciclo completo para la fase [p]: 0 en p = 0 y 1, 1 en p = 0,5. */
fun bell(p: Float): Float = (0.5 - 0.5 * cos(2 * PI * p)).toFloat()

/** Interpolación lineal. */
fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Los resultados de las reglas de un analizador sobre una pista, sin agrupar ni puntuar. */
fun findingsOf(analyzer: ExerciseAnalyzer, track: PoseTrack): List<Finding> {
    val person = selectPerson(track)
    val body = Body(person)
    val unit = body.unit(analyzer.amplitudeUnit)
    val signal = List(person.points.size) { analyzer.repSignal(body, it) }
    val reps = detectReps(signal, person.timesMs, analyzer.repShape, analyzer.minAmplitude * unit)
    return analyzer.evaluate(body, reps)
}

fun List<Finding>.faultCodes(): Set<String> = filter { it.verdict == Verdict.FAULT }.map { it.code }.toSet()

fun List<Finding>.goodCodes(): Set<String> = filter { it.verdict == Verdict.GOOD }.map { it.code }.toSet()
