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
}
