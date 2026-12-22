package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.Mat4
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenBoundsTest {

    private val identity = Mat4.identity().m
    private val bounds = ScreenBounds()

    /** Matriz que lleva x, y de mundo tal cual a NDC, con w = 1. */
    private fun flat() = identity.copyOf()

    private fun rect() = listOf(bounds.x, bounds.y, bounds.width, bounds.height)

    private fun box(x0: Float, y0: Float, x1: Float, y1: Float, m: FloatArray = flat(), model: FloatArray = identity) =
        bounds.add(m, model, x0, y0, 0f, x1, y1, 0.5f)

    @Test fun boxInTheMiddleWithReachMargin() {
        bounds.reset()
        box(-0.5f, -0.25f, 0.5f, 0.25f)
        bounds.finish(200, 100, margin = 3)
        // x: 50..150 → 47..153; y: 37,5..62,5 → 37..63 → 34..66.
        assertEquals(listOf(47, 34, 106, 32), rect())
    }

    @Test fun severalBoxesGiveTheirUnion() {
        bounds.reset()
        box(-0.5f, -0.5f, -0.3f, -0.3f)
        box(0.1f, 0.2f, 0.5f, 0.5f)
        bounds.finish(100, 100, margin = 0)
        assertEquals(listOf(25, 25, 50, 50), rect())
    }

    @Test fun boxPartlyOffScreenIsClamped() {
        bounds.reset()
        box(-3f, 0f, 0f, 5f)
        bounds.finish(200, 100, margin = 4)
        assertEquals(listOf(0, 46, 104, 54), rect())
    }

    @Test fun boxFullyOffScreenOrNothingIsEmpty() {
        bounds.reset()
        box(2f, 2f, 3f, 3f)
        bounds.finish(200, 100, margin = 4)
        assertTrue(bounds.isEmpty)
        assertEquals(0, bounds.width * bounds.height)
        bounds.reset()
        bounds.finish(200, 100, margin = 4)
        assertTrue("sin piezas", bounds.isEmpty)
    }

    @Test fun boxJustOffScreenStillShowsItsOutline() {
        bounds.reset()
        box(1.03125f, -0.5f, 1.5f, 0.5f) // empieza 3 px a la derecha del borde; el contorno mide 5
        bounds.finish(200, 100, margin = 5)
        assertFalse(bounds.isEmpty)
        assertEquals(listOf(198, 20, 2, 60), rect())
    }

    @Test fun aPointBehindTheNearPlaneGivesTheWholeScreen() {
        val camera = OrbitCamera()
        camera.frame(Vec3(-300f, -100f, 0f), Vec3(300f, 100f, 1700f))
        val view = FloatArray(16)
        val vp = FloatArray(16)
        camera.matrices(0.8f, view, vp)
        bounds.reset()
        bounds.add(vp, identity, -300f, -100000f, 0f, 300f, 100f, 1700f) // una esquina queda detrás del ojo
        bounds.finish(800, 1000, margin = 4)
        assertEquals(listOf(0, 0, 800, 1000), rect())
    }

    @Test fun wholeBodyFromAnyAngleContainsEveryProjectedPoint() {
        val min = Vec3(-300f, -150f, 0f)
        val max = Vec3(300f, 120f, 1700f)
        val camera = OrbitCamera()
        camera.frame(min, max)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        repeat(12) { turn ->
            camera.rotate(0.55f, if (turn % 2 == 0) 0.3f else -0.25f)
            camera.matrices(0.8f, view, vp)
            bounds.reset()
            bounds.add(vp, identity, min.x, min.y, min.z, max.x, max.y, max.z)
            bounds.finish(800, 1000, margin = 0)
            for (i in 0..4) for (j in 0..4) for (k in 0..4) {
                val p = floatArrayOf(min.x + (max.x - min.x) * i / 4, min.y + (max.y - min.y) * j / 4, min.z + (max.z - min.z) * k / 4)
                fun row(r: Int) = vp[r] * p[0] + vp[4 + r] * p[1] + vp[8 + r] * p[2] + vp[12 + r]
                val px = (row(0) / row(3) * 0.5f + 0.5f) * 800
                val py = (row(1) / row(3) * 0.5f + 0.5f) * 1000
                if (px < 0 || px > 800 || py < 0 || py > 1000) continue
                assertTrue("giro $turn: $px", px >= bounds.x && px <= bounds.x + bounds.width)
                assertTrue("giro $turn: $py", py >= bounds.y && py <= bounds.y + bounds.height)
            }
        }
    }

    @Test fun thePoseMatrixMovesTheBox() {
        bounds.reset()
        val moved = identity.copyOf().also { it[12] = 0.5f } // la pieza se desplaza media unidad en x
        box(-0.5f, -0.5f, 0f, 0.5f, model = moved)
        bounds.finish(100, 100, margin = 0)
        assertEquals(listOf(50, 25, 25, 50), rect())
    }

    @Test fun badNumbersGiveTheWholeScreen() {
        bounds.reset()
        box(Float.NaN, 0f, 1f, 1f)
        bounds.finish(80, 60, margin = 0)
        assertEquals(listOf(0, 0, 80, 60), rect())
    }

    @Test fun theReachCoversHalfTheThickLine() {
        assertTrue(OutlinePass.reachPixels(2.625f) >= 4)
        assertTrue(OutlinePass.reachPixels(4f) >= 6)
    }
}
