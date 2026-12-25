package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Test

/** El aspecto Anatomía y el aspecto Animación: qué se dibuja sin piel y qué pasa al tocar. */
class BodyLookTest {
    private val body = MeasuredSkeleton.model
    private val muscle = body.pieces.first { it.muscle != null }

    @Test fun theButtonSaysAnimacionAndAnatomiaInThatOrder() {
        assertEquals(listOf("Animación", "Anatomía"), BodyLook.entries.map { it.label })
    }

    @Test fun withoutSkinTheAnatomyLookIsDrawn() {
        assertEquals(BodyLook.MUSCLES, shownLook(BodyLook.SKIN, null))
        assertEquals(BodyLook.SKIN, shownLook(BodyLook.SKIN, MeasuredSkeleton.skin))
        assertEquals(BodyLook.MUSCLES, shownLook(BodyLook.MUSCLES, MeasuredSkeleton.skin))
    }

    @Test fun tappingTheBodyInAnimationGoesToTheMuscleBelow() {
        assertEquals(BodyLook.MUSCLES, lookAfterPick(BodyLook.SKIN, muscle))
        assertEquals("el fondo no cambia de aspecto", BodyLook.SKIN, lookAfterPick(BodyLook.SKIN, null))
        assertEquals(BodyLook.MUSCLES, lookAfterPick(BodyLook.MUSCLES, muscle))
    }
}
