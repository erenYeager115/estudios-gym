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

/** Los fotogramas «de arriba» de [rep]: alrededor de su inicio y de su fin. */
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
