package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Pruebas de [Mat4] y de [segmentTransforms] (esqueleto inventado y esqueleto real). */
class PoseTest {

    private fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

    /** A (raíz) → B (articulación j1 en el origen, eje x) → C (articulación j2 en z = −20, eje x). */
    private fun skeleton() = Rig(
        segments = listOf(Segment("A", null, null), Segment("B", "A", "j1"), Segment("C", "B", "j2")),
        joints = mapOf(
            "j1" to Joint("j1", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f))),
            "j2" to Joint("j2", v(0f, 0f, -20f), mapOf("flex" to v(1f, 0f, 0f))),
        ),
        boneSegments = mapOf("bone_R" to "B"),
        muscles = emptyMap(),
    )

    /** Raíz → S con articulación esférica en el origen (flex x, abd y, rot z). */
    private fun spherical() = Rig(
        segments = listOf(Segment("A", null, null), Segment("S", "A", "s")),
        joints = mapOf(
            "s" to Joint("s", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f), "abd" to v(0f, 1f, 0f), "rot" to v(0f, 0f, 1f))),
        ),
        boneSegments = emptyMap(),
        muscles = emptyMap(),
    )

    private fun assertVec(expected: Vec3, actual: Vec3, tol: Float = 1e-3f) {
        assertEquals("x de $actual", expected.x, actual.x, tol)
        assertEquals("y de $actual", expected.y, actual.y, tol)
        assertEquals("z de $actual", expected.z, actual.z, tol)
    }

    private fun assertIdentity(m: Mat4, tol: Float = 1e-5f) {
        for (c in 0..3) for (r in 0..3) assertEquals("[$r][$c]", if (r == c) 1f else 0f, m.m[c * 4 + r], tol)
    }

    // --- Mat4 ---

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

    // --- segmentTransforms: esqueleto inventado ---

    @Test fun angleZeroIsIdentityForEverySegment() {
        val rig = skeleton()
        for (angles in listOf(emptyList(), listOf(JointAngle("j1", "flex", 0f), JointAngle("j2", "flex", 0f)))) {
            val t = segmentTransforms(rig, angles)
            assertEquals(setOf("A", "B", "C"), t.keys)
            for (m in t.values) assertIdentity(m)
        }
    }

    @Test fun ninetyDegreesAboutKnownAxisMovesThePointToTheRightPlace() {
        val t = segmentTransforms(skeleton(), listOf(JointAngle("j1", "flex", 90f)))
        // (0,0,−1) alrededor de +x por el origen, +90°: (0, 1, 0).
        assertVec(v(0f, 1f, 0f), t.getValue("B").transformPoint(v(0f, 0f, -1f)))
        assertIdentity(t.getValue("A"))
        // Un ángulo negativo gira al otro lado.
        val neg = segmentTransforms(skeleton(), listOf(JointAngle("j1", "flex", -90f)))
        assertVec(v(0f, -1f, 0f), neg.getValue("B").transformPoint(v(0f, 0f, -1f)))
    }

    @Test fun childrenFollowTheirParent() {
        val t = segmentTransforms(skeleton(), listOf(JointAngle("j1", "flex", 90f)))
        // C no gira por su cuenta: se mueve exactamente igual que B.
        assertVec(t.getValue("B").transformPoint(v(0f, 0f, -25f)), t.getValue("C").transformPoint(v(0f, 0f, -25f)))
        assertVec(v(0f, 25f, 0f), t.getValue("C").transformPoint(v(0f, 0f, -25f)))
    }

    @Test fun childJointRotatesAboutItsOwnCentreThenFollowsTheParent() {
        val t = segmentTransforms(skeleton(), listOf(JointAngle("j1", "flex", 90f), JointAngle("j2", "flex", 90f)))
        // Un punto 1 mm bajo j2: j2 lo lleva a (0, 1, −20); luego j1 gira el conjunto: (0, 1, −20) → (0, 20, 1).
        assertVec(v(0f, 20f, 1f), t.getValue("C").transformPoint(v(0f, 0f, -21f)))
        // B solo siente a j1.
        assertVec(v(0f, 21f, 0f), t.getValue("B").transformPoint(v(0f, 0f, -21f)))
    }

    @Test fun sphericalJointChainsFlexOutermostAndRotInnermost() {
        // L = Rflex · Rabd · Rrot: a los puntos se les aplica primero rot, luego abd y por último flex.
        val rig = spherical()
        fun at(vararg angles: JointAngle, p: Vec3) = segmentTransforms(rig, angles.toList()).getValue("S").transformPoint(p)
        val flex = JointAngle("s", "flex", 90f)
        val abd = JointAngle("s", "abd", 90f)
        val rot = JointAngle("s", "rot", 90f)
        // abd(y) de (1,0,0) → (0,0,−1); flex(x) de (0,0,−1) → (0,1,0). En el orden contrario saldría (0,0,−1).
        assertVec(v(0f, 1f, 0f), at(flex, abd, p = v(1f, 0f, 0f)))
        // El orden de la lista no importa: el orden aplicado es siempre flex, abd, rot.
        assertVec(v(0f, 1f, 0f), at(abd, flex, p = v(1f, 0f, 0f)))
        // Con los tres: (1,1,0) →rot(z)→ (−1,1,0) →abd(y)→ (0,1,1) →flex(x)→ (0,−1,1).
        assertVec(v(0f, -1f, 1f), at(rot, abd, flex, p = v(1f, 1f, 0f)))
        assertVec(v(0f, -1f, 1f), at(flex, rot, abd, p = v(1f, 1f, 0f)))
    }

    @Test fun realShoulderFlexion90PlusAbduction90GivesAHandComputedPoint() {
        // Valores calculados a mano (Rodrigues) con el centro y los ejes del JSON, fuera del código:
        // punto 200 mm bajo el centro; abd +90° alrededor de y: (0,0,−200) → (−200,0,0);
        // flex +90° alrededor de f = (−0,9859; 0; 0,1675): d·cos + (f×d)·sen + f(f·d)(1−cos) con d = (−200,0,0)
        //   = (0, −33,5, 0) + 197,18·f = (−194,40; −33,50; 33,03).
        val c = rig.joint("shoulder").center
        val p = Vec3(c.x, c.y, c.z - 200f)
        val expected = Vec3(c.x - 194.40f, c.y - 33.50f, c.z + 33.03f)
        val angles = listOf(JointAngle("shoulder", "flex", 90f), JointAngle("shoulder", "abd", 90f))
        assertVec(expected, segmentTransforms(rig, angles).getValue("ARM").transformPoint(p), tol = 0.1f)
        assertVec(expected, segmentTransforms(rig, angles.reversed()).getValue("ARM").transformPoint(p), tol = 0.1f)
    }

    @Test fun rotIsAxialAboutTheRaisedBoneAfterFlexion() {
        val rig = spherical()
        val flexOnly = segmentTransforms(rig, listOf(JointAngle("s", "flex", 90f))).getValue("S")
        val both = segmentTransforms(rig, listOf(JointAngle("s", "flex", 90f), JointAngle("s", "rot", 45f))).getValue("S")
        // El hueso en reposo cuelga a lo largo de −z; tras flex 90° apunta a +y.
        val onAxis = v(0f, 0f, -5f)
        assertVec(v(0f, 5f, 0f), flexOnly.transformPoint(onAxis))
        assertVec(v(0f, 5f, 0f), both.transformPoint(onAxis)) // un punto sobre el eje del hueso levantado no se mueve con rot
        // Un punto a su lado (1,0,0) gira 45° alrededor de ese eje: queda a 1 mm del eje, en (cos45°, 0, cos45°).
        val beside = v(1f, 0f, 0f)
        assertVec(v(1f, 0f, 0f), flexOnly.transformPoint(beside))
        val q = both.transformPoint(beside)
        assertVec(v(0.70711f, 0f, 0.70711f), q)
        assertEquals(1f, kotlin.math.sqrt(q.x * q.x + q.z * q.z), 1e-4f) // sigue a 1 mm del eje (y)
    }

    @Test fun repeatedAnglesOfTheSameAxisAreAdded() {
        val t = segmentTransforms(skeleton(), listOf(JointAngle("j1", "flex", 30f), JointAngle("j1", "flex", 60f)))
        assertVec(v(0f, 1f, 0f), t.getValue("B").transformPoint(v(0f, 0f, -1f)))
    }

    @Test fun unknownJointOrAxisIsRejected() {
        for (bad in listOf(JointAngle("nada", "flex", 10f), JointAngle("j1", "abd", 10f))) {
            try {
                segmentTransforms(skeleton(), listOf(bad))
                fail("debía rechazar $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun extremeOrNonFiniteAnglesNeverGiveNaN() {
        for (deg in listOf(1e9f, -1e9f, 720f, Float.NaN, Float.POSITIVE_INFINITY, Float.MAX_VALUE)) {
            val t = segmentTransforms(spherical(), listOf(JointAngle("s", "flex", deg), JointAngle("s", "abd", deg), JointAngle("s", "rot", deg)))
            for (m in t.values) assertTrue("ángulo $deg", m.m.all { it.isFinite() })
        }
    }

    // --- segmentTransforms: esqueleto real ---

    private val rig = parseRig(File("src/main/assets/anatomy_rig.json").readText())

    @Test fun realRigWithEveryAngleZeroIsIdentityForAllSegments() {
        val t = segmentTransforms(rig, emptyList())
        assertEquals(rig.segmentIds.toSet(), t.keys)
        assertEquals(9, t.size)
        for (m in t.values) assertIdentity(m)
        // También con todos los ángulos puestos a 0 de forma explícita.
        val zeros = rig.segmentIds.mapNotNull { rig.segment(it).joint }.flatMap { j ->
            rig.joint(j).axes.keys.map { JointAngle(j, it, 0f) }
        }
        assertEquals(15, zeros.size) // 3 + 2 + 3 + 1 + 1 + 3 + 1 + 1 ejes
        for (m in segmentTransforms(rig, zeros).values) assertIdentity(m)
    }

    @Test fun realShoulderFlexionBringsTheHangingArmForward() {
        // El cuerpo mira a −y: «delante» es y decreciente. Punto 200 mm bajo el centro del hombro.
        val c = rig.joint("shoulder").center
        val p = Vec3(c.x, c.y, c.z - 200f)
        val q = segmentTransforms(rig, listOf(JointAngle("shoulder", "flex", 90f))).getValue("ARM").transformPoint(p)
        assertTrue("y debía bajar: ${p.y} → ${q.y}", q.y < p.y - 150f)
    }

    @Test fun realKneeFlexionBringsTheShankBackwards() {
        val c = rig.joint("knee").center
        val p = Vec3(c.x, c.y, c.z - 200f)
        val q = segmentTransforms(rig, listOf(JointAngle("knee", "flex", 90f))).getValue("SHANK").transformPoint(p)
        assertTrue("y debía subir: ${p.y} → ${q.y}", q.y > p.y + 150f)
        // El muslo no se entera de la rodilla.
        val t = segmentTransforms(rig, listOf(JointAngle("knee", "flex", 90f)))
        assertIdentity(t.getValue("THIGH"))
        assertIdentity(t.getValue("PELVIS"))
    }

    @Test fun realChainFootFollowsShankAndThigh() {
        val t = segmentTransforms(rig, listOf(JointAngle("hip", "flex", 40f), JointAngle("knee", "flex", 60f)))
        val p = Vec3(-70f, -60f, 10f)
        // FOOT no tiene ángulo propio: se mueve igual que SHANK.
        assertVec(t.getValue("SHANK").transformPoint(p), t.getValue("FOOT").transformPoint(p))
    }

    @Test fun realRigMusclesNameKnownSegments() {
        for (muscle in Muscle.entries) {
            val m = rig.muscleRig(muscle)
            assertTrue(m.originSegment in rig.segmentIds)
            assertTrue(m.insertionSegment in rig.segmentIds)
        }
    }
}
