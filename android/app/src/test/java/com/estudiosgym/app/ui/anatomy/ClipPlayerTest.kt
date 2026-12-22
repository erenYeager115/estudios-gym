package com.estudiosgym.app.ui.anatomy

import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton
import com.estudiosgym.app.domain.anatomy.parseClips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipPlayerTest {

    @Test fun theClockAdvancesRepeatsAndNeverJumps() {
        assertEquals(1.1f, advanceClip(1f, 0.1f, 1f, 3f), 1e-6f)
        assertEquals("a media velocidad", 1.05f, advanceClip(1f, 0.1f, SLOW_SPEED, 3f), 1e-6f)
        assertEquals("vuelve a empezar", 0.05f, advanceClip(2.95f, 0.1f, 1f, 3f), 1e-5f)
        assertEquals("tras volver de segundo plano", 1.1f, advanceClip(1f, 40f, 1f, 3f), 1e-6f)
        assertEquals("reloj hacia atrás", 1f, advanceClip(1f, -5f, 1f, 3f), 0f)
    }

    /** Un clip compartido se anuncia con el nombre del ejercicio que se está viendo, no con el suyo. */
    @Test fun theSpokenDescriptionSaysTheExerciseName() {
        val clip = parseClips("""[{"id":"c","nameEs":"Curl con mancuernas","durationS":1,"keys":[{"t":0}]}]""", MeasuredSkeleton.body).single()
        assertTrue(clipDescription(clip, "Curl martillo").startsWith("Animación en 3D: Curl martillo."))
        assertTrue(clipDescription(clip).startsWith("Animación en 3D: Curl con mancuernas."))
    }

    @Test fun theTimeIsWrittenWithAComma() {
        assertEquals("0,8 s de 3,2 s", clipTimeLabel(0.84f, 3.2f))
        assertEquals("0,0 s de 10,0 s", clipTimeLabel(0f, 10f))
    }

    /** En una tarjeta baja y ancha los mandos al lado dejaban 36 dp de cuerpo. */
    @Test fun controlsGoBesideTheBodyOnlyWhenThereIsRoomForBoth() {
        assertFalse("tarjeta", controlsBeside(328.dp, 300.dp))
        assertFalse("móvil de pie", controlsBeside(411.dp, 700.dp))
        assertTrue("móvil tumbado", controlsBeside(780.dp, 300.dp))
        assertFalse("tableta de pie", controlsBeside(800.dp, 1100.dp))
    }

    @Test fun insideAPageOnlySidewaysAndTwoFingerDragsAreOfTheBody() {
        fun claim(embedded: Boolean = true) = GestureClaim(embedded, slop = 20).apply { down(100f, 100f) }
        assertTrue("suelto, desde el primer toque", claim(embedded = false).isBody)
        val still = claim().apply { move(104f, 103f, 1) }
        assertFalse("todavía no se sabe", still.isBody)
        still.move(120f, 108f, 1)
        assertTrue("de lado", still.isBody)
        still.move(125f, 400f, 1)
        assertTrue("y sigue siendo suyo aunque baje", still.isBody)
        val down = claim().apply { move(105f, 115f, 1); move(300f, 120f, 1) }
        assertFalse("hacia abajo, de la página hasta levantar el dedo", down.isBody)
        down.move(300f, 120f, 2)
        assertTrue("dos dedos", down.isBody)
        down.down(0f, 0f)
        assertFalse("otro toque empieza de cero", down.isBody)
    }
}
