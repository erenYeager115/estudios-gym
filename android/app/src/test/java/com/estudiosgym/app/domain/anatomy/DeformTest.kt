package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Pruebas de [deformMuscle], [MuscleDeformer] y [DeformedMuscle]. */
class DeformTest {

    private fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

    /** Dos segmentos: A (raíz) y B (articulación j en el origen, eje x). Músculo de A a B por el eje z negativo (10 mm). */
    private fun twoSegments() = Rig(
        segments = listOf(Segment("A", null, null), Segment("B", "A", "j")),
        joints = mapOf("j" to Joint("j", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f)))),
        boneSegments = emptyMap(),
        muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("A", "B", v(0f, 0f, 0f), v(0f, 0f, -10f))),
    )

    /** A → B (j1 en el origen) → C (j2 en z = −20); músculo de A a C con eje de (0,0,0) a (0,0,−30). */
    private fun threeSegments() = Rig(
        segments = listOf(Segment("A", null, null), Segment("B", "A", "j1"), Segment("C", "B", "j2")),
        joints = mapOf(
            "j1" to Joint("j1", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f))),
            "j2" to Joint("j2", v(0f, 0f, -20f), mapOf("flex" to v(1f, 0f, 0f))),
        ),
        boneSegments = emptyMap(),
        muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("A", "C", v(0f, 0f, 0f), v(0f, 0f, -30f))),
    )

    private fun smoothstep(t: Float) = t * t * (3f - 2f * t)

    private fun norm(a: FloatArray, i: Int) = sqrt(a[3 * i] * a[3 * i] + a[3 * i + 1] * a[3 * i + 1] + a[3 * i + 2] * a[3 * i + 2])

    private fun deform(rig: Rig, p: FloatArray, n: FloatArray, angles: List<JointAngle>): Pair<FloatArray, FloatArray> {
        val outP = FloatArray(p.size)
        val outN = FloatArray(n.size)
        deformMuscle(p, n, rig.muscleRig(Muscle.BICEPS_BRACHII), segmentTransforms(rig, angles), outP, outN)
        return outP to outN
    }

    private fun assertPoint(expected: FloatArray, actual: FloatArray, i: Int, tol: Float = 1e-3f) {
        for (k in 0..2) assertEquals("vértice $i, componente $k", expected[k], actual[3 * i + k], tol)
    }

    // --- contrato de la tarea: segmentos contiguos ---

    @Test fun identityTransformsLeaveEverythingUnchanged() {
        val p = floatArrayOf(1f, 2f, -3f, 0f, 0f, -10f, -4f, 1f, 5f)
        val n = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val (outP, outN) = deform(twoSegments(), p, n, emptyList())
        for (i in p.indices) assertEquals(p[i], outP[i], 1e-5f)
        for (i in n.indices) assertEquals(n[i], outN[i], 1e-5f)
    }

    @Test fun adjacentSegmentsBlendWithSmoothstepOfTheAxisParameter() {
        val p = floatArrayOf(1f, 0f, -3f)
        val (outP, _) = deform(twoSegments(), p, floatArrayOf(1f, 0f, 0f), listOf(JointAngle("j", "flex", 90f)))
        val s = smoothstep(0.3f)
        // T_inserción · p = Rx(90°)(1, 0, −3) = (1, 3, 0); T_origen · p = p.
        assertEquals(1f, outP[0], 1e-4f)
        assertEquals(3f * s, outP[1], 1e-4f)
        assertEquals(-3f + 3f * s, outP[2], 1e-4f)
    }

    @Test fun verticesAtTheOriginStayAndVerticesAtTheInsertionMoveWithTheSegment() {
        val rig = twoSegments()
        val angles = listOf(JointAngle("j", "flex", 90f))
        val t = segmentTransforms(rig, angles)
        val p = floatArrayOf(0f, 1f, 0f, 2f, 0f, -0.01f, 1f, 0f, -10f, 0f, 1f, -12f) // t = 0, ≈0, 1 y más allá del final
        val (outP, _) = deform(rig, p, FloatArray(12) { if (it % 3 == 2) 1f else 0f }, angles)
        assertPoint(floatArrayOf(0f, 1f, 0f), outP, 0) // pegado al origen: no se mueve
        assertEquals(2f, outP[3], 1e-3f)
        assertEquals(0f, outP[4], 1e-3f)
        assertEquals(-0.01f, outP[5], 1e-3f)
        val moved1 = t.getValue("B").transformPoint(v(1f, 0f, -10f))
        assertPoint(floatArrayOf(moved1.x, moved1.y, moved1.z), outP, 2) // pegado a la inserción: igual que el segmento
        val moved2 = t.getValue("B").transformPoint(v(0f, 1f, -12f))
        assertPoint(floatArrayOf(moved2.x, moved2.y, moved2.z), outP, 3) // más allá del final: se fija en 1
    }

    @Test fun normalsAreRotatedBlendedAndRenormalised() {
        val rig = twoSegments()
        val p = floatArrayOf(0f, 0f, 0f, 0f, 0f, -5f, 0f, 0f, -10f)
        val n = floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f)
        val (_, outN) = deform(rig, p, n, listOf(JointAngle("j", "flex", 90f)))
        // Rx(90°)(0,1,0) = (0,0,1).
        assertEquals(1f, outN[1], 1e-4f); assertEquals(0f, outN[2], 1e-4f) // t = 0: sin cambio
        assertEquals(0f, outN[7], 1e-4f); assertEquals(1f, outN[8], 1e-4f) // t = 1: del todo con la inserción
        // En medio: mezcla de (0,1,0) y (0,0,1), de longitud 1 tras renormalizar.
        assertEquals(1f, norm(outN, 1), 1e-4f)
        assertEquals(outN[4], outN[5], 1e-4f) // t = 0,5: a medio camino, 45°
        assertTrue(outN[4] > 0.7f && outN[5] > 0.7f)
    }

    @Test fun oppositeNormalsDoNotGiveNaN() {
        // Una rotación de 180° deja la normal justo opuesta a la del origen: a mitad de camino la mezcla es 0.
        val rig = twoSegments()
        val (outP, outN) = deform(rig, floatArrayOf(0f, 0f, -5f), floatArrayOf(0f, 1f, 0f), listOf(JointAngle("j", "flex", 180f)))
        assertTrue(outP.all { it.isFinite() })
        assertTrue(outN.all { it.isFinite() })
        assertEquals(1f, norm(outN, 0), 1e-3f)
    }

    @Test fun extremeAnglesAndDegenerateAxisNeverGiveNaN() {
        val p = FloatArray(30) { (it % 7 - 3) * 1.5f }
        val n = FloatArray(30) { if (it % 3 == 0) 1f else 0f }
        for (deg in listOf(1e9f, -1e9f, 720f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val (outP, outN) = deform(twoSegments(), p, n, listOf(JointAngle("j", "flex", deg)))
            assertTrue("$deg", outP.all { it.isFinite() } && outN.all { it.isFinite() })
        }
        // axisFrom == axisTo: no se divide entre cero y todo sigue al origen.
        val degenerate = Rig(
            segments = listOf(Segment("A", null, null), Segment("B", "A", "j")),
            joints = mapOf("j" to Joint("j", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f)))),
            boneSegments = emptyMap(),
            muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("A", "B", v(1f, 1f, 1f), v(1f, 1f, 1f))),
        )
        val (outP, outN) = deform(degenerate, p, n, listOf(JointAngle("j", "flex", 90f)))
        for (i in p.indices) assertEquals(p[i], outP[i], 1e-5f)
        assertTrue(outN.all { it.isFinite() })
        // Lo mismo con un eje casi nulo.
        val tiny = Rig(
            segments = listOf(Segment("A", null, null), Segment("B", "A", "j")),
            joints = mapOf("j" to Joint("j", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f)))),
            boneSegments = emptyMap(),
            muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("A", "B", v(0f, 0f, 0f), v(0f, 0f, -1e-30f))),
        )
        assertTrue(deform(tiny, p, n, listOf(JointAngle("j", "flex", 90f))).first.all { it.isFinite() })
    }

    @Test fun nonFiniteVertexInputGivesFiniteOutputOrIsRejectedNotCrashing() {
        // Una posición NaN (dato roto) solo estropea su propio vértice y no lanza ninguna excepción.
        val (outP, _) = deform(twoSegments(), floatArrayOf(Float.NaN, 0f, 0f, 1f, 0f, -5f), floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f), emptyList())
        assertEquals(1f, outP[3], 1e-5f)
    }

    @Test fun mismatchedArraySizesAreRejected() {
        val rig = twoSegments()
        val t = segmentTransforms(rig, emptyList())
        try {
            deformMuscle(FloatArray(6), FloatArray(6), rig.muscleRig(Muscle.BICEPS_BRACHII), t, FloatArray(3), FloatArray(6))
            fail("debía rechazar")
        } catch (_: IllegalArgumentException) {
        }
    }

    // --- cadena de tres segmentos ---

    @Test fun middleSegmentRotatingAboutItsOwnJointMovesTheMiddleVerticesFully() {
        val rig = threeSegments()
        // t = 0,4 (z = −12) está en el tramo que solo sigue a B: [0,3 ; 0,517].
        val p = floatArrayOf(1f, 0f, -12f)
        val n = floatArrayOf(1f, 0f, 0f)
        val angles = listOf(JointAngle("j1", "flex", 90f))
        val (outP, _) = deform(rig, p, n, angles)
        val tB = segmentTransforms(rig, angles).getValue("B").transformPoint(v(1f, 0f, -12f))
        assertPoint(floatArrayOf(tB.x, tB.y, tB.z), outP, 0)
        assertEquals(12f, outP[1], 1e-3f) // (1, 0, −12) → (1, 12, 0) del todo, no a medias
        assertEquals(0f, outP[2], 1e-3f)
    }

    @Test fun jointOfTheInsertionDoesNotTouchTheMiddleVertices() {
        val rig = threeSegments()
        val p = floatArrayOf(1f, 0f, -12f, 0f, 0f, -30f, 0f, 1f, 0f)
        val n = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f)
        val (outP, _) = deform(rig, p, n, listOf(JointAngle("j2", "flex", 90f)))
        assertPoint(floatArrayOf(1f, 0f, -12f), outP, 0) // medio: sin cambio
        // Final del músculo (t = 1): con C, que gira 90° alrededor de (0,0,−20): (0,0,−30) → (0,10,−20).
        assertPoint(floatArrayOf(0f, 10f, -20f), outP, 1)
        assertPoint(floatArrayOf(0f, 1f, 0f), outP, 2) // t = 0: con A
    }

    @Test fun chainEndsAreExactlyOriginAndInsertion() {
        val rig = threeSegments()
        val angles = listOf(JointAngle("j1", "flex", 30f), JointAngle("j2", "flex", 70f))
        val t = segmentTransforms(rig, angles)
        val (outP, _) = deform(rig, floatArrayOf(0f, 2f, 0f, 1f, -1f, -30f, 0f, 1f, -45f), FloatArray(9) { if (it % 3 == 0) 1f else 0f }, angles)
        assertPoint(floatArrayOf(0f, 2f, 0f), outP, 0) // origen: identidad
        val end = t.getValue("C").transformPoint(v(1f, -1f, -30f))
        assertPoint(floatArrayOf(end.x, end.y, end.z), outP, 1)
        val beyond = t.getValue("C").transformPoint(v(0f, 1f, -45f))
        assertPoint(floatArrayOf(beyond.x, beyond.y, beyond.z), outP, 2)
    }

    @Test fun chainBlendIsContinuousAlongTheAxis() {
        // Sin saltos: dos vértices muy próximos en el eje acaban muy próximos.
        val rig = threeSegments()
        val angles = listOf(JointAngle("j1", "flex", 60f), JointAngle("j2", "flex", 60f))
        val steps = 300
        val p = FloatArray(3 * (steps + 1)) { if (it % 3 == 2) -30f * (it / 3) / steps else 0f }
        val (outP, _) = deform(rig, p, FloatArray(p.size) { if (it % 3 == 0) 1f else 0f }, angles)
        for (i in 0 until steps) {
            val d = sqrt(
                (outP[3 * i] - outP[3 * i + 3]).let { it * it } + (outP[3 * i + 1] - outP[3 * i + 4]).let { it * it } +
                    (outP[3 * i + 2] - outP[3 * i + 5]).let { it * it },
            )
            assertTrue("salto de $d en el vértice $i", d < 0.5f) // 0,1 mm de paso original
        }
    }

    // --- sin asignar memoria ---

    @Test fun deformerDoesNotAllocateWhenReused() {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        assumeTrue("esta JVM no mide la memoria por hilo", bean != null && bean.isThreadAllocatedMemorySupported)
        bean!!.isThreadAllocatedMemoryEnabled = true
        val rig = threeSegments()
        val muscle = rig.muscleRig(Muscle.BICEPS_BRACHII)
        val transforms = segmentTransforms(rig, listOf(JointAngle("j1", "flex", 40f), JointAngle("j2", "flex", 80f)))
        val count = 2000
        val p = FloatArray(3 * count) { (it % 11 - 5) * 1.3f }
        val n = FloatArray(3 * count) { if (it % 3 == 1) 1f else 0f }
        val outP = FloatArray(p.size)
        val outN = FloatArray(n.size)
        val deformer = MuscleDeformer(muscle)
        repeat(50) { deformer.deform(p, n, transforms, outP, outN) } // calentamiento
        val id = Thread.currentThread().id
        val before = bean.getThreadAllocatedBytes(id)
        val calls = 500
        repeat(calls) { deformer.deform(p, n, transforms, outP, outN) }
        val used = bean.getThreadAllocatedBytes(id) - before
        // Con una sola asignación pequeña por llamada serían más de 8 000 bytes; 2 KB deja margen al propio medidor.
        assertTrue("memoria asignada en $calls llamadas: $used bytes", used < 2048)
    }

    // --- el músculo real ---

    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
    private val rig = parseRig(File("src/main/assets/anatomy_rig.json").readText())

    private fun axisParam(m: MuscleRig, x: Float, y: Float, z: Float): Float {
        val dx = m.axisTo.x - m.axisFrom.x; val dy = m.axisTo.y - m.axisFrom.y; val dz = m.axisTo.z - m.axisFrom.z
        val t = ((x - m.axisFrom.x) * dx + (y - m.axisFrom.y) * dy + (z - m.axisFrom.z) * dz) / (dx * dx + dy * dy + dz * dz)
        return t.coerceIn(0f, 1f)
    }

    private fun slotPositions(d: DeformedMuscle, slot: Int): FloatArray {
        val count = d.pieces[slot].vertexCount
        val out = FloatArray(3 * count)
        d.buffer.duplicate().apply { position(d.positionOffset(slot)) }.get(out)
        return out
    }

    @Test fun deformedMuscleAtRestEqualsTheModel() {
        val d = DeformedMuscle(model, rig, Muscle.BICEPS_BRACHII)
        d.update(segmentTransforms(rig, emptyList()))
        assertTrue(d.pieces.isNotEmpty())
        assertTrue(d.pieces.all { it.side != Side.LEFT && it.muscle == Muscle.BICEPS_BRACHII })
        for ((slot, piece) in d.pieces.withIndex()) {
            val expected = model.positions(piece)
            val actual = slotPositions(d, slot)
            for (i in expected.indices) assertEquals("${piece.id}[$i]", expected[i], actual[i], 1e-3f)
        }
    }

    @Test fun realBicepsElbowFlexionMovesOnlyTheDistalPart() {
        val d = DeformedMuscle(model, rig, Muscle.BICEPS_BRACHII)
        val angles = listOf(JointAngle("elbow", "flex", 90f))
        val transforms = segmentTransforms(rig, angles)
        d.update(transforms)
        val m = rig.muscleRig(Muscle.BICEPS_BRACHII)
        var moved = 0
        var still = 0
        for ((slot, piece) in d.pieces.withIndex()) {
            val src = model.positions(piece)
            val out = slotPositions(d, slot)
            for (i in 0 until piece.vertexCount) {
                val t = axisParam(m, src[3 * i], src[3 * i + 1], src[3 * i + 2])
                val shift = sqrt(
                    (out[3 * i] - src[3 * i]).let { it * it } + (out[3 * i + 1] - src[3 * i + 1]).let { it * it } +
                        (out[3 * i + 2] - src[3 * i + 2]).let { it * it },
                )
                assertTrue("${piece.id}[$i] no finito", shift.isFinite())
                if (t < 0.6f) { // el hombro y el brazo no sienten el codo
                    assertTrue("${piece.id}[$i] t=$t se movió $shift", shift < 0.01f)
                    still++
                } else if (t > 0.98f) {
                    val e = transforms.getValue("FOREARM").transformPoint(Vec3(src[3 * i], src[3 * i + 1], src[3 * i + 2]))
                    assertEquals(e.x, out[3 * i], 0.5f) // cerca del final casi del todo con el antebrazo
                    moved++
                }
            }
        }
        assertTrue("vértices quietos: $still", still > 50)
        assertTrue("vértices del final: $moved", moved > 5)
    }

    @Test fun realPosesKeepEveryEdgeBetweenAFifthAndTripleItsLength() {
        val poses = listOf(
            Muscle.BICEPS_BRACHII to listOf(JointAngle("elbow", "flex", 90f)),
            Muscle.QUADRICEPS to listOf(JointAngle("knee", "flex", 90f), JointAngle("hip", "flex", 60f)),
        )
        for ((muscle, angles) in poses) {
            val d = DeformedMuscle(model, rig, muscle)
            d.update(segmentTransforms(rig, angles))
            var worst = 1f
            var worstLow = 1f
            for ((slot, piece) in d.pieces.withIndex()) {
                val src = model.positions(piece)
                val out = slotPositions(d, slot)
                val idx = model.indices(piece)
                for (k in idx.indices step 3) for (e in 0..2) {
                    val a = idx[k + e]; val b = idx[k + (e + 1) % 3]
                    fun len(arr: FloatArray) = sqrt(
                        (arr[3 * a] - arr[3 * b]).let { it * it } + (arr[3 * a + 1] - arr[3 * b + 1]).let { it * it } +
                            (arr[3 * a + 2] - arr[3 * b + 2]).let { it * it },
                    )
                    val before = len(src)
                    if (before < 0.5f) continue // aristas casi nulas: la razón no significa nada
                    val ratio = len(out) / before
                    if (ratio > worst) worst = ratio
                    if (ratio < worstLow) worstLow = ratio
                }
            }
            assertTrue("$muscle: arista ×$worst", worst <= 3f)
            assertTrue("$muscle: arista ×$worstLow", worstLow >= 0.2f)
        }
    }

    @Test fun updateDoesNotAllocate() {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        assumeTrue("esta JVM no mide la memoria por hilo", bean != null && bean.isThreadAllocatedMemorySupported)
        bean!!.isThreadAllocatedMemoryEnabled = true
        val d = DeformedMuscle(model, rig, Muscle.QUADRICEPS)
        val transforms = segmentTransforms(rig, listOf(JointAngle("knee", "flex", 70f), JointAngle("hip", "flex", 40f)))
        repeat(20) { d.update(transforms) }
        val id = Thread.currentThread().id
        val before = bean.getThreadAllocatedBytes(id)
        repeat(100) { d.update(transforms) }
        val used = bean.getThreadAllocatedBytes(id) - before
        assertTrue("memoria asignada en 100 cuadros: $used bytes", used < 2048)
    }

    @Test fun thereIsOneSlotPerRightOrCentrePieceAndABufferBigEnoughForAll() {
        val d = DeformedMuscle(model, rig, Muscle.ERECTORS)
        val expected = model.piecesOf(Muscle.ERECTORS).count { it.side != Side.LEFT }
        assertEquals(expected, d.pieces.size)
        assertEquals(d.pieces.sumOf { it.vertexCount * 6 }, d.floatCount)
        assertTrue(d.buffer.isDirect)
        var end = 0
        for (slot in d.pieces.indices) {
            assertEquals(end, d.positionOffset(slot))
            assertEquals(end + 3 * d.pieces[slot].vertexCount, d.normalOffset(slot))
            end = d.normalOffset(slot) + 3 * d.pieces[slot].vertexCount
        }
        assertEquals(d.floatCount, end)
        assertTrue(d.slotOf(d.pieces[0].index) == 0 && d.slotOf(-1) == -1)
    }
}
