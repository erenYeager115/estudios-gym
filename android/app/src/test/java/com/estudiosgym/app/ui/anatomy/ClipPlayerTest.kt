package com.estudiosgym.app.ui.anatomy

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipPlayerTest {

    @Test fun theClockAdvancesRepeatsAndNeverJumps() {
        assertEquals(1.1f, advanceClip(1f, 0.1f, 1f, 3f), 1e-6f)
        assertEquals("a media velocidad", 1.05f, advanceClip(1f, 0.1f, SLOW_SPEED, 3f), 1e-6f)
        assertEquals("vuelve a empezar", 0.05f, advanceClip(2.95f, 0.1f, 1f, 3f), 1e-5f)
        assertEquals("tras volver de segundo plano", 1.1f, advanceClip(1f, 40f, 1f, 3f), 1e-6f)
        assertEquals("reloj hacia atrás", 1f, advanceClip(1f, -5f, 1f, 3f), 0f)
    }

    @Test fun theTimeIsWrittenWithAComma() {
        assertEquals("0,8 s de 3,2 s", clipTimeLabel(0.84f, 3.2f))
        assertEquals("0,0 s de 10,0 s", clipTimeLabel(0f, 10f))
    }
}
