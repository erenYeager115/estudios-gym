package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.searchExercises

/**
 * Los ejercicios del catálogo que trabajan [muscle]: primero los que lo tienen de músculo
 * principal y luego los que lo tienen de secundario. Cada grupo mantiene el orden del catálogo
 * y ningún ejercicio sale dos veces. Lista vacía si no hay ninguno.
 */
fun exercisesForMuscle(catalog: ExerciseCatalog, muscle: Muscle): List<Exercise> {
    val (primary, rest) = catalog.all.partition { muscle in it.primary }
    return primary + rest.filter { muscle in it.secondary }
}

/** Lo que enseña la pestaña Ejercicios de un músculo: los suyos y, aparte, todos los demás. */
data class MuscleExercises(val own: List<Exercise>, val rest: List<Exercise>)

/** Los de [muscle] primero (en el orden de [exercisesForMuscle]) y el resto por nombre; [query] busca como la biblioteca. */
fun muscleExercises(catalog: ExerciseCatalog, muscle: Muscle, query: String): MuscleExercises {
    val own = exercisesForMuscle(catalog, muscle)
    val found = searchExercises(catalog.all, LibraryFilter(query = query), emptyMap())
    val ids = found.mapTo(HashSet()) { it.id }
    val ownIds = own.mapTo(HashSet()) { it.id }
    return MuscleExercises(own.filter { it.id in ids }, found.filter { it.id !in ownIds })
}
