package com.estudiosgym.app.domain.technique

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Distancia máxima (en unidades de imagen, alto = 1) que puede moverse el centro de la cadera entre fotogramas. */
private const val MAX_JUMP = 0.15f

/** Tiempo sin ver a la persona elegida tras el cual se retoma a la de mayor caja. */
private const val LOST_AFTER_MS = 1000L

/** Visibilidad mínima de un punto para contarlo en la caja de la persona. */
private const val BOX_VISIBILITY = 0.3f

/**
 * Elige una persona entre las detectadas y la sigue durante todo el vídeo.
 *
 * Al empezar (y al perderla más de un segundo) se toma la de mayor caja; después, en cada
 * fotograma, la que tenga el centro de la cadera más cerca del anterior, siempre que esté a
 * menos de 0,15 de la imagen. Si no hay ninguna tan cerca, ese fotograma queda sin persona
 * (`null`) y no se salta a otra, para no confundir a alguien del fondo con quien entrena.
 */
fun selectPerson(track: PoseTrack): PersonTrack {
    val aspect = if (track.height > 0 && track.width > 0) track.width.toFloat() / track.height else 1f
    val n = track.frames.size
    val times = LongArray(n) { track.frames[it].timeMs }
    val chosen = ArrayList<Array<Point>?>(n)
    var lastX = 0f
    var lastY = 0f
    var following = false
    var lastMatchMs = 0L

    for (frame in track.frames) {
        if (frame.people.isEmpty()) { chosen.add(null); continue }
        if (following && frame.timeMs - lastMatchMs > LOST_AFTER_MS) following = false

        val pick: Array<Point>? = if (!following) {
            frame.people.maxByOrNull { boxArea(it, aspect) }
        } else {
            frame.people
                .map { it to hipDistance(it, lastX, lastY, aspect) }
                .filter { it.second <= MAX_JUMP }
                .minByOrNull { it.second }
                ?.first
        }
        if (pick != null) {
            val (x, y) = hipCenter(pick)
            lastX = x; lastY = y
            following = true
            lastMatchMs = frame.timeMs
        }
        chosen.add(pick)
    }
    return PersonTrack(track.width, track.height, times, chosen)
}

private fun hipCenter(p: Array<Point>): Pair<Float, Float> {
    val l = p[Landmark.LEFT_HIP.index]
    val r = p[Landmark.RIGHT_HIP.index]
    return (l.x + r.x) / 2f to (l.y + r.y) / 2f
}

private fun hipDistance(p: Array<Point>, x: Float, y: Float, aspect: Float): Float {
    val (hx, hy) = hipCenter(p)
    return hypot((hx - x) * aspect, hy - y)
}

/** Área de la caja que rodea a los puntos visibles (o a todos si ninguno lo es). */
private fun boxArea(p: Array<Point>, aspect: Float): Float {
    val pts = p.filter { it.visibility >= BOX_VISIBILITY }.ifEmpty { p.toList() }
    var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (q in pts) {
        minX = min(minX, q.x); maxX = max(maxX, q.x)
        minY = min(minY, q.y); maxY = max(maxY, q.y)
    }
    return (maxX - minX) * aspect * (maxY - minY)
}
