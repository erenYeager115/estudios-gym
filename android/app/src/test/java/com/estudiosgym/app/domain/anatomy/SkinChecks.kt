package com.estudiosgym.app.domain.anatomy

/*
 * Las comprobaciones de un clip que dependen de la forma del cuerpo, repetidas con la piel exterior (`skin.bin`): ni los apoyos ni los
 * ritmos cambian con ella, pero sí lo que entra en el material, lo que entran los brazos en el cuerpo y lo que se estira.
 *
 * Contra el material no tiene ningún permiso propio: los mismos topes que los músculos ([skinInGear]).
 */

/**
 * Lo que se suma, para la piel, a los topes de los brazos contra el cuerpo: lo que abulta sobre los músculos el antebrazo (6 mm de media)
 * más el tronco (5). Los clips están hechos para que se toquen los músculos, así que ahí las dos pieles se aprietan.
 */
internal const val SKIN_PRESSED_MM = 10f

/** Aristas de la piel que se admiten a la vez fuera de margen (tiene 84 000): más, y se ve un pliegue o un pico. */
internal const val SKIN_EDGES = 100

/** Lo que se admite a la piel en un clip concreto: mm del brazo por articulación, y aristas. Falla también lo que ya no hace falta. */
internal class SkinAllowance(val arms: Map<String, Float> = emptyMap(), val edges: Int = SKIN_EDGES)

/**
 * Brazos: en la frontal los dedos quedan entre la barra y el hombro, y el deltoides, que los músculos no miran por ser del propio brazo,
 * en la piel va unido a la escápula; en las hiperextensiones los brazos se cruzan uno sobre otro; en el sumo los dedos cogen la barra pegada
 * al muslo (los músculos ya entran 40 mm).
 *
 * Aristas: casi todas de la axila, con los brazos arriba o al frente, y del bajo del pantalón. **Tienen que bajar cuando se retoque ahí la malla.**
 */
internal val SKIN_ALLOWED: Map<String, SkinAllowance> = mapOf(
    "abduccion-tumbado" to SkinAllowance(edges = 181),
    "sentadilla-frontal" to SkinAllowance(arms = mapOf("scapula_R" to 40f, "scapula_L" to 40f), edges = 220),
    "hiperextensiones" to SkinAllowance(arms = mapOf("wrist_L" to 30f, "shoulder_R" to 30f)),
    "peso-muerto-sumo" to SkinAllowance(arms = mapOf("hip_R" to 60f, "hip_L" to 60f), edges = 120),
    "dominada-pronacion" to SkinAllowance(edges = 340),
    "sentadilla-pistola" to SkinAllowance(edges = 250),
    "sentadilla-aire" to SkinAllowance(edges = 240),
    "press-inclinado-mancuernas" to SkinAllowance(edges = 200),
    "press-inclinado-barra" to SkinAllowance(edges = 190),
    "press-suelo-mancuernas" to SkinAllowance(edges = 160),
    "press-banca-mancuernas" to SkinAllowance(edges = 150),
    "press-inclinado-maquina" to SkinAllowance(edges = 120),
    "press-cerrado" to SkinAllowance(edges = 120),
    "press-banca-barra" to SkinAllowance(edges = 120),
    "peso-muerto" to SkinAllowance(edges = 120),
    "press-militar-barra" to SkinAllowance(edges = 340),
    "press-hombro-mancuernas-sentado" to SkinAllowance(edges = 360),
    "press-hombro-mancuernas-pie" to SkinAllowance(edges = 370),
    "press-arnold" to SkinAllowance(edges = 370),
    "press-hombro-maquina" to SkinAllowance(edges = 300),
    "flexiones-pica" to SkinAllowance(edges = 320),
    "remo-invertido" to SkinAllowance(edges = 120),
    "remo-maquina" to SkinAllowance(edges = 140),
    "jalon-pecho" to SkinAllowance(edges = 260),
    "jalon-agarre-cerrado" to SkinAllowance(edges = 320),
    "dominada-supinacion" to SkinAllowance(edges = 390),
    "dominada-negativa" to SkinAllowance(edges = 320),
    "dominada-asistida" to SkinAllowance(edges = 340),
    "face-pull" to SkinAllowance(edges = 210),
    "remo-menton" to SkinAllowance(edges = 120),
    "elevaciones-frontales" to SkinAllowance(edges = 106),
    "pajaros-mancuernas" to SkinAllowance(edges = 124),
    "pajaros-polea" to SkinAllowance(edges = 158),
    "elevaciones-y-t" to SkinAllowance(edges = 206),
    "aperturas-polea" to SkinAllowance(edges = 154),
    "cruce-polea-baja" to SkinAllowance(edges = 186),
    "jalon-brazos-rectos" to SkinAllowance(edges = 246),
    "pullover-mancuerna" to SkinAllowance(edges = 190),
    "curl-predicador-barra" to SkinAllowance(edges = 148),
    "curl-predicador-maquina" to SkinAllowance(edges = 146),
    "extension-sobre-cabeza-polea" to SkinAllowance(edges = 384),
    "extension-sobre-cabeza-mancuerna" to SkinAllowance(edges = 376),
    "press-frances" to SkinAllowance(edges = 130),
    "superman" to SkinAllowance(edges = 322),
    "hollow" to SkinAllowance(edges = 380),
    "colgarse-barra" to SkinAllowance(edges = 330),
    "lenador-polea" to SkinAllowance(edges = 130),
    "crunch-polea" to SkinAllowance(edges = 132),
    "crunch" to SkinAllowance(edges = 142),
    "dead-bug" to SkinAllowance(edges = 220),
    "elevacion-rodillas-colgado" to SkinAllowance(edges = 340),
    "elevacion-piernas-colgado" to SkinAllowance(edges = 322),
)

/** Lo que falla con la piel exterior en un clip; vacía = bien. */
internal fun skinProblems(skin: AnatomyModel, clip: Clip, allowance: SkinAllowance = SKIN_ALLOWED[clip.id] ?: SkinAllowance()): List<String> {
    val stretch = stretched(skin, clip).values.maxByOrNull { it.edges }
    val edges = stretch?.edges ?: 0
    return (skinInGear(skin, clip).filterNot { it.ok }.map { "en el material: $it" } +
        armProblems(skin, clip, SKIN_PRESSED_MM, allowance.arms) +
        listOfNotNull(
            stretch?.takeIf { it.edges > allowance.edges }?.let { "estirada en t=%.2f (${it.what}; se admiten ${allowance.edges})".format(it.at) },
            "sobra el permiso de ${allowance.edges} aristas: como mucho hay $edges".takeIf { allowance.edges > SKIN_EDGES && edges <= SKIN_EDGES },
        )).map { "piel exterior: $it" }
}
