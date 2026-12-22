package com.estudiosgym.app.ui

import com.estudiosgym.app.ui.settings.importWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SafeLaunchTest {

    @Test fun failureIsReportedInsteadOfCrashing() = runTest {
        var reported: Exception? = null
        backgroundScope.launchSafely(onError = { reported = it }) { throw IllegalStateException("base de datos") }.join()
        assertEquals("base de datos", reported?.message)
    }

    @Test fun successDoesNotReportAnything() = runTest {
        var reported = false
        var ran = false
        backgroundScope.launchSafely(onError = { reported = true }) { ran = true }.join()
        assertTrue(ran)
        assertFalse(reported)
    }

    @Test fun cancellationIsNotAFailure() = runTest {
        var reported = false
        val job = backgroundScope.launchSafely(onError = { reported = true }) { delay(10_000) }
        job.cancel(CancellationException("fuera"))
        job.join()
        assertFalse(reported)
        assertTrue(job.isCancelled)
    }

    @Test fun importWarnsOnlyWhenAWorkoutIsInProgress() {
        // También avisa de que cambia los ajustes de entreno cuando la copia los trae.
        assertTrue("ajustes de entreno" in importWarning(false))
        assertTrue("estrellas" in importWarning(false))
        assertFalse("entreno en curso" in importWarning(false))
        assertTrue("entreno en curso" in importWarning(true))
        assertTrue(importWarning(true).startsWith(importWarning(false)))
    }
}
