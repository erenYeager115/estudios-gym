package com.estudiosgym.app.ui.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EglConfigChoiceTest {
    private val es3 = EglConfigChoice.OPENGL_ES3_BIT
    private val window = EglConfigChoice.WINDOW_BIT

    private fun config(
        renderable: Int = es3, surface: Int = window, rgb: Int = 8, alpha: Int = 0, depth: Int = 24,
    ) = EglConfigInfo(renderable, surface, rgb, rgb, rgb, alpha, depth)

    @Test
    fun `prefiere alfa 0 aunque aparezca despues`() {
        val list = listOf(config(alpha = 8), config(alpha = 0))
        assertEquals(1, EglConfigChoice.best(list, 24))
    }

    @Test
    fun `acepta alfa 8 si no hay otra`() {
        assertEquals(0, EglConfigChoice.best(listOf(config(alpha = 8)), 24))
    }

    @Test
    fun `descarta lo que no es ES3 ni ventana ni 888 ni profundidad suficiente`() {
        val list = listOf(
            config(renderable = 0x0004),   // solo ES 2.0
            config(surface = 0x0001),      // solo pbuffer
            config(rgb = 5),               // RGB 565
            config(depth = 16),            // poca profundidad
            config(alpha = 4),             // alfa raro
        )
        assertNull(EglConfigChoice.best(list, 24))
    }

    @Test
    fun `con profundidad 16 pedida elige la mas ajustada`() {
        val list = listOf(config(depth = 24), config(depth = 16))
        assertEquals(1, EglConfigChoice.best(list, 16))
    }

    @Test
    fun `sin config adecuada se cae a la primera ES3`() {
        val list = listOf(config(renderable = 0x0004), config(surface = 0x0001), config(rgb = 5))
        assertNull(EglConfigChoice.best(list, 24))
        assertEquals(1, EglConfigChoice.firstEs3(list))
    }

    @Test
    fun `lista vacia o sin ES3 da null`() {
        assertNull(EglConfigChoice.best(emptyList(), 24))
        assertNull(EglConfigChoice.firstEs3(listOf(config(renderable = 0x0004))))
    }
}
