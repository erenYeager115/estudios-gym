package com.estudiosgym.app.ui.anatomy

import androidx.compose.runtime.MonotonicFrameClock
import com.estudiosgym.app.domain.anatomy.CameraView
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Vec3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraMotionTest {

    /** Un cuadro cada 16 ms del reloj de la prueba. */
    private class Frames : MonotonicFrameClock {
        private var now = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            now += 16_000_000
            return onFrame(now)
        }
    }

    private val camera = OrbitCamera(yaw = 0f, pitch = 0.1f, distance = 3000f, target = Vec3(0f, 0f, 800f))
    private val far = CameraView(1f, 0.3f, 600f, Vec3(100f, -20f, 1200f))
    private val other = CameraView(-1f, 0f, 1500f, Vec3(-50f, 0f, 400f))
    private var off = false

    private fun TestScope.motion() = CameraMotion(CoroutineScope(backgroundScope.coroutineContext + Frames()), camera) { off }

    private fun now() = camera.view().let { floatArrayOf(it.yaw, it.pitch, it.distance, it.target.x, it.target.y, it.target.z) }

    private fun assertAt(view: CameraView) =
        assertArrayEquals(floatArrayOf(view.yaw, view.pitch, view.distance, view.target.x, view.target.y, view.target.z), now(), 0f)

    @Test fun arrivesExactlyAtTheDestination() = runTest {
        val motion = motion()
        motion.go(far)
        assertTrue(motion.moving)
        advanceTimeBy(200)
        assertTrue("a medio camino: ${camera.distance}", camera.distance in 601f..2999f)
        advanceTimeBy(2_000) // backgroundScope: advanceUntilIdle no lo espera
        assertAt(far)
        assertFalse(motion.moving)
        assertTrue(motion.frames > 5)
    }

    @Test fun aSecondGoStartsWhereTheCameraIsAndEndsInTheLast() = runTest {
        val motion = motion()
        motion.go(far)
        advanceTimeBy(200)
        val halfway = camera.distance
        motion.go(other)
        runCurrent()
        advanceTimeBy(20)
        assertEquals("no salta", halfway, camera.distance, 100f)
        advanceTimeBy(2_000) // backgroundScope: advanceUntilIdle no lo espera
        assertAt(other)
    }

    @Test fun stopLeavesTheCameraStill() = runTest {
        val motion = motion()
        motion.go(far)
        advanceTimeBy(200)
        assertTrue(motion.stop())
        val stopped = now()
        advanceTimeBy(2_000) // backgroundScope: advanceUntilIdle no lo espera
        assertArrayEquals(stopped, now(), 0f)
        assertTrue(camera.distance > far.distance)
        assertFalse(motion.stop())
        assertFalse(motion.moving)
    }

    @Test fun finishHalfwayLeavesTheCameraAtTheDestination() = runTest {
        val motion = motion()
        motion.go(far)
        advanceTimeBy(200)
        val frames = motion.frames
        motion.finish()
        assertAt(far)
        assertFalse(motion.moving)
        assertEquals(frames + 1, motion.frames)
        advanceTimeBy(2_000)
        assertAt(far)
        camera.moveTo(other)
        motion.finish() // quieta: no vuelve al destino de antes
        assertAt(other)
    }

    @Test fun withoutSystemAnimationsItJumps() = runTest {
        off = true
        val motion = motion()
        val before = motion.frames
        motion.go(far)
        assertAt(far)
        assertFalse(motion.moving)
        assertFalse(motion.stop())
        assertEquals(before + 1, motion.frames)
    }
}
