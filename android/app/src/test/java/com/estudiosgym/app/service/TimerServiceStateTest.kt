package com.estudiosgym.app.service

import com.estudiosgym.app.data.training.ActiveClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerServiceStateTest {

    private fun clock(pausedAt: Long? = null) = ActiveClock(7, 1_000, pausedAt, 0, "Torso A")

    // ── Qué se enseña en la notificación ─────────────────────────────────────

    @Test
    fun runningNotificationUsesTheChronometerFromTheStart() {
        val n = notificationContent(clock(), now = 1_000 + 65_000)
        assertEquals("Entreno en curso", n.title)
        assertEquals("Torso A", n.text)
        assertTrue(n.chronometer)
        // La base del cronómetro es la hora en la que habría empezado un entreno sin pausas.
        assertEquals(1_000L, n.baseTimeMs)
        assertEquals("Pausar", n.toggleLabel)
    }

    @Test
    fun pausedNotificationFreezesTheTimeAndSaysSo() {
        val n = notificationContent(clock(pausedAt = 1_000 + 42 * 60_000L), now = 1_000 + 90 * 60_000L)
        assertEquals("Entreno en curso · en pausa", n.title)
        assertEquals("42:00 · Torso A", n.text)
        assertFalse(n.chronometer)
        assertEquals("Reanudar", n.toggleLabel)
    }

    @Test
    fun chronometerBaseDiscountsEarlierPauses() {
        val c = ActiveClock(7, 1_000, null, 30_000, "Torso A")
        // 30 s de pausas: el cronómetro arranca 30 s más tarde que el entreno.
        assertEquals(31_000L, notificationContent(c, now = 100_000).baseTimeMs)
    }

    // ── Cuándo se enseña la burbuja ──────────────────────────────────────────

    @Test
    fun bubbleOnlyInBackgroundWithPermissionAndWorkout() {
        assertTrue(bubbleWanted(appInForeground = false, canDrawOverlays = true, hasWorkout = true))
        assertFalse(bubbleWanted(appInForeground = true, canDrawOverlays = true, hasWorkout = true))
        assertFalse(bubbleWanted(appInForeground = false, canDrawOverlays = false, hasWorkout = true))
        assertFalse(bubbleWanted(appInForeground = false, canDrawOverlays = true, hasWorkout = false))
    }

    // ── Cuenta de pantallas visibles ─────────────────────────────────────────

    @Test
    fun foregroundWhileAnyActivityIsStarted() {
        val v = AppVisibility()
        assertFalse(v.foreground.value)
        v.onActivityStarted()
        assertTrue(v.foreground.value)
        v.onActivityStarted()
        v.onActivityStopped()
        assertTrue(v.foreground.value)
        v.onActivityStopped()
        assertFalse(v.foreground.value)
    }

    @Test
    fun extraStopNeverGoesNegative() {
        val v = AppVisibility()
        v.onActivityStopped()
        v.onActivityStarted()
        assertTrue(v.foreground.value)
    }
}
