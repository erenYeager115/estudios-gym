package com.estudiosgym.app.domain.technique

/**
 * Forma de la señal de una repetición.
 * DOWN_UP: la señal baja y vuelve (cadera en la sentadilla).
 * UP_DOWN: la señal sube y vuelve (muñeca en el curl).
 */
enum class RepShape { DOWN_UP, UP_DOWN }

/**
 * Una repetición: [number] desde 1; [turnIndex] es el fondo (o el punto más alto en UP_DOWN).
 * Los índices son posiciones en la señal original.
 */
data class Rep(val number: Int, val startIndex: Int, val turnIndex: Int, val endIndex: Int)

/** Hueco máximo de fotogramas perdidos que se salva sin cortar la repetición. */
private const val MAX_BRIDGED_GAP_MS = 300L

/** Fracción de la amplitud mínima que hay que alejarse de la base para empezar o acabar. */
private const val TRIGGER_FRACTION = 0.25f

/** Tiempo del principio del vídeo en el que se mide la posición inicial. */
private const val BASELINE_WINDOW_MS = 3000L

/**
 * Detecta repeticiones en [signal] (un valor por fotograma, `null` si no se vio).
 *
 * - Se suaviza la señal; en UP_DOWN se invierte para tratarla siempre como DOWN_UP.
 * - La base es la mediana del 20 % de valores más altos de los primeros segundos.
 * - Una repetición empieza al bajar de la base más de `0,25·minAmplitude`, su giro es el
 *   mínimo y acaba al volver por encima de ese umbral.
 * - Vale si la profundidad alcanzada es ≥ [minAmplitude] y dura ≥ [minDurationMs].
 * - Los huecos de hasta 300 ms se salvan; un hueco mayor en mitad de una repetición la
 *   descarta (decisión conservadora: no se puntúa lo que no se vio entero).
 * - Una repetición sin terminar al final, o ya empezada al principio, se descarta.
 * - Con [minAmplitude] ≤ 0 (cuerpo no visto) no hay repeticiones.
 */
fun detectReps(
    signal: List<Float?>,
    timesMs: LongArray,
    shape: RepShape,
    minAmplitude: Float,
    minDurationMs: Long = 600,
): List<Rep> {
    if (minAmplitude <= 0f || signal.isEmpty() || timesMs.size < signal.size) return emptyList()

    val sign = if (shape == RepShape.DOWN_UP) 1f else -1f
    val s = smooth(signal.map { v -> v?.let { it * sign } }, timesMs)
    val valid = s.indices.filter { s[it] != null }
    if (valid.isEmpty()) return emptyList()

    // Base: mediana del 20 % de valores más altos de la posición inicial.
    val t0 = timesMs[valid.first()]
    val initial = valid.filter { timesMs[it] - t0 <= BASELINE_WINDOW_MS }.map { s[it]!! }.sorted()
    val topCount = maxOf(1, initial.size / 5)
    val top = initial.takeLast(topCount)
    val base = top[top.size / 2].let { if (top.size % 2 == 1) it else (top[top.size / 2 - 1] + it) / 2f }
    val threshold = base - TRIGGER_FRACTION * minAmplitude

    val reps = ArrayList<Rep>()
    // Solo se empieza una repetición tras haber visto la señal por encima del umbral.
    var armed = false
    var inRep = false
    var start = -1
    var turn = -1
    var prev = -1 // último fotograma válido visto

    for (i in valid) {
        val v = s[i]!!
        if (prev >= 0 && timesMs[i] - timesMs[prev] > MAX_BRIDGED_GAP_MS) {
            // Hueco largo: lo que estuviera en marcha se descarta y se vuelve a esperar arriba.
            inRep = false
            armed = false
        }
        if (!inRep) {
            if (v >= threshold) {
                armed = true
            } else if (armed) {
                inRep = true
                armed = false
                start = prev.takeIf { it >= 0 } ?: i
                turn = i
            }
        } else {
            if (v < s[turn]!!) turn = i
            if (v >= threshold) {
                val depth = base - s[turn]!!
                if (depth >= minAmplitude && timesMs[i] - timesMs[start] >= minDurationMs) {
                    reps.add(Rep(reps.size + 1, start, turn, i))
                }
                inRep = false
                armed = true
            }
        }
        prev = i
    }
    return reps
}
