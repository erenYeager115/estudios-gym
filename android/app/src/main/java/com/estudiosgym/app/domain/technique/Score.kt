package com.estudiosgym.app.domain.technique

import kotlin.math.max

/** Nota de 1 a 10; [reliable] = false si la vista no es lateral o se vio poco del cuerpo. */
data class Score(val value: Int, val reliable: Boolean)

private const val MAX_UNSEEN_FOR_RELIABLE = 0.25f

/**
 * Nota de la técnica: por cada código de fallo distinto,
 * `peso(severidad) × (0,5 + 0,5 × repeticionesAfectadas / repCount)` con peso 1, 2 y 3;
 * `value = clamp(round(10 − Σ), 1, 10)`. Los aciertos no suman.
 * La severidad es la del marcador de cada fallo; las repeticiones afectadas se cuentan en [findings].
 */
fun score(
    markers: List<Marker>,
    findings: List<Finding>,
    repCount: Int,
    unseenFraction: Float,
    view: CameraView,
): Score {
    var penalty = 0.0
    if (repCount > 0) {
        for (m in markers.filter { it.verdict == Verdict.FAULT }) {
            val affected = findings
                .filter { it.verdict == Verdict.FAULT && it.code == m.code }
                .map { it.rep }.distinct().size
            val share = (affected.toDouble() / repCount).coerceIn(0.0, 1.0)
            penalty += m.severity.coerceIn(1, 3) * (0.5 + 0.5 * share)
        }
    }
    val value = Math.round(10.0 - penalty).toInt().coerceIn(1, 10)
    return Score(value, unseenFraction <= MAX_UNSEEN_FOR_RELIABLE && view == CameraView.SIDE)
}
