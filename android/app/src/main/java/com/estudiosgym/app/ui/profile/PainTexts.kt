package com.estudiosgym.app.ui.profile

import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.mildZones
import com.estudiosgym.app.domain.training.spanishList
import com.estudiosgym.app.domain.training.strongZones

private const val MILD_ADVICE =
    "Una molestia leve que no va a más es aceptable. Para si aumenta, o si al día siguiente estás peor."
private const val DOCTOR_ADVICE =
    "Ve al médico si no mejora en dos semanas, si te impide tu vida normal o dormir, o si la zona está hinchada " +
        "y caliente. Ve a urgencias si fue tras un golpe fuerte, no puedes apoyar el peso o has perdido sensibilidad."

/** «el hombro», «la rodilla»… */
internal val PainZone.withArticle: String
    get() = when (this) {
        PainZone.SHOULDER, PainZone.ELBOW -> "el $label"
        PainZone.WRIST, PainZone.LOWER_BACK, PainZone.HIP, PainZone.KNEE -> "la $label"
    }

private fun articles(zones: List<PainZone>) = spanishList(zones.map { it.withArticle })

/** «los ejercicios de hombro y rodilla»; con la zona lumbar, «de zona lumbar» suena mal y se dice de otra forma. */
private fun softenedExercises(zones: List<PainZone>) =
    if (PainZone.LOWER_BACK in zones) "los ejercicios que cargan ${articles(zones)}"
    else "los ejercicios de ${spanishList(zones.map { it.label })}"

/** Los avisos sobre las molestias que van encima de la rutina propuesta. */
fun painNotices(profile: UserProfile, routine: Routine): List<String> {
    val exercises = routine.days.flatMap { it.exercises }
    val adapted = exercises.flatMap { it.adaptedFor }.toSet()
    val (softened, replaced) = profile.mildZones.sorted().partition { it in adapted }
    val strong = profile.strongZones.sorted()
    return buildList {
        // Sin ningún ejercicio en la rutina no se ha suavizado ni cambiado nada.
        if (exercises.isNotEmpty()) {
            if (softened.isNotEmpty()) add("Hemos suavizado ${softenedExercises(softened)}.")
            // Sin ejercicios suaves de esa zona, decir que se han suavizado sería falso.
            if (replaced.isNotEmpty()) add("Hemos cambiado los ejercicios que más cargan ${articles(replaced)} por otros.")
        }
        if (profile.mildZones.isNotEmpty()) add(MILD_ADVICE)
        if (strong.isNotEmpty()) add(
            "Hemos quitado los ejercicios que más cargan ${articles(strong)}, aunque otros también pueden notarse " +
                "ahí. Si algo duele, para. Antes de seguir, consulta a un profesional.",
        )
        if (profile.pains.isNotEmpty()) add(DOCTOR_ADVICE)
    }
}
