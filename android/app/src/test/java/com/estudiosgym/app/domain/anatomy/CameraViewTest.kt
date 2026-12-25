package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraViewTest {

    private fun radians(degrees: Double) = Math.toRadians(degrees).toFloat()

    private val from = CameraView(0.3f, -0.2f, 200f, Vec3(10f, 20f, 30f))
    private val to = CameraView(1.1f, 0.6f, 800f, Vec3(30f, -20f, 130f))

    private fun assertSameView(expected: CameraView, actual: CameraView) {
        assertEquals(expected.yaw, actual.yaw, 0f)
        assertEquals(expected.pitch, actual.pitch, 0f)
        assertEquals(expected.distance, actual.distance, 0f)
        assertEquals(expected.target, actual.target)
    }

    @Test fun lerpEndsExactlyAtBothViews() {
        assertSameView(from, lerp(from, to, 0f))
        assertSameView(to, lerp(from, to, 1f))
    }

    @Test fun lerpHalfwayIsStraightForTheTargetAndGeometricForTheDistance() {
        val half = lerp(from, to, 0.5f)
        assertEquals(0.7f, half.yaw, 1e-5f)
        assertEquals(0.2f, half.pitch, 1e-5f)
        assertEquals(400f, half.distance, 1e-2f) // media geométrica de 200 y 800
        assertEquals(Vec3(20f, 0f, 80f), half.target)
    }

    @Test fun lerpTurnsTheShortWayRound() {
        val a = CameraView(radians(170.0), 0f, 500f, Vec3(0f, 0f, 0f))
        val b = CameraView(radians(-170.0), 0f, 500f, Vec3(0f, 0f, 0f))
        assertEquals(radians(175.0), lerp(a, b, 0.25f).yaw, 1e-5f)
        assertEquals(radians(-175.0), lerp(a, b, 0.75f).yaw, 1e-5f)
        assertEquals(radians(180.0), abs(lerp(a, b, 0.5f).yaw), 1e-5f)
        assertEquals(radians(-175.0), lerp(b, a, 0.25f).yaw, 1e-5f)
    }
}
