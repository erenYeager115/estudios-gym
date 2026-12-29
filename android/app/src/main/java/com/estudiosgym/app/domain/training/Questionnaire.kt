package com.estudiosgym.app.domain.training

import java.time.LocalDate

enum class Step {
    NOTICE, SEX, AGE, HEIGHT, WEIGHT, GOAL, TARGET_WEIGHT, LEVEL, DAYS, MINUTES, GEAR, PULLUP_BAR, PRIORITIES, PAINS
}

/** Cuánto molesta una zona marcada. */
enum class PainLevel(val label: String) {
    MILD("Un poco: lo noto, pero lo muevo bien"),
    STRONG("Bastante, o es una lesión reciente"),
}

const val MAX_PRIORITIES = 3
val AGES = 16..90
val HEIGHTS_CM = 120..230
const val MIN_WEIGHT_KG = 30.0
const val MAX_BODY_KG = 250.0

/** Lo contestado hasta ahora. Las ruedas siempre tienen un valor; el resto es null si falta. */
data class Answers(
    val accepted: Boolean = false,
    val sex: Sex? = null,
    val age: Int = 30,
    val heightCm: Int = 170,
    val weightKg: Double = 70.0,
    val goal: Goal? = null,
    val targetWeightKg: Double? = null,
    val level: Level? = null,
    val days: Int? = null,
    val minutes: Int? = null,
    val gear: Gear? = null,
    val pullupBar: Boolean? = null,
    val priorities: Set<MuscleGroup>? = null,
    val pains: Set<PainZone>? = null,
    /** Cuánto molesta cada zona de [pains]; falta mientras no se conteste. */
    val painLevels: Map<PainZone, PainLevel> = emptyMap(),
) {
    val minTarget: Double get() = minTargetWeight(heightCm, weightKg, age)

    /** Los pesos objetivo posibles: dentro del rango de [targetWeightRange] y sin bajar del mínimo sano. */
    val targetRange: ClosedFloatingPointRange<Double>
        get() {
            val range = targetWeightRange(weightKg, heightCm)
            return maxOf(range.start, minTarget).coerceAtMost(range.endInclusive)..range.endInclusive
        }

    /** El peso objetivo, dentro del rango aunque hayan cambiado altura, peso o edad. */
    fun target(): Double = (targetWeightKg ?: weightKg).coerceIn(targetRange)
}

private const val TARGET_MAX_CHANGE = 0.30
private const val TARGET_FALLBACK_CHANGE = 0.10
private const val TARGET_MIN_BMI = 16.0
private const val TARGET_MAX_BMI = 40.0
private const val USUAL_MIN_BMI = 17.0
private const val USUAL_MAX_BMI = 35.0
private const val EPS = 1e-9

fun bmi(weightKg: Double, heightCm: Int): Double {
    val meters = heightCm / 100.0
    return weightKg / (meters * meters)
}

/**
 * Pesos objetivo posibles: ±30 % del peso actual y IMC entre 16 y 40, de medio en medio kilo.
 * Si ambos límites no se cruzan (altura y peso muy desproporcionados), ±10 % del peso.
 */
fun targetWeightRange(weightKg: Double, heightCm: Int): ClosedFloatingPointRange<Double> {
    val meters = heightCm / 100.0
    fun up(x: Double) = Math.ceil(x * 2 - EPS) / 2
    fun down(x: Double) = Math.floor(x * 2 + EPS) / 2
    val low = up(maxOf(weightKg * (1 - TARGET_MAX_CHANGE), TARGET_MIN_BMI * meters * meters))
    val high = down(minOf(weightKg * (1 + TARGET_MAX_CHANGE), TARGET_MAX_BMI * meters * meters))
    return if (low <= high) low..high
    else up(weightKg * (1 - TARGET_FALLBACK_CHANGE))..down(weightKg * (1 + TARGET_FALLBACK_CHANGE))
}

/** Verdadero si el IMC actual o el del objetivo sale de 17–35. Solo informa; no bloquea. */
fun unusualBodyRatio(weightKg: Double, targetKg: Double?, heightCm: Int): Boolean =
    listOfNotNull(weightKg, targetKg).any { bmi(it, heightCm) !in USUAL_MIN_BMI..USUAL_MAX_BMI }

const val BODY_RATIO_NOTICE =
    "Tu peso y tu altura dan una relación poco habitual. Si es correcto, sigue; si tienes dudas, consúltalo con un profesional."

private fun asksForBar(gear: Gear?) = gear == Gear.HOME_DUMBBELLS || gear == Gear.BODYWEIGHT

fun steps(answers: Answers): List<Step> = Step.entries.filter { it != Step.PULLUP_BAR || asksForBar(answers.gear) }

fun canAdvance(step: Step, answers: Answers): Boolean = when (step) {
    Step.NOTICE -> answers.accepted
    Step.SEX -> answers.sex != null
    Step.AGE, Step.HEIGHT, Step.WEIGHT, Step.TARGET_WEIGHT -> true
    Step.GOAL -> answers.goal != null
    Step.LEVEL -> answers.level != null
    Step.DAYS -> answers.days != null
    Step.MINUTES -> answers.minutes != null
    Step.GEAR -> answers.gear != null
    Step.PULLUP_BAR -> answers.pullupBar != null
    Step.PRIORITIES -> answers.priorities != null
    Step.PAINS -> answers.pains != null && answers.pains.all { it in answers.painLevels }
}

/** Marca o desmarca una zona. Al desmarcarla se olvida cuánto molestaba. */
fun Answers.togglePain(zone: PainZone): Answers {
    val current = pains.orEmpty()
    return if (zone in current) copy(pains = current - zone, painLevels = painLevels - zone)
    else copy(pains = current + zone)
}

fun Answers.withoutPains(): Answers = copy(pains = emptySet(), painLevels = emptyMap())

fun Answers.withPainLevel(zone: PainZone, level: PainLevel): Answers = copy(painLevels = painLevels + (zone to level))

fun togglePriority(current: Set<MuscleGroup>, group: MuscleGroup): Set<MuscleGroup> = when {
    group in current -> current - group
    current.size < MAX_PRIORITIES -> current + group
    else -> current
}

fun toProfile(answers: Answers): UserProfile? {
    val pains = answers.pains ?: return null
    if (pains.any { it !in answers.painLevels }) return null
    return UserProfile(
        sex = answers.sex ?: return null,
        age = answers.age,
        heightCm = answers.heightCm,
        weightKg = answers.weightKg,
        goal = answers.goal ?: return null,
        targetWeightKg = answers.target(),
        level = answers.level ?: return null,
        daysPerWeek = answers.days ?: return null,
        minutesPerSession = answers.minutes ?: return null,
        gear = answers.gear ?: return null,
        pullupBar = if (asksForBar(answers.gear)) answers.pullupBar ?: return null else false,
        priorities = answers.priorities ?: return null,
        pains = pains,
        mildPains = pains.filter { answers.painLevels[it] == PainLevel.MILD }.toSet(),
    )
}

/** Para cambiar respuestas: parte de las guardadas, con el último peso apuntado. */
fun answersFrom(profile: UserProfile, currentWeightKg: Double? = null, today: LocalDate = LocalDate.now()) = Answers(
    sex = profile.sex, age = profile.currentAge(today).coerceIn(AGES), heightCm = profile.heightCm,
    // La rueda va de medio en medio kilo: el valor tiene que estar en ella.
    weightKg = (Math.round((currentWeightKg ?: profile.weightKg) * 2) / 2.0).coerceIn(MIN_WEIGHT_KG, MAX_BODY_KG),
    goal = profile.goal, targetWeightKg = profile.targetWeightKg, level = profile.level,
    days = profile.daysPerWeek, minutes = profile.minutesPerSession, gear = profile.gear,
    pullupBar = profile.pullupBar, priorities = profile.priorities, pains = profile.pains,
    painLevels = profile.pains.associateWith { if (it in profile.mildZones) PainLevel.MILD else PainLevel.STRONG },
)
