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

private const val UNIT_KG = 0.25

/**
 * Los discos que van a cada lado de la barra para llegar a [targetKg], con tantos discos de cada tipo como haga falta.
 * Si se llega justo, [PlateResult.Exact] con los menos discos posibles (de mayor a menor); si no, el peso alcanzable más
 * cercano (a igualdad, el más ligero). Se busca de forma exacta en unidades de 0,25 kg; si algún disco no es múltiplo
 * de 0,25 kg se usa el método voraz. Nunca falla: pesos absurdos, discos raros o sin discos dan un resultado acotado.
 */
fun platesPerSide(targetKg: Double, barKg: Double, plates: List<Double>): PlateResult {
    if (targetKg.isNaN() || targetKg < barKg - EPSILON) return PlateResult.BelowBar
    val usable = plates.filter { it.isFinite() && it > 0 }.distinct().sortedDescending()
    val tooHeavy = targetKg > MAX_PLATE_TARGET_KG
    val goal = if (tooHeavy) MAX_PLATE_TARGET_KG else targetKg

    val perSide: List<Double>
    val restKg: Double
    val searched = usable.all { isUnitMultiple(it) }
    if (searched) {
        val found = searchPlates(usable, (goal - barKg) / 2 / UNIT_KG)
        perSide = found.first
        restKg = found.second
    } else {
        val greedy = greedyPlates(usable, (goal - barKg) / 2)
        perSide = greedy.first
        restKg = greedy.second
    }
    val lowerKg = cleanKg(barKg + 2 * perSide.sum())
    if (restKg <= EPSILON && !tooHeavy) return PlateResult.Exact(perSide)
    // Solo con el método voraz (la búsqueda ya elige el más cercano) se mira si pasarse con el disco más pequeño queda más cerca.
    val smallest = usable.lastOrNull()
    if (!searched && restKg > EPSILON && smallest != null && perSide.size < MAX_PLATES_PER_SIDE) {
        val upperKg = cleanKg(lowerKg + 2 * smallest)
        if (upperKg - goal < goal - lowerKg - EPSILON) return PlateResult.Closest(perSide + smallest, upperKg)
    }
    return PlateResult.Closest(perSide, lowerKg)
}

private fun isUnitMultiple(plate: Double): Boolean {
    val units = plate / UNIT_KG
    return Math.abs(units - Math.rint(units)) < 1e-9
}

/**
 * Búsqueda exacta (mínimo de discos, tope [MAX_PLATES_PER_SIDE]) del peso por lado [restUnits] (en unidades de 0,25 kg,
 * puede no ser entero). Devuelve los discos y lo que queda sin cubrir en kg: 0 si se llega justo; si no, se elige el
 * alcanzable más cercano por debajo o por encima (a igualdad, el más ligero) y el resto se da como 1.0 (no exacto).
 */
private fun searchPlates(plates: List<Double>, restUnits: Double): Pair<List<Double>, Double> {
    val units = plates.map { Math.rint(it / UNIT_KG).toInt() }
    val goalUnits = Math.max(0.0, restUnits)
    val limit = Math.ceil(goalUnits - 1e-6).toInt() + (units.maxOrNull() ?: 0) + 1
    val inf = Int.MAX_VALUE / 2
    val n = plates.size
    // cost[i][u]: lo mejor para llegar a u con los discos i.. (menos discos y, a igualdad, menos tipos distintos).
    val cost = Array(n + 1) { IntArray(limit + 1) { inf } }
    val take = Array(n) { IntArray(limit + 1) }
    cost[n][0] = 0
    for (i in n - 1 downTo 0) {
        for (u in 0..limit) {
            var best = cost[i + 1][u]
            var bestK = 0
            var k = 1
            while (k * units[i] <= u && k <= MAX_PLATES_PER_SIDE) {
                val prev = cost[i + 1][u - k * units[i]]
                if (prev < inf) {
                    val c = prev + k * 100 + 1
                    if (c < best && c / 100 <= MAX_PLATES_PER_SIDE) { best = c; bestK = k }
                }
                k++
            }
            cost[i][u] = best
            take[i][u] = bestK
        }
    }
    fun reachable(u: Int) = u in 0..limit && cost[0][u] < inf
    val exactU = Math.rint(goalUnits).toInt()
    val exact = Math.abs(goalUnits - exactU) < 1e-6 && reachable(exactU)
    val chosen = if (exact) exactU else {
        val lowerU = (Math.floor(goalUnits + 1e-6).toInt() downTo 0).firstOrNull { reachable(it) } ?: 0
        val upperU = (Math.ceil(goalUnits - 1e-6).toInt()..limit).firstOrNull { reachable(it) }
        if (upperU != null && (upperU - goalUnits) < (goalUnits - lowerU) - 1e-6) upperU else lowerU
    }
    val list = mutableListOf<Double>()
    var u = chosen
    for (i in 0 until n) {
        val k = take[i][u]
        repeat(k) { list += plates[i] }
        u -= k * units[i]
    }
    // Los discos ya van de mayor a menor (se recorren en ese orden).
    return list to (if (exact) 0.0 else 1.0)
}

private fun greedyPlates(plates: List<Double>, restKg: Double): Pair<List<Double>, Double> {
    var rest = restKg
    val perSide = mutableListOf<Double>()
    for (plate in plates) {
        val room = MAX_PLATES_PER_SIDE - perSide.size
        if (room <= 0) break
        val count = floor((rest + EPSILON) / plate).toInt().coerceIn(0, room)
        repeat(count) { perSide += plate }
        rest -= count * plate
    }
    return perSide to rest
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
