package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val SWING = "CURL_SWING"
private const val ELBOWS_FORWARD = "CURL_ELBOWS_FORWARD"
private const val SHORT = "CURL_SHORT"
private const val FAST_LOWER = "CURL_FAST_LOWER"
private const val CLEAN = "CURL_CLEAN"

/** Todos los códigos que puede emitir el analizador del curl con barra. */
val CURL_CODES: Set<String> = setOf(SWING, ELBOWS_FORWARD, SHORT, FAST_LOWER, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
private const val SWING_DEGREES = 12f
private const val ELBOWS_FORWARD_UPPER_ARMS = 0.35f  // codo por delante del hombro, arriba
private const val TOP_ELBOW_DEGREES = 75f            // arriba el codo tiene que cerrarse a esto o menos
private const val BOTTOM_ELBOW_DEGREES = 150f        // abajo el codo tiene que abrirse a esto o más
private const val FAST_LOWER_MS = 400L
private const val TOP_BAND_UPPER_ARMS = 0.03f        // tramo «parado» arriba: a menos de esto del máximo

/**
 * Curl con barra, de pie y visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * El agarre y una inclinación constante del torso son variantes y no se puntúan; sí el balanceo.
 */
object BarbellCurlAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("curl-barra")
    override val repShape = RepShape.UP_DOWN
    override val minAmplitude = 0.6f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.HIP)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val elbowAngle = body.smoothedSeries { body.elbowAngle(it) }
        val lean = body.smoothedSeries { body.torsoLean(it) }
        // Codo menos hombro hacia delante: positivo = el codo va por delante del hombro.
        val elbowAhead = body.smoothedSeries {
            val e = body.forward(it, BodyPart.ELBOW)
            val s = body.forward(it, BodyPart.SHOULDER)
            if (e != null && s != null) e - s else null
        }

        val out = ArrayList<Finding>()
        var bestClean: Finding? = null

        for ((repIdx, rep) in reps.withIndex()) {
            var seen = true
            var faulted = false
            fun fault(code: String, severity: Int, frame: Int, magnitude: Float) {
                out.add(Finding(code, Verdict.FAULT, severity, rep.number, frame, magnitude))
                faulted = true
            }
            val turnWindow = body.window(rep.turnIndex)

            // Balanceo: el torso varía más de 12° dentro de la repetición (con 300 ms de margen por lado).
            val spread = lean.spreadOver(body.paddedRange(reps, repIdx))
            if (spread == null) {
                seen = false
            } else if (spread.first > SWING_DEGREES) {
                fault(SWING, 2, spread.second, spread.first - SWING_DEGREES)
            }

            // Codos adelantados: arriba el codo queda por delante del hombro.
            val ahead = elbowAhead.medianOver(turnWindow)
            if (ahead == null) {
                seen = false
            } else if (ahead / upperArm > ELBOWS_FORWARD_UPPER_ARMS) {
                fault(ELBOWS_FORWARD, 1, rep.turnIndex, ahead / upperArm - ELBOWS_FORWARD_UPPER_ARMS)
            }

            // Recorrido corto: arriba el codo no se cierra (más de 75°) o abajo no se abre (menos de 150°).
            val topElbow = elbowAngle.minOver(turnWindow)
            val bottomElbow = elbowAngle.maxOver(body.endWindow(reps, repIdx))
            if (topElbow == null || bottomElbow == null) seen = false
            val topShort = if (topElbow != null && topElbow > TOP_ELBOW_DEGREES) topElbow - TOP_ELBOW_DEGREES else 0f
            val bottomShort = if (bottomElbow != null && bottomElbow < BOTTOM_ELBOW_DEGREES) BOTTOM_ELBOW_DEGREES - bottomElbow else 0f
            if (topShort > 0f || bottomShort > 0f) {
                fault(SHORT, 1, if (topShort >= bottomShort) rep.turnIndex else rep.endIndex, maxOf(topShort, bottomShort))
            }

            // Bajada demasiado rápida: se cuenta desde que la barra sale de arriba hasta el final.
            val wi = wristUp.nearestIndex(rep.turnIndex, turnWindow)
            if (wi == null) {
                seen = false
            } else {
                val band = wristUp.bandAround(wi, TOP_BAND_UPPER_ARMS * upperArm)!!
                val lowerMs = body.timesMs[rep.endIndex] - body.timesMs[band.last]
                if (lowerMs < FAST_LOWER_MS) {
                    fault(FAST_LOWER, 1, band.last, (FAST_LOWER_MS - lowerMs) / 1000f)
                }
            }

            // Repetición limpia: sin fallos y todo visto; gana la de mayor recorrido.
            if (!faulted && seen) {
                val bottom = wristUp.medianOver(body.topFrames(rep))
                val peak = wristUp.getOrNull(rep.turnIndex)
                if (bottom != null && peak != null) {
                    val travel = (peak - bottom) / upperArm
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
