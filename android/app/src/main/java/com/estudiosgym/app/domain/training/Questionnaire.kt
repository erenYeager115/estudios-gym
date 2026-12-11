package com.estudiosgym.app.domain.training

enum class Step {
    NOTICE, SEX, AGE, HEIGHT, WEIGHT, GOAL, TARGET_WEIGHT, LEVEL, DAYS, MINUTES, GEAR, PULLUP_BAR, PRIORITIES, PAINS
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
) {
    val minTarget: Double get() = minTargetWeight(heightCm, weightKg, age)

    /** El peso objetivo, sin bajar del mínimo aunque hayan cambiado altura, peso o edad. */
    fun target(): Double = maxOf(targetWeightKg ?: weightKg, minTarget)
}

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
    Step.PAINS -> answers.pains != null
}

fun togglePriority(current: Set<MuscleGroup>, group: MuscleGroup): Set<MuscleGroup> = when {
    group in current -> current - group
    current.size < MAX_PRIORITIES -> current + group
    else -> current
}

fun toProfile(answers: Answers): UserProfile? {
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
        pains = answers.pains ?: return null,
    )
}

/** Para cambiar respuestas: parte de las guardadas, con el último peso apuntado. */
fun answersFrom(profile: UserProfile, currentWeightKg: Double? = null) = Answers(
    sex = profile.sex, age = profile.age, heightCm = profile.heightCm,
    // La rueda va de medio en medio kilo: el valor tiene que estar en ella.
    weightKg = (Math.round((currentWeightKg ?: profile.weightKg) * 2) / 2.0).coerceIn(MIN_WEIGHT_KG, MAX_BODY_KG),
    goal = profile.goal, targetWeightKg = profile.targetWeightKg, level = profile.level,
    days = profile.daysPerWeek, minutes = profile.minutesPerSession, gear = profile.gear,
    pullupBar = profile.pullupBar, priorities = profile.priorities, pains = profile.pains,
)
