package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La caja que encuadra «Acercar» y desde dónde se mira. */
class FocusBoxTest {
    private val real = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())

    private fun box(muscle: Muscle?, side: Side? = null, piece: Piece? = null) = focusBox(real, muscle, side, piece)

    @Test fun eachBicepsIsFramedOnItsOwnSide() {
        val (leftMin, leftMax) = box(Muscle.BICEPS_BRACHII, Side.LEFT)!!
        val (rightMin, rightMax) = box(Muscle.BICEPS_BRACHII, Side.RIGHT)!!
        assertTrue("izquierdo en x > 0: $leftMin $leftMax", leftMin.x > 0f && leftMax.x > 0f)
        assertTrue("derecho en x < 0: $rightMin $rightMax", rightMin.x < 0f && rightMax.x < 0f)
    }

    @Test fun withoutSideTheRightOneIsFramed() {
        for (m in listOf(Muscle.BICEPS_BRACHII, Muscle.SOLEUS, Muscle.ROTATOR_CUFF)) assertEquals("$m", box(m, Side.RIGHT), box(m, null))
    }

    /** Los que llegan a la línea media por los dos lados se encuadran enteros cuando no hay lado tocado. */
    @Test fun withoutSideMidlineMusclesAreFramedWhole() {
        val whole = Muscle.entries.filter { m ->
            val (min, max) = box(m)!!
            min.x < -1f && max.x > 10f
        }
        assertEquals(
            listOf(
                Muscle.LATS, Muscle.TRAPS_UPPER, Muscle.TRAPS_MID, Muscle.RHOMBOIDS, Muscle.ERECTORS, Muscle.RECTUS_ABDOMINIS,
                Muscle.GLUTE_MAX,
            ),
            whole,
        )
    }

    @Test fun aTouchedSideOfAMidlineMuscleIsStillFramedAlone() {
        val (leftMin, leftMax) = box(Muscle.RHOMBOIDS, Side.LEFT)!!
        val (rightMin, rightMax) = box(Muscle.RHOMBOIDS, Side.RIGHT)!!
        assertTrue("$leftMin $leftMax", leftMin.x >= -1f && leftMax.x > 50f)
        assertTrue("$rightMin $rightMax", rightMax.x <= 1f && rightMin.x < -50f)
    }

    /** Las piezas del centro entran con las del lado que sea. */
    @Test fun centrePiecesGoWithTheChosenSide() {
        fun piece(index: Int, side: Side, x0: Float, x1: Float) = Piece(
            index, "p$index", "p", PieceKind.MUSCLE, Muscle.ERECTORS, side, 0, false, Vec3(x0, 0f, 0f), Vec3(x1, 1f, 1f), 0, 0, 0, 0,
        )
        val model = AnatomyModel(
            listOf(piece(0, Side.LEFT, 5f, 9f), piece(1, Side.RIGHT, -9f, -5f), piece(2, Side.CENTER, -1f, 2f)),
            Vec3(-9f, 0f, 0f), Vec3(9f, 1f, 1f), ByteBuffer.allocate(0), ByteBuffer.allocate(0), 18,
            Skeleton(listOf(Joint2("root", null, Vec3(0f, 0f, 0f), emptyMap(), emptyMap()))),
        )
        // Sin lado: este no llega a la línea media con sus lados, así que el derecho y el centro.
        assertEquals(Vec3(-9f, 0f, 0f) to Vec3(2f, 1f, 1f), focusBox(model, Muscle.ERECTORS, null, null))
        assertEquals(Vec3(-1f, 0f, 0f) to Vec3(9f, 1f, 1f), focusBox(model, Muscle.ERECTORS, Side.LEFT, null))
    }

    @Test fun aPieceWithoutSheetIsFramedAlone() {
        val bone = real.pieces.first { it.kind == PieceKind.BONE && it.side == Side.LEFT }
        assertEquals(bone.min to bone.max, box(null, Side.LEFT, bone))
    }

    @Test fun nothingSelectedHasNoBox() = assertNull(box(null))

    /**
     * Desde el cuerpo entero, «Acercar» deja el bíceps (toda la malla, también lo que tapan pectoral y hombro) llenando la
     * vista: en vertical (411 dp) y en horizontal.
     */
    @Test fun theBicepsFillsAtLeast70PercentOfTheView() {
        for (aspect in listOf(0.935f, 2.4f)) {
            val camera = OrbitCamera()
            camera.setBounds(real.min, real.max)
            camera.frame(real.min, real.max, aspect)
            val (min, max) = box(Muscle.BICEPS_BRACHII)!!
            camera.moveTo(camera.viewOf(min, max, camera.yaw, camera.pitch))
            val m = FloatArray(16).also { camera.viewProjection(aspect, it) }
            val seen = real.piecesOf(Muscle.BICEPS_BRACHII).filter { it.side == Side.RIGHT }.flatMap { piece ->
                List(piece.vertexCount) { v ->
                    val p = real.position(piece, v)
                    val w = m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15]
                    (m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12]) / w to (m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13]) / w
                }
            }
            val width = (seen.maxOf { it.first } - seen.minOf { it.first }) / 2
            val height = (seen.maxOf { it.second } - seen.minOf { it.second }) / 2
            assertTrue("aspecto $aspect: ancho $width, alto $height", maxOf(width, height) >= 0.7f)
            assertTrue("no se sale: $seen", seen.all { it.first in -1f..1f && it.second in -1f..1f })
        }
    }

    private fun rad(degrees: Float) = (degrees * PI / 180).toFloat()

    @Test fun upTo45DegreesTheCurrentTurnIsKept() {
        assertEquals(rad(44f), focusYaw(0f, rad(44f)), 0f)
        assertEquals(rad(-44f), focusYaw(0f, rad(-44f)), 0f)
        assertEquals(0f, focusYaw(0f, rad(46f)), 0f)
        assertEquals(0f, focusYaw(0f, rad(-46f)), 0f)
    }

    @Test fun theAngleGoesAroundTheBack() {
        // De espalda (π) a −140° hay 40°; a −130° hay 50°.
        assertEquals(rad(-140f), focusYaw(rad(180f), rad(-140f)), 0f)
        assertEquals(rad(180f), focusYaw(rad(180f), rad(-130f)), 0f)
        assertEquals(rad(170f), focusYaw(rad(-170f), rad(170f)), 0f)
    }
}
