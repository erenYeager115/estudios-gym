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
    get() = if (this == PainZone.SHOULDER || this == PainZone.ELBOW) "el $label" else "la $label"

private fun articles(zones: List<PainZone>) = spanishList(zones.map { it.withArticle })

/** Los avisos sobre las molestias que van encima de la rutina propuesta. */
fun painNotices(profile: UserProfile, routine: Routine): List<String> {
    val adapted = routine.days.flatMap { it.exercises }.flatMap { it.adaptedFor }.toSet()
    val (softened, replaced) = profile.mildZones.sorted().partition { it in adapted }
    val strong = profile.strongZones.sorted()
    return buildList {
        if (softened.isNotEmpty()) add("Hemos suavizado los ejercicios de ${spanishList(softened.map { it.label })}.")
        // Sin ejercicios suaves de esa zona, decir que se han suavizado sería falso.
        if (replaced.isNotEmpty()) add("Hemos cambiado los ejercicios que más cargan ${articles(replaced)} por otros.")
        if (profile.mildZones.isNotEmpty()) add(MILD_ADVICE)
        if (strong.isNotEmpty()) add(
            "Hemos quitado los ejercicios que más cargan ${articles(strong)}, aunque otros también pueden notarse " +
                "ahí. Si algo duele, para. Antes de seguir, consulta a un profesional.",
        )
        if (profile.pains.isNotEmpty()) add(DOCTOR_ADVICE)
    }
}
