package com.estudiosgym.app.domain.technique

/** Si un hallazgo es un fallo o un acierto. */
enum class Verdict { GOOD, FAULT }

/**
 * Un hallazgo de una regla en una repetición.
 * [severity]: 1 a 3 (0 en GOOD). [magnitude]: cuánto se pasa del umbral, para elegir la repetición más clara.
 */
data class Finding(
    val code: String,
    val verdict: Verdict,
    val severity: Int,
    val rep: Int,
    val frameIndex: Int,
    val magnitude: Float,
)

/** Un marcador para la línea de tiempo: un fallo (o acierto) en su repetición más clara. */
data class Marker(
    val code: String,
    val verdict: Verdict,
    val severity: Int,
    val rep: Int,
    val frameIndex: Int,
    val timeMs: Long,
    val alsoInReps: List<Int>,
)

/**
 * Agrupa los hallazgos: un marcador por código de fallo, en la repetición de mayor magnitud
 * (si empatan, la primera), con las demás repeticiones afectadas en `alsoInReps`; como mucho
 * [maxGood] aciertos (un marcador por código, los de mayor magnitud). Orden por tiempo.
 */
fun groupFindings(findings: List<Finding>, timesMs: LongArray, maxGood: Int = 2): List<Marker> {
    fun marker(group: List<Finding>): Marker {
        val best = group.reduce { a, b -> if (b.magnitude > a.magnitude) b else a }
        val also = group.map { it.rep }.filter { it != best.rep }.distinct().sorted()
        return Marker(
            code = best.code,
            verdict = best.verdict,
            severity = best.severity,
            rep = best.rep,
            frameIndex = best.frameIndex,
            timeMs = timesMs[best.frameIndex],
            alsoInReps = also,
        )
    }

    val faults = findings.filter { it.verdict == Verdict.FAULT }
        .groupBy { it.code }.values.map(::marker)
    val goods = findings.filter { it.verdict == Verdict.GOOD }
        .groupBy { it.code }.values
        .sortedByDescending { g -> g.maxOf { it.magnitude } }
        .take(maxGood).map(::marker)
    return (faults + goods).sortedBy { it.timeMs }
}
