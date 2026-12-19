package com.estudiosgym.app.domain.training

/** Operaciones sobre la lista de rutinas del usuario. Todas devuelven una lista nueva. */

/**
 * Da id a las rutinas sin él: el índice + 1 (exacto para enlazar entrenos antiguos por `dayIndex`).
 * Los ids ya asignados se respetan; si el índice + 1 chocara con uno, se usa el siguiente libre.
 */
fun Routine.withIds(): Routine {
    val used = days.map { it.id }.filter { it != 0L }.toMutableSet()
    var next = (used.maxOrNull() ?: 0L) + 1
    return copy(
        days = days.mapIndexed { index, day ->
            when {
                day.id != 0L -> day
                (index + 1).toLong() !in used -> day.copy(id = (index + 1).toLong()).also { used += it.id }
                else -> day.copy(id = next).also { used += next; next++ }
            }
        },
    )
}

/** El siguiente id libre. */
fun Routine.nextId(): Long = (days.maxOfOrNull { it.id } ?: 0L) + 1

fun Routine.find(id: Long): RoutineDay? = days.firstOrNull { it.id == id }

/** Posición de la rutina en la lista, o -1. */
fun Routine.indexOf(id: Long): Int = days.indexOfFirst { it.id == id }

fun Routine.addRoutine(name: String): Routine = copy(days = days + RoutineDay(name, emptyList(), nextId()))

fun Routine.renameRoutine(id: Long, name: String): Routine =
    copy(days = days.map { if (it.id == id) it.copy(name = name) else it })

/** Copia con los mismos ejercicios y un id nuevo, justo detrás de la original. */
fun Routine.duplicateRoutine(id: Long, newName: String): Routine {
    val index = indexOf(id)
    if (index < 0) return this
    val copy = days[index].copy(name = newName, id = nextId())
    return copy(days = days.toMutableList().also { it.add(index + 1, copy) })
}

fun Routine.deleteRoutine(id: Long): Routine = copy(days = days.filter { it.id != id })

fun Routine.moveRoutine(id: Long, to: Int): Routine {
    val from = indexOf(id)
    if (from < 0 || to !in days.indices) return this
    return copy(days = days.toMutableList().also { it.add(to, it.removeAt(from)) })
}

/** Añade rutinas (p. ej. «Proponme una rutina») con ids nuevos, sin tocar las existentes. */
fun Routine.appendRoutines(days: List<RoutineDay>): Routine {
    var next = nextId()
    return copy(this.days + days.map { it.copy(id = next++) })
}
