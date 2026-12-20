package com.estudiosgym.app.domain.training

/** Largo máximo de la nota de un entreno o de un ejercicio. */
const val MAX_NOTE_LENGTH = 500

/**
 * Lo que se guarda de lo que escribe el usuario: sin espacios ni saltos de línea al principio o al final,
 * como mucho [MAX_NOTE_LENGTH] caracteres (sin partir un emoji) y `null` si no queda nada.
 */
fun cleanNote(text: String?): String? {
    var note = text?.trim().orEmpty()
    if (note.length > MAX_NOTE_LENGTH) {
        note = note.take(MAX_NOTE_LENGTH)
        // Un carácter doble (emoji) cortado por la mitad se quita entero.
        if (note.last().isHighSurrogate()) note = note.dropLast(1)
        note = note.trimEnd()
    }
    return note.ifEmpty { null }
}

/** Lo menos que se añade de una nota de ejercicio cuando no cabe entera. */
const val MIN_ORPHAN_FRAGMENT = 20

/**
 * Pasa a la nota del entreno las notas de ejercicios que se quedan sin series hechas (al terminar se borran
 * esos ejercicios): cada una como «Nombre: nota» en su línea, detrás de la nota del entreno.
 * La nota del entreno nunca se recorta; de las demás entra lo que quepa en [MAX_NOTE_LENGTH] (sin partir un emoji).
 */
fun withOrphanNotes(sessionNote: String?, orphans: List<Pair<String, String>>): String? {
    var result = cleanNote(sessionNote)
    for ((name, note) in orphans) {
        val line = "$name: $note"
        val prefix = result?.let { it + "\n" }.orEmpty()
        val room = MAX_NOTE_LENGTH - prefix.length
        if (room <= 0) break
        if (line.length <= room) {
            result = prefix + line
        } else {
            var partial = line.take(room)
            if (partial.last().isHighSurrogate()) partial = partial.dropLast(1)
            partial = partial.trimEnd()
            // Un trozo diminuto no sirve de nada: si no cabe algo con sentido, no se añade.
            if (partial.length >= MIN_ORPHAN_FRAGMENT) result = prefix + partial
            break
        }
    }
    return result
}
