package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.JointAngle
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.training.Muscle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** El formato del archivo de pose de depuración y la caja ampliada de la ficha con pose. */
class AnatomyDebugTest {

    @Test fun parsesAMuscleWithOneOrSeveralAngles() {
        assertEquals(
            Muscle.BICEPS_BRACHII to listOf(JointAngle("elbow", "flex", 90f)),
            AnatomyDebug.parsePose("BICEPS_BRACHII elbow flex 90\n"),
        )
        assertEquals(
            Muscle.QUADRICEPS to listOf(JointAngle("knee", "flex", 90f), JointAngle("hip", "flex", 60.5f)),
            AnatomyDebug.parsePose("QUADRICEPS knee flex 90\nhip   flex 60,5"),
        )
    }

    @Test fun aPoseCanBeForTheWholeBody() {
        assertEquals(null to listOf(JointAngle("hip_R", "flex", 90f)), AnatomyDebug.parsePose("CUERPO hip_R flex 90"))
    }

    @Test fun rejectsAnythingElse() {
        assertNull(AnatomyDebug.parsePose(""))
        assertNull(AnatomyDebug.parsePose("BICEPS_BRACHII"))
        assertNull(AnatomyDebug.parsePose("NO_ES_MUSCULO elbow flex 90"))
        assertNull(AnatomyDebug.parsePose("BICEPS_BRACHII elbow flex"))
        assertNull(AnatomyDebug.parsePose("BICEPS_BRACHII elbow flex noventa"))
        assertNull(AnatomyDebug.parsePose("BICEPS_BRACHII elbow flex NaN"))
    }

    @Test fun sceneWithoutAnimationByDefault() {
        assertNull(SceneState(emptyArray()).animation)
    }

    @Test fun widenBoxAddsAMarginOnEverySide() {
        val (min, max) = widenBox(Vec3(0f, 0f, 0f) to Vec3(10f, 20f, 30f), 0.5f)
        assertEquals(-5f, min.x, 1e-4f); assertEquals(-10f, min.y, 1e-4f); assertEquals(-15f, min.z, 1e-4f)
        assertEquals(15f, max.x, 1e-4f); assertEquals(30f, max.y, 1e-4f); assertEquals(45f, max.z, 1e-4f)
    }
}
