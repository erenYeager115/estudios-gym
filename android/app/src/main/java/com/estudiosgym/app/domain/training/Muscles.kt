package com.estudiosgym.app.domain.training

/** Grupos musculares: lo que el usuario entiende y para lo que se calculan las series. */
enum class MuscleGroup(val label: String, val studyCategory: String) {
    CHEST("Pecho", "pecho"),
    BACK("Espalda", "espalda"),
    SHOULDERS("Hombros", "hombros"),
    BICEPS("Bíceps", "biceps"),
    TRICEPS("Tríceps", "triceps"),
    GLUTES("Glúteos", "gluteos"),
    QUADS("Cuádriceps", "cuadriceps"),
    HAMSTRINGS("Isquiotibiales", "isquiotibiales"),
    CALVES("Gemelos", "gemelos"),
    ABS("Abdomen", "abdomen"),
    FOREARMS("Antebrazo", "antebrazo"),
}

/** Los que tienen series semanales objetivo y se pueden marcar como prioritarios. */
val TARGET_GROUPS: List<MuscleGroup> = MuscleGroup.entries - MuscleGroup.FOREARMS

/** Músculos detallados. `countsForVolume = false`: no suma series a su grupo. */
enum class Muscle(val label: String, val group: MuscleGroup, val countsForVolume: Boolean = true) {
    CHEST_UPPER("Pectoral superior", MuscleGroup.CHEST),
    CHEST_MID("Pectoral medio e inferior", MuscleGroup.CHEST),
    SERRATUS("Serrato anterior", MuscleGroup.CHEST, false),
    LATS("Dorsal ancho", MuscleGroup.BACK),
    TERES_MAJOR("Redondo mayor", MuscleGroup.BACK),
    TRAPS_UPPER("Trapecio superior", MuscleGroup.BACK, false),
    TRAPS_MID("Trapecio medio e inferior", MuscleGroup.BACK),
    RHOMBOIDS("Romboides", MuscleGroup.BACK),
    ERECTORS("Erectores espinales", MuscleGroup.BACK, false),
    DELT_FRONT("Deltoides anterior", MuscleGroup.SHOULDERS, false),
    DELT_SIDE("Deltoides lateral", MuscleGroup.SHOULDERS),
    DELT_REAR("Deltoides posterior", MuscleGroup.SHOULDERS),
    ROTATOR_CUFF("Manguito rotador", MuscleGroup.SHOULDERS, false),
    BICEPS_BRACHII("Bíceps braquial", MuscleGroup.BICEPS),
    BRACHIALIS("Braquial", MuscleGroup.BICEPS),
    TRICEPS_BRACHII("Tríceps braquial", MuscleGroup.TRICEPS),
    FOREARM_FLEXORS("Flexores del antebrazo", MuscleGroup.FOREARMS, false),
    FOREARM_EXTENSORS("Extensores del antebrazo", MuscleGroup.FOREARMS, false),
    RECTUS_ABDOMINIS("Recto abdominal", MuscleGroup.ABS),
    OBLIQUES("Oblicuos", MuscleGroup.ABS),
    GLUTE_MAX("Glúteo mayor", MuscleGroup.GLUTES),
    GLUTE_MED("Glúteo medio", MuscleGroup.GLUTES),
    QUADRICEPS("Cuádriceps", MuscleGroup.QUADS),
    ADDUCTORS("Aductores", MuscleGroup.QUADS, false),
    HAMSTRING_MUSCLES("Isquiotibiales", MuscleGroup.HAMSTRINGS),
    GASTROCNEMIUS("Gemelo", MuscleGroup.CALVES),
    SOLEUS("Sóleo", MuscleGroup.CALVES),
}
