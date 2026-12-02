package com.estudiosgym.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    @Test
    fun stripsTagsAndEntities() {
        assertEquals("Fuerza & potencia <5", stripTags("<p>Fuerza &amp; <b>potencia</b> &lt;5</p>"))
        assertEquals("a b", stripTags("a<br/>\n\n  b"))
        assertEquals("\"x\" y 'z'", stripTags("&quot;x&quot; y &#39;z&#39;"))
    }

    @Test
    fun keepsLessThanSignsThatAreNotTags() {
        assertEquals("times (p < 0.05). Conclusion BCAAs help (p<0.01 and n>10).",
            stripTags("times (p < 0.05). <h4>Conclusion</h4> BCAAs help (p<0.01 and n>10)."))
    }

    @Test
    fun normalizesForSearch() {
        assertEquals("cafeina y musculo", normalize("Cafeína y MÚSCULO"))
    }
}
