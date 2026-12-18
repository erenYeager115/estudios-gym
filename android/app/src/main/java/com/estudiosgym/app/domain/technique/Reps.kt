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

/** Fracción de la amplitud mínima que hay que alejarse de la posición alta para empezar o acabar. */
private const val TRIGGER_FRACTION = 0.25f

/** Fracción de la profundidad de la propia repetición que hay que recuperar para darla por terminada. */
private const val RETURN_FRACTION = 0.75f

/** Tras un hueco, cuánto hay que esperar y cuánto se mira atrás para volver a fijar la posición alta. */
private const val REARM_MIN_MS = 300L
private const val REARM_WINDOW_MS = 1500L

/** Tiempo del principio del vídeo en el que se mide la posición inicial (solo para armarse la primera vez). */
private const val BASELINE_WINDOW_MS = 3000L

/**
 * Detecta repeticiones en [signal] (un valor por fotograma, `null` si no se vio).
 *
 * - Se suaviza la señal; en UP_DOWN se invierte para tratarla siempre como DOWN_UP.
 * - La posición alta de referencia es adaptativa: el máximo de la señal desde que acabó la
 *   repetición anterior (la primera vez se arma al ver la señal cerca de la mediana del 20 % más
 *   alto de los primeros 3 s). Así una posición alta que cambia algo de una repetición a otra
 *   no hace perder repeticiones.
 * - Una repetición empieza al bajar de esa posición más de `0,25·minAmplitude` (histéresis), su giro
 *   es el mínimo y acaba al volver a menos de `0,25·minAmplitude` de su propio nivel de salida, o,
 *   si no llega, al recuperar el 75 % de su propia profundidad y volver a bajar más de
 *   `0,25·minAmplitude` (un retroceso real): entonces acaba en su punto más alto. Un tramo lento o una
 *   meseta sin retroceso no la acaba antes de tiempo. Consecuencia: con un retroceso a mitad de subida el
 *   fin de la repetición queda ANTES del bloqueo real, y las reglas que miran «después del fin» (p. ej.
 *   500 ms tras el fin en el bloqueo de la sentadilla o la banca) ven el resto de la subida.
 * - Tras un hueco largo la posición alta se vuelve a fijar con el máximo de los últimos 1,5 s (esperando
 *   300 ms), no con la de antes del hueco: si la posición alta ha cambiado, no se pierden las siguientes.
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

    // Posición alta inicial: mediana del 20 % de valores más altos de los primeros segundos.
    val t0 = timesMs[valid.first()]
    val initial = valid.filter { timesMs[it] - t0 <= BASELINE_WINDOW_MS }.map { s[it]!! }.sorted()
    val topCount = maxOf(1, initial.size / 5)
    val top0 = initial.takeLast(topCount)
    val base = top0[top0.size / 2].let { if (top0.size % 2 == 1) it else (top0[top0.size / 2 - 1] + it) / 2f }
    val trigger = TRIGGER_FRACTION * minAmplitude

    val reps = ArrayList<Rep>()
    var armed = false
    var top = 0f          // posición alta de referencia (solo vale si armed)
    var armRef = base     // con qué valor se arma la primera vez
    var rearm = false     // armándose tras un hueco largo
    var gapEndMs = 0L
    var inRep = false
    var start = -1
    var startLevel = 0f
    var turn = -1
    var reachedHigh = false
    var peakIdx = -1
    var prev = -1 // último fotograma válido visto

    fun finish(end: Int) {
        val depth = startLevel - s[turn]!!
        if (depth >= minAmplitude && timesMs[end] - timesMs[start] >= minDurationMs) {
            reps.add(Rep(reps.size + 1, start, turn, end))
        }
        inRep = false
        armed = true
        top = s[end]!!
        armRef = top
        rearm = false
    }

    for (i in valid) {
        val v = s[i]!!
        if (prev >= 0 && timesMs[i] - timesMs[prev] > MAX_BRIDGED_GAP_MS) {
            // Hueco largo: lo que estuviera en marcha se descarta y se vuelve a esperar arriba.
            inRep = false
            armed = false
            rearm = true
            gapEndMs = timesMs[i]
        }
        if (!inRep) {
            if (!armed) {
                if (rearm) {
                    if (timesMs[i] - gapEndMs >= REARM_MIN_MS) {
                        var recent = v
                        var k = i - 1
                        while (k >= 0 && timesMs[i] - timesMs[k] <= REARM_WINDOW_MS && timesMs[k] >= gapEndMs) {
                            s[k]?.let { if (it > recent) recent = it }
                            k--
                        }
                        if (v >= recent - trigger) { armed = true; top = v; rearm = false }
                    }
                } else if (v >= armRef - trigger) { armed = true; top = v }
            } else {
                if (v > top) top = v
                if (v < top - trigger) {
                    inRep = true
                    start = prev.takeIf { it >= 0 } ?: i
                    startLevel = top
                    turn = i
                    reachedHigh = false
                    peakIdx = -1
                }
            }
        } else {
            if (v < s[turn]!!) {
                turn = i
                reachedHigh = false
                peakIdx = -1
            }
            val depth = startLevel - s[turn]!!
            if (v >= startLevel - trigger) {
                finish(i)
            } else if (reachedHigh && peakIdx >= 0 && v < s[peakIdx]!! - trigger) {
                finish(peakIdx)
                // Este fotograma ya es parte de una bajada nueva.
                if (v < top - trigger) {
                    inRep = true
                    start = peakIdx
                    startLevel = top
                    turn = i
                    reachedHigh = false
                    peakIdx = -1
                }
            } else if (v >= s[turn]!! + RETURN_FRACTION * depth) {
                // Ha recuperado casi todo lo que bajó: acaba en su punto más alto.
                reachedHigh = true
                if (peakIdx < 0 || v > s[peakIdx]!!) peakIdx = i
            }
        }
        prev = i
    }
    return reps
}
