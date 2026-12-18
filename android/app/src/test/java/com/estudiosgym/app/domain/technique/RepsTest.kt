package com.estudiosgym.app.domain.technique

import kotlin.math.PI
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepsTest {

    private val stepMs = 100L

    private fun times(n: Int) = LongArray(n) { it * stepMs }

    /** Coseno de [cycles] ciclos de [perCycle] muestras: empieza y acaba arriba (valor 1). */
    private fun cosine(cycles: Int, perCycle: Int = 20): List<Float?> =
        List(cycles * perCycle + 1) { cos(2.0 * PI * it / perCycle).toFloat() }

    private fun detect(
        signal: List<Float?>,
        shape: RepShape = RepShape.DOWN_UP,
        minAmplitude: Float = 0.3f,
    ) = detectReps(signal, times(signal.size), shape, minAmplitude)

    @Test
    fun fiveCleanSquatsGiveFiveReps() {
        val reps = detect(cosine(5))
        assertEquals(5, reps.size)
        assertEquals(listOf(1, 2, 3, 4, 5), reps.map { it.number })
        for (r in reps) {
            assertTrue(r.startIndex < r.turnIndex && r.turnIndex < r.endIndex)
        }
        // El fondo de cada ciclo está en la mitad: 10, 30, 50...
        assertEquals(listOf(10, 30, 50, 70, 90), reps.map { it.turnIndex })
    }

    @Test
    fun smallWobblesAreNotReps() {
        // Reposo arriba con temblor de amplitud 0,1, tres repeticiones y reposo con temblor.
        val wobble = { i: Int -> if (i % 2 == 0) 0.05f else -0.05f }
        val rest = List(30) { 1f + wobble(it) }
        val reps = rest + cosine(3).map { it!! } + rest
        val out = detect(reps)
        assertEquals(3, out.size)
        // Solo temblor: nada.
        assertTrue(detect(rest + rest).isEmpty())
    }

    @Test
    fun pauseAtTheTopDoesNotSplitARep() {
        val oneRep = cosine(1).map { it!! }
        val pause = List(30) { 1f }
        val out = detect(oneRep + pause + oneRep + pause)
        assertEquals(2, out.size)
    }

    @Test
    fun pauseAtTheBottomKeepsTurnAtTheLowestPoint() {
        // Baja, se queda abajo con el punto más bajo en el medio de la pausa, y sube.
        val down = List(10) { 1f - it * 0.2f }                 // 1,0 ... -0,8
        val bottom = listOf(-0.9f, -0.95f, -1f, -0.95f, -0.9f)
        val up = List(10) { -0.8f + it * 0.2f }                // -0,8 ... 1,0
        val signal = List(10) { 1f } + down + bottom + up + List(10) { 1f }
        val out = detect(signal)
        assertEquals(1, out.size)
        assertEquals(10 + 10 + 2, out[0].turnIndex)
    }

    @Test
    fun gapsOfMissingFramesUpTo300msAreBridged() {
        val s = cosine(2).toMutableList()
        // Tres fotogramas perdidos (hueco de 400 ms entre vecinos válidos = 300 ms perdidos
        // más el paso): se hace de forma que la distancia entre válidos sea de 300 ms.
        s[9] = null
        s[10] = null // fondo de la primera repetición
        assertEquals(2, detect(s).size)
    }

    @Test
    fun longerGapsEndTheRep() {
        val s = cosine(2).toMutableList()
        // Hueco largo (700 ms) en mitad de la primera repetición: se descarta; la segunda vale.
        for (i in 7..13) s[i] = null
        val out = detect(s)
        assertEquals(1, out.size)
        assertEquals(1, out[0].number)
        assertTrue(out[0].startIndex >= 20)
    }

    @Test
    fun upDownShapeMirrorsDownUp() {
        val down = detect(cosine(4), RepShape.DOWN_UP)
        val mirrored = detect(cosine(4).map { -it!! }, RepShape.UP_DOWN)
        assertEquals(4, mirrored.size)
        assertEquals(down, mirrored)
    }

    @Test
    fun noMovementGivesNoReps() {
        assertTrue(detect(List(100) { 0.5f }).isEmpty())
        assertTrue(detect(emptyList()).isEmpty())
        assertTrue(detect(List(50) { null }).isEmpty())
        assertTrue(detect(cosine(3), minAmplitude = 0f).isEmpty())
    }

    @Test
    fun halfRepAtTheEndIsDropped() {
        // Dos repeticiones completas y la bajada de una tercera sin terminar.
        val signal = cosine(2).map { it!! } + List(12) { cos(2.0 * PI * (it + 1) / 20).toFloat() }
        val out = detect(signal)
        assertEquals(2, out.size)
    }

    @Test
    fun tooFastMovementIsNotARep() {
        // Ciclos de 400 ms (menos de 600 ms) no son repeticiones.
        val fast = List(41) { cos(2.0 * PI * it / 4).toFloat() }
        assertTrue(detect(fast).isEmpty())
    }

    /** Un ciclo por elemento de [tops]: baja [depth] desde su propia posición alta y vuelve a la siguiente. */
    private fun driftingCycles(tops: List<Float>, depth: Float = 1f, perCycle: Int = 20): List<Float?> {
        val out = ArrayList<Float?>()
        for ((k, top) in tops.withIndex()) {
            val next = tops.getOrElse(k + 1) { top }
            for (j in 0 until perCycle) {
                val phase = 0.5f - 0.5f * cos(2.0 * PI * j / perCycle).toFloat() // 0 arriba, 1 abajo
                val up = top + (next - top) * (j.toFloat() / perCycle) // la posición alta cambia poco a poco
                out.add(up - depth * phase)
            }
        }
        out.add(tops.last())
        return out
    }

    @Test
    fun topPositionDriftingBetweenRepsStillCountsEveryRep() {
        // Cinco repeticiones cuya posición alta difiere ±0,1·minAmplitude (0,03) de una a otra.
        val tops = listOf(1f, 1.03f, 0.97f, 1.03f, 0.97f)
        assertEquals(5, detect(driftingCycles(tops)).size)
        // También cuando la primera es la más alta y las siguientes quedan 0,3·minAmplitude por debajo.
        assertEquals(5, detect(driftingCycles(listOf(1.2f, 1.1f, 1.1f, 1.1f, 1.1f))).size)
    }

    @Test
    fun slowlyDriftingBaselineDoesNotMergeReps() {
        // La posición alta baja 0,07 en cada repetición: acumulada (0,42) supera la amplitud mínima
        // pero cada repetición se cuenta por separado.
        val tops = List(7) { 1f - 0.07f * it }
        val reps = detect(driftingCycles(tops))
        assertEquals(7, reps.size)
        assertTrue(reps.zipWithNext().all { (a, b) -> a.endIndex <= b.startIndex + 1 && a.turnIndex < b.turnIndex })
    }

    private fun ramp(from: Float, to: Float, n: Int): List<Float> = List(n) { from + (to - from) * it / n }

    /** Arriba (1), baja a 0 y sube por [ascent]; luego [tail]. minAmplitude 0,3: profundidad 1. */
    private fun oneRep(ascent: List<Float>, tail: List<Float> = List(10) { 1f }) =
        List(10) { 1f } + ramp(1f, 0f, 10) + List(3) { 0f } + ascent + tail

    @Test
    fun pullbackDuringTheAscentEndsTheRepAtItsHighestPoint() {
        // Sube a 0,85 (más del 75 %), retrocede a 0,65 (> 0,075 hacia abajo) y vuelve a subir.
        // La repetición acaba en el pico (0,85): el retroceso posterior no cuenta como repetición (profundidad 0,2).
        val ascent = ramp(0f, 0.85f, 9) + listOf(0.85f) + ramp(0.85f, 0.65f, 3) + ramp(0.65f, 1f, 6)
        val signal = oneRep(ascent)
        val reps = detect(signal)
        assertEquals(1, reps.size)
        assertEquals(signal.indexOf(0.85f), reps[0].endIndex)
        // El bloqueo real (1,0) llega después del fin: las reglas que miran tras el fin deben verlo.
        assertTrue(signal.indices.first { it > 30 && signal[it] == 1f } > reps[0].endIndex)
    }

    @Test
    fun slowGrindOrPlateauWithoutPullbackDoesNotEndTheRepEarly() {
        // Pasa del 75 % (0,75) y se queda en una meseta que sube muy despacio (0,80 -> 0,84) sin retroceder.
        val ascent = ramp(0f, 0.8f, 8) + ramp(0.8f, 0.84f, 12) + ramp(0.84f, 1f, 4)
        val signal = oneRep(ascent)
        val reps = detect(signal)
        assertEquals(1, reps.size)
        // Acaba al llegar al bloqueo (≥ 0,925), no en la meseta.
        val lockout = signal.indices.first { it > 30 && signal[it]!! >= 0.925f }
        assertEquals(lockout, reps[0].endIndex)
    }

    @Test
    fun normalRepEndsAtTheLockoutNotAtThe75PercentPoint() {
        // La subida pasa por 0,8 y 0,9 (≥ 75 %) y llega a 1 sin retroceso: acaba en el 1.
        val signal = oneRep(ramp(0f, 1f, 10))
        val reps = detect(signal)
        assertEquals(1, reps.size)
        val lockout = signal.indices.first { it > 30 && signal[it]!! >= 0.925f }
        assertEquals(lockout, reps[0].endIndex)
    }

    @Test
    fun topDriftingBelowAfterAGapStillCountsLaterReps() {
        // Dos repeticiones, un hueco de 800 ms arriba y después la posición alta es 0,15 (0,5·minAmp) más baja.
        val gap = List(8) { null }
        val signal = cosine(2) + gap + List(5) { 0.85f } + driftingCycles(List(3) { 0.85f })
        assertEquals(5, detect(signal).size)
    }
}
