package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {

    @Test fun emptyOrBlankBecomesNull() {
        assertNull(cleanNote(null))
        assertNull(cleanNote(""))
        assertNull(cleanNote("   \n\t  "))
    }

    @Test fun surroundingSpacesAreTrimmedButInnerLineBreaksStay() {
        assertEquals("agarre cerrado", cleanNote("  agarre cerrado \n"))
        assertEquals("línea 1\nlínea 2\n\nlínea 4", cleanNote("\nlínea 1\nlínea 2\n\nlínea 4\n"))
    }

    @Test fun longNotesAreCutAtTheLimit() {
        val cut = cleanNote("a".repeat(MAX_NOTE_LENGTH + 40))!!
        assertEquals(MAX_NOTE_LENGTH, cut.length)
        assertEquals(500, MAX_NOTE_LENGTH)
        assertEquals("a".repeat(MAX_NOTE_LENGTH), cleanNote("a".repeat(MAX_NOTE_LENGTH)))
    }

    @Test fun cuttingNeverLeavesTrailingSpacesOrABrokenEmoji() {
        // Cortar justo después de un espacio no deja espacios al final.
        val spaced = "a".repeat(MAX_NOTE_LENGTH - 1) + " b"
        assertEquals("a".repeat(MAX_NOTE_LENGTH - 1), cleanNote(spaced))
        // Un emoji (dos caracteres) que quedaría partido se quita entero.
        val emoji = "a".repeat(MAX_NOTE_LENGTH - 1) + "\uD83D\uDCAA"
        val result = cleanNote(emoji)!!
        assertTrue(result.length <= MAX_NOTE_LENGTH)
        assertTrue(result.none { it.isHighSurrogate() })
    }

    @Test fun limitFitsAnEmojiExactly() {
        val text = "a".repeat(MAX_NOTE_LENGTH - 2) + "\uD83D\uDCAA"
        assertEquals(text, cleanNote(text))
    }
}
