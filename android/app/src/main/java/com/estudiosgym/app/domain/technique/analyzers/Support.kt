package com.estudiosgym.app.domain.technique.analyzers

import com.estudiosgym.app.domain.technique.Body
import com.estudiosgym.app.domain.technique.Rep
import com.estudiosgym.app.domain.technique.smooth

// Utilidades comunes de los analizadores: series suavizadas, ventanas de tiempo y búsqueda del
// valor visible más cercano. Todas las series tienen un valor por fotograma y `null` donde algún
// punto que usan no es fiable; ninguna regla puntúa un fotograma así.

/** «Arriba» = los fotogramas a ±150 ms del inicio o del fin de la repetición. */
internal const val TOP_WINDOW_MS = 150L

/** Fracción mínima de fotogramas con datos para dar por vista una regla que mira una fase entera. */
internal const val MIN_COVERAGE = 0.6f

/** La serie `f` de cada fotograma de [Body], suavizada con la media móvil de 150 ms. */
internal fun Body.smoothedSeries(f: (Int) -> Float?): List<Float?> = smooth(List(size) { f(it) }, timesMs)

/** Índices de los fotogramas entre [beforeMs] antes y [afterMs] después del instante del fotograma [i]. */
internal fun Body.window(i: Int, beforeMs: Long = TOP_WINDOW_MS, afterMs: Long = TOP_WINDOW_MS): IntRange {
    val t = timesMs[i]
    var lo = i
    while (lo > 0 && timesMs[lo - 1] >= t - beforeMs) lo--
    var hi = i
    while (hi < size - 1 && timesMs[hi + 1] <= t + afterMs) hi++
    return lo..hi
}

/**
 * Los fotogramas de **reposo** de [rep]: alrededor de su inicio y de su fin, es decir, la posición en la
 * que se empieza y se acaba. El nombre viene del peso muerto y la sentadilla («arriba» = de pie); en los
 * ejercicios cuya señal sube (peso muerto, press militar, remo, curl) esa posición es el *suelo* o la
 * posición baja. Para el punto de giro usa `window(rep.turnIndex)`.
 */
internal fun Body.topFrames(rep: Rep): List<Int> = window(rep.startIndex).toList() + window(rep.endIndex).toList()

/** Último índice entre [from] y [to] cuyo instante no pasa de `from + fraction·(to − from)` en tiempo. */
internal fun Body.fractionIndex(from: Int, to: Int, fraction: Float): Int {
    val limit = timesMs[from] + fraction * (timesMs[to] - timesMs[from])
    var i = from
    while (i < to && timesMs[i + 1] <= limit) i++
    return i
}

internal fun List<Float?>.maxOver(r: IntRange): Float? = r.mapNotNull { getOrNull(it) }.maxOrNull()

internal fun List<Float?>.medianOver(indices: Iterable<Int>): Float? {
    val v = indices.mapNotNull { getOrNull(it) }.sorted()
    if (v.isEmpty()) return null
    val mid = v.size / 2
    return if (v.size % 2 == 1) v[mid] else (v[mid - 1] + v[mid]) / 2f
}

internal fun List<Float?>.meanOver(indices: Iterable<Int>): Float? {
    val v = indices.mapNotNull { getOrNull(it) }
    return if (v.isEmpty()) null else v.sum() / v.size
}

/** Índice del fotograma con dato más cercano a [i] dentro de [r] (a igual distancia, el anterior). */
internal fun List<Float?>.nearestIndex(i: Int, r: IntRange): Int? {
    for (d in 0..maxOf(i - r.first, r.last - i)) {
        val before = i - d
        if (before in r && getOrNull(before) != null) return before
        val after = i + d
        if (after in r && getOrNull(after) != null) return after
    }
    return null
}

/** Resta elemento a elemento; `null` si falta alguno de los dos. */
internal fun List<Float?>.minusSeries(other: List<Float?>): List<Float?> =
    indices.map { i -> val a = this[i]; val b = other[i]; if (a != null && b != null) a - b else null }

/** Fracción de fotogramas de [r] con dato. */
internal fun List<Float?>.coverage(r: IntRange): Float {
    if (r.isEmpty()) return 0f
    return r.count { getOrNull(it) != null }.toFloat() / (r.last - r.first + 1)
}

internal fun List<Float?>.minOver(r: IntRange): Float? = r.mapNotNull { getOrNull(it) }.minOrNull()

/** `(máximo − mínimo, índice del máximo)` de la serie en [r]; `null` si hay datos en menos del 60 % de los fotogramas. */
internal fun List<Float?>.spreadOver(r: IntRange): Pair<Float, Int>? {
    if (coverage(r) < MIN_COVERAGE) return null
    var maxIdx = -1
    var max = 0f
    var min = 0f
    for (i in r) {
        val v = getOrNull(i) ?: continue
        if (maxIdx < 0) { max = v; min = v; maxIdx = i }
        if (v > max) { max = v; maxIdx = i }
        if (v < min) min = v
    }
    return if (maxIdx < 0) null else (max - min) to maxIdx
}

/**
 * Ventana del final de la repetición [repIdx] de [reps], para mirar las posiciones de reposo de «al
 * acabar» (bloqueo, extensión): `endIndex` se marca cuando la señal ya está cerca del reposo, pero la
 * posición final llega algo después, así que se mira hasta [lookaheadMs] más allá (sin pasar del
 * inicio de la repetición siguiente).
 */
internal fun Body.endWindow(reps: List<Rep>, repIdx: Int, lookaheadMs: Long = 500L): IntRange {
    val end = reps[repIdx].endIndex
    val w = window(end, TOP_WINDOW_MS, lookaheadMs)
    val next = reps.getOrNull(repIdx + 1)?.startIndex ?: Int.MAX_VALUE
    return w.first..minOf(w.last, maxOf(end, next - 1))
}

/**
 * Fotogramas consecutivos alrededor de [turn] cuyo valor en [series] dista como mucho [band] del de
 * [turn] (el tramo «parado» del fondo o de la cima). Se corta en el primer hueco de datos.
 */
internal fun List<Float?>.bandAround(turn: Int, band: Float): IntRange? {
    val ref = getOrNull(turn) ?: return null
    var lo = turn
    while (lo > 0 && getOrNull(lo - 1)?.let { kotlin.math.abs(it - ref) <= band } == true) lo--
    var hi = turn
    while (hi < size - 1 && getOrNull(hi + 1)?.let { kotlin.math.abs(it - ref) <= band } == true) hi++
    return lo..hi
}

/** Primer índice entre [from] y [to] cuyo instante no es anterior a [timeMs]. */
internal fun Body.firstIndexAtOrAfter(timeMs: Long, from: Int, to: Int): Int {
    var i = from
    while (i < to && timesMs[i] < timeMs) i++
    return i
}

/**
 * Rango de la repetición [repIdx] ampliado [padMs] por cada lado (sin entrar en las vecinas): la
 * repetición se marca cuando la señal ya se ha movido un cuarto de la amplitud mínima, así que el
 * balanceo del torso del primer y el último tramo quedaría fuera de `startIndex..endIndex`.
 */
internal fun Body.paddedRange(reps: List<Rep>, repIdx: Int, padMs: Long = 300L): IntRange {
    val rep = reps[repIdx]
    val floor = if (repIdx > 0) reps[repIdx - 1].endIndex else 0
    val ceil = reps.getOrNull(repIdx + 1)?.startIndex ?: (size - 1)
    var lo = rep.startIndex
    while (lo > floor && timesMs[lo - 1] >= timesMs[rep.startIndex] - padMs) lo--
    var hi = rep.endIndex
    while (hi < ceil && timesMs[hi + 1] <= timesMs[rep.endIndex] + padMs) hi++
    return lo..hi
}
