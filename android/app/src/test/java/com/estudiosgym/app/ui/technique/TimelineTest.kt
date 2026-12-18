package com.estudiosgym.app.ui.technique

import androidx.compose.ui.geometry.Rect
import com.estudiosgym.app.domain.technique.Marker
import com.estudiosgym.app.domain.technique.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineTest {

    private val times = longArrayOf(0, 33, 66, 100, 133)

    @Test
    fun frameIndexAtFindsThePreviousFrame() {
        assertEquals(0, frameIndexAt(0, times))
        assertEquals(1, frameIndexAt(33, times))
        assertEquals(1, frameIndexAt(50, times))
        assertEquals(2, frameIndexAt(99, times))
        assertEquals(3, frameIndexAt(100, times))
        // Antes del primero y después del último.
        assertEquals(0, frameIndexAt(-5, longArrayOf(10, 20)))
        assertEquals(4, frameIndexAt(10_000, times))
        assertEquals(-1, frameIndexAt(5, LongArray(0)))
    }

    @Test
    fun markerXScalesWithDuration() {
        assertEquals(0f, markerX(0, 10_000, 800f), 0.001f)
        assertEquals(400f, markerX(5_000, 10_000, 800f), 0.001f)
        assertEquals(800f, markerX(10_000, 10_000, 800f), 0.001f)
        // Fuera de rango y sin duración no se sale de la barra.
        assertEquals(800f, markerX(20_000, 10_000, 800f), 0.001f)
        assertEquals(0f, markerX(5_000, 0, 800f), 0.001f)
        assertEquals(5_000L, timeAtX(400f, 10_000, 800f))
    }

    @Test
    fun videoRectIsLetterboxedInsideTheArea() {
        // Vídeo vertical 9:16 en un área apaisada: bandas a los lados.
        val r = fittedVideoRect(1000f, 500f, 9f / 16f)
        assertEquals(500f, r.height, 0.01f)
        assertEquals(281.25f, r.width, 0.01f)
        assertEquals(Rect(359.375f, 0f, 640.625f, 500f).left, r.left, 0.01f)
        // Vídeo apaisado en un área estrecha: bandas arriba y abajo.
        val h = fittedVideoRect(400f, 400f, 2f)
        assertEquals(200f, h.height, 0.01f)
        assertEquals(100f, h.top, 0.01f)
    }

    @Test
    fun repeatedRepsTextIsReadable() {
        assertNull(alsoInRepsText(emptyList()))
        assertEquals("También en la repetición 4.", alsoInRepsText(listOf(4)))
        assertEquals("También en las repeticiones 2, 4 y 5.", alsoInRepsText(listOf(2, 4, 5)))
    }

    @Test
    fun summaryPicksTheHighestSeverityFaultAndTheFirstGood() {
        fun m(code: String, v: Verdict, sev: Int, t: Long) = Marker(code, v, sev, 1, 0, t, emptyList())
        val markers = listOf(
            m("A", Verdict.FAULT, 1, 1000), m("G", Verdict.GOOD, 0, 2000),
            m("B", Verdict.FAULT, 3, 3000), m("C", Verdict.FAULT, 3, 4000),
        )
        assertEquals("B", firstToFix(markers)?.code)
        assertEquals("G", bestThing(markers)?.code)
        assertNull(firstToFix(markers.filter { it.verdict == Verdict.GOOD }))
        assertNull(unseenWarning(0f))
        assertEquals("En un 13 % de las repeticiones el cuerpo no se vio bien; esos tramos no se puntúan.", unseenWarning(0.125f))
    }
}
