package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DualQuatTest {

    private val centre = Vec3(-215f, 15f, 1110f)
    private val axis = SkeletonFixtures.unit(0.97f, 0.2f, -0.1f)
    private val points = listOf(Vec3(0f, 0f, 0f), Vec3(-260f, -10f, 860f), Vec3(900f, -300f, 1700f))

    private fun assertNear(expected: Vec3, actual: Vec3, tol: Float, what: String = "") {
        val d = distance(expected, actual)
        assertTrue("$what: $expected ≠ $actual ($d mm)", d <= tol)
    }

    private fun distance(a: Vec3, b: Vec3) =
        sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

    private fun negated(q: DualQuat) = DualQuat(
        Quat(-q.real.x, -q.real.y, -q.real.z, -q.real.w), Quat(-q.dual.x, -q.dual.y, -q.dual.z, -q.dual.w),
    )

    @Test fun identityMovesNothing() {
        for (p in points) assertEquals(p, DualQuat.IDENTITY.apply(p))
        assertEquals(points[1], Quat.IDENTITY.rotate(points[1]))
    }

    @Test fun rotationMatchesTheMatrix() {
        for (deg in listOf(-170f, -30f, 1f, 90f, 180f, 270f)) {
            val m = Mat4.rotationAbout(axis, deg, centre)
            val q = DualQuat.rotationAbout(axis, deg, centre)
            for (p in points) {
                assertNear(m.transformPoint(p), q.apply(p), 0.01f, "$deg°")
                assertNear(m.transformDirection(axis), q.applyDirection(axis), 1e-5f)
            }
        }
    }

    @Test fun quatProductAppliesTheRightOneFirst() {
        val x = Quat.about(Vec3(1f, 0f, 0f), 90f)
        val z = Quat.about(Vec3(0f, 0f, 1f), 90f)
        assertNear(Vec3(-1f, 0f, 0f), (z * x).rotate(Vec3(0f, 0f, -1f)), 1e-6f)
    }

    @Test fun constructorNormalisesAndRejectsWhatIsNotARotation() {
        val q = DualQuat.rotationAbout(axis, 70f, centre)
        fun Quat.by(k: Float) = Quat(x * k, y * k, z * k, w * k)
        assertNear(q.apply(points[1]), DualQuat(q.real.by(3f), q.dual.by(3f)).apply(points[1]), 0.01f)
        val zero = Quat(0f, 0f, 0f, 0f)
        assertThrows(IllegalArgumentException::class.java) { DualQuat(zero, zero) }
        assertThrows(IllegalArgumentException::class.java) { DualQuat(Quat(Float.NaN, 0f, 0f, 1f), zero) }
    }

    @Test fun oppositeSignsBlendLikeCorrectedOnes() {
        val a = DualQuat.rotationAbout(axis, 20f, centre)
        val b = DualQuat.rotationAbout(axis, 100f, centre)
        val idx = intArrayOf(0, 1)
        for (w in listOf(floatArrayOf(0.5f, 0.5f), floatArrayOf(0.8f, 0.2f), floatArrayOf(0.1f, 0.9f))) {
            val good = blend(arrayOf(a, b), idx, w)
            for (dqs in listOf(arrayOf(a, negated(b)), arrayOf(negated(a), b), arrayOf(negated(a), negated(b)))) {
                for (p in points) assertNear(good.apply(p), blend(dqs, idx, w).apply(p), 0.01f)
            }
        }
        // Mitad y mitad entre 20° y 100° sobre la misma recta es justo 60°.
        val half = blend(arrayOf(a, negated(b)), idx, floatArrayOf(1f, 1f))
        for (p in points) assertNear(Mat4.rotationAbout(axis, 60f, centre).transformPoint(p), half.apply(p), 0.02f)
    }

    @Test fun chainSignsKeepTheLongWay() {
        // 240° en la cadena: corregido por el camino corto la mitad son −60°; con el signo de la cadena, 120°.
        val dqs = arrayOf(DualQuat.IDENTITY, DualQuat.rotationAbout(axis, 240f, centre))
        val idx = intArrayOf(0, 1)
        val w = floatArrayOf(1f, 1f)
        val p = points[1]
        assertNear(Mat4.rotationAbout(axis, -60f, centre).transformPoint(p), blend(dqs, idx, w).apply(p), 0.02f)
        assertNear(Mat4.rotationAbout(axis, 120f, centre).transformPoint(p), blend(dqs, idx, w, fixSigns = false).apply(p), 0.02f)
    }

    @Test fun weightsThatDoNotAddUpDoNotDeform() {
        val q = DualQuat.rotationAbout(axis, 70f, centre)
        for (sum in listOf(254f / 255f, 255f, 254f, 0.5f)) {
            val r = blend(arrayOf(q, q), intArrayOf(0, 1), floatArrayOf(sum * 0.75f, sum * 0.25f))
            for (p in points) assertNear(q.apply(p), r.apply(p), 0.01f, "suma $sum")
        }
    }

    @Test fun degenerateBlendIsNeverNaN() {
        val a = DualQuat.IDENTITY
        val opposite = blend(arrayOf(a, negated(a)), intArrayOf(0, 1), floatArrayOf(1f, 1f), fixSigns = false)
        assertNear(points[1], opposite.apply(points[1]), 1e-3f)
        val none = blend(arrayOf(a), intArrayOf(0, 0), floatArrayOf(0f, 0f))
        assertNear(points[1], none.apply(points[1]), 1e-3f)
        assertThrows(IllegalArgumentException::class.java) { blend(arrayOf(a), intArrayOf(0), floatArrayOf(1f, 1f)) }
    }

    @Test fun rotationIsRigidAfterBlending() {
        val r = blend(
            arrayOf(DualQuat.rotationAbout(axis, 90f, centre), DualQuat.rotationAbout(Vec3(0f, 1f, 0f), 60f, Vec3(0f, 0f, 1400f))),
            intArrayOf(0, 1), floatArrayOf(0.6f, 0.4f),
        )
        val before = distance(points[0], points[2])
        assertTrue(abs(distance(r.apply(points[0]), r.apply(points[2])) - before) < 0.01f)
    }
}
