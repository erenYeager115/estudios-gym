package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import java.io.File

/** El catálogo que va dentro de la app. Las pruebas se ejecutan desde el directorio del módulo. */
fun realCatalog(): ExerciseCatalog = ExerciseCatalog.parse(File("src/main/assets/exercises.json").readText())

fun profile(
    days: Int = 4,
    minutes: Int = 60,
    level: Level = Level.INTERMEDIATE,
    gear: Gear = Gear.FULL_GYM,
    goal: Goal = Goal.MUSCLE,
    pains: Set<PainZone> = emptySet(),
    priorities: Set<MuscleGroup> = emptySet(),
    pullupBar: Boolean = false,
    mildPains: Set<PainZone> = emptySet(),
) = UserProfile(Sex.MALE, 30, 175, 75.0, goal, 75.0, level, days, minutes, gear, pullupBar, priorities, pains, mildPains = mildPains)
