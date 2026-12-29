package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog

private enum class DayType(val label: String, val groups: Set<MuscleGroup>) {
    FULL("Cuerpo completo", TARGET_GROUPS.toSet()),
    UPPER("Torso", setOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.SHOULDERS, MuscleGroup.BICEPS, MuscleGroup.TRICEPS)),
    LEGS("Pierna", setOf(MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES, MuscleGroup.ABS)),
    PUSH("Empuje", setOf(MuscleGroup.CHEST, MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS)),
    PULL("Tirón", setOf(MuscleGroup.BACK, MuscleGroup.SHOULDERS, MuscleGroup.BICEPS)),
}

private fun split(days: Int, level: Level): List<DayType> = when (days) {
    2 -> List(2) { DayType.FULL }
    3 -> if (level == Level.BEGINNER) List(3) { DayType.FULL } else listOf(DayType.UPPER, DayType.LEGS, DayType.FULL)
    4 -> listOf(DayType.UPPER, DayType.LEGS, DayType.UPPER, DayType.LEGS)
    5 -> listOf(DayType.UPPER, DayType.LEGS, DayType.PUSH, DayType.PULL, DayType.LEGS)
    else -> listOf(DayType.PUSH, DayType.PULL, DayType.LEGS, DayType.PUSH, DayType.PULL, DayType.LEGS)
}

private const val MAX_EXERCISES_PER_DAY = 8
private const val MAX_DIRECT_SETS_PER_DAY = 10
private const val PRIORITY_WEIGHT = 3.5
private const val REPEAT_PENALTY = 0.6
private const val SIMILAR_PENALTY = 0.5
private const val UNLOADED_PENALTY = 0.4
private const val STAPLE_BONUS = 1.35

/** Una serie suave cuenta como serie y media al elegir: así su grupo no acapara los turnos que faltan. */
private const val ADAPTED_WEIGHT = 1.5

/** Dos ejercicios que hacen prácticamente lo mismo: mismo patrón compuesto o mismo músculo aislado. */
private fun similar(a: Exercise, b: Exercise): Boolean =
    if (a.pattern == Pattern.ISOLATION || a.pattern == Pattern.CORE) a.primary.first() == b.primary.first()
    else a.pattern == b.pattern

/**
 * Reparte las series por turnos entre los días: cada turno, cada día añade el bloque que más
 * acerca la semana a su objetivo, sin pasarse del tiempo. Las mismas respuestas dan la misma rutina.
 *
 * Con zonas que molestan «un poco», sus ejercicios suaves no pasan de dos tercios de las series que la
 * rutina sin ninguna molestia pone en ejercicios de esa zona.
 */
fun generateRoutine(profile: UserProfile, catalog: ExerciseCatalog): Routine {
    if (profile.mildZones.isEmpty()) return buildRoutine(profile, catalog, emptyMap())
    val normal = routineWithoutPains(profile, catalog).days.flatMap { it.exercises }
    val caps = profile.mildZones.associateWith { zone ->
        normal.sumOf { if (zone in catalog.find(it.exerciseId)!!.stresses) it.sets else 0 } * 2 / 3
    }
    return buildRoutine(profile, catalog, caps)
}

/** La rutina que saldría sin ninguna molestia: de ella salen el tope por zona y el motivo de «pocas series». */
internal fun routineWithoutPains(profile: UserProfile, catalog: ExerciseCatalog): Routine =
    buildRoutine(profile.copy(pains = emptySet(), mildPains = emptySet()), catalog, emptyMap())

/** `caps`: series semanales que admiten como mucho los ejercicios suaves de cada zona. */
private fun buildRoutine(profile: UserProfile, catalog: ExerciseCatalog, caps: Map<PainZone, Int>): Routine {
    val types = split(profile.daysPerWeek, profile.level)
    val usable = catalog.all.filter { eligible(it, profile) }
    val targets = weeklyTargets(profile)
    val deficit = targets.mapValues { it.value.toDouble() }.toMutableMap()
    val days = types.mapIndexed { i, type -> RoutineDay("Día ${'A' + i} · ${type.label}", emptyList()) }.toMutableList()
    val open = days.indices.toMutableSet()
    val used = mutableSetOf<String>()

    fun entry(exercise: Exercise, sets: Int): RoutineExercise {
        val adapted = adaptedZones(exercise, profile)
        val scheme = if (adapted.isEmpty()) repScheme(profile.goal, exercise.compound, exercise.measure)
        else adaptedScheme(exercise.compound, exercise.measure)
        return RoutineExercise(exercise.id, sets, scheme.repMin, scheme.repMax, scheme.restSeconds, adaptedFor = adapted)
    }

    fun fits(day: RoutineDay, exercise: Exercise, sets: Int): Boolean {
        if (day.exercises.size >= MAX_EXERCISES_PER_DAY || day.exercises.any { it.exerciseId == exercise.id }) return false
        val overloaded = MuscleGroup.entries.any { group ->
            contribution(exercise, group) == 1.0 && sets + day.exercises.sumOf { e ->
                if (contribution(catalog.find(e.exerciseId)!!, group) == 1.0) e.sets else 0
            } > MAX_DIRECT_SETS_PER_DAY
        }
        if (overloaded) return false
        val overCap = adaptedZones(exercise, profile).any { zone ->
            sets + days.sumOf { d -> d.exercises.sumOf { if (zone in it.adaptedFor) it.sets else 0 } } > caps.getValue(zone)
        }
        if (overCap) return false
        val longer = day.copy(exercises = day.exercises + entry(exercise, sets))
        return estimateMinutes(longer, catalog) <= profile.minutesPerSession
    }

    val inGym = profile.gear == Gear.FULL_GYM || profile.gear == Gear.BASIC_GYM

    fun isAdapted(exercise: Exercise) = painFit(exercise, profile) == PainFit.ADAPTED

    /** Las series que cuentan para elegir y para descontar lo que falta. */
    fun counted(exercise: Exercise, sets: Int): Double = if (isAdapted(exercise)) sets * ADAPTED_WEIGHT else sets.toDouble()

    fun score(exercise: Exercise, sets: Int, index: Int): Double {
        var value = types[index].groups.sumOf { group ->
            val useful = minOf(counted(exercise, sets) * contribution(exercise, group), maxOf(deficit.getValue(group), 0.0))
            // Pesa más lo que va más atrasado, para que ningún grupo se quede sin nada.
            val urgency = 0.25 + maxOf(deficit.getValue(group), 0.0) / targets.getValue(group)
            useful * urgency * (if (group in profile.priorities) PRIORITY_WEIGHT else 1.0)
        }
        if (exercise.staple) value *= STAPLE_BONUS
        if (exercise.id in used) value *= REPEAT_PENALTY
        repeat(days[index].exercises.count { similar(catalog.find(it.exerciseId)!!, exercise) }) { value *= SIMILAR_PENALTY }
        // En un gimnasio, mejor con carga: sin ella cuesta progresar.
        if (inGym && exercise.equipment.isEmpty() && exercise.pattern != Pattern.CORE) value *= UNLOADED_PENALTY
        return value
    }

    /** El mejor de los bloques (ejercicio y series) que caben en el día. */
    fun best(index: Int, blocks: List<Pair<Exercise, Int>>): Pair<Exercise, Int>? = blocks
        .filter { (ex, sets) -> ex.primary.any { it.group in types[index].groups } && fits(days[index], ex, sets) }
        .map { it to score(it.first, it.second, index) }
        .filter { it.second > 0 }
        // A igualdad, el normal antes que el suave y el compuesto primero; `sortedWith` es estable: queda el orden del catálogo.
        .sortedWith(
            compareByDescending<Pair<Pair<Exercise, Int>, Double>> { it.second }
                .thenBy { isAdapted(it.first.first) }
                .thenByDescending { it.first.first.compound },
        )
        .firstOrNull()?.first

    val blocks = usable.map { it to if (isAdapted(it)) ADAPTED_SETS else 3 }
    // Si no cabe ninguno, los normales con una serie menos.
    val shortBlocks = usable.filterNot(::isAdapted).map { it to 2 }

    while (open.isNotEmpty()) {
        for (index in open.sorted()) {
            val block = best(index, blocks) ?: best(index, shortBlocks)
            if (block == null) {
                open.remove(index)
                continue
            }
            val (exercise, sets) = block
            days[index] = days[index].copy(exercises = days[index].exercises + entry(exercise, sets))
            used += exercise.id
            MuscleGroup.entries.forEach { group ->
                deficit[group]?.let { deficit[group] = it - counted(exercise, sets) * contribution(exercise, group) }
            }
        }
    }

    // Primero lo prioritario, después los compuestos y al final el resto.
    return Routine(days.map { day ->
        day.copy(exercises = day.exercises.sortedBy { e ->
            val exercise = catalog.find(e.exerciseId)!!
            when {
                profile.priorities.any { contribution(exercise, it) == 1.0 } -> 0
                exercise.compound -> 1
                else -> 2
            }
        })
    }).withIds()
}
