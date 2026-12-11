package com.estudiosgym.app.domain.progress

import com.estudiosgym.app.domain.training.Sex
import kotlin.math.exp
import kotlin.math.ln
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Lift { SQUAT, BENCH, DEADLIFT }

private const val MAX_PERCENTILE = 99.99

/** Cada fila es [peso corporal, mediana en kg, sigma], ordenadas por peso corporal. */
@Serializable
internal data class AgeBand(
    val maxAge: Int,
    @SerialName("M") val male: Map<Lift, List<List<Double>>>,
    @SerialName("F") val female: Map<Lift, List<List<Double>>>,
)

@Serializable
internal data class StandardsFile(val source: String, val ageBands: List<AgeBand>)

private data class LogNormal(val median: Double, val sigma: Double)

/**
 * La fuerza de quien entrena por sexo, edad y peso corporal (`assets/rank_standards.json`,
 * generado con `tools/rangos/`). Solo admite [Sex.MALE] o [Sex.FEMALE].
 */
class Standards internal constructor(private val file: StandardsFile) {
    val source: String get() = file.source

    /** Porcentaje (0..99.99) de quienes levantan menos que [oneRmKg]. */
    fun percentile(lift: Lift, sex: Sex, age: Int, bodyKg: Double, oneRmKg: Double): Double {
        val (median, sigma) = distribution(lift, sex, age, bodyKg)
        if (oneRmKg <= 0) return 0.0
        return (100 * normalCdf(ln(oneRmKg / median) / sigma)).coerceIn(0.0, MAX_PERCENTILE)
    }

    /** Inversa de [percentile]: los kilos que hacen falta para llegar a [percentile]. */
    fun weightAt(lift: Lift, sex: Sex, age: Int, bodyKg: Double, percentile: Double): Double {
        val (median, sigma) = distribution(lift, sex, age, bodyKg)
        if (percentile <= 0) return 0.0
        return median * exp(sigma * normalQuantile(percentile.coerceAtMost(MAX_PERCENTILE) / 100))
    }

    /** Interpola entre las anclas de peso; fuera de ellas se queda con la del extremo. */
    private fun distribution(lift: Lift, sex: Sex, age: Int, bodyKg: Double): LogNormal {
        require(sex != Sex.UNSPECIFIED) { "La tabla de referencia necesita hombre o mujer" }
        val band = file.ageBands.firstOrNull { age <= it.maxAge } ?: file.ageBands.last()
        val rows = (if (sex == Sex.MALE) band.male else band.female).getValue(lift)
        val next = rows.indexOfFirst { it[0] >= bodyKg }
        if (next == 0) return rows.first().toLogNormal()
        if (next == -1) return rows.last().toLogNormal()
        val (lowKg, lowMedian, lowSigma) = rows[next - 1]
        val (highKg, highMedian, highSigma) = rows[next]
        val share = (bodyKg - lowKg) / (highKg - lowKg)
        return LogNormal(lowMedian + (highMedian - lowMedian) * share, lowSigma + (highSigma - lowSigma) * share)
    }

    private fun List<Double>.toLogNormal() = LogNormal(this[1], this[2])
}

fun parseStandards(json: String): Standards = Standards(Json.decodeFromString<StandardsFile>(json))
