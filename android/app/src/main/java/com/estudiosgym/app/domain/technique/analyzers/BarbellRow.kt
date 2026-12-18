package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.CameraView
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val TOO_UPRIGHT = "ROW_TOO_UPRIGHT"
private const val TORSO_SWING = "ROW_TORSO_SWING"
private const val SHORT = "ROW_SHORT"
private const val CLEAN = "ROW_CLEAN"

/** Todos los códigos que puede emitir el analizador del remo con barra. */
val ROW_CODES: Set<String> = setOf(TOO_UPRIGHT, TORSO_SWING, SHORT, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
private const val TOO_UPRIGHT_DEGREES = 35f   // torsoLean medio por debajo de esto = torso más erguido que 55° sobre la horizontal
private const val SWING_DEGREES = 15f
private const val SHORT_ELBOW_DEGREES = 110f

/**
 * Remo con barra, inclinado y visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * Se puntúa si el torso está demasiado erguido, si se balancea durante la repetición y si el recorrido
 * es corto. Cuánto se inclina el torso por encima del mínimo (remo Yates o tipo Pendlay) es una variante.
 */
object BarbellRowAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("remo-barra")
    override val repShape = RepShape.UP_DOWN
    override val minAmplitude = 0.5f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.HIP)

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val lean = body.smoothedSeries { body.torsoLean(it) }
        val elbowAngle = body.smoothedSeries { body.elbowAngle(it) }

        // Inclinación media de la serie: todos los fotogramas con dato dentro de las repeticiones.
        val seriesMean = lean.meanOver(reps.flatMap { it.startIndex..it.endIndex })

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

            // Torso demasiado erguido: la media de la serie baja de 35°; se marcan las repeticiones por debajo.
            val repMean = if (lean.coverage(range) < MIN_COVERAGE) null else lean.meanOver(range)
            if (body.view == CameraView.OBLIQUE) {
                // En vista de tres cuartos la inclinación hacia la cámara se proyecta casi vertical
                // (remo del fixture row-1: 16° de «más erguido» que el umbral sin estarlo): no se mide.
                seen = false
            } else if (seriesMean == null || repMean == null) {
                seen = false
            } else if (seriesMean < TOO_UPRIGHT_DEGREES && repMean < TOO_UPRIGHT_DEGREES) {
                fault(TOO_UPRIGHT, 1, rep.turnIndex, TOO_UPRIGHT_DEGREES - repMean)
            }

            // Balanceo: el torso varía más de 15° dentro de la repetición (con 300 ms de margen por lado).
            val spread = lean.spreadOver(body.paddedRange(reps, repIdx))
            if (spread == null) {
                seen = false
            } else if (spread.first > SWING_DEGREES) {
                fault(TORSO_SWING, 2, spread.second, spread.first - SWING_DEGREES)
            }

            // Recorrido corto: arriba el codo sigue abierto (se toma el más cerrado de la ventana del giro).
            val topElbow = elbowAngle.minOver(body.window(rep.turnIndex))
            if (topElbow == null) {
                seen = false
            } else if (topElbow > SHORT_ELBOW_DEGREES) {
                fault(SHORT, 1, rep.turnIndex, topElbow - SHORT_ELBOW_DEGREES)
            }

            // Repetición limpia: sin fallos y todo visto; gana la de mayor recorrido.
            if (!faulted && seen) {
                val hang = wristUp.medianOver(body.topFrames(rep))
                val peak = wristUp.getOrNull(rep.turnIndex)
                if (hang != null && peak != null) {
                    val travel = (peak - hang) / upperArm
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
