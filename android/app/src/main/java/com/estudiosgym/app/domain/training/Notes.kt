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
