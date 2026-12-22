package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class EquipmentFrameTest {
    private val skeleton = MeasuredSkeleton.body
    private val clips = parseClips(javaClass.getResource("/clips.json")!!.readText(), skeleton).associateBy { it.id }

    private fun EquipmentScene.transforms() = pieces.flatMap { it.parts }.flatMap { it.transform.toList() }.toFloatArray()

    /** El dibujador lee la foto en su hilo mientras el principal ya ha movido el material al instante siguiente. */
    @Test fun theFrameDoesNotChangeWhenTheClipMovesOn() {
        val clip = clips.getValue("press")
        val gear = clip.scene()
        val scene = clip.sceneAt(0.3f, skeleton, gear, emptyArray())
        val then = gear.transforms()
        assertArrayEquals(then, scene.equipment!!.transforms, 0f)
        val later = clip.sceneAt(1f, skeleton, gear, emptyArray())
        assertFalse(gear.transforms().contentEquals(then))
        assertArrayEquals(then, scene.equipment!!.transforms, 0f)
        assertSame("la malla se sube una vez: la escena es la misma", scene.equipment!!.scene, later.equipment!!.scene)
    }

    @Test fun bodyAndEquipmentAreOfTheSameInstant() {
        val clip = clips.getValue("remo")
        val scene = clip.sceneAt(0.7f, skeleton, clip.scene(), emptyArray())
        val alone = clip.scene()
        assertEquals(clip.poseAt(0.7f, skeleton, alone), scene.animation)
        assertArrayEquals(alone.transforms(), scene.equipment!!.transforms, 0f)
    }

    @Test fun withoutEquipmentThereIsNoFrame() {
        assertNull(SceneState(emptyArray()).equipment)
        val bare = parseClips("""[{"id":"a","nameEs":"A","durationS":1,"keys":[{"t":0},{"t":1,"angles":{"neck.flex":10}}]}]""", skeleton).single()
        assertNull(bare.sceneAt(0.5f, skeleton, bare.scene(), emptyArray()).equipment)
    }
}
