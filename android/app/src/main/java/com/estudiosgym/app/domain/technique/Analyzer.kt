package com.estudiosgym.app.domain.technique

import com.estudiosgym.app.domain.technique.analyzers.BarbellCurlAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.BarbellRowAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.BenchAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.DeadliftAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.LatPulldownAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.OverheadPressAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.RomanianDeadliftAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.SquatAnalyzer
import com.estudiosgym.app.domain.technique.analyzers.TricepsPushdownAnalyzer

/** Versión de las reglas; sube cuando cambian umbrales o reglas, para saber con cuáles se puntuó un análisis. */
const val RULES_VERSION = 6

/** Por qué no se puede analizar un vídeo. TOO_LONG, UNREADABLE y NO_SPACE los produce el repositorio. */
enum class Rejection {
    NO_PERSON, FRONTAL_VIEW, EDITED_VIDEO, BODY_CUT, NO_REPS, TOO_LONG, UNREADABLE, NO_SPACE, UNSUPPORTED_EXERCISE,
}

sealed interface AnalysisOutcome {
    data class Ok(
        val reps: List<Rep>,
        val markers: List<Marker>,
        val score: Score,
        val side: Side,
        val view: CameraView,
        val unseenFraction: Float,
    ) : AnalysisOutcome

    data class Rejected(val reason: Rejection) : AnalysisOutcome
}

/** Reglas de un ejercicio (o de varios que se miden igual). */
interface ExerciseAnalyzer {
    val exerciseIds: Set<String>
    val repShape: RepShape

    /** Señal con la que se cuentan las repeticiones; `null` si no se ve en ese fotograma. */
    fun repSignal(body: Body, i: Int): Float?

    /** Amplitud mínima de una repetición, en unidades de [amplitudeUnit] del cuerpo. */
    val minAmplitude: Float
    val amplitudeUnit: BodyUnit

    /**
     * Partes del cuerpo (además de la señal) que usan las reglas: si alguna no es fiable en un
     * fotograma de una repetición, ese fotograma cuenta como «no visto». Opcional.
     */
    val rulePoints: Set<BodyPart> get() = emptySet()

    fun evaluate(body: Body, reps: List<Rep>): List<Finding>
}

/** Analizadores registrados: uno por ejercicio (las dos extensiones de tríceps comparten el suyo). */
val ANALYZERS: List<ExerciseAnalyzer> = listOf(
    SquatAnalyzer,
    DeadliftAnalyzer,
    RomanianDeadliftAnalyzer,
    BenchAnalyzer,
    OverheadPressAnalyzer,
    BarbellRowAnalyzer,
    LatPulldownAnalyzer,
    TricepsPushdownAnalyzer,
    BarbellCurlAnalyzer,
)

private const val MIN_PERSON_FRACTION = 0.6f
private const val MAX_SIGNAL_MISSING_FRACTION = 0.4f

/**
 * Analiza un vídeo ya convertido en puntos: elige a la persona, comprueba la vista y que se vea
 * el cuerpo, cuenta repeticiones y evalúa las reglas del ejercicio.
 */
fun analyze(exerciseId: String, track: PoseTrack, analyzers: List<ExerciseAnalyzer>): AnalysisOutcome {
    val analyzer = analyzers.firstOrNull { exerciseId in it.exerciseIds }
        ?: return AnalysisOutcome.Rejected(Rejection.UNSUPPORTED_EXERCISE)

    val person = selectPerson(track)
    val n = person.points.size
    if (n == 0 || person.points.count { it != null }.toFloat() / n < MIN_PERSON_FRACTION) {
        return AnalysisOutcome.Rejected(Rejection.NO_PERSON)
    }

    val body = Body(person)
    if (body.view == CameraView.FRONTAL) return AnalysisOutcome.Rejected(Rejection.FRONTAL_VIEW)

    // Un vídeo con cortes o cambios de plano mezcla tomas: no se analiza (v6).
    if (countCuts(person) >= CUTS_TO_REJECT) return AnalysisOutcome.Rejected(Rejection.EDITED_VIDEO)

    val unit = body.unit(analyzer.amplitudeUnit)
    val signal = List(n) { analyzer.repSignal(body, it) }
    if (unit <= 0f || signal.count { it == null }.toFloat() / n > MAX_SIGNAL_MISSING_FRACTION) {
        return AnalysisOutcome.Rejected(Rejection.BODY_CUT)
    }

    val reps = detectReps(signal, person.timesMs, analyzer.repShape, analyzer.minAmplitude * unit)
    if (reps.isEmpty()) return AnalysisOutcome.Rejected(Rejection.NO_REPS)

    // Sin hombros fiables en ningún fotograma no se puede confirmar que la vista sea lateral.
    val viewConfirmed = person.points.any { p ->
        p != null && p[Landmark.LEFT_SHOULDER.index].reliable && p[Landmark.RIGHT_SHOULDER.index].reliable
    }
    val scoreView = if (viewConfirmed) body.view else CameraView.OBLIQUE

    // En una grabación en diagonal (o con vista sin confirmar) la app nunca da por buena la técnica:
    // las distancias y ángulos horizontales están deformados, así que solo se muestran fallos.
    val all = analyzer.evaluate(body, reps)
    val findings = if (scoreView == CameraView.SIDE) all else all.filter { it.verdict != Verdict.GOOD }
    val markers = groupFindings(findings, person.timesMs)

    var inReps = 0
    var unseen = 0
    for (rep in reps) {
        for (i in rep.startIndex..rep.endIndex) {
            inReps++
            if (signal[i] == null || analyzer.rulePoints.any { body.point(i, it) == null }) unseen++
        }
    }
    val unseenFraction = if (inReps == 0) 0f else unseen.toFloat() / inReps

    // Sin saber hacia dónde mira la persona, las reglas con sentido no se evaluaron: la nota no es fiable.
    val base = score(markers, findings, reps.size, unseenFraction, scoreView)
    val score = if (body.facing == 0) base.copy(reliable = false) else base
    return AnalysisOutcome.Ok(reps, markers, score, body.side, body.view, unseenFraction)
}
