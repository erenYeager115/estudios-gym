package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DeformedMuscleBoundsTest {

    @Test fun boundsFollowTheDeformedVertices() {
        val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
        val rig = parseRig(File("src/main/assets/anatomy_rig.json").readText())
        val muscle = DeformedMuscle(model, rig, Muscle.BICEPS_BRACHII)
        var previous = FloatArray(6)
        for (degrees in listOf(0f, 90f)) {
            muscle.update(segmentTransforms(rig, listOf(JointAngle("elbow", "flex", degrees))))
            val expected = floatArrayOf(1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f)
            for ((slot, piece) in muscle.pieces.withIndex()) for (v in 0 until piece.vertexCount) for (axis in 0..2) {
                val value = muscle.buffer.get(muscle.positionOffset(slot) + 3 * v + axis)
                expected[axis] = minOf(expected[axis], value)
                expected[axis + 3] = maxOf(expected[axis + 3], value)
            }
            for (i in 0..5) assertEquals(expected[i], muscle.bounds[i], 0f)
            assertNotEquals("la pose cambia la caja", previous.toList(), muscle.bounds.toList())
            previous = muscle.bounds.copyOf()
        }
    }
}
