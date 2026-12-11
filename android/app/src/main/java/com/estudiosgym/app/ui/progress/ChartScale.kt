package com.estudiosgym.app.ui.progress

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** El eje vertical de una gráfica: [ticks] va de [min] a [max] a pasos iguales. */
data class AxisRange(val min: Double, val max: Double, val ticks: List<Double>)

private const val MAX_INTERVALS = 5
private const val EPSILON = 1e-9

/**
 * Un eje con números redondos (1, 2, 2,5 o 5 por una potencia de diez) que cubre [values], con
 * entre 3 y 6 marcas y siempre con algo de altura, aunque no haya datos o sean todos iguales.
 * Si los datos son enteros, las marcas también; si no, van como poco de 0,5 en 0,5.
 */
fun axisRange(values: List<Double>, includeZero: Boolean = false): AxisRange {
    var low = values.minOrNull() ?: 0.0
    var high = values.maxOrNull() ?: 1.0
    if (includeZero) {
        low = minOf(low, 0.0)
        high = max(high, 0.0)
    }
    if (high - low < EPSILON) {
        val pad = max(abs(high) * 0.05, 1.0)
        // Lo que se mide aquí no baja de cero.
        low = if (low >= 0) max(low - pad, 0.0) else low - pad
        high += pad
    }
    val whole = values.all { it % 1 == 0.0 }
    var magnitude = 10.0.pow(floor(log10((high - low) / MAX_INTERVALS)))
    while (true) {
        for (factor in doubleArrayOf(1.0, 2.0, 2.5, 5.0)) {
            val step = factor * magnitude
            if (if (whole) step % 1 != 0.0 else step < 0.5) continue
            val first = floor(low / step + EPSILON).toLong()
            val last = ceil(high / step - EPSILON).toLong()
            if (last - first > MAX_INTERVALS) continue
            val ticks = (first..max(last, first + 2)).map { it * step }
            return AxisRange(ticks.first(), ticks.last(), ticks)
        }
        magnitude *= 10
    }
}

/** Dónde cae [date] entre [first] (0) y [last] (1), en proporción al tiempo. Con un solo día, en medio. */
fun timeFraction(date: LocalDate, first: LocalDate, last: LocalDate): Float {
    val span = ChronoUnit.DAYS.between(first, last)
    return if (span <= 0) 0.5f else ChronoUnit.DAYS.between(first, date).toFloat() / span
}
