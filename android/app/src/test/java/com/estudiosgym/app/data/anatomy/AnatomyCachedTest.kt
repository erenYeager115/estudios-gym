package com.estudiosgym.app.data.anatomy

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnatomyCachedTest {

    @Test
    fun `un resultado correcto se lee una sola vez`() = runBlocking {
        var reads = 0
        val cached = AnatomyCached { ++reads }
        assertEquals(1, cached.get().getOrThrow())
        assertEquals(1, cached.get().getOrThrow())
        assertEquals(1, reads)
    }

    @Test
    fun `un fallo normal se guarda`() = runBlocking {
        var reads = 0
        val cached = AnatomyCached<Int> { reads++; throw IllegalStateException("roto") }
        assertTrue(cached.get().isFailure)
        assertTrue(cached.get().isFailure)
        assertEquals(1, reads)
    }

    @Test
    fun `un OutOfMemoryError se devuelve pero no se guarda y se reintenta`() = runBlocking {
        var reads = 0
        val cached = AnatomyCached {
            reads++
            if (reads == 1) throw OutOfMemoryError("justo") else reads
        }
        val first = cached.get()
        assertTrue(first.exceptionOrNull() is OutOfMemoryError)
        assertEquals(2, cached.get().getOrThrow())
        assertEquals(2, cached.get().getOrThrow())
        assertEquals(2, reads)
    }
}
