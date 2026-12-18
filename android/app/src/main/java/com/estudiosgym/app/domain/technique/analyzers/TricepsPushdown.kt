package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict
import kotlin.math.hypot

private const val ELBOW_DRIFT = "TP_ELBOW_DRIFT"
private const val SHORT = "TP_SHORT"
private const val SWING = "TP_SWING"
private const val CLEAN = "TP_CLEAN"

/** Todos los códigos que puede emitir el analizador de la extensión de tríceps en polea. */
val TRICEPS_PUSHDOWN_CODES: Set<String> = setOf(ELBOW_DRIFT, SHORT, SWING, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
private const val ELBOW_DRIFT_UPPER_ARMS = 0.25f   // desplazamiento del codo respecto al hombro
private const val SHORT_ELBOW_DEGREES = 150f
private const val SWING_DEGREES = 12f

/**
 * Extensión de tríceps en polea (cuerda o barra comparten reglas), de pie y visto de lado. La señal es
 * la altura de la muñeca.
 *
 * El agarre (cuerda o barra) y una inclinación constante del torso son variantes y no se puntúan.
 */
object TricepsPushdownAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("extension-polea-cuerda", "extension-polea-barra")
    override val repShape = RepShape.DOWN_UP
    override val minAmplitude = 0.5f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.HIP)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val elbowAngle = body.smoothedSeries { body.elbowAngle(it) }
        val lean = body.smoothedSeries { body.torsoLean(it) }
        // Posición del codo respecto al hombro (hacia delante y hacia arriba).
        val elbowRelFwd = body.smoothedSeries {
            val e = body.forward(it, BodyPart.ELBOW)
            val s = body.forward(it, BodyPart.SHOULDER)
            if (e != null && s != null) e - s else null
        }
        val elbowRelUp = body.smoothedSeries {
            val e = body.up(it, BodyPart.ELBOW)
            val s = body.up(it, BodyPart.SHOULDER)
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
            val padded = body.paddedRange(reps, repIdx)

            // Codo que se desplaza: la mayor distancia entre dos posiciones del codo respecto al hombro.
            val usable = padded.filter { elbowRelFwd[it] != null && elbowRelUp[it] != null }
            if (usable.size.toFloat() / padded.count() < MIN_COVERAGE) {
                seen = false
            } else {
                var best = 0f
                var bestIdx = usable.first()
                for (a in usable.indices) {
                    for (b in a + 1 until usable.size) {
                        val ia = usable[a]
                        val ib = usable[b]
                        val d = hypot(elbowRelFwd[ia]!! - elbowRelFwd[ib]!!, elbowRelUp[ia]!! - elbowRelUp[ib]!!)
                        if (d > best) { best = d; bestIdx = ib }
                    }
                }
                if (best / upperArm > ELBOW_DRIFT_UPPER_ARMS) {
                    fault(ELBOW_DRIFT, 2, bestIdx, best / upperArm - ELBOW_DRIFT_UPPER_ARMS)
                }
            }

            // Recorrido corto: abajo el codo no llega a estirarse (se toma el más estirado de la ventana del giro).
            val bottomElbow = elbowAngle.maxOver(body.window(rep.turnIndex))
            if (bottomElbow == null) {
                seen = false
            } else if (bottomElbow < SHORT_ELBOW_DEGREES) {
                fault(SHORT, 1, rep.turnIndex, SHORT_ELBOW_DEGREES - bottomElbow)
            }

            // Balanceo: el torso varía más de 12° dentro de la repetición (con 300 ms de margen por lado).
            val spread = lean.spreadOver(padded)
            if (spread == null) {
                seen = false
            } else if (spread.first > SWING_DEGREES) {
                fault(SWING, 1, spread.second, spread.first - SWING_DEGREES)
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
