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

private const val KNEES_BENT = "RDL_KNEES_BENT"
private const val HIPS_NOT_BACK = "RDL_HIPS_NOT_BACK"
private const val BAR_AWAY = "RDL_BAR_AWAY"
private const val HINGE_GOOD = "RDL_HINGE_GOOD"
private const val CLEAN = "RDL_CLEAN"

/** Todos los códigos que puede emitir el analizador del peso muerto rumano. */
val ROMANIAN_DEADLIFT_CODES: Set<String> = setOf(KNEES_BENT, HIPS_NOT_BACK, BAR_AWAY, HINGE_GOOD, CLEAN)

private const val KNEES_BENT_DEGREES = 130f   // rodilla en el fondo
private const val HIPS_NOT_BACK_THIGHS = 0.10f // cadera hacia atrás del inicio al fondo
private const val BAR_AWAY_THIGHS = 0.35f      // muñeca respecto a la rodilla en el fondo
private const val HINGE_BACK_THIGHS = 0.25f    // cadera atrás para dar la bisagra por buena
private const val HINGE_KNEE_DEGREES = 150f    // y rodilla casi recta

/**
 * Peso muerto rumano con barra, visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * Solo se mira el fondo de cada repetición: la bisagra (cadera atrás con la rodilla casi recta) y
 * la barra cerca de las piernas. La inclinación del torso en el fondo depende de la flexibilidad y
 * no se puntúa.
 */
object RomanianDeadliftAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("peso-muerto-rumano")
    override val repShape = RepShape.DOWN_UP
    override val minAmplitude = 0.35f
    override val amplitudeUnit = BodyUnit.THIGH
    override val rulePoints = setOf(BodyPart.HIP, BodyPart.KNEE, BodyPart.ANKLE)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val thigh = body.thigh
        if (thigh <= 0f) return emptyList()

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val hipForward = body.smoothedSeries { body.forward(it, BodyPart.HIP) }
        val kneeAngle = body.smoothedSeries { body.kneeAngle(it) }
        // Muñeca menos rodilla hacia delante: la barra lejos de las piernas.
        val barGap = body.smoothedSeries {
            val w = body.forward(it, BodyPart.WRIST)
            val k = body.forward(it, BodyPart.KNEE)
            if (w != null && k != null) w - k else null
        }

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

            // Rodilla en el fondo.
            val ki = kneeAngle.nearestIndex(rep.turnIndex, turnWindow)
            val knee = ki?.let { kneeAngle[it] }
            if (ki == null || knee == null) {
                seen = false
            } else if (knee < KNEES_BENT_DEGREES) {
                fault(KNEES_BENT, 2, ki, KNEES_BENT_DEGREES - knee)
            }

            // Cadera hacia atrás: posición antes de empezar frente a la del fondo.
            val start = hipForward.meanOver(body.window(rep.startIndex, TOP_WINDOW_MS, 0))
            val bi = hipForward.nearestIndex(rep.turnIndex, turnWindow)
            val bottom = bi?.let { hipForward[it] }
            var back: Float? = null
            if (start == null || bi == null || bottom == null) {
                seen = false
            } else {
                back = (start - bottom) / thigh
                if (back < HIPS_NOT_BACK_THIGHS) fault(HIPS_NOT_BACK, 2, bi, HIPS_NOT_BACK_THIGHS - back)
            }

            // Barra lejos de las piernas en el fondo.
            val gi = barGap.nearestIndex(rep.turnIndex, turnWindow)
            if (gi == null) {
                seen = false
            } else {
                val dev = abs(barGap[gi]!!) / thigh
                if (dev > BAR_AWAY_THIGHS) fault(BAR_AWAY, 2, gi, dev - BAR_AWAY_THIGHS)
            }

            // Bisagra buena: cadera atrás y rodilla casi recta.
            if (back != null && knee != null && back >= HINGE_BACK_THIGHS && knee >= HINGE_KNEE_DEGREES) {
                out.add(Finding(HINGE_GOOD, Verdict.GOOD, 0, rep.number, rep.turnIndex, back))
            }

            // Repetición limpia: sin fallos y con todas las reglas vistas; gana la de mayor recorrido.
            if (!faulted && seen) {
                val top = wristUp.medianOver(body.topFrames(rep))
                val low = wristUp.getOrNull(rep.turnIndex)
                if (top != null && low != null) {
                    val travel = (top - low) / thigh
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
