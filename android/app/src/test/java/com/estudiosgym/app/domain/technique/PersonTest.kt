package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PersonTest {

    /** Persona de tamaño [size] con la cadera en (cx, cy); la caja crece con el tamaño. */
    private fun personAt(cx: Float, cy: Float, size: Float): Array<Point> =
        Array(33) { i ->
            Point(cx + ((i % 5) - 2) * size * 0.1f, cy + ((i / 5) - 3) * size * 0.1f, 0f, 0.9f)
        }.also {
            it[Landmark.LEFT_HIP.index] = Point(cx - 0.01f, cy, 0f, 0.9f)
            it[Landmark.RIGHT_HIP.index] = Point(cx + 0.01f, cy, 0f, 0.9f)
        }

    private fun hipX(p: Array<Point>?) =
        (p!![Landmark.LEFT_HIP.index].x + p[Landmark.RIGHT_HIP.index].x) / 2

    private fun hipY(p: Array<Point>?) =
        (p!![Landmark.LEFT_HIP.index].y + p[Landmark.RIGHT_HIP.index].y) / 2

    @Test
    fun selectPersonKeepsTheLargestAndMostContinuousPerson() {
        val frames = (0 until 30).map { f ->
            val big = personAt(0.5f + 0.002f * f, 0.5f, 0.6f)
            val small = personAt(0.1f + 0.8f * f / 29f, 0.2f, 0.15f)
            // El orden de la lista no es fiable: la pequeña va primero en unos fotogramas.
            PoseFrame(f * 100L, if (f % 2 == 0) listOf(small, big) else listOf(big, small))
        }
        val person = selectPerson(PoseTrack(100, 100, frames))
        assertEquals(30, person.points.size)
        for (p in person.points) {
            assertNotNull(p)
            assertEquals(0.5f, hipX(p), 0.07f)
            assertEquals(0.5f, hipY(p), 0.01f)
        }
        assertEquals(100, person.width)
        assertEquals(frames.map { it.timeMs }, person.timesMs.toList())
    }

    @Test
    fun selectPersonFollowsTheSamePersonWhenOrderSwaps() {
        val frames = (0 until 20).map { f ->
            val a = personAt(0.3f + 0.003f * f, 0.5f, 0.42f) // algo mayor: se elige al principio
            val b = personAt(0.7f - 0.003f * f, 0.5f, 0.40f)
            PoseFrame(f * 100L, if (f < 10) listOf(a, b) else listOf(b, a))
        }
        val person = selectPerson(PoseTrack(100, 100, frames))
        for (p in person.points) assertEquals(0.3f, hipX(p), 0.07f)
    }

    @Test
    fun framesWithoutPeopleGiveNullAndTheTrackResumes() {
        val frames = (0 until 6).map { f ->
            PoseFrame(f * 100L, if (f == 2 || f == 3) emptyList() else listOf(personAt(0.5f, 0.5f, 0.5f)))
        }
        val person = selectPerson(PoseTrack(100, 100, frames))
        assertNull(person.points[2])
        assertNull(person.points[3])
        assertNotNull(person.points[4])
        assertNotNull(person.points[5])
    }

    @Test
    fun aFarAwayPersonIsNotTakenWhileTheChosenOneIsMissing() {
        // La elegida desaparece 300 ms y solo queda otra persona lejos: esos fotogramas quedan sin persona.
        val frames = (0 until 8).map { f ->
            val main = personAt(0.3f, 0.5f, 0.5f)
            val other = personAt(0.8f, 0.5f, 0.3f)
            PoseFrame(f * 100L, if (f in 3..5) listOf(other) else listOf(main, other))
        }
        val person = selectPerson(PoseTrack(100, 100, frames))
        for (f in 3..5) assertNull(person.points[f])
        assertEquals(0.3f, hipX(person.points[6]), 0.01f)
    }

    @Test
    fun retakesTheLargestOneAfterBeingLostForLong() {
        val frames = (0 until 30).map { f ->
            val first = personAt(0.3f, 0.5f, 0.5f)
            val second = personAt(0.8f, 0.5f, 0.3f)
            PoseFrame(f * 100L, if (f in 5..24) listOf(second) else listOf(first, second))
        }
        val person = selectPerson(PoseTrack(100, 100, frames))
        assertEquals(0.3f, hipX(person.points[0]), 0.01f)
        assertNull(person.points[8])
        assertEquals(0.8f, hipX(person.points[20]), 0.01f) // pasado el tiempo, retoma la de mayor caja que ve
        // Al volver la grande se sigue a la segunda, que ya es la elegida y sigue cerca.
        assertEquals(0.8f, hipX(person.points[29]), 0.01f)
    }
}
