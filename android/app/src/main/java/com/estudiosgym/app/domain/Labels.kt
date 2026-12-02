package com.estudiosgym.app.domain

val MUSCLES = listOf(
    "pecho", "espalda", "hombros", "biceps", "triceps", "antebrazo",
    "abdomen", "gluteos", "cuadriceps", "isquiotibiales", "gemelos", "general",
)

val NUTRITION = listOf("proteina", "creatina", "cafeina", "otros_suplementos", "dieta_energia")

private val CATEGORY_LABELS = mapOf(
    "pecho" to "Pecho", "espalda" to "Espalda", "hombros" to "Hombros", "biceps" to "Bíceps",
    "triceps" to "Tríceps", "antebrazo" to "Antebrazo", "abdomen" to "Abdomen",
    "gluteos" to "Glúteos", "cuadriceps" to "Cuádriceps", "isquiotibiales" to "Isquiotibiales",
    "gemelos" to "Gemelos", "general" to "General", "proteina" to "Proteína",
    "creatina" to "Creatina", "cafeina" to "Cafeína", "otros_suplementos" to "Otros suplementos",
    "dieta_energia" to "Dieta y energía",
)

private val DESIGN_LABELS = mapOf(
    "meta_analysis" to "Metaanálisis", "systematic_review" to "Revisión sistemática",
    "rct" to "Ensayo aleatorizado", "trial" to "Ensayo", "observational" to "Observacional",
    "narrative_review" to "Revisión narrativa", "case_opinion" to "Caso u opinión",
    "unknown" to "Tipo desconocido",
)

private val VERDICT_LABELS = mapOf(
    "confirma" to "Confirma", "amplia" to "Amplía", "contradice" to "Contradice",
    "sin_relacion" to "Sin relación clara",
)

fun categoryLabel(code: String): String = CATEGORY_LABELS[code] ?: code

fun designLabel(code: String): String = DESIGN_LABELS[code] ?: DESIGN_LABELS.getValue("unknown")

fun verdictLabel(code: String): String = VERDICT_LABELS[code] ?: code

private val VERBS = mapOf("confirma" to "confirma", "amplia" to "amplía", "contradice" to "contradice")

/** Veredictos que se muestran: el resto no se enseña. */
fun isShownVerdict(code: String): Boolean = code in VERBS

/**
 * Frase que deja claro qué estudio es el nuevo: el veredicto siempre describe lo que hace el
 * nuevo respecto al antiguo. Null si el veredicto no se muestra.
 */
fun relationSentence(evidence: com.estudiosgym.app.data.model.Evidence): String? {
    val verb = VERBS[evidence.verdict] ?: return null
    return if (evidence.otherIsNewer) "Un estudio posterior $verb este" else "Este estudio $verb uno anterior"
}

enum class ScoreBand { GREEN, AMBER, RED }

fun scoreBand(total: Int): ScoreBand = when {
    total >= 70 -> ScoreBand.GREEN
    total >= 45 -> ScoreBand.AMBER
    else -> ScoreBand.RED
}
