package com.estudiosgym.app.ui.components

import com.estudiosgym.app.data.training.ActiveClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingTimerStateTest {

    // ── Visibilidad ──────────────────────────────────────────────────────────

    @Test
    fun visibleOnAnyScreenWithAWorkoutInProgress() {
        listOf("train", "history", "progress", "anatomy", "settings", "exercise/{id}").forEach {
            assertTrue(it, floatingTimerVisible(it, hasWorkout = true, keyboardOpen = false, dialogOpen = false))
        }
    }

    @Test
    fun hiddenWithoutAWorkout() {
        assertFalse(floatingTimerVisible("train", hasWorkout = false, keyboardOpen = false, dialogOpen = false))
    }

    @Test
    fun hiddenOnTheWorkoutScreenItself() {
        assertFalse(floatingTimerVisible(WORKOUT_ROUTE, hasWorkout = true, keyboardOpen = false, dialogOpen = false))
    }

    @Test
    fun hiddenWithTheKeyboardOpen() {
        assertFalse(floatingTimerVisible("train", hasWorkout = true, keyboardOpen = true, dialogOpen = false))
    }

    @Test
    fun hiddenWithADialogOpen() {
        assertFalse(floatingTimerVisible("train", hasWorkout = true, keyboardOpen = false, dialogOpen = true))
    }

    @Test
    fun hiddenWhileTheRouteIsUnknown() {
        // Al arrancar, antes de que la navegación diga dónde está.
        assertFalse(floatingTimerVisible(null, hasWorkout = true, keyboardOpen = false, dialogOpen = false))
    }

    // ── Texto del tiempo ─────────────────────────────────────────────────────

    private fun clock(startedAt: Long = 1_000, pausedAt: Long? = null, pausedMs: Long = 0) =
        ActiveClock(1, startedAt, pausedAt, pausedMs, "Torso A")

    @Test
    fun timeTextRunningUnderAnHour() {
        assertEquals("42:10", timerText(clock(), now = 1_000 + (42 * 60 + 10) * 1000L))
    }

    @Test
    fun timeTextOverAnHourHasHours() {
        assertEquals("1:02:03", timerText(clock(), now = 1_000 + (3600 + 2 * 60 + 3) * 1000L))
    }

    @Test
    fun timeTextSubtractsFinishedPauses() {
        assertEquals("10:00", timerText(clock(pausedMs = 5 * 60_000L), now = 1_000 + 15 * 60_000L))
    }

    @Test
    fun timeTextIsFrozenWhilePaused() {
        val paused = clock(pausedAt = 1_000 + 10 * 60_000L)
        assertEquals("10:00", timerText(paused, now = 1_000 + 10 * 60_000L))
        assertEquals("10:00", timerText(paused, now = 1_000 + 50 * 60_000L))
    }

    @Test
    fun timeTextNeverNegative() {
        assertEquals("00:00", timerText(clock(startedAt = 5_000), now = 1_000))
    }

    @Test
    fun pauseLabelFollowsTheState() {
        assertEquals("Pausar", timerActionLabel(paused = false))
        assertEquals("Reanudar", timerActionLabel(paused = true))
    }

    // ── Posición ─────────────────────────────────────────────────────────────

    private val w = 1000f
    private val h = 2000f
    private val size = 100f
    private val margin = 20f

    @Test
    fun cornersMapToTheEdgesWithMargin() {
        assertEquals(FloatingOffset(20f, 20f), floatingOffset(FloatingPosition(0f, 0f), w, h, size, margin))
        assertEquals(FloatingOffset(880f, 1880f), floatingOffset(FloatingPosition(1f, 1f), w, h, size, margin))
    }

    @Test
    fun positionOutsideZeroToOneIsClamped() {
        assertEquals(FloatingOffset(20f, 1880f), floatingOffset(FloatingPosition(-3f, 7f), w, h, size, margin))
    }

    @Test
    fun draggingPastTheBorderStaysInside() {
        val p = floatingPositionAt(-500f, 99_999f, w, h, size, margin)
        assertEquals(FloatingPosition(0f, 1f), p)
    }

    @Test
    fun offsetAndPositionRoundTrip() {
        val p = floatingPositionAt(300f, 700f, w, h, size, margin)
        val back = floatingOffset(p, w, h, size, margin)
        assertEquals(300f, back.x, 0.01f)
        assertEquals(700f, back.y, 0.01f)
    }

    @Test
    fun theSamePositionFitsAnotherScreenSize() {
        // Al girar el móvil la posición relativa se conserva y el botón sigue dentro.
        val p = FloatingPosition(1f, 1f)
        val o = floatingOffset(p, 2000f, 1000f, size, margin)
        assertEquals(FloatingOffset(1880f, 880f), o)
    }

    @Test
    fun containerSmallerThanTheButtonDoesNotCrash() {
        val o = floatingOffset(FloatingPosition(0.5f, 0.5f), 50f, 50f, size, margin)
        assertEquals(FloatingOffset(20f, 20f), o)
        assertEquals(FloatingPosition(0f, 0f), floatingPositionAt(30f, 30f, 50f, 50f, size, margin))
    }

    @Test
    fun nonFinitePositionFallsBackToTheDefault() {
        assertEquals(DEFAULT_FLOATING_POSITION, sanePosition(Float.NaN, 0.5f))
        assertEquals(DEFAULT_FLOATING_POSITION, sanePosition(0.5f, Float.POSITIVE_INFINITY))
        assertEquals(FloatingPosition(0.25f, 0.75f), sanePosition(0.25f, 0.75f))
        assertEquals(FloatingPosition(1f, 0f), sanePosition(4f, -1f))
    }
}
