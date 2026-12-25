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

/** Aristas de la piel que se admiten a la vez fuera de margen (tiene unas 90 000): más, y se ve un pliegue o un pico. */
internal const val SKIN_EDGES = 100

/** Lo más que puede sobrar a un permiso de aristas sin que falle por holgado. */
private const val SKIN_SPARE_EDGES = 30

/** Lo que se admite a la piel en un clip concreto: mm del brazo por articulación, y aristas. Falla también lo que ya no hace falta o sobra. */
internal class SkinAllowance(val arms: Map<String, Float> = emptyMap(), val edges: Int = SKIN_EDGES)

/**
 * Brazos: en la frontal los dedos quedan entre la barra y el hombro, y el deltoides, que los músculos no miran por ser del propio brazo,
 * en la piel va unido a la escápula; en las hiperextensiones los brazos se cruzan uno sobre otro; en el sumo los dedos cogen la barra pegada
 * al muslo (los músculos ya entran 40 mm).
 *
 * Aristas: casi todas del techo de la axila, con los brazos arriba o al frente. Lo medido, redondeado hacia arriba: si la malla mejora, bajan.
 */
internal val SKIN_ALLOWED: Map<String, SkinAllowance> = mapOf(
    "sentadilla-frontal" to SkinAllowance(arms = mapOf("scapula_R" to 40f, "scapula_L" to 40f)),
    "hiperextensiones" to SkinAllowance(arms = mapOf("wrist_L" to 30f, "shoulder_R" to 30f)),
    "peso-muerto-sumo" to SkinAllowance(arms = mapOf("hip_R" to 60f, "hip_L" to 60f), edges = 120),
    "dominada-pronacion" to SkinAllowance(edges = 220),
    "sentadilla-pistola" to SkinAllowance(edges = 120),
    "sentadilla-aire" to SkinAllowance(edges = 130),
    "press-militar-barra" to SkinAllowance(edges = 230),
    "press-hombro-mancuernas-sentado" to SkinAllowance(edges = 250),
    "press-hombro-mancuernas-pie" to SkinAllowance(edges = 260),
    "press-arnold" to SkinAllowance(edges = 260),
    "press-hombro-maquina" to SkinAllowance(edges = 180),
    "flexiones-pica" to SkinAllowance(edges = 220),
    "jalon-pecho" to SkinAllowance(edges = 190),
    "jalon-agarre-cerrado" to SkinAllowance(edges = 230),
    "dominada-supinacion" to SkinAllowance(edges = 280),
    "dominada-negativa" to SkinAllowance(edges = 210),
    "dominada-asistida" to SkinAllowance(edges = 220),
    "face-pull" to SkinAllowance(edges = 130),
    "jalon-brazos-rectos" to SkinAllowance(edges = 140),
    "extension-sobre-cabeza-polea" to SkinAllowance(edges = 290),
    "extension-sobre-cabeza-mancuerna" to SkinAllowance(edges = 290),
    "superman" to SkinAllowance(edges = 210),
    "hollow" to SkinAllowance(edges = 290),
    "colgarse-barra" to SkinAllowance(edges = 230),
    "dead-bug" to SkinAllowance(edges = 140),
    "elevacion-rodillas-colgado" to SkinAllowance(edges = 230),
    "elevacion-piernas-colgado" to SkinAllowance(edges = 220),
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
            "permiso holgado: ${allowance.edges} aristas y como mucho hay $edges".takeIf {
                allowance.edges > SKIN_EDGES && edges > SKIN_EDGES && edges < allowance.edges - SKIN_SPARE_EDGES
            },
        )).map { "piel exterior: $it" }
}
