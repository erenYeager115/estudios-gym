package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.EquipmentDto
import com.estudiosgym.app.domain.anatomy.EquipmentFrame
import com.estudiosgym.app.domain.anatomy.EquipmentKind
import com.estudiosgym.app.domain.anatomy.EquipmentScene
import com.estudiosgym.app.domain.anatomy.MuscleGroup
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EquipmentDrawingTest {

    @Test fun equipmentIdsAreNeitherBackgroundNorBodyAndDifferPerPiece() {
        val a = OutlineIds.encodeEquipment(0)
        val b = OutlineIds.encodeEquipment(1)
        assertEquals(OutlineIds.EQUIPMENT, OutlineIds.decodeGroup(a))
        assertTrue(OutlineIds.EQUIPMENT in OutlineIds.FIRST_MUSCLE_GROUP + MuscleGroup.entries.size..0xFF)
        assertNotEquals(OutlineIds.decodeKey(a), OutlineIds.decodeKey(b))
        assertNotNull(OutlineIds.decodeKey(a))
        assertNotEquals("el alfa 0 es el fondo", 0, a and 0xFF)
        assertFalse(OutlineIds.isSelected(a))
    }

    @Test fun equipmentIsNeutralGrey() {
        for (kind in EquipmentKind.entries) {
            val c = PieceColors.equipment(kind)
            assertEquals(c[0], c[1], 0.03f)
            assertEquals(c[1], c[2], 0.03f)
        }
    }

    /** El recorte de las líneas no puede cortar el material, que sale mucho del cuerpo. */
    @Test fun theLineAreaContainsEveryVertexOfTheEquipment() {
        val scene = EquipmentScene(listOf(
            EquipmentDto("bar", "BARBELL", listOf(100f, -300f, 1400f), listOf(0f, 20f, 35f)),
            EquipmentDto("bench", "INCLINE_BENCH", listOf(0f, 200f, 0f)),
            EquipmentDto("cable", "CABLE", listOf(900f, 0f, 0f), attachTo = "bar.center"),
        ))
        val frame = EquipmentFrame(scene)
        val camera = OrbitCamera(yaw = 0.6f)
        camera.frame(Vec3(-1300f, -1000f, 0f), Vec3(1300f, 1000f, 2400f), 0.6f)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        camera.matrices(0.6f, view, vp)
        val area = ScreenBounds()
        area.reset()
        EquipmentRenderer.addBounds(frame, area, view, vp, FloatArray(16))
        area.finish(600, 1000, 0)
        assertTrue("${area.width}×${area.height}", area.width < 600 && area.height < 1000)
        for (part in scene.pieces.flatMap { it.parts }) for (i in part.mesh.positions.indices step 3) {
            val p = part.mesh.positions
            val m = part.transform
            val w = FloatArray(3) { m[it] * p[i] + m[4 + it] * p[i + 1] + m[8 + it] * p[i + 2] + m[12 + it] }
            val c = FloatArray(4) { vp[it] * w[0] + vp[4 + it] * w[1] + vp[8 + it] * w[2] + vp[12 + it] }
            val x = (c[0] / c[3] * 0.5f + 0.5f) * 600
            val y = (c[1] / c[3] * 0.5f + 0.5f) * 1000
            assertTrue("$x, $y", x >= area.x - 0.1f && x <= area.x + area.width + 0.1f && y >= area.y - 0.1f && y <= area.y + area.height + 0.1f)
        }
    }

    /** El suelo solo se dibuja desde arriba: desde abajo no puede agrandar el recorte de las líneas. */
    @Test fun theFloorCountsOnlyWhenItIsDrawn() {
        fun width(kinds: List<String>, pitch: Float): Int {
            val camera = OrbitCamera(pitch = pitch)
            camera.frame(Vec3(-3000f, -3000f, 0f), Vec3(3000f, 3000f, 2400f), 0.6f)
            val view = FloatArray(16)
            val vp = FloatArray(16)
            camera.matrices(0.6f, view, vp)
            val area = ScreenBounds()
            area.reset()
            val scene = EquipmentScene(kinds.map { EquipmentDto(it.lowercase(), it) })
            EquipmentRenderer.addBounds(EquipmentFrame(scene), area, view, vp, FloatArray(16))
            area.finish(600, 1000, 0)
            return area.width
        }
        val rack = listOf("RACK")
        assertTrue("desde arriba cuenta", width(rack + "FLOOR", 0.3f) > width(rack, 0.3f))
        assertEquals("desde abajo no", width(rack, -0.3f), width(rack + "FLOOR", -0.3f))
        assertEquals(0, width(listOf("FLOOR"), -0.3f))
    }

    /** Todas las piezas en un solo búfer: los índices de cada una tienen que apuntar a sus propios vértices. */
    @Test fun buffersKeepEveryTriangleOfEveryPart() {
        val scene = EquipmentScene(EquipmentKind.entries.map { EquipmentDto(it.name.lowercase(), it.name, attachTo = if (it == EquipmentKind.CABLE) "hand_R" else null) })
        val buffers = EquipmentRenderer.pack(scene)
        var at = 0
        for ((k, part) in scene.pieces.flatMap { it.parts }.withIndex()) {
            assertEquals(at, buffers.firstIndex[k])
            assertEquals(part.mesh.indices.size, buffers.indexCount[k])
            for (index in part.mesh.indices) {
                val from = (index.toInt() and 0xFFFF) * 3
                val packed = buffers.indices[at++] * 6
                for (c in 0..2) {
                    assertEquals(part.mesh.positions[from + c], buffers.vertices[packed + c], 0f)
                    assertEquals(part.mesh.normals[from + c], buffers.vertices[packed + 3 + c], 0f)
                }
            }
        }
        assertEquals(scene.triangleCount * 3, at)
    }
}
