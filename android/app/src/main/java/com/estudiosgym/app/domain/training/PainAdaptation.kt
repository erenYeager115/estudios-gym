package com.estudiosgym.app.domain.training

/** Qué hacer con un ejercicio según las molestias: tal cual, en versión suave o fuera. */
enum class PainFit { NORMAL, ADAPTED, EXCLUDED }

fun painFit(exercise: Exercise, profile: UserProfile): PainFit {
    val strong = profile.strongZones
    val mild = exercise.stresses.filter { it in profile.mildZones }
    return when {
        exercise.stresses.any { it in strong } || mild.any { it !in exercise.gentle } -> PainFit.EXCLUDED
        mild.isNotEmpty() -> PainFit.ADAPTED
        else -> PainFit.NORMAL
    }
}

/** Las zonas por las que el ejercicio va adaptado; vacío si no lo va. */
fun adaptedZones(exercise: Exercise, profile: UserProfile): Set<PainZone> =
    if (painFit(exercise, profile) == PainFit.ADAPTED) exercise.stresses.filter { it in profile.mildZones }.toSet()
    else emptySet()

/**
 * Las zonas por las que sigue adaptado si [replacement] ocupa el sitio de uno adaptado por [zones]: las que
 * [replacement] carga, siempre que tenga versión suave para todas. Vacío: entra como un ejercicio normal.
 */
fun keptZones(zones: Set<PainZone>, replacement: Exercise): Set<PainZone> {
    val loaded = zones.filter { it in replacement.stresses }.toSet()
    return if (replacement.gentle.keys.containsAll(loaded)) loaded else emptySet()
}

/**
 * Las zonas molestas que toca el ejercicio, para la lista: las que aguanta en versión suave y las que carga.
 * Sin perfil (copia importada), ninguna.
 */
fun painTags(exercise: Exercise, profile: UserProfile?): Pair<List<PainZone>, List<PainZone>> =
    exercise.stresses.filter { it in profile?.pains.orEmpty() }.sorted()
        .partition { it in profile?.mildZones.orEmpty() && it in exercise.gentle }

const val ADAPTED_SETS = 2

/**
 * Más repeticiones y menos peso. Los rangos no coinciden con ninguno de [repScheme]: el historial se separa por
 * rango y los pesos suaves no deben mezclarse con los normales.
 */
fun adaptedScheme(compound: Boolean, measure: Measure): RepScheme = when {
    measure == Measure.SECONDS -> RepScheme(20, 40, 90)
    compound -> RepScheme(12, 15, 90)
    else -> RepScheme(15, 20, 90)
}

/** «a, b y c». */
fun spanishList(names: List<String>): String {
    val head = names.dropLast(1).joinToString(", ")
    return if (head.isEmpty()) names.lastOrNull().orEmpty() else "$head y ${names.last()}"
}

/** «Adaptado: hombro y muñeca», con las zonas en el orden del enum. */
fun adaptedLabel(zones: Set<PainZone>): String = "Adaptado: " + spanishList(zones.sorted().map { it.label })

/** Las frases del ejercicio para esas zonas, sin repetir. */
fun adaptedTip(exercise: Exercise?, zones: Set<PainZone>): String =
    zones.sorted().mapNotNull { exercise?.gentle?.get(it) }.distinct().joinToString(" ")
