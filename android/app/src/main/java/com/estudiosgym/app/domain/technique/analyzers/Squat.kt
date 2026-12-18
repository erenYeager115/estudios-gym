package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val DEPTH_SHORT = "SQ_DEPTH_SHORT"
private const val DEPTH_GOOD = "SQ_DEPTH_GOOD"
private const val HIPS_FIRST = "SQ_HIPS_FIRST"
private const val HEEL_LIFT = "SQ_HEEL_LIFT"
private const val NO_LOCKOUT = "SQ_NO_LOCKOUT"
private const val CLEAN = "SQ_CLEAN"

/** Todos los códigos que puede emitir el analizador de la sentadilla. */
val SQUAT_CODES: Set<String> = setOf(DEPTH_SHORT, DEPTH_GOOD, HIPS_FIRST, HEEL_LIFT, NO_LOCKOUT, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4). Distancias en unidades del cuerpo.
private const val DEPTH_SHORT_THIGHS = 0.20f      // cadera por encima de la rodilla
private const val HIPS_FIRST_DEGREES = 12f        // torsoLean que aumenta en el primer tramo de la subida
private const val HIPS_FIRST_FRACTION = 0.4f      // «primer tramo» = el 40 % de la subida
private const val HEEL_LIFT_FEET = 0.25f          // el talón sube sobre su altura de pie
private const val TOE_STILL_FEET = 0.10f          // «la punta no sube»: sube menos que esto
private const val LOCKOUT_DEGREES = 160f
private const val LOCKOUT_LOOKAHEAD_MS = 500L  // cuánto después del fin se busca el bloqueo

/**
 * Sentadilla con barra, vista de lado.
 *
 * Solo se puntúan fallos de recorrido y de secuencia: la anchura de pies, la apertura de las puntas, la
 * barra alta o baja y la inclinación constante del torso son variantes y no se tocan.
 */
object SquatAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("sentadilla-barra")
    override val repShape = RepShape.DOWN_UP
    override val minAmplitude = 0.35f
    override val amplitudeUnit = BodyUnit.THIGH
    override val rulePoints = setOf(
        BodyPart.SHOULDER, BodyPart.HIP, BodyPart.KNEE, BodyPart.ANKLE, BodyPart.HEEL, BodyPart.FOOT_INDEX,
    )

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.HIP)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val thigh = body.thigh
        if (thigh <= 0f) return emptyList()
        val foot = body.foot

        val hipUp = body.smoothedSeries { body.up(it, BodyPart.HIP) }
        val kneeUp = body.smoothedSeries { body.up(it, BodyPart.KNEE) }
        val depth = hipUp.minusSeries(kneeUp) // > 0: la cadera por encima de la rodilla
        val lean = body.smoothedSeries { body.torsoLean(it) }
        val kneeAngle = body.smoothedSeries { body.kneeAngle(it) }
        val hipAngle = body.smoothedSeries { body.hipAngle(it) }
        val heelUp = body.smoothedSeries { body.up(it, BodyPart.HEEL) }
        val toeUp = body.smoothedSeries { body.up(it, BodyPart.FOOT_INDEX) }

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

            // Profundidad en el fondo: cadera frente a rodilla.
            val di = depth.nearestIndex(rep.turnIndex, turnWindow)
            if (di == null) {
                seen = false
            } else {
                val above = depth[di]!! / thigh
                if (above > DEPTH_SHORT_THIGHS) {
                    fault(DEPTH_SHORT, 1, di, above - DEPTH_SHORT_THIGHS)
                } else if (above <= 0f) {
                    out.add(Finding(DEPTH_GOOD, Verdict.GOOD, 0, rep.number, di, -above))
                }
            }

            // Cadera primero: el torso se inclina más al empezar a subir.
            val li = lean.nearestIndex(rep.turnIndex, turnWindow)
            if (li == null) {
                seen = false
            } else {
                val bottomLean = lean[li]!!
                val cut = body.fractionIndex(rep.turnIndex, rep.endIndex, HIPS_FIRST_FRACTION)
                var bestIdx = -1
                var bestInc = 0f
                for (i in rep.turnIndex..cut) {
                    val inc = (lean[i] ?: continue) - bottomLean
                    if (bestIdx < 0 || inc > bestInc) { bestIdx = i; bestInc = inc }
                }
                if (bestIdx >= 0 && bestInc > HIPS_FIRST_DEGREES) {
                    fault(HIPS_FIRST, 2, bestIdx, bestInc - HIPS_FIRST_DEGREES)
                }
            }

            // Talón: sube sobre su altura de pie (la de los fotogramas de arriba) y la punta no.
            val range = rep.startIndex..rep.endIndex
            val top = body.topFrames(rep)
            val baseHeel = heelUp.medianOver(top)
            val baseToe = toeUp.medianOver(top)
            val bothVisible = range.count { heelUp[it] != null && toeUp[it] != null }.toFloat() / range.count()
            if (foot <= 0f || baseHeel == null || baseToe == null || bothVisible < MIN_COVERAGE) {
                seen = false
            } else {
                var bestIdx = -1
                var bestRise = 0f
                for (i in range) {
                    val h = heelUp[i] ?: continue
                    val t = toeUp[i] ?: continue
                    val heelRise = h - baseHeel
                    if (heelRise > HEEL_LIFT_FEET * foot && t - baseToe < TOE_STILL_FEET * foot && heelRise > bestRise) {
                        bestIdx = i; bestRise = heelRise
                    }
                }
                if (bestIdx >= 0) fault(HEEL_LIFT, 2, bestIdx, bestRise / foot - HEEL_LIFT_FEET)
            }

            // Bloqueo arriba: ni la rodilla ni la cadera llegan a 160° cerca del final. El fin de la
            // repetición se marca cuando la cadera ya está a menos de 0,09·thigh de lo más alto, y el
            // bloqueo llega después: se mira hasta 500 ms más allá (sin pasar del inicio de la siguiente).
            val endWindow = body.window(rep.endIndex, TOP_WINDOW_MS, LOCKOUT_LOOKAHEAD_MS).let {
                val next = reps.getOrNull(repIdx + 1)?.startIndex ?: Int.MAX_VALUE
                it.first..minOf(it.last, maxOf(rep.endIndex, next - 1))
            }
            val kneeMax = kneeAngle.maxOver(endWindow)
            val hipMax = hipAngle.maxOver(endWindow)
            if (kneeMax == null || hipMax == null) {
                seen = false
            } else if (kneeMax < LOCKOUT_DEGREES && hipMax < LOCKOUT_DEGREES) {
                fault(NO_LOCKOUT, 1, rep.endIndex, LOCKOUT_DEGREES - maxOf(kneeMax, hipMax))
            }

            // Repetición limpia: sin fallos y con todas las reglas vistas; gana la de mayor recorrido.
            if (!faulted && seen) {
                val topHip = hipUp.medianOver(top)
                val bottomHip = hipUp.getOrNull(rep.turnIndex)
                if (topHip != null && bottomHip != null) {
                    val travel = (topHip - bottomHip) / thigh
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
