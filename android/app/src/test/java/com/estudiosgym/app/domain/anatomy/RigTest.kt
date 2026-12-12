package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Lectura de `anatomy_rig.json` y construcción de la cadena de segmentos de cada músculo. */
class RigTest {

    private val rigJson = File("src/main/assets/anatomy_rig.json").readText()
    private val rig = parseRig(rigJson)
    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())

    private fun assertRejected(json: String) {
        try {
            parseRig(json)
            fail("debía rechazar: $json")
        } catch (_: AnatomyFormatException) {
        }
    }

    // --- esqueleto real ---

    @Test fun realRigHasAllSegmentsJointsAndMuscles() {
        assertEquals(9, rig.segmentIds.size)
        assertEquals("PELVIS", rig.segmentIds.first()) // los padres van antes que los hijos
        assertEquals(8, rig.jointIds.size)
        for (muscle in Muscle.entries) assertNotNull("$muscle", rig.muscleRig(muscle))
        assertEquals(27, Muscle.entries.size)
    }

    @Test fun realRigMapsEveryRightAndCentreBone() {
        val bones = model.pieces.filter { it.kind == PieceKind.BONE && it.side != Side.LEFT }
        assertEquals(53, bones.size)
        for (bone in bones) assertNotNull("${bone.id} sin segmento", rig.segmentOfBone(bone.id))
        assertEquals("ARM", rig.segmentOfBone("humerus_R"))
        assertEquals("SHANK", rig.segmentOfBone("tibia_R"))
        assertNull(rig.segmentOfBone("humerus_L")) // el lado izquierdo no está en el esqueleto
        assertNull(rig.segmentOfBone("no_existe"))
    }

    @Test fun realAxesAreUnitLength() {
        for (id in rig.jointIds) for ((name, axis) in rig.joint(id).axes) {
            val len = sqrt(axis.x * axis.x + axis.y * axis.y + axis.z * axis.z)
            assertEquals("$id/$name", 1f, len, 1e-4f)
        }
        assertEquals(setOf("flex", "abd", "rot"), rig.joint("shoulder").axes.keys)
        assertEquals(setOf("elev", "retr"), rig.joint("scapula").axes.keys)
        assertEquals(setOf("flex"), rig.joint("elbow").axes.keys)
    }

    @Test fun realChainsRunFromOriginToInsertionThroughTheRigPath() {
        assertEquals(listOf("PELVIS", "THIGH", "SHANK"), rig.muscleRig(Muscle.QUADRICEPS).chain)
        assertEquals(listOf("PELVIS", "THIGH", "SHANK"), rig.muscleRig(Muscle.HAMSTRING_MUSCLES).chain)
        assertEquals(listOf("SCAPULA", "ARM", "FOREARM"), rig.muscleRig(Muscle.TRICEPS_BRACHII).chain)
        assertEquals(listOf("SCAPULA", "ARM", "FOREARM"), rig.muscleRig(Muscle.BICEPS_BRACHII).chain)
        assertEquals(listOf("THIGH", "SHANK", "FOOT"), rig.muscleRig(Muscle.GASTROCNEMIUS).chain)
        assertEquals(listOf("SCAPULA", "ARM"), rig.muscleRig(Muscle.DELT_SIDE).chain)
        assertEquals(listOf("TORSO", "SCAPULA", "ARM"), rig.muscleRig(Muscle.LATS).chain)
        assertEquals(listOf("TORSO", "SCAPULA"), rig.muscleRig(Muscle.RHOMBOIDS).chain)
    }

    @Test fun everyRealChainIsConsistent() {
        for (muscle in Muscle.entries) {
            val m = rig.muscleRig(muscle)
            assertEquals("$muscle", m.originSegment, m.chain.first())
            assertEquals("$muscle", m.insertionSegment, m.chain.last())
            assertTrue("$muscle: cadena de ${m.chain.size}", m.chain.size >= 2)
            assertEquals("$muscle", m.chain.size - 1, m.jointParams.size)
            assertEquals("$muscle: segmentos repetidos", m.chain.size, m.chain.toSet().size)
            for (k in m.jointParams.indices) {
                assertTrue("$muscle t=${m.jointParams[k]}", m.jointParams[k] in CHAIN_HALF_WIDTH..(1f - CHAIN_HALF_WIDTH))
                if (k > 0) assertTrue("$muscle: no monótona", m.jointParams[k] >= m.jointParams[k - 1])
            }
        }
    }

    @Test fun realJointParametersFollowTheGeometry() {
        // Bíceps: el hombro está cerca del principio del eje y el codo cerca del final.
        val biceps = rig.muscleRig(Muscle.BICEPS_BRACHII)
        assertTrue(biceps.jointParams[0] <= 0.2f)
        assertTrue(biceps.jointParams[1] >= 0.8f)
        // Sin segmentos intermedios solo hay una transición.
        assertEquals(1, rig.muscleRig(Muscle.DELT_SIDE).jointParams.size)
    }

    // --- caminos del árbol en un esqueleto inventado ---

    private fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

    @Test fun pathCanGoUpAndThenDownTheTree() {
        // R (raíz) con dos hijos X e Y. Músculo de X a Y: X → R → Y.
        val r = Rig(
            segments = listOf(Segment("R", null, null), Segment("X", "R", "jx"), Segment("Y", "R", "jy")),
            joints = mapOf(
                "jx" to Joint("jx", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f))),
                "jy" to Joint("jy", v(0f, 0f, -10f), mapOf("flex" to v(1f, 0f, 0f))),
            ),
            boneSegments = emptyMap(),
            muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("X", "Y", v(0f, 0f, 0f), v(0f, 0f, -10f))),
        )
        assertEquals(listOf("X", "R", "Y"), r.muscleRig(Muscle.BICEPS_BRACHII).chain)
        assertEquals(2, r.muscleRig(Muscle.BICEPS_BRACHII).jointParams.size)
    }

    @Test fun adjacentSegmentsHaveASingleTransition() {
        val r = Rig(
            segments = listOf(Segment("A", null, null), Segment("B", "A", "j")),
            joints = mapOf("j" to Joint("j", v(0f, 0f, 0f), mapOf("flex" to v(1f, 0f, 0f)))),
            boneSegments = emptyMap(),
            muscles = mapOf(Muscle.BICEPS_BRACHII to MuscleDef("B", "A", v(0f, 0f, 0f), v(0f, 0f, -10f))),
        )
        val m = r.muscleRig(Muscle.BICEPS_BRACHII)
        assertEquals(listOf("B", "A"), m.chain)
        assertEquals(1, m.jointParams.size)
    }

    @Test fun unknownMuscleInRigIsAnError() {
        val r = Rig(listOf(Segment("A", null, null)), emptyMap(), emptyMap(), emptyMap())
        try {
            r.muscleRig(Muscle.BICEPS_BRACHII)
            fail("debía fallar")
        } catch (_: NoSuchElementException) {
        }
    }

    // --- JSON roto ---

    @Test fun malformedJsonIsRejected() {
        assertRejected("")
        assertRejected("{")
        assertRejected("[]")
    }

    @Test fun inconsistentDataIsRejected() {
        val base = """{"segments":[{"id":"A","parent":null},{"id":"B","parent":"A","joint":"j"}],
            "joints":{"j":{"center":[0,0,0],"axes":{"flex":[1,0,0]}}},
            "boneSegments":{"x_R":"B"},
            "muscles":{"BICEPS_BRACHII":{"originSegment":"A","insertionSegment":"B","axisFrom":[0,0,0],"axisTo":[0,0,-10]}}}"""
        parseRig(base) // el modelo bueno se acepta
        assertRejected(base.replace("\"parent\":\"A\"", "\"parent\":\"Z\"")) // padre inexistente
        assertRejected(base.replace("\"joint\":\"j\"", "\"joint\":\"k\"")) // articulación inexistente
        assertRejected(base.replace("\"x_R\":\"B\"", "\"x_R\":\"Q\"")) // hueso en un segmento inexistente
        assertRejected(base.replace("\"originSegment\":\"A\"", "\"originSegment\":\"Q\""))
        assertRejected(base.replace("BICEPS_BRACHII", "NO_ES_MUSCULO"))
        assertRejected(base.replace("[1,0,0]", "[0,0,0]")) // eje nulo
        assertRejected(base.replace("\"center\":[0,0,0]", "\"center\":[0,0]")) // el centro necesita tres números
        // Dos raíces.
        assertRejected(base.replace("\"parent\":\"A\"", "\"parent\":null"))
        // Ciclo.
        assertRejected(
            """{"segments":[{"id":"A","parent":"B","joint":"j"},{"id":"B","parent":"A","joint":"j"}],
            "joints":{"j":{"center":[0,0,0],"axes":{"flex":[1,0,0]}}},"boneSegments":{},"muscles":{}}""",
        )
        // Segmento que no es raíz y no tiene articulación.
        assertRejected(base.replace(",\"joint\":\"j\"", ""))
    }

    @Test fun theAxisIsNormalisedOnRead() {
        val r = parseRig(
            """{"segments":[{"id":"A","parent":null},{"id":"B","parent":"A","joint":"j"}],
            "joints":{"j":{"center":[0,0,0],"axes":{"flex":[2,0,0]}}},"boneSegments":{},"muscles":{}}""",
        )
        assertEquals(1f, abs(r.joint("j").axes.getValue("flex").x), 1e-6f)
    }
}
