package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {

    @Test
    fun angleOfStraightLimbIs180() {
        val pose = poseOf(
            lm(Landmark.RIGHT_HIP, 0.5f, 0.5f),
            lm(Landmark.RIGHT_KNEE, 0.5f, 0.7f),
            lm(Landmark.RIGHT_ANKLE, 0.5f, 0.9f),
        )
        val body = Body(constantTrack(pose))
        assertEquals(180f, body.kneeAngle(0)!!, 0.01f)
    }

    @Test
    fun rightAngleIs90() {
        val pose = poseOf(
            lm(Landmark.RIGHT_HIP, 0.5f, 0.5f),
            lm(Landmark.RIGHT_KNEE, 0.5f, 0.7f),
            lm(Landmark.RIGHT_ANKLE, 0.7f, 0.7f),
        )
        val body = Body(constantTrack(pose))
        assertEquals(90f, body.kneeAngle(0)!!, 0.01f)
    }

    @Test
    fun hipAndElbowAnglesUseTheirOwnTriples() {
        val pose = poseOf(
            lm(Landmark.RIGHT_SHOULDER, 0.5f, 0.3f),
            lm(Landmark.RIGHT_ELBOW, 0.5f, 0.5f),
            lm(Landmark.RIGHT_WRIST, 0.7f, 0.5f),
            lm(Landmark.RIGHT_HIP, 0.5f, 0.7f),
            lm(Landmark.RIGHT_KNEE, 0.7f, 0.7f),
        )
        val body = Body(constantTrack(pose))
        assertEquals(90f, body.elbowAngle(0)!!, 0.01f)
        assertEquals(90f, body.hipAngle(0)!!, 0.01f)
    }

    @Test
    fun angleCorrectsForImageAspect() {
        // En una imagen de 200x100 un desplazamiento de 0,1 en x vale el doble que en y.
        val pose = poseOf(
            lm(Landmark.RIGHT_HIP, 0.5f, 0.5f),
            lm(Landmark.RIGHT_KNEE, 0.5f, 0.6f),
            lm(Landmark.RIGHT_ANKLE, 0.6f, 0.6f),
            lm(Landmark.RIGHT_HEEL, 0.55f, 0.65f),
            lm(Landmark.RIGHT_FOOT_INDEX, 0.7f, 0.65f),
        )
        val body = Body(constantTrack(pose, width = 200, height = 100))
        assertEquals(90f, body.kneeAngle(0)!!, 0.01f)
        assertEquals(0.2f, body.forward(0, BodyPart.ANKLE)!! - body.forward(0, BodyPart.KNEE)!!, 0.001f)
    }

    private fun leanPose(shoulderX: Float, shoulderY: Float, facingRight: Boolean) = poseOf(
        lm(Landmark.RIGHT_SHOULDER, shoulderX, shoulderY),
        lm(Landmark.RIGHT_HIP, 0.5f, 0.5f),
        lm(Landmark.RIGHT_HEEL, if (facingRight) 0.45f else 0.55f, 0.9f),
        lm(Landmark.RIGHT_FOOT_INDEX, if (facingRight) 0.55f else 0.45f, 0.9f),
    )

    @Test
    fun torsoLeanIsZeroUprightAnd90Horizontal() {
        val upright = Body(constantTrack(leanPose(0.5f, 0.3f, facingRight = true)))
        assertEquals(0f, upright.torsoLean(0)!!, 0.01f)
        val horizontal = Body(constantTrack(leanPose(0.7f, 0.5f, facingRight = true)))
        assertEquals(90f, horizontal.torsoLean(0)!!, 0.01f)
    }

    @Test
    fun torsoLeanIsPositiveWhenShoulderAheadOfHipForBothFacings() {
        // Mirando a la derecha el hombro «por delante» está a la derecha; a la izquierda, a la izquierda.
        val right = Body(constantTrack(leanPose(0.6f, 0.3f, facingRight = true)))
        assertEquals(1, right.facing)
        assertTrue(right.torsoLean(0)!! > 0f)
        val left = Body(constantTrack(leanPose(0.4f, 0.3f, facingRight = false)))
        assertEquals(-1, left.facing)
        assertEquals(right.torsoLean(0)!!, left.torsoLean(0)!!, 0.01f)
        // Y negativo si el hombro queda por detrás.
        val behind = Body(constantTrack(leanPose(0.4f, 0.3f, facingRight = true)))
        assertTrue(behind.torsoLean(0)!! < 0f)
    }

    @Test
    fun sideIsTheMoreVisibleOne() {
        assertEquals(Side.LEFT, Body(constantTrack(standingPose(leftVis = 0.9f, rightVis = 0.4f))).side)
        assertEquals(Side.RIGHT, Body(constantTrack(standingPose(leftVis = 0.4f, rightVis = 0.9f))).side)
    }

    @Test
    fun bodyUsesThePointsOfTheChosenSide() {
        val pose = standingPose(leftVis = 0.4f, rightVis = 0.9f)
        val body = Body(constantTrack(pose))
        assertEquals(pose[Landmark.RIGHT_KNEE.index], body.point(0, BodyPart.KNEE))
    }

    @Test
    fun facingFollowsToeVersusHeel() {
        val right = standingPose() // punta (0,56) a la derecha del talón (0,48)
        assertEquals(1, Body(constantTrack(right)).facing)
        val mirrored = Array(33) { i -> right[i].copy(x = 1f - right[i].x) }
        assertEquals(-1, Body(constantTrack(mirrored)).facing)
    }

    private fun shoulderTrack(deltaX: Float) = constantTrack(
        poseOf(
            lm(Landmark.LEFT_SHOULDER, 0.5f - deltaX / 2, 0.30f),
            lm(Landmark.RIGHT_SHOULDER, 0.5f + deltaX / 2, 0.30f),
            lm(Landmark.LEFT_HIP, 0.5f, 0.55f),
            lm(Landmark.RIGHT_HIP, 0.5f, 0.55f),
        )
    )

    @Test
    fun viewIsSideWhenShouldersOverlap() {
        // |Δx| / torso = 0,05 / 0,25 = 0,2
        assertEquals(CameraView.SIDE, Body(shoulderTrack(0.05f)).view)
    }

    @Test
    fun obliqueBetween025And07() {
        // 0,0875 / 0,25 = 0,35 y 0,15 / 0,25 = 0,6 (tres cuartos)
        assertEquals(CameraView.OBLIQUE, Body(shoulderTrack(0.0875f)).view)
        assertEquals(CameraView.OBLIQUE, Body(shoulderTrack(0.15f)).view)
    }

    @Test
    fun frontalAbove07() {
        // 0,25 / 0,25 = 1,0
        assertEquals(CameraView.FRONTAL, Body(shoulderTrack(0.25f)).view)
    }

    @Test
    fun unreliablePointsGiveNull() {
        val pose = poseOf(
            lm(Landmark.RIGHT_SHOULDER, 0.5f, 0.3f),
            lm(Landmark.RIGHT_ELBOW, 0.5f, 0.45f, visibility = 0.5f),
            lm(Landmark.RIGHT_WRIST, 0.5f, 0.58f),
            lm(Landmark.RIGHT_HIP, 0.5f, 0.55f),
        )
        val body = Body(constantTrack(pose))
        assertNull(body.point(0, BodyPart.ELBOW))
        assertNull(body.elbowAngle(0))
        assertNull(body.forward(0, BodyPart.ELBOW))
        assertNull(body.up(0, BodyPart.ELBOW))
        assertNotNull(body.point(0, BodyPart.WRIST))
    }

    @Test
    fun forwardAndUpFollowFacingAndImageAxes() {
        val pose = standingPose()
        val body = Body(constantTrack(pose))
        // «arriba» es −y; con facing +1 «adelante» es +x
        assertEquals(-0.30f, body.up(0, BodyPart.SHOULDER)!!, 0.001f)
        assertEquals(0.56f, body.forward(0, BodyPart.FOOT_INDEX)!!, 0.001f)
        val mirrored = Array(33) { i -> pose[i].copy(x = 1f - pose[i].x) }
        val m = Body(constantTrack(mirrored))
        // Espejo: x pasa a 0,44 y facing a −1, así que «adelante» vale −0,44; las diferencias se conservan.
        assertEquals(-0.44f, m.forward(0, BodyPart.FOOT_INDEX)!!, 0.001f)
        assertEquals(
            body.forward(0, BodyPart.FOOT_INDEX)!! - body.forward(0, BodyPart.HEEL)!!,
            m.forward(0, BodyPart.FOOT_INDEX)!! - m.forward(0, BodyPart.HEEL)!!,
            0.001f,
        )
    }

    @Test
    fun scalesAreMediansOfSegmentLengths() {
        val body = Body(constantTrack(standingPose()))
        assertEquals(0.20f, body.thigh, 0.001f)      // cadera 0,55 → rodilla 0,75
        assertEquals(0.25f, body.torso, 0.001f)      // hombro 0,30 → cadera 0,55
        assertEquals(0.15f, body.upperArm, 0.001f)   // hombro 0,30 → codo 0,45
        assertEquals(0.08f, body.foot, 0.001f)       // talón 0,48 → punta 0,56
        assertEquals(body.thigh, body.unit(BodyUnit.THIGH), 0f)
        assertEquals(body.torso, body.unit(BodyUnit.TORSO), 0f)
        assertEquals(body.upperArm, body.unit(BodyUnit.UPPER_ARM), 0f)
    }

    @Test
    fun smoothKeepsNullsAndAveragesWithin150ms() {
        val times = longArrayOf(0, 50, 100, 150, 200)
        val out = smooth(listOf(0f, 3f, 6f, 9f, 12f), times)
        assertEquals(1.5f, out[0]!!, 0.001f)   // 0 y 50 (100 queda a más de 75 ms)
        assertEquals(3f, out[1]!!, 0.001f)     // 0, 50, 100
        assertEquals(6f, out[2]!!, 0.001f)     // 50, 100, 150
        assertEquals(10.5f, out[4]!!, 0.001f)

        val withGap = smooth(listOf(0f, 3f, null, 9f, 12f), times)
        assertNull(withGap[2])
        assertEquals(1.5f, withGap[1]!!, 0.001f)  // 0 y 3; el hueco no cuenta
        assertEquals(10.5f, withGap[3]!!, 0.001f) // 9 y 12
    }

    private fun headPose(noseX: Float, earX: Float = 0.5f) = poseOf(
        lm(Landmark.RIGHT_SHOULDER, 0.5f, 0.3f),
        lm(Landmark.RIGHT_HIP, 0.5f, 0.55f),
        lm(Landmark.NOSE, noseX, 0.2f),
        lm(Landmark.RIGHT_EAR, earX, 0.2f),
    )

    @Test
    fun facingFromTheNoseWhenTheFeetAreNotReliable() {
        assertEquals(1, Body(constantTrack(headPose(noseX = 0.56f))).facing)
        assertEquals(-1, Body(constantTrack(headPose(noseX = 0.44f))).facing)
    }

    @Test
    fun facingIsUnknownWithoutAnyCue() {
        // Sin pies, con la nariz casi sobre la oreja y sin rodillas: no se sabe, y no se supone la derecha.
        val body = Body(constantTrack(headPose(noseX = 0.51f)))
        assertEquals(0, body.facing)
        assertNull(body.forward(0, BodyPart.SHOULDER))
        assertNull(body.torsoLean(0))
        // Lo que no depende del sentido sigue midiéndose.
        assertNotNull(body.up(0, BodyPart.SHOULDER))
    }

    @Test
    fun facingFromTheKneeWhenSeated() {
        fun seated(kneeX: Float) = poseOf(
            lm(Landmark.RIGHT_SHOULDER, 0.5f, 0.3f), lm(Landmark.RIGHT_HIP, 0.5f, 0.55f), lm(Landmark.RIGHT_KNEE, kneeX, 0.58f),
        )
        assertEquals(1, Body(constantTrack(seated(0.7f))).facing)
        assertEquals(-1, Body(constantTrack(seated(0.3f))).facing)
        assertEquals(0, Body(constantTrack(seated(0.5f))).facing)
    }

    @Test
    fun fewReliableFeetDoNotDecideTheFacing() {
        // Solo 1 de 10 fotogramas con pies fiables (menos del 20 %): no bastan.
        val feet = leanPose(0.5f, 0.3f, facingRight = false)
        val none = headPose(0.51f)
        val track = PersonTrack(100, 100, LongArray(10) { it * 100L }, List(10) { if (it == 0) feet else none })
        assertEquals(0, Body(track).facing)
    }

    /** Persona en diagonal (hombros separados 0,14, torso 0,25) con la cara a la profundidad [noseZ] respecto a las orejas. */
    private fun diagonal(leftX: Float, rightX: Float, noseZ: Float, faceVis: Float = 0.9f) = poseOf(
        lm(Landmark.LEFT_SHOULDER, leftX, 0.30f), lm(Landmark.RIGHT_SHOULDER, rightX, 0.30f),
        lm(Landmark.LEFT_HIP, leftX, 0.55f), lm(Landmark.RIGHT_HIP, rightX, 0.55f),
    ).also {
        it[Landmark.NOSE.index] = Point(0.5f, 0.2f, noseZ, faceVis)
        it[Landmark.LEFT_EAR.index] = Point(0.47f, 0.2f, 0f, faceVis)
        it[Landmark.RIGHT_EAR.index] = Point(0.53f, 0.2f, 0f, faceVis)
    }

    @Test
    fun viewIsFrontalFromBehindEvenWithSmallShoulderRatio() {
        val body = Body(constantTrack(diagonal(0.43f, 0.57f, noseZ = 0.25f)))
        assertEquals(CameraView.FRONTAL, body.view)
    }

    @Test
    fun diagonalFromTheFrontStaysOblique() {
        // Nariz más cerca que las orejas y hombro izquierdo a la derecha de la imagen: de frente en diagonal.
        val body = Body(constantTrack(diagonal(0.57f, 0.43f, noseZ = -0.2f)))
        assertEquals(CameraView.OBLIQUE, body.view)
    }

    @Test
    fun backCueIsIgnoredWhenTheFaceIsNotReliableOrTheViewIsSide() {
        assertEquals(CameraView.OBLIQUE, Body(constantTrack(diagonal(0.43f, 0.57f, noseZ = 0.25f, faceVis = 0.2f))).view)
        // De lado puro (hombros casi juntos) la pista de espaldas no se mira.
        assertEquals(CameraView.SIDE, Body(constantTrack(diagonal(0.49f, 0.51f, noseZ = 0.25f))).view)
    }
}
