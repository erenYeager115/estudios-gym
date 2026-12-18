package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val SWING = "LP_SWING"
private const val EXCESS_LEAN = "LP_EXCESS_LEAN"
private const val SHORT = "LP_SHORT"
private const val BEHIND_NECK = "LP_BEHIND_NECK"
private const val FAST_RETURN = "LP_FAST_RETURN"
private const val CLEAN = "LP_CLEAN"

/** Todos los códigos que puede emitir el analizador del jalón al pecho. */
val LAT_PULLDOWN_CODES: Set<String> = setOf(SWING, EXCESS_LEAN, SHORT, BEHIND_NECK, FAST_RETURN, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
// 15° → 25° en RULES_VERSION 2: en un vídeo de demostración limpio, 4 de 5 repeticiones superaban 15° (hasta 19°).
private const val SWING_DEGREES = 25f
private const val EXCESS_LEAN_DEGREES = 40f        // torsoLean hacia atrás (negativo) más allá de esto
private const val BEHIND_NECK_TORSOS = 0.10f       // muñeca por detrás de la oreja
private const val FAST_RETURN_MS = 350L
private const val BOTTOM_BAND_UPPER_ARMS = 0.03f   // tramo «parado» abajo: a menos de esto del mínimo

/**
 * Jalón al pecho, sentado y visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * Una inclinación hacia atrás constante y moderada es una variante y no se puntúa; solo el balanceo
 * dentro de la repetición y una inclinación muy grande. «Barra por encima de la oreja» y «por detrás
 * de la oreja» se miden con la muñeca respecto a la oreja del lado visible.
 */
object LatPulldownAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("jalon-pecho")
    override val repShape = RepShape.DOWN_UP
    override val minAmplitude = 0.6f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(BodyPart.SHOULDER, BodyPart.HIP, BodyPart.EAR)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()
        val torso = body.torso

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val earUp = body.smoothedSeries { body.up(it, BodyPart.EAR) }
        val wristAboveEar = wristUp.minusSeries(earUp)
        // Muñeca menos oreja hacia delante: negativo = la barra queda por detrás de la oreja.
        val wristAheadOfEar = body.smoothedSeries {
            val w = body.forward(it, BodyPart.WRIST)
            val e = body.forward(it, BodyPart.EAR)
            if (w != null && e != null) w - e else null
        }
        val lean = body.smoothedSeries { body.torsoLean(it) }

        val out = ArrayList<Finding>()
        var bestClean: Finding? = null

        for ((repIdx, rep) in reps.withIndex()) {
            var seen = true
            var faulted = false
            fun fault(code: String, severity: Int, frame: Int, magnitude: Float) {
                out.add(Finding(code, Verdict.FAULT, severity, rep.number, frame, magnitude))
                faulted = true
            }
            val range = rep.startIndex..rep.endIndex
            val turnWindow = body.window(rep.turnIndex)

            // Balanceo: el torso varía más de 25° dentro de la repetición (con 300 ms de margen por lado).
            val spread = lean.spreadOver(body.paddedRange(reps, repIdx))
            if (spread == null) {
                seen = false
            } else if (spread.first > SWING_DEGREES) {
                fault(SWING, 2, spread.second, spread.first - SWING_DEGREES)
            }

            // Inclinación excesiva hacia atrás (torsoLean negativo = hombro por detrás de la cadera).
            if (lean.coverage(range) < MIN_COVERAGE) {
                seen = false
            } else {
                var worstIdx = -1
                var worst = 0f
                for (i in range) {
                    val v = lean[i] ?: continue
                    if (worstIdx < 0 || v < worst) { worstIdx = i; worst = v }
                }
                if (worstIdx >= 0 && -worst > EXCESS_LEAN_DEGREES) {
                    fault(EXCESS_LEAN, 1, worstIdx, -worst - EXCESS_LEAN_DEGREES)
                }
            }

            // Recorrido corto: en el fondo la muñeca no baja de la altura de la oreja (se toma el fotograma más bajo).
            val lowestAboveEar = wristAboveEar.minOver(turnWindow)
            if (lowestAboveEar == null) {
                seen = false
            } else if (lowestAboveEar > 0f) {
                fault(SHORT, 1, rep.turnIndex, lowestAboveEar / upperArm)
            }

            // Barra por detrás de la nuca: en el fondo la muñeca queda detrás de la oreja.
            val ahead = wristAheadOfEar.medianOver(turnWindow)
            if (ahead == null || torso <= 0f) {
                seen = false
            } else if (-ahead / torso > BEHIND_NECK_TORSOS) {
                fault(BEHIND_NECK, 2, rep.turnIndex, -ahead / torso - BEHIND_NECK_TORSOS)
            }

            // Vuelta arriba demasiado rápida: se cuenta desde que la barra sale del fondo hasta el final.
            val wi = wristUp.nearestIndex(rep.turnIndex, turnWindow)
            if (wi == null) {
                seen = false
            } else {
                val band = wristUp.bandAround(wi, BOTTOM_BAND_UPPER_ARMS * upperArm)!!
                val returnMs = body.timesMs[rep.endIndex] - body.timesMs[band.last]
                if (returnMs < FAST_RETURN_MS) {
                    fault(FAST_RETURN, 1, band.last, (FAST_RETURN_MS - returnMs) / 1000f)
                }
            }

            // Repetición limpia: sin fallos y todo visto; gana la de mayor recorrido.
            if (!faulted && seen) {
                val top = wristUp.medianOver(body.topFrames(rep))
                val bottom = wristUp.getOrNull(rep.turnIndex)
                if (top != null && bottom != null) {
                    val travel = (top - bottom) / upperArm
                    if (bestClean == null || travel > bestClean.magnitude) {
                        bestClean = Finding(CLEAN, Verdict.GOOD, 0, rep.number, rep.turnIndex, travel)
                    }
                }
            }
        }
        bestClean?.let { out.add(it) }
        return out
    }
}
