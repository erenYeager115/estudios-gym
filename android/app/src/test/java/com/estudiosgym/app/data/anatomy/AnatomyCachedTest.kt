package com.estudiosgym.app.data.anatomy

import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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
    fun `un fallo no se guarda y el siguiente intento vuelve a leer`() = runBlocking {
        var reads = 0
        val cached = AnatomyCached { if (++reads == 1) throw IllegalStateException("roto") else reads }
        assertTrue(cached.get().isFailure)
        assertEquals(null, cached.peek())
        assertEquals(2, cached.get().getOrThrow())
        assertEquals(2, cached.get().getOrThrow())
        assertEquals(2, reads)
    }

    @Test
    fun `lo leido no se pierde si quien lo pidio se cancela`() = runBlocking {
        var reads = 0
        val started = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        val cached = AnatomyCached { started.complete(Unit); finish.await(); ++reads } // bloquea, como leer un archivo
        val first = launch { cached.get() }
        started.await()
        first.cancel()
        finish.countDown()
        first.join()
        assertEquals(1, cached.get().getOrThrow())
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
