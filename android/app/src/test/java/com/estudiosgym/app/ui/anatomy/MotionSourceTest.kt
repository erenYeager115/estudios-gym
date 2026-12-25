package com.estudiosgym.app.ui.anatomy

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.SaverScope
import com.estudiosgym.app.domain.anatomy.MOVEMENTS
import com.estudiosgym.app.domain.anatomy.MOVEMENT_CYCLE_SECONDS
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseMuscleInfo
import com.estudiosgym.app.domain.anatomy.poseAt
import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionSourceTest {
    private val model by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }
    private val info by lazy { parseMuscleInfo(File("src/main/assets/anatomy_es.json").readText()).getValue(Muscle.LATS) }
    private val movement by lazy { MOVEMENTS.getValue(info.functions.first().movement) }
    private val source by lazy { MovementSource(model, Muscle.LATS, info, movement, info.functions.first().title, emptyList()) }

    @Test fun aMovementGoesThereAndBackInOneCycle() {
        assertEquals(MOVEMENT_CYCLE_SECONDS, source.periodS, 0f)
        assertEquals(poseAt(movement, 0f), source.sceneAt(0f).animation)
        assertEquals(poseAt(movement, 1f), source.sceneAt(1.2f).animation)
    }

    /** La pantalla completa pinta lo mismo que la tarjeta: el músculo sobre los huesos, sin zonas, piel ni cabeza. */
    @Test fun aMovementLooksLikeItsCard() {
        val scene = source.sceneAt(0.3f)
        assertArrayEquals(muscleSheetStyles(model, Muscle.LATS, MuscleTab.DOES, info), scene.styles)
        assertTrue(scene.zones.isEmpty())
        assertNull(scene.equipment)
        assertFalse(source.showLook)
        assertFalse(source.showHead)
        assertEquals(movementCamera(model, Muscle.LATS, movement).snapshot().toList(), source.newCamera().snapshot().toList())
    }

    @Test fun thePlaybackStateSurvivesBeingSaved() {
        val camera = OrbitCamera(yaw = 1f, pitch = 0.4f).apply { frame(model.min, model.max, 1f); rotate(0.3f, 0.1f) }
        val state = PlaybackState(camera, mutableFloatStateOf(1.7f), playing = false, slow = true)
        val saved = with(PlaybackState.Saver) { SaverScope { true }.save(state) }!!
        val back = PlaybackState.Saver.restore(saved)!!
        assertEquals(camera.snapshot().toList(), back.camera.snapshot().toList())
        assertEquals(1.7f, back.seconds.floatValue, 0f)
        assertFalse(back.playing)
        assertTrue(back.slow)
    }
}
