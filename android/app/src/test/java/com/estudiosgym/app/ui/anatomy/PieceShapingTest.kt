package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceShapingTest {

    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())

    @Test fun onlyMuscleHalvesAreWeldedAndTowardsTheirOwnSide() {
        for (p in model.pieces) {
            val expected = when {
                p.kind != PieceKind.MUSCLE -> 0f
                p.side == Side.LEFT -> 1f
                p.side == Side.RIGHT -> -1f
                else -> 0f
            }
            assertEquals(p.id, expected, PieceShaping.weldSide(p), 0f)
        }
    }

    @Test fun midlineNormalsFaceTheSameWayOnBothHalves() {
        for (name in listOf("rectus_abdominis", "obliques")) for (side in "LR") {
            assertEquals(-1f, PieceShaping.weldNormal(model.byId("${name}_$side")!!), 0f)
        }
        for (name in listOf("traps_mid", "traps_upper", "lats", "erectors", "rhomboids")) for (side in "LR") {
            assertEquals(1f, PieceShaping.weldNormal(model.byId("${name}_$side")!!), 0f)
        }
        assertEquals(0f, PieceShaping.weldNormal(model.byId("adductors_L")!!), 0f)
        assertEquals(0f, PieceShaping.weldNormal(model.byId("femur_L")!!), 0f)
    }

    @Test fun deeperPiecesSinkMoreAndTheBaseBodyIsLast() {
        val base = model.pieces.filter { it.kind == PieceKind.BASE }.map { PieceShaping.sinkMm(it) }
        assertEquals(3, base.size)
        for (p in model.pieces) if (p.kind != PieceKind.BASE) assertTrue(p.id, PieceShaping.sinkMm(p) < base.min())
        for (p in model.pieces) if (p.kind == PieceKind.MUSCLE) assertEquals(p.id, 3f * p.layer, PieceShaping.sinkMm(p), 0f)
        for (id in listOf("skull_C", "mandible_C", "hand_bones_L", "foot_bones_R")) {
            assertEquals(id, 0f, PieceShaping.sinkMm(model.byId(id)!!), 0f)
        }
        assertEquals(8f, PieceShaping.sinkMm(model.byId("t7_C")!!), 0f)
    }
}
