package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.normalize
import kotlinx.serialization.Serializable

enum class Equipment(val label: String) {
    BARBELL("Barra"), DUMBBELL("Mancuernas"), BENCH("Banco"), RACK("Soporte"), CABLE("Polea"), MACHINE("Máquina"),
    PULLUP_BAR("Barra de dominadas"), DIP_BARS("Barras paralelas")
}

enum class Level(val label: String) {
    BEGINNER("Principiante"), INTERMEDIATE("Intermedio"), ADVANCED("Avanzado")
}

enum class PainZone(val label: String) {
    SHOULDER("hombro"), ELBOW("codo"), WRIST("muñeca"), LOWER_BACK("zona lumbar"), HIP("cadera"), KNEE("rodilla")
}

enum class Pattern { SQUAT, HINGE, LUNGE, HORIZONTAL_PUSH, VERTICAL_PUSH, HORIZONTAL_PULL, VERTICAL_PULL, ISOLATION, CORE }

enum class LoadType { BARBELL, DUMBBELL_PAIR, DUMBBELL_SINGLE, MACHINE, CABLE, BODYWEIGHT, ASSISTED }

enum class Measure { REPS, SECONDS }

/** Un apoyo de casa que hace falta aunque no sea material de gimnasio. */
enum class Support(val label: String) { SEAT("silla o banco firme"), ANCHOR("algo que sujete los pies"), STEP("escalón o cajón firme") }

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val primary: List<Muscle>,
    val secondary: List<Muscle> = emptyList(),
    val pattern: Pattern,
    val equipment: List<Equipment> = emptyList(),
    val level: Level,
    val compound: Boolean,
    val stresses: List<PainZone> = emptyList(),
    val load: LoadType,
    val increment: Double,
    val cues: List<String>,
    /** Peso corporal al que se puede añadir lastre. */
    val loadable: Boolean = false,
    /** Id de una variante más difícil. */
    val harder: String? = null,
    val measure: Measure = Measure.REPS,
    /** Ejercicio básico: el generador lo prefiere a una alternativa parecida. */
    val staple: Boolean = false,
    /** Solo informa: no cuenta como material, así que no descarta el ejercicio. */
    val support: Support? = null,
    /** Zonas para las que es una variante suave, con la frase que la explica. Cada una está también en [stresses]. */
    val gentle: Map<PainZone, String> = emptyMap(),
    /** La app no lo propone, ni en las rutinas ni como sustituto; está en la biblioteca y se puede añadir a mano. */
    val libraryOnly: Boolean = false,
) {
    // Se calculan una vez por ejercicio y no en cada letra que se escribe (no van en el JSON: son delegados).
    /** El nombre sin tildes ni mayúsculas, para buscar y ordenar. */
    val searchName: String by lazy { normalize(name) }

    /** Nombre, músculos principales y sus grupos, sin tildes ni mayúsculas. */
    val searchText: String by lazy {
        normalize((listOf(name) + primary.flatMap { listOf(it.label, it.group.label) }).joinToString(" "))
    }
}
