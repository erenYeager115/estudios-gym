package com.estudiosgym.app.domain.training

/** Operaciones sobre la lista de rutinas del usuario. Todas devuelven una lista nueva. */

/**
 * Da id a las rutinas sin él (id ≤ 0) o con un id repetido (se conserva la primera aparición).
 * Para las que no tenían id se usa el índice + 1 si está libre (exacto para enlazar entrenos antiguos
 * por `dayIndex`); si no, un id nuevo. `lastId` es el mayor id dado nunca, así que no se reutilizan.
 */
fun Routine.withIds(): Routine {
    val used = mutableSetOf<Long>()
    val keep = days.map { day -> day.id > 0 && used.add(day.id) }
    var last = maxOf(lastId, days.maxOfOrNull { it.id } ?: 0L, 0L)
    val fixed = days.mapIndexed { index, day ->
        when {
            keep[index] -> day
            // «posición + 1» solo si ese id no se ha dado nunca (lastId es el mayor dado): así un id de una
            // rutina borrada no se reutiliza y su historial no pasa a otra.
            (index + 1).toLong() !in used && (index + 1).toLong() > lastId -> {
                val id = (index + 1).toLong()
                used += id
                last = maxOf(last, id)
                day.copy(id = id)
            }
            else -> {
                last++
                while (last in used) last++
                used += last
                day.copy(id = last)
            }
        }
    }
    return copy(days = fixed, lastId = last)
}

/** El siguiente id libre: nunca se reutiliza el de una rutina borrada. */
fun Routine.nextId(): Long = maxOf(lastId, days.maxOfOrNull { it.id } ?: 0L) + 1

fun Routine.find(id: Long): RoutineDay? = days.firstOrNull { it.id == id }

/** Posición de la rutina en la lista, o -1. */
fun Routine.indexOf(id: Long): Int = days.indexOfFirst { it.id == id }

fun Routine.addRoutine(name: String): Routine {
    val id = nextId()
    return copy(days = days + RoutineDay(name, emptyList(), id), lastId = id)
}

fun Routine.renameRoutine(id: Long, name: String): Routine =
    copy(days = days.map { if (it.id == id) it.copy(name = name) else it })

/** Copia con los mismos ejercicios y un id nuevo, justo detrás de la original. */
fun Routine.duplicateRoutine(id: Long, newName: String): Routine {
    val index = indexOf(id)
    if (index < 0) return this
    val newId = nextId()
    val duplicate = days[index].copy(name = newName, id = newId)
    return copy(days = days.toMutableList().also { it.add(index + 1, duplicate) }, lastId = newId)
}

fun Routine.deleteRoutine(id: Long): Routine = copy(days = days.filter { it.id != id })

fun Routine.moveRoutine(id: Long, to: Int): Routine {
    val from = indexOf(id)
    if (from < 0 || to !in days.indices) return this
    return copy(days = days.toMutableList().also { it.add(to, it.removeAt(from)) })
}

/**
 * Añade rutinas (p. ej. «Proponme una rutina») con ids nuevos, sin tocar las existentes.
 * Si un nombre ya existe se distingue con «(2)», «(3)»…
 */
fun Routine.appendRoutines(days: List<RoutineDay>): Routine {
    var next = nextId()
    val taken = this.days.map { it.name }.toMutableSet()
    val added = days.map { day ->
        var name = day.name
        var n = 2
        while (!taken.add(name)) name = "${day.name} (${n++})"
        day.copy(name = name, id = next++)
    }
    return copy(this.days + added, lastId = maxOf(lastId, next - 1))
}
