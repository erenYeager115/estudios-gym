package com.estudiosgym.app.domain.training

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // ── Notas de ejercicios sin series hechas ────────────────────────────

    @Test fun orphanNotesGoAfterTheSessionNote() {
        assertEquals(
            "Dormí poco\nPress banca: me duele el hombro\nRemo: agarre cerrado",
            withOrphanNotes("Dormí poco", listOf("Press banca" to "me duele el hombro", "Remo" to "agarre cerrado")),
        )
    }

    @Test fun orphanNotesAloneBecomeTheNote() {
        assertEquals("Press banca: dolor", withOrphanNotes(null, listOf("Press banca" to "dolor")))
        assertEquals("Press banca: dolor", withOrphanNotes("  ", listOf("Press banca" to "dolor")))
    }

    @Test fun withoutOrphansTheSessionNoteIsUntouched() {
        assertEquals("Buen día", withOrphanNotes("Buen día", emptyList()))
        assertNull(withOrphanNotes(null, emptyList()))
    }

    @Test fun anOverflowKeepsTheWholeSessionNoteAndAsMuchAsFitsOfTheRest() {
        val session = "s".repeat(470)
        val result = withOrphanNotes(session, listOf("Press banca" to "x".repeat(300)))!!
        assertEquals(MAX_NOTE_LENGTH, result.length)
        assertTrue(result.startsWith(session + "\nPress banca: "))
        // Y no se pierde nada de la nota del entreno aunque no quepa ni una palabra más.
        val full = "s".repeat(MAX_NOTE_LENGTH)
        assertEquals(full, withOrphanNotes(full, listOf("Press banca" to "dolor")))
    }

    @Test fun anOverflowNeverBreaksAnEmojiNorDropsALaterNoteWithRoom() {
        val result = withOrphanNotes("s".repeat(MAX_NOTE_LENGTH - 5), listOf("A" to "\uD83D\uDCAA\uD83D\uDCAA"))!!
        assertTrue(result.length <= MAX_NOTE_LENGTH)
        // Sin un emoji partido al final.
        assertFalse(result.last().isHighSurrogate())
        // Cabe la primera entera y de la segunda lo que quepa.
        val two = withOrphanNotes("", listOf("A" to "uno", "B" to "y".repeat(600)))!!
        assertTrue(two.startsWith("A: uno\nB: yyy"))
        assertEquals(MAX_NOTE_LENGTH, two.length)
    }

    @Test fun aTinyFragmentIsNotAppended() {
        val session = "s".repeat(MAX_NOTE_LENGTH - 10)
        assertEquals(session, withOrphanNotes(session, listOf("Press banca" to "me duele el hombro")))
        // Con sitio para un trozo con sentido sí se añade.
        val roomy = "s".repeat(MAX_NOTE_LENGTH - 40)
        val result = withOrphanNotes(roomy, listOf("Press banca" to "me duele el hombro y la muñeca derecha"))!!
        assertTrue(result.length > roomy.length + MIN_ORPHAN_FRAGMENT)
    }
}
