package com.estudiosgym.app.domain.technique

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot

enum class Side { LEFT, RIGHT }

enum class CameraView { SIDE, OBLIQUE, FRONTAL }

/** Partes del cuerpo del lado elegido. */
enum class BodyPart { SHOULDER, ELBOW, WRIST, HIP, KNEE, ANKLE, HEEL, FOOT_INDEX, EAR }

/** Unidades del cuerpo en las que las reglas expresan distancias. */
enum class BodyUnit { THIGH, UPPER_ARM, TORSO }

private const val SIDE_VIEW_MAX = 0.25f
private const val OBLIQUE_VIEW_MAX = 0.7f   // 0,5 → 0,7 (v3): tres cuartos medidos 0,45–0,64; de frente real 0,76 y 0,99

// De espaldas (v6): la visibilidad de MediaPipe no distingue (≈1 en cara y hombros en todos los vídeos de prueba),
// pero la profundidad sí: de espaldas la nariz queda más lejos de la cámara que las orejas y el hombro izquierdo
// de la persona cae a la izquierda de la imagen. Medido: 80 % de fotogramas en el vídeo de espaldas (con 0,2: 76 %),
// 0 % en los otros diez con 0,2 (máximo 18 % con 0,15).
private const val BACK_NOSE_DEPTH_MIN = 0.2f   // nariz − media de orejas en z, al menos esto (z a escala de la imagen)
private const val BACK_FRACTION_MIN = 0.5f     // fracción de fotogramas con ambas pistas para dar la vista por de espaldas

private const val MIN_CUE_FRACTION = 0.2f      // fracción mínima de fotogramas con datos para fiarse de una señal de sentido
private const val NOSE_AHEAD_MIN_TORSOS = 0.06f // nariz por delante de la oreja al menos esto (en torsos) para decidir
private const val KNEE_AHEAD_MIN_THIGHS = 0.2f  // rodilla por delante de la cadera al menos esto (en muslos) para contar
private const val KNEE_AGREEMENT = 0.8f         // fracción de esos fotogramas que deben coincidir en el sentido

/** Mediana de una lista; 0 si está vacía. */
private fun median(values: List<Float>): Float {
    if (values.isEmpty()) return 0f
    val s = values.sorted()
    val mid = s.size / 2
    return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2f
}

/**
 * Ángulo en grados en el vértice [b] entre los segmentos b→a y b→c; 180 = recto.
 * Las x se corrigen por la proporción de la imagen. `null` si un segmento mide cero.
 */
fun angleAt(a: Point, b: Point, c: Point, aspect: Float = 1f): Float? {
    val ax = (a.x - b.x) * aspect
    val ay = a.y - b.y
    val cx = (c.x - b.x) * aspect
    val cy = c.y - b.y
    val la = hypot(ax, ay)
    val lc = hypot(cx, cy)
    if (la < 1e-6f || lc < 1e-6f) return null
    val cos = ((ax * cx + ay * cy) / (la * lc)).coerceIn(-1f, 1f)
    return Math.toDegrees(acos(cos).toDouble()).toFloat()
}

/**
 * Media móvil centrada: cada valor se sustituye por la media de los valores presentes
 * cuyo instante dista como mucho `windowMs / 2` del suyo. Los huecos (`null`) se mantienen.
 */
fun smooth(values: List<Float?>, timesMs: LongArray, windowMs: Long = 150): List<Float?> {
    val half = windowMs / 2
    val out = ArrayList<Float?>(values.size)
    var lo = 0
    var hi = 0
    for (i in values.indices) {
        if (values[i] == null) { out.add(null); continue }
        val t = timesMs[i]
        while (lo < i && timesMs[lo] < t - half) lo++
        if (hi < i) hi = i
        while (hi + 1 < values.size && timesMs[hi + 1] <= t + half) hi++
        var sum = 0f
        var n = 0
        for (j in lo..hi) values[j]?.let { sum += it; n++ }
        out.add(sum / n)
    }
    return out
}

/**
 * La persona de un vídeo vista como un cuerpo: lado visible, sentido, escala, ángulo de cámara
 * y medidas por fotograma. Todas las medidas por fotograma dan `null` si algún punto que usan
 * no es fiable.
 */
class Body(private val track: PersonTrack) {
    private val aspect: Float =
        if (track.height > 0 && track.width > 0) track.width.toFloat() / track.height else 1f

    /** Instante (ms) de cada fotograma de la persona; las reglas lo usan para ventanas de tiempo. */
    val timesMs: LongArray get() = track.timesMs

    /** Número de fotogramas de la persona (con o sin puntos). */
    val size: Int get() = track.points.size

    val side: Side = chooseSide()

    private fun landmark(part: BodyPart): Landmark = landmarkOf(side, part)

    val thigh: Float = medianLength(BodyPart.HIP, BodyPart.KNEE)
    val torso: Float = medianLength(BodyPart.SHOULDER, BodyPart.HIP)
    val upperArm: Float = medianLength(BodyPart.SHOULDER, BodyPart.ELBOW)
    val foot: Float = medianLength(BodyPart.HEEL, BodyPart.FOOT_INDEX)

    val view: CameraView = chooseView()

    /**
     * +1 si la persona mira a la derecha de la imagen, −1 si mira a la izquierda, 0 si no se sabe.
     * Se deduce de los pies; si no son fiables, de la nariz respecto a las orejas (solo en vista lateral)
     * y de la rodilla respecto a la cadera. Con 0, [forward] y [torsoLean] dan `null` (no visto).
     */
    val facing: Int = chooseFacing()

    /** El punto de [part] en el fotograma [i], o `null` si no está o no es fiable. */
    fun point(i: Int, part: BodyPart): Point? = reliablePoint(i, landmark(part))

    /** Inclinación del torso en grados: 0 erguido, 90 horizontal; `+` si el hombro va por delante de la cadera. */
    fun torsoLean(i: Int): Float? {
        if (facing == 0) return null
        val s = point(i, BodyPart.SHOULDER) ?: return null
        val h = point(i, BodyPart.HIP) ?: return null
        val ahead = (s.x - h.x) * aspect * facing
        val upward = h.y - s.y
        if (hypot(ahead, upward) < 1e-6f) return null
        return Math.toDegrees(atan2(ahead, upward).toDouble()).toFloat()
    }

    /** Ángulo de la rodilla: cadera-rodilla-tobillo. */
    fun kneeAngle(i: Int): Float? = angle(i, BodyPart.HIP, BodyPart.KNEE, BodyPart.ANKLE)

    /** Ángulo de la cadera: hombro-cadera-rodilla. */
    fun hipAngle(i: Int): Float? = angle(i, BodyPart.SHOULDER, BodyPart.HIP, BodyPart.KNEE)

    /** Ángulo del codo: hombro-codo-muñeca; `null` si algún punto no es fiable. */
    fun elbowAngle(i: Int): Float? = angle(i, BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.WRIST)

    /** Posición horizontal en unidades de imagen (alto = 1) multiplicada por [facing]: positivo = hacia delante. */
    fun forward(i: Int, part: BodyPart): Float? =
        if (facing == 0) null else point(i, part)?.let { it.x * aspect * facing }

    /** Altura en unidades de imagen: −y, así que más arriba = mayor. */
    fun up(i: Int, part: BodyPart): Float? = point(i, part)?.let { -it.y }

    private fun reliablePoint(i: Int, l: Landmark): Point? {
        val p = track.points.getOrNull(i)?.get(l.index) ?: return null
        return if (p.reliable) p else null
    }

    private fun angle(i: Int, a: BodyPart, b: BodyPart, c: BodyPart): Float? {
        val pa = point(i, a) ?: return null
        val pb = point(i, b) ?: return null
        val pc = point(i, c) ?: return null
        return angleAt(pa, pb, pc, aspect)
    }

    private fun chooseSide(): Side {
        val parts = listOf(
            BodyPart.SHOULDER, BodyPart.HIP, BodyPart.KNEE,
            BodyPart.ANKLE, BodyPart.ELBOW, BodyPart.WRIST,
        )
        fun mean(s: Side): Float {
            var sum = 0f
            var n = 0
            for (frame in track.points) {
                if (frame == null) continue
                for (part in parts) { sum += frame[landmarkOf(s, part).index].visibility; n++ }
            }
            return if (n == 0) 0f else sum / n
        }
        return if (mean(Side.LEFT) >= mean(Side.RIGHT)) Side.LEFT else Side.RIGHT
    }

    private fun chooseFacing(): Int {
        val n = track.points.size
        if (n == 0) return 0

        // 1. Talón → punta del pie, si hay pies fiables en al menos el 20 % de los fotogramas.
        val feet = ArrayList<Float>()
        for (i in track.points.indices) {
            val heel = reliablePoint(i, landmark(BodyPart.HEEL)) ?: continue
            val toe = reliablePoint(i, landmark(BodyPart.FOOT_INDEX)) ?: continue
            feet.add(toe.x - heel.x)
        }
        if (feet.size >= MIN_CUE_FRACTION * n) signOf(median(feet))?.let { return it }

        // 2. Nariz por delante de las orejas: solo de lado, porque en tres cuartos contradice a los pies.
        if (view == CameraView.SIDE && torso > 0f) {
            val noses = ArrayList<Float>()
            for (i in track.points.indices) {
                val nose = reliablePoint(i, Landmark.NOSE) ?: continue
                val ears = listOfNotNull(
                    reliablePoint(i, Landmark.LEFT_EAR), reliablePoint(i, Landmark.RIGHT_EAR),
                )
                if (ears.isEmpty()) continue
                noses.add((nose.x - ears.map { it.x }.average().toFloat()) * aspect)
            }
            if (noses.size >= MIN_CUE_FRACTION * n) {
                val m = median(noses)
                if (abs(m) >= NOSE_AHEAD_MIN_TORSOS * torso) return if (m > 0f) 1 else -1
            }
        }

        // 3. Rodilla por delante de la cadera en los fotogramas con el muslo inclinado (sentado o flexionado).
        if (thigh > 0f) {
            val knees = ArrayList<Float>()
            for (i in track.points.indices) {
                val hip = point(i, BodyPart.HIP) ?: continue
                val knee = point(i, BodyPart.KNEE) ?: continue
                val d = (knee.x - hip.x) * aspect
                if (abs(d) >= KNEE_AHEAD_MIN_THIGHS * thigh) knees.add(d)
            }
            if (knees.size >= MIN_CUE_FRACTION * n) {
                val positive = knees.count { it > 0f }
                val share = maxOf(positive, knees.size - positive).toFloat() / knees.size
                if (share >= KNEE_AGREEMENT) return if (positive * 2 > knees.size) 1 else -1
            }
        }
        return 0
    }

    private fun signOf(v: Float): Int? = if (v < 0f) -1 else if (v > 0f) 1 else null

    private fun medianLength(a: BodyPart, b: BodyPart): Float {
        val lengths = ArrayList<Float>()
        for (i in track.points.indices) {
            val pa = point(i, a) ?: continue
            val pb = point(i, b) ?: continue
            lengths.add(hypot((pa.x - pb.x) * aspect, pa.y - pb.y))
        }
        return median(lengths)
    }

    /**
     * `true` si en más de la mitad de los fotogramas con hombros, nariz y orejas fiables la nariz está
     * claramente más lejos de la cámara que las orejas y el hombro izquierdo cae a la izquierda del derecho.
     */
    private fun seenFromBehind(): Boolean {
        var usable = 0
        var behind = 0
        for (i in track.points.indices) {
            val l = reliablePoint(i, Landmark.LEFT_SHOULDER) ?: continue
            val r = reliablePoint(i, Landmark.RIGHT_SHOULDER) ?: continue
            val nose = reliablePoint(i, Landmark.NOSE) ?: continue
            val le = reliablePoint(i, Landmark.LEFT_EAR) ?: continue
            val re = reliablePoint(i, Landmark.RIGHT_EAR) ?: continue
            usable++
            if (l.x < r.x && nose.z - (le.z + re.z) / 2f > BACK_NOSE_DEPTH_MIN) behind++
        }
        return usable > 0 && behind.toFloat() / usable > BACK_FRACTION_MIN
    }

    private fun chooseView(): CameraView {
        if (torso <= 0f) return CameraView.SIDE
        val ratios = ArrayList<Float>()
        for (i in track.points.indices) {
            val l = reliablePoint(i, Landmark.LEFT_SHOULDER) ?: continue
            val r = reliablePoint(i, Landmark.RIGHT_SHOULDER) ?: continue
            ratios.add(abs(l.x - r.x) * aspect / torso)
        }
        if (ratios.isEmpty()) return CameraView.SIDE
        val m = median(ratios)
        // De espaldas y en diagonal la proporción de hombros no basta: se rechaza igual que de frente.
        if (m >= SIDE_VIEW_MAX && seenFromBehind()) return CameraView.FRONTAL
        return when {
            m < SIDE_VIEW_MAX -> CameraView.SIDE
            m < OBLIQUE_VIEW_MAX -> CameraView.OBLIQUE
            else -> CameraView.FRONTAL
        }
    }
}

/** Longitud del cuerpo en la unidad [u], para expresar umbrales en proporciones del cuerpo. */
fun Body.unit(u: BodyUnit): Float = when (u) {
    BodyUnit.THIGH -> thigh
    BodyUnit.UPPER_ARM -> upperArm
    BodyUnit.TORSO -> torso
}

private fun landmarkOf(side: Side, part: BodyPart): Landmark {
    val left = side == Side.LEFT
    return when (part) {
        BodyPart.SHOULDER -> if (left) Landmark.LEFT_SHOULDER else Landmark.RIGHT_SHOULDER
        BodyPart.ELBOW -> if (left) Landmark.LEFT_ELBOW else Landmark.RIGHT_ELBOW
        BodyPart.WRIST -> if (left) Landmark.LEFT_WRIST else Landmark.RIGHT_WRIST
        BodyPart.HIP -> if (left) Landmark.LEFT_HIP else Landmark.RIGHT_HIP
        BodyPart.KNEE -> if (left) Landmark.LEFT_KNEE else Landmark.RIGHT_KNEE
        BodyPart.ANKLE -> if (left) Landmark.LEFT_ANKLE else Landmark.RIGHT_ANKLE
        BodyPart.HEEL -> if (left) Landmark.LEFT_HEEL else Landmark.RIGHT_HEEL
        BodyPart.FOOT_INDEX -> if (left) Landmark.LEFT_FOOT_INDEX else Landmark.RIGHT_FOOT_INDEX
        BodyPart.EAR -> if (left) Landmark.LEFT_EAR else Landmark.RIGHT_EAR
    }
}
