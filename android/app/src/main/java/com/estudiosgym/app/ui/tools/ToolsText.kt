package com.estudiosgym.app.ui.tools

import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.PlateResult
import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.parseWeight

/** Lo que enseña la calculadora de discos: un título, los discos de un lado y una nota con el total. */
data class PlatesText(val title: String, val perSide: List<String>, val note: String)

fun kgText(value: Double) = "${formatKg(value)} kg"

/** El paso de redondeo es de dos discos (uno por lado): con el disco más pequeño de 5 kg o más es de 10 kg o más. */
const val COARSE_STEP_KG = 10.0

/** Aviso cuando el disco más pequeño real hace que las sugerencias de barra suban a saltos grandes; null si no hace falta. */
fun coarseStepNote(settings: TrainingSettings): String? {
    val step = settings.barbellStepKg
    if (step < COARSE_STEP_KG) return null
    return "Con tu disco más pequeño de ${kgText(settings.smallestAvailableKg)}, las sugerencias de barra suben de ${formatKg(step)} en ${formatKg(step)} kg."
}

fun percentLabel(percent: Int) = "$percent %"

/** «3 × 25 kg», «1 × 10 kg»…: los discos de un lado agrupados (llegan ordenados de mayor a menor). */
fun groupPlates(perSide: List<Double>): List<String> =
    perSide.groupingBy { it }.eachCount().entries.map { (plate, count) -> "$count × ${kgText(plate)}" }

/** Por qué no se puede calcular con lo escrito, o null si es un peso válido. */
fun weightInputError(text: String): String? = when {
    text.isBlank() -> "Escribe el peso total que quieres cargar, barra incluida."
    parseWeight(text) == null ->
        "Escribe un peso válido: un número de hasta ${formatKg(MAX_WEIGHT_KG)} kg, con coma para los decimales."
    else -> null
}

/** Los textos de un resultado de [com.estudiosgym.app.domain.training.platesPerSide]. */
fun platesText(result: PlateResult, targetKg: Double, barKg: Double): PlatesText = when (result) {
    PlateResult.BelowBar -> PlatesText(
        "Menos que la barra", emptyList(),
        "La barra pesa ${kgText(barKg)}. Escribe un peso de ${kgText(barKg)} o más.",
    )
    is PlateResult.Exact ->
        if (result.perSide.isEmpty()) PlatesText("Solo la barra", emptyList(), "Pesa ${kgText(barKg)}: no hace falta ningún disco.")
        else PlatesText(
            "Por cada lado", groupPlates(result.perSide),
            "Total: ${kgText(targetKg)} = barra de ${kgText(barKg)} + 2 × ${kgText(result.perSide.sum())}.",
        )
    is PlateResult.Closest -> {
        val diff = result.totalKg - targetKg
        val off = "${kgText(Math.abs(diff))} ${if (diff < 0) "menos" else "más"}"
        PlatesText(
            "No se puede cargar justo ${kgText(targetKg)} con tus discos", groupPlates(result.perSide),
            if (result.perSide.isEmpty()) "Lo más cercano es ${kgText(result.totalKg)} ($off): solo la barra, sin discos."
            else "Lo más cercano es ${kgText(result.totalKg)} ($off). " +
                "Total: barra de ${kgText(barKg)} + 2 × ${kgText(result.perSide.sum())}.",
        )
    }
}
