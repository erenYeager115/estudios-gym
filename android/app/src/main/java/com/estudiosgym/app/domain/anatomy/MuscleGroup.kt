package com.estudiosgym.app.domain.anatomy

/**
 * Grupo muscular de una pieza: la línea gruesa del dibujo rodea cada grupo. En `anatomy.bin` va como el
 * nombre en minúsculas; los huesos (`bone`) y el cuerpo base (`base`) no tienen grupo.
 */
enum class MuscleGroup {
    CHEST, SHOULDER, NECK, SCAP_RETRACTORS, LATS, ERECTORS, ELBOW_FLEXORS, ELBOW_EXTENSORS,
    FOREARM, CORE, GLUTES, QUADS, HAMSTRINGS, ADDUCTORS, SHIN, CALVES;

    companion object {
        fun fromWire(s: String): MuscleGroup? = entries.firstOrNull { it.name.lowercase() == s }
    }
}
