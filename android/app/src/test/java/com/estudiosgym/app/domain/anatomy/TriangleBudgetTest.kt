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

    /** Con los doce tipos de material a la vez (ningún clip lleva tanto) sigue cabiendo. */
    @Test fun eachLayerWithAllTheEquipmentStaysWithinTheBudget() {
        val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
        val gear = EquipmentScene(EquipmentKind.entries.map { EquipmentDto(it.name.lowercase(), it.name, attachTo = if (it == EquipmentKind.CABLE) "hand_R" else null) })
        for (layer in 0..2) {
            val triangles = model.pieces.filter { isVisible(it, layer) }.sumOf { it.indexCount / 3 } + gear.triangleCount
            println("capa $layer con material: $triangles triángulos")
            assertTrue("capa $layer: $triangles triángulos", triangles <= 350_000)
        }
    }
}
