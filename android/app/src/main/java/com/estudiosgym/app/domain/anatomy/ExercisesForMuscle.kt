package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.Muscle

/**
 * Los ejercicios del catálogo que trabajan [muscle]: primero los que lo tienen de músculo
 * principal y luego los que lo tienen de secundario. Cada grupo mantiene el orden del catálogo
 * y ningún ejercicio sale dos veces. Lista vacía si no hay ninguno.
 */
fun exercisesForMuscle(catalog: ExerciseCatalog, muscle: Muscle): List<Exercise> {
    val (primary, rest) = catalog.all.partition { muscle in it.primary }
    return primary + rest.filter { muscle in it.secondary }
}
