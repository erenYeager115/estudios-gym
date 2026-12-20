package com.estudiosgym.app.domain.training

import kotlin.math.floor

/** Los discos que se suponen disponibles de fábrica (kg, de mayor a menor). */
val DEFAULT_PLATES_KG = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)

/** Los discos entre los que el usuario puede elegir cuáles tiene (kg, de mayor a menor). */
val PLATE_CHOICES_KG = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 1.0, 0.5)

/** Por encima de este peso la calculadora no hace cuentas: se enseña hasta donde llega (nunca listas enormes). */
const val MAX_PLATE_TARGET_KG = 1000.0

/** Tope de discos a cada lado: una barra no admite más y evita listas inmensas con discos diminutos. */
const val MAX_PLATES_PER_SIDE = 100

private const val EPSILON = 1e-9

/** Lo que sale de la calculadora de discos. */
sealed interface PlateResult {
    /** Se llega justo: los discos de un lado, de mayor a menor. */
    data class Exact(val perSide: List<Double>) : PlateResult

    /** No se llega justo: los discos de un lado y lo que pesaría de verdad ([totalKg], barra incluida). */
    data class Closest(val perSide: List<Double>, val totalKg: Double) : PlateResult

    /** El peso pedido es menor que el de la barra. */
    data object BelowBar : PlateResult
}

private fun cleanKg(value: Double) = Math.round(value * 100) / 100.0

/**
 * Los discos que van a cada lado de la barra para llegar a [targetKg]: voraz, de mayor a menor, con tantos discos
 * de cada tipo como haga falta. Si no se llega justo, devuelve el peso alcanzable más cercano (a igualdad, el más ligero).
 * Nunca falla: pesos absurdos, discos raros o sin discos dan un resultado acotado.
 */
fun platesPerSide(targetKg: Double, barKg: Double, plates: List<Double>): PlateResult {
    if (targetKg.isNaN() || targetKg < barKg - EPSILON) return PlateResult.BelowBar
    val usable = plates.filter { it.isFinite() && it > 0 }.distinct().sortedDescending()
    val tooHeavy = targetKg > MAX_PLATE_TARGET_KG
    val goal = if (tooHeavy) MAX_PLATE_TARGET_KG else targetKg

    var rest = (goal - barKg) / 2
    val perSide = mutableListOf<Double>()
    for (plate in usable) {
        val room = MAX_PLATES_PER_SIDE - perSide.size
        if (room <= 0) break
        val count = floor((rest + EPSILON) / plate).toInt().coerceIn(0, room)
        repeat(count) { perSide += plate }
        rest -= count * plate
    }
    val lowerKg = cleanKg(barKg + 2 * perSide.sum())
    if (rest <= EPSILON && !tooHeavy) return PlateResult.Exact(perSide)

    // No se llega justo: o se queda corto (lo que se ha cargado) o se pasa con un disco más pequeño.
    val smallest = usable.lastOrNull()
    if (smallest != null && perSide.size < MAX_PLATES_PER_SIDE) {
        val upperKg = cleanKg(lowerKg + 2 * smallest)
        if (upperKg - goal < goal - lowerKg - EPSILON) return PlateResult.Closest(perSide + smallest, upperKg)
    }
    return PlateResult.Closest(perSide, lowerKg)
}

/**
 * Tabla de porcentajes de un 1RM estimado: del 50 al 95 % de 5 en 5. Cada peso se lleva a lo que se puede cargar:
 * la barra ([barKg]) más múltiplos de [step] (dos discos mínimos), sin bajar nunca de la barra.
 * Vacía si el 1RM o el paso no son números válidos.
 */
fun percentTable(oneRmKg: Double, step: Double, barKg: Double = 0.0): List<Pair<Int, Double>> {
    if (!oneRmKg.isFinite() || oneRmKg <= 0 || !step.isFinite() || step <= 0 || !barKg.isFinite()) return emptyList()
    return (50..95 step 5).map { percent ->
        val load = oneRmKg * percent / 100 - barKg
        val kg = if (load <= 0) barKg else barKg + Math.round(load / step) * step
        percent to cleanKg(kg)
    }
}
