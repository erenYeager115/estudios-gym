package com.estudiosgym.app.ui.profile

import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.PainZone.ELBOW
import com.estudiosgym.app.domain.training.PainZone.HIP
import com.estudiosgym.app.domain.training.PainZone.KNEE
import com.estudiosgym.app.domain.training.PainZone.LOWER_BACK
import com.estudiosgym.app.domain.training.PainZone.SHOULDER
import com.estudiosgym.app.domain.training.PainZone.WRIST
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.RoutineWarning
import com.estudiosgym.app.domain.training.profile
import org.junit.Assert.assertEquals
import org.junit.Test

private const val MILD_ADVICE =
    "Una molestia leve que no va a más es aceptable. Para si aumenta, o si al día siguiente estás peor."
private const val DOCTOR =
    "Ve al médico si no mejora en dos semanas, si te impide tu vida normal o dormir, o si la zona está hinchada " +
        "y caliente. Ve a urgencias si fue tras un golpe fuerte, no puedes apoyar el peso o has perdido sensibilidad."

class PainTextsTest {

    private fun routine(vararg adapted: Set<PainZone>) =
        Routine(listOf(RoutineDay("Día 1", adapted.map { RoutineExercise("x", 2, 12, 15, 90, adaptedFor = it) })))

    private fun removed(zones: String) =
        "Hemos quitado los ejercicios que más cargan $zones, aunque otros también pueden notarse ahí. " +
            "Si algo duele, para. Antes de seguir, consulta a un profesional."

    @Test fun noPainsNoNotices() {
        assertEquals(emptyList<String>(), painNotices(profile(), routine(emptySet())))
    }

    @Test fun aMildZoneWithAdaptedExercises() {
        val p = profile(pains = setOf(SHOULDER, KNEE), mildPains = setOf(SHOULDER, KNEE))
        assertEquals(
            listOf("Hemos suavizado los ejercicios de hombro y rodilla.", MILD_ADVICE, DOCTOR),
            painNotices(p, routine(setOf(KNEE), emptySet(), setOf(SHOULDER))),
        )
    }

    @Test fun aStrongZone() {
        val p = profile(pains = setOf(KNEE))
        assertEquals(listOf(removed("la rodilla"), DOCTOR), painNotices(p, routine(emptySet())))
    }

    @Test fun mildAndStrongAtOnce() {
        val p = profile(pains = setOf(SHOULDER, KNEE), mildPains = setOf(SHOULDER))
        assertEquals(
            listOf("Hemos suavizado los ejercicios de hombro.", MILD_ADVICE, removed("la rodilla"), DOCTOR),
            painNotices(p, routine(setOf(SHOULDER))),
        )
    }

    @Test fun aMildZoneWithNothingAdapted() {
        val p = profile(pains = setOf(LOWER_BACK), mildPains = setOf(LOWER_BACK))
        assertEquals(
            listOf("Hemos cambiado los ejercicios que más cargan la zona lumbar por otros.", MILD_ADVICE, DOCTOR),
            painNotices(p, routine(emptySet())),
        )
    }

    @Test fun someMildZonesAdaptedAndOthersNot() {
        val p = profile(pains = setOf(SHOULDER, LOWER_BACK), mildPains = setOf(SHOULDER, LOWER_BACK))
        assertEquals(
            listOf(
                "Hemos suavizado los ejercicios de hombro.",
                "Hemos cambiado los ejercicios que más cargan la zona lumbar por otros.",
                MILD_ADVICE, DOCTOR,
            ),
            painNotices(p, routine(setOf(SHOULDER))),
        )
    }

    @Test fun softenedLowerBackNamesEveryZoneWithItsArticle() {
        val zones = setOf(SHOULDER, LOWER_BACK)
        val p = profile(pains = zones, mildPains = zones)
        assertEquals(
            "Hemos suavizado los ejercicios que cargan el hombro y la zona lumbar.",
            painNotices(p, routine(setOf(LOWER_BACK), setOf(SHOULDER))).first(),
        )
    }

    @Test fun anEmptyRoutineSaysNothingWasSoftenedOrChanged() {
        val p = profile(pains = setOf(SHOULDER, KNEE), mildPains = setOf(SHOULDER))
        assertEquals(listOf(MILD_ADVICE, removed("la rodilla"), DOCTOR), painNotices(p, routine()))
    }

    @Test fun everyZoneHasItsArticle() {
        val p = profile(pains = setOf(KNEE, HIP, LOWER_BACK, WRIST, ELBOW, SHOULDER))
        assertEquals(
            removed("el hombro, el codo, la muñeca, la zona lumbar, la cadera y la rodilla"),
            painNotices(p, routine()).first(),
        )
    }

    @Test fun aShortfallOnPurposeSaysSo() {
        val warning = RoutineWarning.Shortfall(MuscleGroup.CHEST, 4.0, 8, reducedByPain = true)
        assertEquals("Pecho: 4 series por semana, menos a propósito por tu molestia", warningText(warning))
    }
}
