package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.BodyPart
import com.estudiosgym.app.domain.technique.BodyUnit
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Finding
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.RepShape
import com.estudiosgym.app.domain.technique.Verdict

private const val LEAN_BACK = "OHP_LEAN_BACK"
private const val LEG_DRIVE = "OHP_LEG_DRIVE"
private const val NO_LOCKOUT = "OHP_NO_LOCKOUT"
private const val CLEAN = "OHP_CLEAN"

/** Todos los códigos que puede emitir el analizador del press militar. */
val OHP_CODES: Set<String> = setOf(LEAN_BACK, LEG_DRIVE, NO_LOCKOUT, CLEAN)

// Umbrales (vigentes en RULES_VERSION 4).
private const val LEAN_BACK_TORSOS = 0.20f        // hombro por detrás de la cadera
private const val LEG_DRIVE_KNEE_DEGREES = 165f   // la rodilla baja de esto y vuelve
private const val LEG_DRIVE_LOOKBACK_MS = 800L    // cuánto antes de empezar a subir se mira el impulso
private const val LOCKOUT_DEGREES = 155f

/**
 * Press militar con barra, de pie y visto de lado. La señal es la altura de la muñeca (la barra).
 *
 * Solo se puntúan fallos: echarse atrás, impulsar con las piernas (el texto lo plantea como «si querías
 * hacer press estricto», porque el press con impulso es otro ejercicio válido) y no bloquear arriba.
 * La anchura de pies y del agarre y una ligera inclinación constante hacia atrás son variantes.
 */
object OverheadPressAnalyzer : ExerciseAnalyzer {
    override val exerciseIds = setOf("press-militar-barra")
    override val repShape = RepShape.UP_DOWN
    override val minAmplitude = 0.6f
    override val amplitudeUnit = BodyUnit.UPPER_ARM
    override val rulePoints = setOf(
        BodyPart.SHOULDER, BodyPart.ELBOW, BodyPart.HIP, BodyPart.KNEE, BodyPart.ANKLE,
    )

    override fun repSignal(body: Body, i: Int): Float? = body.up(i, BodyPart.WRIST)

    override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
        val upperArm = body.upperArm
        if (upperArm <= 0f) return emptyList()
        val torso = body.torso

        val wristUp = body.smoothedSeries { body.up(it, BodyPart.WRIST) }
        val shoulderUp = body.smoothedSeries { body.up(it, BodyPart.SHOULDER) }
        val wristAboveShoulder = wristUp.minusSeries(shoulderUp)
        val elbowAngle = body.smoothedSeries { body.elbowAngle(it) }
        val kneeAngle = body.smoothedSeries { body.kneeAngle(it) }
        // Hombro menos cadera hacia delante: negativo = hombro por detrás de la cadera.
        val shoulderAhead = body.smoothedSeries {
            val s = body.forward(it, BodyPart.SHOULDER)
            val h = body.forward(it, BodyPart.HIP)
            if (s != null && h != null) s - h else null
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
            val ascent = rep.startIndex..rep.turnIndex

            // Echarse atrás: durante la subida el hombro queda por detrás de la cadera.
            if (torso <= 0f || shoulderAhead.coverage(ascent) < MIN_COVERAGE) {
                seen = false
            } else {
                var worstIdx = -1
                var worst = 0f // lo más por detrás (valor más negativo)
                for (i in ascent) {
                    val v = shoulderAhead[i] ?: continue
                    if (worstIdx < 0 || v < worst) { worstIdx = i; worst = v }
                }
                if (worstIdx >= 0 && -worst / torso > LEAN_BACK_TORSOS) {
                    fault(LEAN_BACK, 2, worstIdx, -worst / torso - LEAN_BACK_TORSOS)
                }
            }

            // Impulso de piernas: justo antes de subir (y al empezar) la rodilla baja de 165° y vuelve.
            val floor = if (repIdx > 0) reps[repIdx - 1].endIndex else 0
            val from = body.firstIndexAtOrAfter(body.timesMs[rep.startIndex] - LEG_DRIVE_LOOKBACK_MS, floor, rep.startIndex)
            val driveRange = from..rep.turnIndex
            if (kneeAngle.coverage(driveRange) < MIN_COVERAGE) {
                seen = false
            } else {
                var m = -1
                for (i in driveRange) {
                    val v = kneeAngle[i] ?: continue
                    if (m < 0 || v < kneeAngle[m]!!) m = i
                }
                val dip = kneeAngle[m]!!
                if (dip < LEG_DRIVE_KNEE_DEGREES) {
                    val before = (from until m).any { (kneeAngle[it] ?: 0f) >= LEG_DRIVE_KNEE_DEGREES }
                    val after = (m..rep.turnIndex).any { (kneeAngle[it] ?: 0f) >= LEG_DRIVE_KNEE_DEGREES }
                    if (before && after) fault(LEG_DRIVE, 1, m, LEG_DRIVE_KNEE_DEGREES - dip)
                }
            }

            // Bloqueo arriba: el codo se estira y la muñeca queda por encima del hombro (se toma el mejor fotograma).
            val top = body.window(rep.turnIndex)
            val elbowMax = elbowAngle.maxOver(top)
            // La cláusula «muñeca por encima del hombro» casi siempre es redundante con la amplitud mínima
            // de 0,6·upperArm (para recorrer eso desde el rack la muñeca ya pasa el hombro); se mantiene.
            val wristDiffMax = wristAboveShoulder.maxOver(top)
            if (elbowMax == null || wristDiffMax == null) seen = false
            // Magnitud: grados que le faltan al codo, o (si el codo llega) lo que le falta a la muñeca en brazos.
            if (elbowMax != null && elbowMax < LOCKOUT_DEGREES) {
                fault(NO_LOCKOUT, 1, rep.turnIndex, LOCKOUT_DEGREES - elbowMax)
            } else if (wristDiffMax != null && wristDiffMax <= 0f) {
                fault(NO_LOCKOUT, 1, rep.turnIndex, -wristDiffMax / upperArm)
            }

            // Repetición limpia: sin fallos y todo visto (incluye el bloqueo completo); gana la de mayor recorrido.
            if (!faulted && seen) {
                val rest = wristUp.medianOver(body.topFrames(rep))
                val peak = wristUp.getOrNull(rep.turnIndex)
                if (rest != null && peak != null) {
                    val travel = (peak - rest) / upperArm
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
