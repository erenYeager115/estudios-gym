package com.estudiosgym.app.data.training

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** El sellado de edad usa esta función (la prueba con Room real queda fuera de la JVM). */
class IgnoringFailuresTest {

    @Test fun swallowsOrdinaryFailures() = runTest {
        var reached = false
        ignoringFailures { throw IllegalStateException("disco lleno") }
        ignoringFailures { reached = true }
        assertEquals(true, reached)
    }

    @Test fun neverSwallowsCancellation() = runTest {
        try {
            ignoringFailures { throw CancellationException("cancelado") }
            fail("la cancelación debe propagarse")
        } catch (e: CancellationException) {
            assertEquals("cancelado", e.message)
        }
    }
}
