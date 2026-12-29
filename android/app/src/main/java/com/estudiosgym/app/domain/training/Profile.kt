package com.estudiosgym.app.domain.training

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlinx.serialization.Serializable

enum class Sex(val label: String) { MALE("Hombre"), FEMALE("Mujer"), UNSPECIFIED("Prefiero no decirlo") }

enum class Goal(val label: String) {
    MUSCLE("Ganar músculo"), STRENGTH("Ganar fuerza"), FAT_LOSS("Perder grasa"), FITNESS("Ponerme en forma")
}

enum class Gear(val label: String) {
    FULL_GYM("Gimnasio completo"),
    BASIC_GYM("Gimnasio básico (barra, mancuernas, banco, poleas)"),
    HOME_DUMBBELLS("Mancuernas en casa"),
    BODYWEIGHT("Solo peso corporal"),
}

/** Las respuestas del cuestionario. */
@Serializable
data class UserProfile(
    val sex: Sex,
    val age: Int,
    val heightCm: Int,
    val weightKg: Double,
    val goal: Goal,
    val targetWeightKg: Double,
    val level: Level,
    val daysPerWeek: Int,
    val minutesPerSession: Int,
    val gear: Gear,
    val pullupBar: Boolean,
    val priorities: Set<MuscleGroup>,
    val pains: Set<PainZone>,
    /** Con qué tabla comparar las marcas si no se ha querido decir el sexo. */
    val compareAs: Sex? = null,
    /**
     * Día (de época) en que se contestó la edad. Con él la edad avanza sola: [currentAge]. Null en los perfiles
     * guardados antes de existir: se les pone el día de la primera lectura. Opcional en las copias de seguridad.
     */
    val ageAnsweredAt: Long? = null,
    /** Las zonas de [pains] que molestan «un poco»; el resto molestan «bastante». */
    val mildPains: Set<PainZone> = emptySet(),
)

/** Las zonas que molestan «un poco»: solo cuentan las marcadas en [UserProfile.pains]. */
val UserProfile.mildZones: Set<PainZone> get() = mildPains intersect pains

/** Las zonas que molestan «bastante»: todas las marcadas que no son «un poco». */
val UserProfile.strongZones: Set<PainZone> get() = pains - mildPains

/** Pone el día de hoy como el de la respuesta si el perfil no tiene fecha (o siempre con [force], al contestar de nuevo). */
fun UserProfile.stampedAt(today: LocalDate, force: Boolean = false): UserProfile =
    if (force || ageAnsweredAt == null) copy(ageAnsweredAt = today.toEpochDay()) else this

/** La edad de hoy: la contestada más los años cumplidos desde entonces (sin fecha, la contestada). */
fun UserProfile.currentAge(today: LocalDate): Int {
    val answered = ageAnsweredAt?.let(LocalDate::ofEpochDay) ?: return age
    return age + ChronoUnit.YEARS.between(answered, today).toInt().coerceAtLeast(0)
}

/** El sexo de la tabla de comparación, o null si no se sabe: nunca se supone. */
fun UserProfile.tableSex(): Sex? = listOfNotNull(sex, compareAs).firstOrNull { it != Sex.UNSPECIFIED }

fun availableEquipment(gear: Gear, pullupBar: Boolean): Set<Equipment> {
    val bar = if (pullupBar) setOf(Equipment.PULLUP_BAR) else emptySet()
    return when (gear) {
        Gear.FULL_GYM -> Equipment.entries.toSet()
        Gear.BASIC_GYM -> Equipment.entries.toSet() - Equipment.MACHINE
        Gear.HOME_DUMBBELLS -> setOf(Equipment.DUMBBELL) + bar
        Gear.BODYWEIGHT -> bar
    }
}

private const val MIN_BMI = 18.5

/** Nunca se deja aspirar a un peso por debajo de un IMC sano; a un menor, ni a bajar de peso. */
fun minTargetWeight(heightCm: Int, currentKg: Double, age: Int): Double {
    if (age < 18) return currentKg
    val meters = heightCm / 100.0
    val healthy = ceil(MIN_BMI * meters * meters * 2) / 2
    return minOf(healthy, currentKg)
}

fun targetNotice(goal: Goal, currentKg: Double, targetKg: Double): String? = when {
    goal == Goal.MUSCLE && targetKg < currentKg - 3 ->
        "Quieres ganar músculo y a la vez pesar bastante menos: es difícil conseguir las dos cosas."
    goal == Goal.FAT_LOSS && targetKg > currentKg + 1 ->
        "Quieres perder grasa, pero tu peso objetivo es mayor que el actual."
    else -> null
}
