package com.estudiosgym.app.domain.anatomy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TriangleBudgetTest {

    /** Lo que se dibuja con cada capa a la vista (músculos, huesos y su cuerpo base) cabe en un móvil de gama media. */
    @Test fun eachVisibleLayerStaysWithinTheBudget() {
        val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
        for (layer in 0..2) {
            val triangles = model.pieces.filter { isVisible(it, layer) }.sumOf { it.indexCount / 3 }
            println("capa $layer: $triangles triángulos")
            assertTrue("capa $layer: $triangles triángulos", triangles in 1..350_000)
        }
    }
}
