package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pruebas de [Mat4]; las de la cadena de articulaciones están en `SkeletonTest`. */
class PoseTest {

    private fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

    private fun assertVec(expected: Vec3, actual: Vec3, tol: Float = 1e-3f) {
        assertEquals("x de $actual", expected.x, actual.x, tol)
        assertEquals("y de $actual", expected.y, actual.y, tol)
        assertEquals("z de $actual", expected.z, actual.z, tol)
    }

    private fun assertIdentity(m: Mat4, tol: Float = 1e-5f) {
        for (c in 0..3) for (r in 0..3) assertEquals("[$r][$c]", if (r == c) 1f else 0f, m.m[c * 4 + r], tol)
    }

    @Test fun identityKeepsPointsAndDirections() {
        val id = Mat4.identity()
        assertVec(v(1f, 2f, 3f), id.transformPoint(v(1f, 2f, 3f)))
        assertVec(v(1f, 2f, 3f), id.transformDirection(v(1f, 2f, 3f)))
    }

    @Test fun rotationAboutAxisThroughACentre() {
        // +90° alrededor de +x por (0, 0, −10): el punto 1 mm por debajo del centro va a +y.
        val m = Mat4.rotationAbout(v(1f, 0f, 0f), 90f, v(0f, 0f, -10f))
        assertVec(v(0f, 1f, -10f), m.transformPoint(v(0f, 0f, -11f)))
        assertVec(v(0f, 0f, -10f), m.transformPoint(v(0f, 0f, -10f))) // el centro no se mueve
        // Las direcciones solo giran: (0, 0, −1) → (0, 1, 0), sin trasladarse.
        assertVec(v(0f, 1f, 0f), m.transformDirection(v(0f, 0f, -1f)))
    }

    @Test fun timesAppliesTheRightMatrixFirst() {
        val rx = Mat4.rotationAbout(v(1f, 0f, 0f), 90f, v(0f, 0f, 0f))
        val rz = Mat4.rotationAbout(v(0f, 0f, 1f), 90f, v(0f, 0f, 0f))
        // (rz · rx) p = rz(rx(p)): (0,0,−1) →rx→ (0,1,0) →rz→ (−1,0,0)
        assertVec(v(-1f, 0f, 0f), (rz * rx).transformPoint(v(0f, 0f, -1f)))
        assertVec(v(0f, 1f, 0f), (rx * rz).transformPoint(v(0f, 0f, -1f)))
    }

    @Test fun degenerateAxisGivesTheIdentityNotNaN() {
        assertIdentity(Mat4.rotationAbout(v(0f, 0f, 0f), 90f, v(1f, 2f, 3f)))
        assertIdentity(Mat4.rotationAbout(v(Float.NaN, 0f, 0f), 90f, v(0f, 0f, 0f)))
    }

    @Test fun matrixIsStoredColumnByColumn() {
        val t = Mat4.rotationAbout(v(0f, 0f, 1f), 0f, v(0f, 0f, 0f))
        assertEquals(16, t.m.size)
        // Una traslación ocupa las posiciones 12 a 14: se prueba con una rotación alrededor de un centro lejano.
        val m = Mat4.rotationAbout(v(0f, 0f, 1f), 180f, v(10f, 0f, 0f))
        assertEquals(20f, m.m[12], 1e-3f)
        assertEquals(0f, m.m[13], 1e-3f)
    }
}
