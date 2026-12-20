package com.estudiosgym.app.ui.workout

import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.WorkoutComparison
import com.estudiosgym.app.domain.training.formatElapsed
import com.estudiosgym.app.domain.training.formatKg
import kotlin.math.abs

/** Una barra del tonelaje por grupo; [fraction] va de 0 a 1 respecto al grupo que más ha movido. */
data class GroupBar(val group: MuscleGroup, val kg: Double, val fraction: Float)

/** De mayor a menor; los grupos sin tonelaje no salen. */
fun groupBars(byGroup: Map<MuscleGroup, Double>): List<GroupBar> {
    val groups = byGroup.filterValues { it > 0 }
    val max = groups.values.maxOrNull() ?: return emptyList()
    return groups.entries.sortedByDescending { it.value }.map { GroupBar(it.key, it.value, (it.value / max).toFloat()) }
}

/** Mismo formato que el cronómetro del entreno: «52:10», y pasada una hora «1:05:30». */
fun durationText(ms: Long): String = formatElapsed(ms)

fun tonnageText(kg: Double): String = "${formatKg(kg)} kg"

/** Con un decimal: más no dice nada. */
fun densityText(kgPerMinute: Double): String = "${formatKg(Math.round(kgPerMinute * 10) / 10.0)} kg/min"

fun summaryTitle(name: String): String = name.trim().ifEmpty { "Entreno" }

private const val EQUAL = "igual"
private const val MINUS = "−"

private fun signed(positive: Boolean, text: String) = (if (positive) "+" else MINUS) + text

/** Hoy menos la última vez, con signo; lo que redondea a cero es «igual». */
fun comparisonLines(comparison: WorkoutComparison): List<String> {
    val kg = formatKg(abs(comparison.tonnageDeltaKg))
    val tonnage = if (kg == "0") EQUAL else signed(comparison.tonnageDeltaKg > 0, "$kg kg")
    val active = if (abs(comparison.activeDeltaMs) < 1000) EQUAL
    else signed(comparison.activeDeltaMs > 0, formatElapsed(abs(comparison.activeDeltaMs)))
    val sets = if (comparison.setsDelta == 0) EQUAL else signed(comparison.setsDelta > 0, "${abs(comparison.setsDelta)}")
    return listOf("Tonelaje: $tonnage", "Tiempo activo: $active", "Series: $sets")
}
