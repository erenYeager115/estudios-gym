package com.estudiosgym.app.domain.training

import java.math.BigDecimal
import java.math.RoundingMode

private val DECIMAL = Regex("""\d{1,3}(\.\d{1,2})?""")
private val INTEGER = Regex("""\d{1,3}""")

const val MAX_WEIGHT_KG = 500.0
const val MAX_REPS = 100
const val MAX_SECONDS = 600

fun parseWeight(text: String): Double? = text.trim().replace(',', '.')
    .takeIf(DECIMAL::matches)?.toDouble()?.takeIf { it <= MAX_WEIGHT_KG }

fun parseReps(text: String): Int? = text.trim().takeIf(INTEGER::matches)?.toInt()?.takeIf { it <= MAX_REPS }

fun parseSeconds(text: String): Int? = text.trim().takeIf(INTEGER::matches)?.toInt()?.takeIf { it <= MAX_SECONDS }

/** 62.5 -> "62,5"; 60.0 -> "60". */
fun formatKg(value: Double): String {
    val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
    return if (rounded.signum() == 0) "0" else rounded.stripTrailingZeros().toPlainString().replace('.', ',')
}

/** 150 -> "2:30". */
fun formatClock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** «60 kg × 10, 10, 8», «40, 35 s»… Sin las series de calentamiento. */
fun describeSets(sets: List<SetLog>, measure: Measure): String {
    val work = sets.filter { !it.warmup }
    if (work.isEmpty()) return ""
    val seconds = measure == Measure.SECONDS
    return when {
        work.all { it.weightKg == 0.0 } -> work.joinToString { "${it.reps}" } + if (seconds) " s" else " reps"
        work.distinctBy { it.weightKg }.size == 1 ->
            "${formatKg(work[0].weightKg)} kg × " + work.joinToString { "${it.reps}" } + if (seconds) " s" else ""
        else -> work.joinToString(" · ") { "${formatKg(it.weightKg)} kg × ${it.reps}" + if (seconds) " s" else "" }
    }
}
