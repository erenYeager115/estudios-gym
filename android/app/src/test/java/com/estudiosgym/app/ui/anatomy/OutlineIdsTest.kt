package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.MuscleGroup
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OutlineIdsTest {

    private val model by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }

    @Test fun roundTripForEveryGroupSideAndSelection() {
        for (key in listOf(1, 2, 255, 256, 4_000, OutlineIds.MAX_KEY)) for (side in Side.entries) for (selected in listOf(false, true)) {
            for (group in MuscleGroup.entries) {
                val id = OutlineIds.encode(key, side, group, PieceKind.MUSCLE, selected)
                assertEquals(key, OutlineIds.decodeKey(id))
                assertEquals(OutlineIds.FIRST_MUSCLE_GROUP + group.ordinal, OutlineIds.decodeGroup(id))
                assertEquals(side, OutlineIds.decodeSide(id))
                assertEquals(selected, OutlineIds.isSelected(id))
            }
            val bone = OutlineIds.encode(key, side, null, PieceKind.BONE, selected)
            val base = OutlineIds.encode(key, side, null, PieceKind.BASE, selected)
            assertEquals(OutlineIds.BONE, OutlineIds.decodeGroup(bone))
            assertEquals(OutlineIds.BASE, OutlineIds.decodeGroup(base))
            assertEquals(key, OutlineIds.decodeKey(bone))
            assertEquals(key, OutlineIds.decodeKey(base))
        }
    }

    @Test fun zeroIsTheBackground() {
        assertNull(OutlineIds.decodeKey(0))
        assertNull(OutlineIds.decodeSide(0))
        assertEquals(OutlineIds.BACKGROUND, OutlineIds.decodeGroup(0))
        assertFalse(OutlineIds.isSelected(0))
    }

    @Test fun keysOutOfRangeAndMusclesWithoutGroupAreRejected() {
        for (bad in listOf(-1, 0, OutlineIds.MAX_KEY + 1)) {
            try {
                OutlineIds.encode(bad, Side.LEFT, null, PieceKind.BONE, false)
            } catch (_: IllegalArgumentException) {
                continue
            }
            fail("debía fallar con $bad")
        }
        try {
            OutlineIds.encode(1, Side.LEFT, null, PieceKind.MUSCLE, false)
        } catch (_: IllegalArgumentException) {
            return
        }
        fail("un músculo sin grupo debía fallar")
    }

    /** Sin línea en el centro: las dos mitades de cada músculo comparten clave y grupo, y solo se distinguen por el lado. */
    @Test fun bothHalvesOfEveryMuscleShareTheLineKeyInTheRealModel() {
        val keys = OutlineIds.lineKeys(model.pieces)
        var pairs = 0
        for (left in model.pieces) {
            if (left.kind != PieceKind.MUSCLE || left.side != Side.LEFT) continue
            val right = model.byId(left.id.removeSuffix("_L") + "_R") ?: throw AssertionError("${left.id} sin pareja")
            assertEquals(left.id, keys[left.index], keys[right.index])
            assertEquals(left.id, left.group, right.group)
            val a = OutlineIds.encode(keys[left.index], left.side, left.group, left.kind, false)
            val b = OutlineIds.encode(keys[right.index], right.side, right.group, right.kind, false)
            assertEquals(OutlineIds.decodeKey(a), OutlineIds.decodeKey(b))
            assertEquals(OutlineIds.decodeGroup(a), OutlineIds.decodeGroup(b))
            assertNotEquals(OutlineIds.decodeSide(a), OutlineIds.decodeSide(b))
            pairs++
        }
        assertEquals(model.pieces.count { it.kind == PieceKind.MUSCLE }, 2 * pairs)
    }

    @Test fun differentStructuresHaveDifferentPositiveKeys() {
        val keys = OutlineIds.lineKeys(model.pieces)
        assertTrue(keys.all { it in 1..OutlineIds.MAX_KEY })
        val names = model.pieces.map { it.id.replace(Regex("_[LRC]$"), "") }
        assertEquals(names.toSet().size, keys.toSet().size)
        for (i in keys.indices) for (j in keys.indices) assertEquals(names[i] == names[j], keys[i] == keys[j])
    }

    /** Los coeficientes que usa el sombreador de líneas devuelven la distancia real a la cámara. */
    @Test fun depthCoefficientsRecoverTheDistance() {
        val camera = OrbitCamera()
        camera.frame(Vec3(-300f, -200f, 0f), Vec3(300f, 100f, 1700f))
        camera.rotate(0.7f, 0.3f)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        camera.matrices(0.6f, view, vp)
        val out = FloatArray(2)
        OutlinePass.depthCoefficients(view, vp, out)
        for (p in listOf(floatArrayOf(0f, -100f, 800f), floatArrayOf(200f, 50f, 1500f))) {
            fun row(m: FloatArray, r: Int) = m[r] * p[0] + m[4 + r] * p[1] + m[8 + r] * p[2] + m[12 + r]
            val distance = -row(view, 2)
            val window = row(vp, 2) / row(vp, 3) * 0.5f + 0.5f
            assertEquals(distance, out[1] / (2f * window - 1f + out[0]), distance * 0.002f)
        }
    }
}
