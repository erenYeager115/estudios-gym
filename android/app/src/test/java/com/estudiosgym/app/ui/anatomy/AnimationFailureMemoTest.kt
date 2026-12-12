package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.Rig
import com.estudiosgym.app.domain.anatomy.Segment
import com.estudiosgym.app.domain.training.Muscle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El fallo de un protagonista se recuerda por (músculo, esqueleto), no por cada `AnimatedScene` nueva. */
class AnimationFailureMemoTest {

    private fun rig() = Rig(listOf(Segment("A", null, null)), emptyMap(), emptyMap(), emptyMap())

    @Test fun nothingIsRememberedAtFirst() {
        assertFalse(AnimationFailureMemo().matches(Muscle.BICEPS_BRACHII, rig()))
    }

    @Test fun sameMuscleAndRigMatchEvenForEveryNewFrame() {
        val memo = AnimationFailureMemo()
        val rig = rig()
        memo.remember(Muscle.BICEPS_BRACHII, rig)
        repeat(3) { assertTrue(memo.matches(Muscle.BICEPS_BRACHII, rig)) }
    }

    @Test fun otherMuscleOrOtherRigDoNotMatch() {
        val memo = AnimationFailureMemo()
        val rig = rig()
        memo.remember(Muscle.BICEPS_BRACHII, rig)
        assertFalse(memo.matches(Muscle.QUADRICEPS, rig))
        assertFalse(memo.matches(Muscle.BICEPS_BRACHII, rig()))
    }

    @Test fun clearForgetsTheFailure() {
        val memo = AnimationFailureMemo()
        val rig = rig()
        memo.remember(Muscle.BICEPS_BRACHII, rig)
        memo.clear()
        assertFalse(memo.matches(Muscle.BICEPS_BRACHII, rig))
    }
}
