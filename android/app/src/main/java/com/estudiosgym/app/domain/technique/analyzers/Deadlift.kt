package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict
import kotlin.math.abs

private const val BAR_AWAY = "DL_BAR_AWAY"
private const val HIPS_FIRST = "DL_HIPS_FIRST"
private const val NO_LOCKOUT = "DL_NO_LOCKOUT"
private const val LEAN_BACK = "DL_LEAN_BACK"
private const val CLEAN = "DL_CLEAN"

/** Todos los códigos que puede emitir el analizador del peso muerto. */
val DEADLIFT_CODES: Set<String> = setOf(BAR_AWAY, HIPS_FIRST, NO_LOCKOUT, LEAN_BACK, CLEAN)

private const val BAR_AWAY_THIGHS = 0.40f       // distancia de la muñeca al medio pie
private const val HIPS_FIRST_FRACTION = 0.3f    // «primer tramo» = el 30 % de la subida
private const val HIPS_FIRST_RATIO = 2f         // la cadera sube más del doble que el hombro
private const val HIPS_FIRST_MIN_RISE_THIGHS = 0.05f // por debajo de esto la subida es ruido, no se compara
private const val HIPS_FIRST_DEGREES = 10f      // torsoLean que aumenta
private const val LOCKOUT_DEGREES = 165f
private const val LEAN_BACK_THIGHS = 0.15f      // hombro por detrás de la cadera

/**
 * Peso muerto convencional o sumo, visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * La anchura de pies, el agarre y la inclinación del torso al despegar son variantes y no se puntúan.
 * No hay puntos de la columna: «cadera primero» se describe con lo que sí se mide (la cadera sube
 * más rápido que el hombro y el torso se tumba).
 */
object DeadliftAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("peso-muerto")
    override val repShape = RepShape.UP_DOWN
    override val minAmplitude = 0.6f
    override val amplitudeUnit = BodyUnit.THIGH
    override val rulePoints = setOf(
        BodyPart.SHOULDER, BodyPart.HIP, BodyPart.KNEE, BodyPart.HEEL, BodyPart.FOOT_INDEX,
    )

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val thigh = body.thigh
        if (thigh <= 0f) return emptyList()

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val kneeUp = body.smoothedSeries { body.up(it, BodyPart.KNEE) }
        val hipUp = body.smoothedSeries { body.up(it, BodyPart.HIP) }
        val shoulderUp = body.smoothedSeries { body.up(it, BodyPart.SHOULDER) }
        val lean = body.smoothedSeries { body.torsoLean(it) }
        val hipAngle = body.smoothedSeries { body.hipAngle(it) }
        // Distancia horizontal de la muñeca al medio pie (media del talón y la punta).
        val barGap = body.smoothedSeries {
            val w = body.forward(it, BodyPart.WRIST)
            val h = body.forward(it, BodyPart.HEEL)
            val t = body.forward(it, BodyPart.FOOT_INDEX)
            if (w != null && h != null && t != null) w - (h + t) / 2f else null
        }
        // Hombro menos cadera hacia delante: negativo = hombro por detrás de la cadera.
        val shoulderAhead = body.smoothedSeries {
            val s = body.forward(it, BodyPart.SHOULDER)
            val h = body.forward(it, BodyPart.HIP)
            if (s != null && h != null) s - h else null
        }
        val wristAboveKnee = wristUp.minusSeries(kneeUp)

        val out = ArrayList<Finding>()
        var bestClean: Finding? = null

        for (rep in reps) {
            var seen = true
            var faulted = false
            fun fault(code: String, severity: Int, frame: Int, magnitude: Float) {
                out.add(Finding(code, Verdict.FAULT, severity, rep.number, frame, magnitude))
                faulted = true
            }
            val turnWindow = body.window(rep.turnIndex)

            // Barra lejos: hasta que la muñeca pasa la rodilla, no debe alejarse del medio pie.
            var passIdx = rep.turnIndex
            for (i in rep.startIndex..rep.turnIndex) {
                val d = wristAboveKnee[i] ?: continue
                if (d >= 0f) { passIdx = i; break }
            }
            val ascentToKnee = rep.startIndex..passIdx
            if (barGap.coverage(ascentToKnee) < MIN_COVERAGE) {
                seen = false
            } else {
                var bestIdx = -1
                var bestDev = 0f
                for (i in ascentToKnee) {
                    val dev = abs(barGap[i] ?: continue) / thigh
                    if (bestIdx < 0 || dev > bestDev) { bestIdx = i; bestDev = dev }
                }
                if (bestIdx >= 0 && bestDev > BAR_AWAY_THIGHS) fault(BAR_AWAY, 2, bestIdx, bestDev - BAR_AWAY_THIGHS)
            }

            // Cadera primero: en el primer tramo la cadera sube más del doble que el hombro y el torso se tumba.
            val cut = body.fractionIndex(rep.startIndex, rep.turnIndex, HIPS_FIRST_FRACTION)
            val s0 = lean.nearestIndex(rep.startIndex, body.window(rep.startIndex))
            val s1 = lean.nearestIndex(cut, body.window(cut))
            val h0 = hipUp.nearestIndex(rep.startIndex, body.window(rep.startIndex))
            val h1 = hipUp.nearestIndex(cut, body.window(cut))
            val sh0 = shoulderUp.nearestIndex(rep.startIndex, body.window(rep.startIndex))
            val sh1 = shoulderUp.nearestIndex(cut, body.window(cut))
            if (s0 == null || s1 == null || h0 == null || h1 == null || sh0 == null || sh1 == null) {
                seen = false
            } else {
                val hipRise = hipUp[h1]!! - hipUp[h0]!!
                val shoulderRise = shoulderUp[sh1]!! - shoulderUp[sh0]!!
                var bestIdx = -1
                var bestInc = 0f
                for (i in rep.startIndex..cut) {
                    val inc = (lean[i] ?: continue) - lean[s0]!!
                    if (bestIdx < 0 || inc > bestInc) { bestIdx = i; bestInc = inc }
                }
                if (bestIdx >= 0 && hipRise >= HIPS_FIRST_MIN_RISE_THIGHS * thigh &&
                    hipRise > HIPS_FIRST_RATIO * shoulderRise && bestInc > HIPS_FIRST_DEGREES
                ) {
                    fault(HIPS_FIRST, 2, bestIdx, bestInc - HIPS_FIRST_DEGREES)
                }
            }

            // Arriba del todo: la cadera se extiende y el hombro no pasa por detrás de ella.
            val hipMax = hipAngle.maxOver(turnWindow)
            if (hipMax == null) {
                seen = false
            } else if (hipMax < LOCKOUT_DEGREES) {
                fault(NO_LOCKOUT, 1, rep.turnIndex, LOCKOUT_DEGREES - hipMax)
            }
            val ahead = shoulderAhead.medianOver(turnWindow)
            if (ahead == null) {
                seen = false
            } else if (-ahead / thigh > LEAN_BACK_THIGHS) {
                fault(LEAN_BACK, 1, rep.turnIndex, -ahead / thigh - LEAN_BACK_THIGHS)
            }

            // Repetición limpia: sin fallos y con todas las reglas vistas; gana la de mayor recorrido.
            if (!faulted && seen) {
                val bottom = wristUp.medianOver(body.topFrames(rep))
                val peak = wristUp.getOrNull(rep.turnIndex)
                if (bottom != null && peak != null) {
                    val travel = (peak - bottom) / thigh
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
