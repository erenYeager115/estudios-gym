package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Lo esperado va escrito a mano, pieza a pieza: así la prueba no repite las reglas del código. */
class PieceShapingTest {

    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())

    private fun piece(id: String) = model.byId(id).also { assertNotNull("$id no está en el modelo", it) }!!

    /** Los únicos músculos cuyas mitades llegan a tocarse en el centro del cuerpo. */
    private val welded = listOf(
        "rectus_abdominis", "lats", "traps_upper", "traps_mid", "rhomboids", "erectors",
        "splenius_capitis", "splenius_cervicis", "semispinalis_capitis", "semispinalis_cervicis", "semispinalis_thoracis",
        "serratus_posterior_superior", "serratus_posterior_inferior",
    )

    @Test fun onlyTheMusclesThatMeetAtTheCentreAreWelded() {
        val expected = welded.flatMap { listOf(it + "_L" to 1f, it + "_R" to -1f) }.toMap()
        val actual = model.pieces.associate { it.id to PieceShaping.weldSide(it) }.filterValues { it != 0f }
        assertEquals(expected, actual)
    }

    /** El surco entre los glúteos y el esternón entre los pectorales son huecos de verdad. */
    @Test fun glutesChestAndObliquesKeepTheirGap() {
        for (name in listOf("glute_max", "chest_mid", "chest_upper", "obliques", "adductors")) {
            assertEquals(name, 0f, PieceShaping.weldSide(piece(name + "_L")), 0f)
            assertEquals(name, 0f, PieceShaping.weldSide(piece(name + "_R")), 0f)
        }
    }

    @Test fun midlineNormalsFaceTheSameWayOnBothHalves() {
        for (name in listOf("rectus_abdominis", "obliques", "chest_mid")) for (side in "LR") {
            assertEquals(name, -1f, PieceShaping.weldNormal(piece("${name}_$side")), 0f)
        }
        for (name in listOf("traps_mid", "traps_upper", "lats", "erectors", "rhomboids")) for (side in "LR") {
            assertEquals(name, 1f, PieceShaping.weldNormal(piece("${name}_$side")), 0f)
        }
        for (id in listOf("glute_max_L", "adductors_L", "femur_L", "sternum_C", "body_base_0_C")) {
            assertEquals(id, 0f, PieceShaping.weldNormal(piece(id)), 0f)
        }
    }

    @Test fun sinkOfEachKindOfPiece() {
        val expected = mapOf(
            "rectus_abdominis_L" to 0f, "lats_R" to 0f, "erectors_L" to 3f, "serratus_L" to 3f, "psoas_major_R" to 6f,
            "skull_C" to 0f, "mandible_C" to 0f, "hand_bones_L" to 0f, "foot_bones_R" to 0f,
            "sternum_C" to 2f, "hip_bone_L" to 2f, "clavicle_R" to 2f, "scapula_L" to 2f, "patella_R" to 2f,
            "humerus_L" to 6f, "ulna_R" to 6f, "femur_L" to 6f, "tibia_R" to 6f,
            "t7_C" to 8f, "sacrum_C" to 8f, "rib_5_L" to 8f,
            "body_base_0_C" to 10f, "body_base_1_C" to 10f, "body_base_2_C" to 10f,
        )
        for ((id, mm) in expected) assertEquals(id, mm, PieceShaping.sinkMm(piece(id)), 0f)
    }

    /** En las fichas con origen e inserción teñidos, ni esos huesos ni el músculo elegido se hunden: el hueso taparía su borde. */
    @Test fun withPaintedZonesTheSelectedMuscleAndItsBonesDoNotSink() {
        fun drawn(id: String, style: PieceStyle, zonesPainted: Boolean, hasZone: Boolean) =
            PieceShaping.drawnSinkMm(PieceShaping.sinkMm(piece(id)), style, zonesPainted, hasZone)

        assertEquals(0f, drawn("erectors_L", PieceStyle.SELECTED, zonesPainted = true, hasZone = false), 0f)
        assertEquals(0f, drawn("humerus_L", PieceStyle.DIMMED, zonesPainted = true, hasZone = true), 0f)
        // Lo demás sigue como siempre.
        assertEquals(6f, drawn("humerus_L", PieceStyle.DIMMED, zonesPainted = true, hasZone = false), 0f)
        assertEquals(3f, drawn("erectors_L", PieceStyle.DIMMED, zonesPainted = true, hasZone = false), 0f)
        assertEquals(3f, drawn("erectors_L", PieceStyle.SELECTED, zonesPainted = false, hasZone = false), 0f)
        assertEquals(6f, drawn("humerus_L", PieceStyle.NORMAL, zonesPainted = false, hasZone = true), 0f)
    }
}
