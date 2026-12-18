package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val NOT_TO_CHEST = "BP_NOT_TO_CHEST"
private const val NO_LOCKOUT = "BP_NO_LOCKOUT"
private const val BOUNCE = "BP_BOUNCE"
private const val HIPS_UP = "BP_HIPS_UP"
private const val CLEAN = "BP_CLEAN"

/** Todos los códigos que puede emitir el analizador del press banca. */
val BENCH_CODES: Set<String> = setOf(NOT_TO_CHEST, NO_LOCKOUT, BOUNCE, HIPS_UP, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
private const val NOT_TO_CHEST_DEGREES = 115f     // codo en el fondo por encima de esto = la barra no baja
private const val LOCKOUT_DEGREES = 155f
private const val BOUNCE_DESCENT_MS = 350L        // bajada más rápida que esto...
private const val BOUNCE_BOTTOM_MS = 50L          // ...y menos tiempo que esto abajo = rebote
private const val BOTTOM_BAND_UPPER_ARMS = 0.03f  // «en el fondo» = a menos de esto del mínimo de la muñeca
private const val HIPS_UP_THIGHS = 0.12f
private const val CLEAN_ELBOW_DEGREES = 90f

/**
 * Press banca con barra, visto de lado con la persona tumbada: `torsoLean` no se usa.
 *
 * Solo se puntúan fallos de recorrido y de control. La anchura del agarre, la trayectoria de la barra
 * (en J o recta), los codos más o menos abiertos y si hay pausa en el pecho son variantes y no se tocan.
 */
object BenchAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("press-banca-barra")
    override val repShape = RepShape.DOWN_UP
    // Con el antebrazo vertical sobre el codo, la muñeca recorre ~0,43·upperArm con el codo a 125° y
    // ~0,58 a 115°: con 0,6 una repetición que no baja del todo ni se contaría y saldría NO_REPS.
    override val minAmplitude = 0.35f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.HIP)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()
        val thigh = body.thigh

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val elbowAngle = body.smoothedSeries { body.elbowAngle(it) }
        val hipUp = body.smoothedSeries { body.up(it, BodyPart.HIP) }
        // Altura habitual de la cadera en la serie (mediana de todos los fotogramas con dato).
        val hipMedian = hipUp.medianOver(hipUp.indices)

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

            // La barra no llega al pecho: en el fondo el codo sigue abierto (se toma el codo más cerrado de la ventana).
            val bottomElbow = elbowAngle.minOver(turnWindow)
            if (bottomElbow == null) {
                seen = false
            } else if (bottomElbow > NOT_TO_CHEST_DEGREES) {
                fault(NOT_TO_CHEST, 2, rep.turnIndex, bottomElbow - NOT_TO_CHEST_DEGREES)
            }

            // Bloqueo arriba (se mira hasta 500 ms tras el fin, porque el fin se marca antes del bloqueo).
            val topElbow = elbowAngle.maxOver(body.endWindow(reps, repIdx))
            if (topElbow == null) {
                seen = false
            } else if (topElbow < LOCKOUT_DEGREES) {
                fault(NO_LOCKOUT, 1, rep.endIndex, LOCKOUT_DEGREES - topElbow)
            }

            // Rebote: bajada rápida y casi sin tiempo parado en el pecho.
            val wi = wristUp.nearestIndex(rep.turnIndex, turnWindow)
            if (wi == null) {
                seen = false
            } else {
                val band = wristUp.bandAround(wi, BOTTOM_BAND_UPPER_ARMS * upperArm)!!
                val descentMs = body.timesMs[rep.turnIndex] - body.timesMs[rep.startIndex]
                val bottomMs = body.timesMs[band.last] - body.timesMs[band.first]
                if (descentMs < BOUNCE_DESCENT_MS && bottomMs < BOUNCE_BOTTOM_MS) {
                    fault(BOUNCE, 1, wi, (BOUNCE_DESCENT_MS - descentMs) / 1000f)
                }
            }

            // Cadera arriba: se despega del banco sobre su altura habitual.
            val range = rep.startIndex..rep.endIndex
            if (thigh <= 0f || hipMedian == null || hipUp.coverage(range) < MIN_COVERAGE) {
                seen = false
            } else {
                var bestIdx = -1
                var bestRise = 0f
                for (i in range) {
                    val rise = (hipUp[i] ?: continue) - hipMedian
                    if (bestIdx < 0 || rise > bestRise) { bestIdx = i; bestRise = rise }
                }
                if (bestIdx >= 0 && bestRise / thigh > HIPS_UP_THIGHS) {
                    fault(HIPS_UP, 3, bestIdx, bestRise / thigh - HIPS_UP_THIGHS)
                }
            }

            // Repetición limpia: sin fallos, todo visto y codo a 90° o menos en el fondo; gana la de mayor recorrido.
            if (!faulted && seen && bottomElbow != null && bottomElbow <= CLEAN_ELBOW_DEGREES) {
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
