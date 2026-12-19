package com.estudiosgym.app.domain.technique

import kotlin.math.abs
import kotlin.math.hypot

/** Salto del centro del hombro, en torsos, a partir del cual hay un corte (entre dos fotogramas seguidos). */
const val CUT_SHOULDER_JUMP_TORSOS = 0.5f

/** Cambio del largo del torso, en fracción del anterior, a partir del cual hay un corte. */
const val CUT_TORSO_CHANGE = 0.35f

/** Fotogramas siguientes en los que la persona debe seguir en el sitio nuevo para dar el salto por corte. */
const val CUT_PERSIST_FRAMES = 3

/** Con un solo corte confirmado el vídeo se considera editado (calibrado con los vídeos de prueba: 0 cortes en los 8 continuos; curl-1 7, rack-1 20 y pulldown-2 2, que son montajes). */
const val CUTS_TO_REJECT = 1

/**
 * Huecos de más de esto sin ver a la persona no se comparan: es salir y entrar del plano, no un corte.
 * Debe superar el segundo tras el que [selectPerson] retoma a otra persona: ante un corte grande esa
 * selección deja un hueco de ~1 s justo antes de la toma nueva.
 */
private const val MAX_GAP_MS = 1500L

private class Anchor(val x: Float, val y: Float, val torso: Float, val timeMs: Long)

/**
 * Cuenta los cortes o cambios de plano de un vídeo a partir de la persona elegida.
 *
 * Se sigue un solo lado (el que más veces tiene hombro y cadera fiables), con el hombro como
 * posición y la distancia hombro-cadera como torso. Un salto entre dos fotogramas con persona es
 * un corte si el hombro se mueve más de [CUT_SHOULDER_JUMP_TORSOS] torsos o el torso cambia más
 * de un [CUT_TORSO_CHANGE] respecto al anterior, y la persona sigue lejos del sitio de antes en los
 * [CUT_PERSIST_FRAMES] fotogramas siguientes, tras haber estado estable en los anteriores (un fallo de
 * uno o dos fotogramas no cuenta, ni su vuelta). Solo se usan
 * puntos fiables. Un salto al final del vídeo sin fotogramas suficientes detrás no se confirma.
 */
fun countCuts(track: PersonTrack): Int {
    val aspect = if (track.height > 0 && track.width > 0) track.width.toFloat() / track.height else 1f

    fun anchor(i: Int, shoulder: Landmark, hip: Landmark): Anchor? {
        val p = track.points[i] ?: return null
        val s = p[shoulder.index]
        val h = p[hip.index]
        if (!s.reliable || !h.reliable) return null
        val torso = hypot((s.x - h.x) * aspect, s.y - h.y)
        if (torso < 1e-4f) return null
        return Anchor(s.x * aspect, s.y, torso, track.timesMs[i])
    }

    val left = track.points.indices.count { anchor(it, Landmark.LEFT_SHOULDER, Landmark.LEFT_HIP) != null }
    val right = track.points.indices.count { anchor(it, Landmark.RIGHT_SHOULDER, Landmark.RIGHT_HIP) != null }
    val (shoulder, hip) = if (left >= right) Landmark.LEFT_SHOULDER to Landmark.LEFT_HIP
    else Landmark.RIGHT_SHOULDER to Landmark.RIGHT_HIP

    val anchors = track.points.indices.mapNotNull { anchor(it, shoulder, hip) }

    fun far(from: Anchor, to: Anchor): Boolean =
        hypot(to.x - from.x, to.y - from.y) / from.torso > CUT_SHOULDER_JUMP_TORSOS ||
            abs(to.torso - from.torso) / from.torso > CUT_TORSO_CHANGE

    var cuts = 0
    for (k in 1 until anchors.size) {
        val prev = anchors[k - 1]
        val cur = anchors[k]
        if (cur.timeMs - prev.timeMs > MAX_GAP_MS || !far(prev, cur)) continue
        if (k + CUT_PERSIST_FRAMES >= anchors.size || k - 1 - CUT_PERSIST_FRAMES < 0) continue
        if ((1..CUT_PERSIST_FRAMES).any { far(prev, anchors[k - 1 - it]) }) continue
        if ((1..CUT_PERSIST_FRAMES).all { far(prev, anchors[k + it]) }) cuts++
    }
    return cuts
}
