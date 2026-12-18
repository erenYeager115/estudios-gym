package com.estudiosgym.app.data.technique

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSamplerTest {
    private fun sampled(times: List<Long>): List<Long> {
        val s = FrameSampler()
        return times.filter { s.accept(it) }
    }

    @Test fun thirtyFpsKeepsEveryFrameEvenWithJitter() {
        val rnd = Random(7)
        // 30 fps con fluctuación de ±1,5 ms: ninguno se salta (con un umbral fijo de 33 ms se perdían).
        val times = (0 until 300).map { it * 33_333L + rnd.nextLong(-1_500, 1_500) }.sorted()
        assertEquals(300, sampled(times).size)
    }

    @Test fun sixtyFpsGivesThirtyEvenWithJitter() {
        val rnd = Random(3)
        val times = (0 until 600).map { it * 16_667L + rnd.nextLong(-1_500, 1_500) }.sorted()
        val kept = sampled(times)
        assertTrue("salen ${kept.size}", kept.size in 295..300)
        // Sin tramos de ~20 fps: los saltos entre fotogramas elegidos quedan entre 30 y 37 ms.
        kept.zipWithNext { a, b -> assertTrue("salto ${b - a}", b - a in 28_000..40_000) }
    }

    @Test fun anAfterGapReanchorsTheGrid() {
        val s = FrameSampler()
        assertTrue(s.accept(0))
        assertTrue(s.accept(1_000_000)) // tras un hueco de 1 s
        assertEquals(false, s.accept(1_016_000))
        assertTrue(s.accept(1_033_333))
    }
}
