package com.estudiosgym.app.domain.technique

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

class AnalyzerTest {
    /** Analizador falso: señal = altura de la cadera; tres fallos «F» de distinta claridad y un acierto. */
    private class FakeAnalyzer(
        override val amplitudeUnit: BodyUnit = BodyUnit.THIGH,
        private val useWrist: Boolean = false,
    ) : ExerciseAnalyzer {
        override val exerciseIds = setOf("fake")
        override val repShape = RepShape.DOWN_UP
        override val minAmplitude = 0.5f
        override fun repSignal(body: Body, i: Int): Float? =
            body.up(i, if (useWrist) BodyPart.WRIST else BodyPart.HIP)

        override fun evaluate(body: Body, reps: List<Rep>): List<Finding> {
            val mags = listOf(1f, 3f, 2f)
            val out = ArrayList<Finding>()
            reps.forEachIndexed { k, r ->
                out.add(Finding("F", Verdict.FAULT, 2, r.number, r.turnIndex, mags[k % 3]))
            }
            out.add(Finding("G", Verdict.GOOD, 0, 1, reps[0].turnIndex, 1f))
            return out
        }
    }

    private fun moved(base: Array<Point>, hipY: Float?, wristVis: Float? = null): Array<Point> {
        val p = base.copyOf()
        if (hipY != null) {
            for (l in listOf(Landmark.LEFT_HIP, Landmark.RIGHT_HIP)) {
                p[l.index] = p[l.index].copy(y = hipY)
            }
        }
        if (wristVis != null) {
            for (l in listOf(Landmark.LEFT_WRIST, Landmark.RIGHT_WRIST)) {
                p[l.index] = p[l.index].copy(visibility = wristVis)
            }
        }
        return p
    }

    /** 1 s quieto, 3 repeticiones de 1,2 s (la cadera baja 0,15) y 0,5 s quieto, a 10 fotogramas/s. */
    private fun squatTrack(
        transform: (Int, Array<Point>) -> Array<Point> = { _, p -> p },
        reps: Int = 3,
    ): PoseTrack {
        val n = 10 + reps * 12 + 5
        val frames = (0 until n).map { i ->
            val y = if (i < 10 || i >= 10 + reps * 12) 0.55f else {
                val t = (i - 10) % 12
                0.55f + 0.15f * (0.5f - 0.5f * cos(2 * PI.toFloat() * t / 12f))
            }
            PoseFrame(i * 100L, listOf(transform(i, moved(standingPose(), y))))
        }
        return PoseTrack(100, 100, frames)
    }

    @Test
    fun analyzeWithFakeAnalyzerReturnsGroupedMarkersAndScore() {
        val out = analyze("fake", squatTrack(), listOf(FakeAnalyzer()))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertEquals(3, out.reps.size)
        val f = out.markers.single { it.code == "F" }
        assertEquals(2, f.rep)
        assertEquals(listOf(1, 3), f.alsoInReps)
        assertEquals(1, out.markers.count { it.code == "G" })
        assertEquals(8, out.score.value)
        assertTrue(out.score.reliable)
        assertEquals(CameraView.SIDE, out.view)
        assertEquals(0f, out.unseenFraction, 0f)
    }

    @Test
    fun analyzeRejectsFrontal() {
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                it[Landmark.LEFT_SHOULDER.index] = it[Landmark.LEFT_SHOULDER.index].copy(x = 0.3f)
                it[Landmark.RIGHT_SHOULDER.index] = it[Landmark.RIGHT_SHOULDER.index].copy(x = 0.7f)
            }
        })
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.FRONTAL_VIEW),
            analyze("fake", track, listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun analyzeRejectsEditedVideo() {
        // A mitad del vídeo toda la persona salta 0,3 a un lado y se queda allí: un corte.
        val track = squatTrack({ i, p ->
            if (i < 25) p else p.map { it.copy(x = it.x + 0.3f) }.toTypedArray()
        })
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.EDITED_VIDEO),
            analyze("fake", track, listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun analyzeRejectsBackViewInDiagonal() {
        // Hombros separados 0,14 (diagonal) pero de espaldas: el hombro izquierdo cae a la izquierda y
        // la nariz queda más lejos de la cámara que las orejas.
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                it[Landmark.LEFT_SHOULDER.index] = it[Landmark.LEFT_SHOULDER.index].copy(x = 0.43f)
                it[Landmark.RIGHT_SHOULDER.index] = it[Landmark.RIGHT_SHOULDER.index].copy(x = 0.57f)
                it[Landmark.NOSE.index] = Point(0.5f, 0.2f, 0.25f, 0.9f)
                it[Landmark.LEFT_EAR.index] = Point(0.47f, 0.2f, 0f, 0.9f)
                it[Landmark.RIGHT_EAR.index] = Point(0.53f, 0.2f, 0f, 0.9f)
            }
        })
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.FRONTAL_VIEW),
            analyze("fake", track, listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun obliqueViewGivesNoGoodMarkers() {
        // Hombros separados 0,14 con un torso de 0,25: vista en diagonal. Los fallos se siguen
        // mostrando, los aciertos no, y la nota sale «poco fiable».
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                it[Landmark.LEFT_SHOULDER.index] = it[Landmark.LEFT_SHOULDER.index].copy(x = 0.43f)
                it[Landmark.RIGHT_SHOULDER.index] = it[Landmark.RIGHT_SHOULDER.index].copy(x = 0.57f)
            }
        })
        val out = analyze("fake", track, listOf(FakeAnalyzer())) as AnalysisOutcome.Ok
        assertEquals(CameraView.OBLIQUE, out.view)
        assertTrue(out.markers.none { it.verdict == Verdict.GOOD })
        assertEquals(1, out.markers.count { it.code == "F" })
        assertTrue(!out.score.reliable)
    }

    @Test
    fun unconfirmedViewGivesNoGoodMarkers() {
        // Sin hombros fiables no se puede confirmar la vista: se muestran fallos, no aciertos.
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                for (l in listOf(Landmark.LEFT_SHOULDER, Landmark.RIGHT_SHOULDER)) {
                    it[l.index] = it[l.index].copy(visibility = 0.3f)
                }
            }
        })
        val out = analyze("fake", track, listOf(FakeAnalyzer())) as AnalysisOutcome.Ok
        assertTrue(out.markers.none { it.verdict == Verdict.GOOD })
        assertEquals(1, out.markers.count { it.code == "F" })
        assertTrue(!out.score.reliable)
    }

    @Test
    fun analyzeRejectsWhenNobody() {
        val frames = (0 until 40).map { PoseFrame(it * 100L, emptyList()) }
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.NO_PERSON),
            analyze("fake", PoseTrack(100, 100, frames), listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun analyzeRejectsWithoutReps() {
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.NO_REPS),
            analyze("fake", squatTrack(reps = 0), listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun analyzeRejectsBodyCut() {
        // La señal (muñeca) no se ve en el 60 % de los fotogramas.
        val track = squatTrack({ i, p -> if (i < 33) moved(p, null, wristVis = 0f) else p })
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.BODY_CUT),
            analyze("fake", track, listOf(FakeAnalyzer(useWrist = true))),
        )
    }

    @Test
    fun analyzeRejectsWhenTheBodyUnitIsZero() {
        // Sin brazo fiable la unidad UPPER_ARM es 0: no se puede medir la amplitud.
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                for (l in listOf(Landmark.LEFT_ELBOW, Landmark.RIGHT_ELBOW)) {
                    it[l.index] = it[l.index].copy(visibility = 0f)
                }
            }
        })
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.BODY_CUT),
            analyze("fake", track, listOf(FakeAnalyzer(amplitudeUnit = BodyUnit.UPPER_ARM))),
        )
    }

    @Test
    fun analyzeRejectsUnsupportedExercise() {
        assertEquals(
            AnalysisOutcome.Rejected(Rejection.UNSUPPORTED_EXERCISE),
            analyze("otro", squatTrack(), listOf(FakeAnalyzer())),
        )
    }

    @Test
    fun withoutReliableShouldersTheScoreIsNotReliable() {
        val track = squatTrack({ _, p ->
            p.copyOf().also {
                for (l in listOf(Landmark.LEFT_SHOULDER, Landmark.RIGHT_SHOULDER)) {
                    it[l.index] = it[l.index].copy(visibility = 0.3f)
                }
            }
        })
        // Sin hombros no hay torso (unidad THIGH sí): se analiza pero la vista no está confirmada.
        val out = analyze("fake", track, listOf(FakeAnalyzer()))
        assertTrue(out is AnalysisOutcome.Ok)
        assertEquals(false, (out as AnalysisOutcome.Ok).score.reliable)
    }

    @Test
    fun unseenFractionCountsRepFramesWithoutSignal() {
        // Cadera no fiable en 2 fotogramas dentro de las repeticiones (huecos < 300 ms: no cortan).
        val track = squatTrack({ i, p -> if (i == 20 || i == 21) moved(p, null).also { q ->
            for (l in listOf(Landmark.LEFT_HIP, Landmark.RIGHT_HIP)) q[l.index] = q[l.index].copy(visibility = 0f)
        } else p })
        val out = analyze("fake", track, listOf(FakeAnalyzer()))
        assertTrue(out is AnalysisOutcome.Ok)
        out as AnalysisOutcome.Ok
        assertTrue(out.unseenFraction > 0f && out.unseenFraction < 0.25f)
    }
}
