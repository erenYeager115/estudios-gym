package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ZonesTest {

    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
    private val zones = parseZones(File("src/main/assets/anatomy_zones.json").readText())

    private fun zoneJson(
        muscle: String = "BICEPS_BRACHII",
        kind: String = "ORIGIN",
        radius: String = "12.5",
        center: String = "[-139.0, -97.0, 1324.0]",
        label: String = "Escápula: apófisis coracoides",
    ) = """{"$muscle":[{"kind":"$kind","pieceId":"scapula_R","center":$center,"radius":$radius,"labelEs":"$label"}]}"""

    private fun assertRejected(json: String) {
        try {
            parseZones(json)
            fail("debía rechazar: $json")
        } catch (_: AnatomyFormatException) {
        }
    }

    // --- contenido real ---

    @Test fun everyMuscleHasAnOriginAndAnInsertion() {
        for (muscle in Muscle.entries) {
            val list = zones[muscle].orEmpty()
            assertTrue("$muscle sin origen", list.any { it.kind == ZoneKind.ORIGIN })
            assertTrue("$muscle sin inserción", list.any { it.kind == ZoneKind.INSERTION })
        }
        assertEquals(Muscle.entries.toSet(), zones.keys)
    }

    @Test fun everyZoneIsOnABoneOfTheRightSideOrCentre() {
        for ((muscle, list) in zones) for (zone in list) {
            val piece = model.byId(zone.pieceId)
            assertTrue("$muscle: ${zone.pieceId} no existe en el modelo", piece != null)
            val generatedAllowed = muscle == Muscle.LATS || muscle == Muscle.RECTUS_ABDOMINIS
            assertTrue(
                "$muscle: ${zone.pieceId} no es un hueso",
                piece!!.kind == PieceKind.BONE || (generatedAllowed && piece.generated),
            )
            assertTrue("$muscle: ${zone.pieceId} no es del lado derecho ni del centro", piece.side != Side.LEFT)
            assertTrue("$muscle: ${zone.pieceId} debe acabar en _R o _C", zone.pieceId.endsWith("_R") || zone.pieceId.endsWith("_C"))
        }
    }

    @Test fun radiusAndCentreAreSane() {
        for ((muscle, list) in zones) for (zone in list) {
            assertTrue("$muscle ${zone.labelEs}: radio ${zone.radius}", zone.radius > 0f && zone.radius <= 60f)
            assertTrue("$muscle: etiqueta vacía", zone.labelEs.isNotBlank())
            val piece = model.byId(zone.pieceId)!!
            val r = zone.radius
            val c = zone.center
            assertTrue("$muscle ${zone.pieceId}: x", c.x in piece.min.x - r..piece.max.x + r)
            assertTrue("$muscle ${zone.pieceId}: y", c.y in piece.min.y - r..piece.max.y + r)
            assertTrue("$muscle ${zone.pieceId}: z", c.z in piece.min.z - r..piece.max.z + r)
        }
    }

    @Test fun noZoneIsRepeatedWithinAMuscle() {
        for ((muscle, list) in zones) {
            assertEquals("$muscle", list.size, list.map { Triple(it.kind, it.pieceId, it.labelEs) }.toSet().size)
        }
    }

    // --- lectura ---

    @Test fun parsesAWellFormedZone() {
        val parsed = parseZones(zoneJson())
        val zone = parsed.getValue(Muscle.BICEPS_BRACHII).single()
        assertEquals(ZoneKind.ORIGIN, zone.kind)
        assertEquals("scapula_R", zone.pieceId)
        assertEquals(Vec3(-139f, -97f, 1324f), zone.center)
        assertEquals(12.5f, zone.radius, 0f)
        assertEquals("Escápula: apófisis coracoides", zone.labelEs)
    }

    @Test fun insertionKindIsRead() {
        assertEquals(ZoneKind.INSERTION, parseZones(zoneJson(kind = "INSERTION")).getValue(Muscle.BICEPS_BRACHII).single().kind)
    }

    @Test fun rejectsBrokenJson() {
        assertRejected("no es json")
        assertRejected("")
        assertRejected("[]")
        assertRejected("""{"BICEPS_BRACHII":[{"kind":"ORIGIN"}]}""")
    }

    @Test fun rejectsUnknownMuscle() = assertRejected(zoneJson(muscle = "CUELLO"))

    @Test fun rejectsUnknownKind() {
        assertRejected(zoneJson(kind = "MIDDLE"))
        assertRejected(zoneJson(kind = "origin"))
    }

    @Test fun rejectsNonPositiveRadius() {
        assertRejected(zoneJson(radius = "0"))
        assertRejected(zoneJson(radius = "-3.5"))
    }

    @Test fun rejectsBadCentreOrEmptyTexts() {
        assertRejected(zoneJson(center = "[1.0, 2.0]"))
        assertRejected(zoneJson(center = "[1.0, 2.0, 3.0, 4.0]"))
        assertRejected(zoneJson(label = " "))
        assertRejected(zoneJson().replace("scapula_R", ""))
    }

    // --- Lado izquierdo y piezas que pinta cada zona ---

    @Test fun mirroredZoneFlipsXAndSide() {
        val zone = MuscleZone(ZoneKind.ORIGIN, "scapula_R", Vec3(-138.4f, -99.1f, 1323.8f), 27.2f, "Escápula")
        val left = zone.mirrored()
        assertEquals("scapula_L", left.pieceId)
        assertEquals(Vec3(138.4f, -99.1f, 1323.8f), left.center)
        assertEquals(zone.radius, left.radius, 0f)
        assertEquals(zone.kind, left.kind)
        assertEquals(zone.labelEs, left.labelEs)
    }

    @Test fun mirroredZoneKeepsCentralPieces() {
        val zone = MuscleZone(ZoneKind.ORIGIN, "t9_C", Vec3(-1.5f, -8.5f, 1124.1f), 60f, "Apófisis")
        val left = zone.mirrored()
        assertEquals("t9_C", left.pieceId)
        assertEquals(1.5f, left.center.x, 0f)
    }

    @Test fun mirroringTwiceGivesTheOriginal() {
        for ((_, list) in zones) for (zone in list) assertEquals(zone, zone.mirrored().mirrored())
    }

    @Test fun zoneMasksMarkOnlyThePieceOfEachZone() {
        val list = listOf(
            MuscleZone(ZoneKind.ORIGIN, "scapula_R", Vec3(0f, 0f, 0f), 10f, "a"),
            MuscleZone(ZoneKind.INSERTION, "humerus_R", Vec3(0f, 0f, 0f), 10f, "b"),
            MuscleZone(ZoneKind.INSERTION, "humerus_R", Vec3(1f, 0f, 0f), 10f, "c"),
        )
        val masks = zoneMasks(model.pieces, list)
        assertEquals(model.pieces.size, masks.size)
        assertEquals(0b001, masks[model.byId("scapula_R")!!.index])
        assertEquals(0b110, masks[model.byId("humerus_R")!!.index])
        assertEquals(0, masks[model.byId("humerus_L")!!.index])
        assertEquals(2, masks.count { it != 0 })
    }

    @Test fun zoneMasksIgnoreZonesBeyondTheLimitAndUnknownPieces() {
        val list = List(MAX_PAINTED_ZONES + 2) { MuscleZone(ZoneKind.ORIGIN, "femur_R", Vec3(0f, 0f, 0f), 5f, "z$it") } +
            MuscleZone(ZoneKind.ORIGIN, "no_existe", Vec3(0f, 0f, 0f), 5f, "x")
        val mask = zoneMasks(model.pieces, list)[model.byId("femur_R")!!.index]
        assertEquals((1 shl MAX_PAINTED_ZONES) - 1, mask)
    }

    @Test fun everyRealMuscleFitsInThePaintedZoneLimit() {
        for ((muscle, list) in zones) assertTrue("$muscle: ${list.size} zonas", list.size <= MAX_PAINTED_ZONES)
    }
}
