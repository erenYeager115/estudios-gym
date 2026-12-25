package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.normalize

enum class LibraryOrder(val label: String) { NAME("Nombre"), RATING("Mi nota") }

/** Lo que se ha escrito y elegido en la biblioteca. [noEquipment] es la opción «Sin material» del filtro de material. */
data class LibraryFilter(
    val query: String = "",
    val groups: Set<MuscleGroup> = emptySet(),
    val equipment: Set<Equipment> = emptySet(),
    val levels: Set<Level> = emptySet(),
    val ratedOnly: Boolean = false,
    val order: LibraryOrder = LibraryOrder.NAME,
    val noEquipment: Boolean = false,
) {
    /** Si algo está quitando resultados (el orden no cuenta). */
    val narrows: Boolean
        get() = query.isNotBlank() || groups.isNotEmpty() || equipment.isNotEmpty() || noEquipment ||
            levels.isNotEmpty() || ratedOnly
}

/** Las palabras buscadas, sin tildes ni mayúsculas. */
private fun words(query: String) = normalize(query).split(' ').filter { it.isNotBlank() }

private fun containsAll(haystack: String, words: List<String>) = words.all { it in haystack }

/** Por nombre y ordenados por nombre: la búsqueda del selector de la rutina. */
fun searchByName(all: List<Exercise>, query: String): List<Exercise> {
    val words = words(query)
    return all.filter { containsAll(it.searchName, words) }.sortedBy { it.searchName }
}

/**
 * La búsqueda de la biblioteca: cada palabra en el nombre o en los músculos principales (o su grupo);
 * dentro de un filtro vale cualquiera de lo elegido y entre filtros se cumplen todos.
 */
fun searchExercises(all: List<Exercise>, filter: LibraryFilter, ratings: Map<String, Int>): List<Exercise> {
    val words = words(filter.query)
    val anyGear = filter.equipment.isEmpty() && !filter.noEquipment
    val found = all.filter { exercise ->
        containsAll(exercise.searchText, words) &&
            (filter.groups.isEmpty() || exercise.primary.any { it.group in filter.groups }) &&
            (anyGear || exercise.equipment.any { it in filter.equipment } || (filter.noEquipment && exercise.equipment.isEmpty())) &&
            (filter.levels.isEmpty() || exercise.level in filter.levels) &&
            (!filter.ratedOnly || exercise.id in ratings)
    }.sortedBy { it.searchName }
    // La ordenación es estable: los empates y los que no tienen nota se quedan por nombre.
    return if (filter.order == LibraryOrder.RATING) found.sortedByDescending { ratings[it.id] ?: 0 } else found
}

const val NO_EQUIPMENT = "Sin material"

/** El material de un ejercicio, para enseñarlo, y el apoyo de casa que pida. */
fun equipmentText(exercise: Exercise): String {
    val gear = if (exercise.equipment.isEmpty()) NO_EQUIPMENT else exercise.equipment.joinToString(" · ") { it.label }
    return exercise.support?.let { "$gear · con apoyo: ${it.label}" } ?: gear
}
