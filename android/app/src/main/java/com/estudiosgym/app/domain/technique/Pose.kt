package com.estudiosgym.app.domain.technique

/** Puntos del modelo de postura de MediaPipe (33 puntos) que usan las reglas. */
enum class Landmark(val index: Int) {
    NOSE(0),
    LEFT_EAR(7), RIGHT_EAR(8),
    LEFT_SHOULDER(11), RIGHT_SHOULDER(12),
    LEFT_ELBOW(13), RIGHT_ELBOW(14),
    LEFT_WRIST(15), RIGHT_WRIST(16),
    LEFT_HIP(23), RIGHT_HIP(24),
    LEFT_KNEE(25), RIGHT_KNEE(26),
    LEFT_ANKLE(27), RIGHT_ANKLE(28),
    LEFT_HEEL(29), RIGHT_HEEL(30),
    LEFT_FOOT_INDEX(31), RIGHT_FOOT_INDEX(32),
}

/** Visibilidad mínima para fiarse de un punto. */
const val RELIABLE_VISIBILITY = 0.6f

/**
 * Un punto normalizado a la imagen ya girada: x hacia la derecha, y hacia abajo, ambos en [0, 1].
 * La z no se usa para juzgar.
 */
data class Point(val x: Float, val y: Float, val z: Float, val visibility: Float)

val Point.reliable: Boolean get() = visibility >= RELIABLE_VISIBILITY

/** Un fotograma: una postura de 33 puntos por persona detectada (lista vacía si no hay nadie). */
class PoseFrame(val timeMs: Long, val people: List<Array<Point>>)

/** Todos los fotogramas analizados de un vídeo, con el tamaño de la imagen ya girada. */
class PoseTrack(val width: Int, val height: Int, val frames: List<PoseFrame>)

/** Los puntos de una sola persona; `null` en un fotograma = no detectada ahí. */
class PersonTrack(
    val width: Int,
    val height: Int,
    val timesMs: LongArray,
    val points: List<Array<Point>?>,
)
