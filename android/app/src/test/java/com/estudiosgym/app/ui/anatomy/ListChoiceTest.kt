package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.focusBox
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.training.Muscle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Elegir en la lista de la pantalla de Anatomía. */
class ListChoiceTest {
    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
    private val aspect = 0.6f
    private val camera = OrbitCamera().also {
        it.setBounds(model.min, model.max)
        it.frame(model.min, model.max, aspect)
    }

    private fun assertBoxInView(muscle: Muscle) {
        val (min, max) = focusBox(model, muscle, null, null)!!
        val m = FloatArray(16).also { camera.viewProjection(aspect, it) }
        for (x in listOf(min.x, max.x)) for (y in listOf(min.y, max.y)) for (z in listOf(min.z, max.z)) {
            val w = m[3] * x + m[7] * y + m[11] * z + m[15]
            val across = (m[0] * x + m[4] * y + m[8] * z + m[12]) / w
            val up = (m[1] * x + m[5] * y + m[9] * z + m[13]) / w
            assertTrue("$muscle fuera de la vista: $across, $up", w > 0f && abs(across) <= 1f && abs(up) <= 1f)
        }
    }

    @Test fun afterPinchingFarAwayTheChosenMuscleIsInView() {
        // Dos dedos sobre una rodilla, sin haber usado «Acercar».
        val knee = Vec3(-90f, 0f, 500f)
        val m = FloatArray(16).also { camera.viewProjection(aspect, it) }
        val w = m[3] * knee.x + m[7] * knee.y + m[11] * knee.z + m[15]
        camera.zoomAt(4f, (m[0] * knee.x + m[4] * knee.y + m[8] * knee.z + m[12]) / w, (m[1] * knee.x + m[5] * knee.y + m[9] * knee.z + m[13]) / w)

        val choice = listChoice(model, camera, Muscle.BICEPS_BRACHII, camera.view(), focused = false)
        camera.moveTo(choice.view)

        assertTrue(choice.focuses)
        assertBoxInView(Muscle.BICEPS_BRACHII)
    }

    @Test fun fromFarAwayItOnlyTurnsAndGoesBackToTheCentreOfTheBody() {
        val home = camera.homeView()
        camera.pan(0f, 0.5f)

        val choice = listChoice(model, camera, Muscle.LATS, camera.view(), focused = false)

        assertFalse(choice.focuses)
        assertTrue(choice.view.distance == camera.view().distance)
        assertTrue(choice.view.target == home.target)
    }
}
