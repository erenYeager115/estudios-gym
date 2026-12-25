package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.text.Normalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        bone: String = "Escápula",
        part: String = "Apófisis coracoides",
        head: String? = null,
    ): String {
        val headField = if (head == null) "" else ""","headEs":"$head""""
        return """{"$muscle":[{"kind":"$kind","pieceId":"scapula_R","center":$center,"radius":$radius,"boneEs":"$bone","partEs":"$part"$headField}]}"""
    }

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
            assertTrue("$muscle ${zone.boneEs}: radio ${zone.radius}", zone.radius > 0f && zone.radius <= 60f)
            assertTrue("$muscle: hueso vacío", zone.boneEs.isNotBlank())
            assertTrue("$muscle: parte vacía", zone.partEs.isNotBlank())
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
            assertEquals("$muscle", list.size, list.map { listOf(it.kind, it.pieceId, it.boneEs, it.partEs, it.headEs) }.toSet().size)
        }
    }

    // --- el reparto en hueso, parte y porción no pierde nada de los textos de la 2.7 ---

    /** Las 73 zonas tal como estaban, con su texto en una sola línea (`labelEs`). */
    private val before = Json.parseToJsonElement(
        javaClass.getResource("/zones_labels_27.json")!!.readText(),
    ).jsonObject

    /** Palabras sin tildes ni mayúsculas. */
    private fun words(text: String): Set<String> = Regex("[\\p{L}\\p{N}]+")
        .findAll(Normalizer.normalize(text, Normalizer.Form.NFKD).replace(Regex("\\p{M}"), "").lowercase())
        .map { it.value }.toSet()

    @Test fun theSameSeventyThreeZonesInTheSameOrderAndPlace() {
        assertEquals(73, zones.values.sumOf { it.size })
        assertEquals(before.keys.toList(), zones.keys.map { it.name })
        for ((muscle, list) in zones) {
            val old = before.getValue(muscle.name).jsonArray.map { it.jsonObject }
            assertEquals("$muscle", old.size, list.size)
            for ((was, zone) in old.zip(list)) {
                assertEquals("$muscle", was.getValue("kind").jsonPrimitive.content, zone.kind.name)
                assertEquals("$muscle", was.getValue("pieceId").jsonPrimitive.content, zone.pieceId)
                val c = was.getValue("center").jsonArray.map { it.jsonPrimitive.float }
                assertEquals("$muscle", Vec3(c[0], c[1], c[2]), zone.center)
                assertEquals("$muscle", was.getValue("radius").jsonPrimitive.float, zone.radius, 0f)
            }
        }
    }

    @Test fun everyWordOfEveryOldTextIsStillThere() {
        val allowedNew = words("Vértebras Ilion de las")
        for ((muscle, list) in zones) {
            val old = before.getValue(muscle.name).jsonArray.map { it.jsonObject.getValue("labelEs").jsonPrimitive.content }
            for ((label, zone) in old.zip(list)) {
                val now = words("${zone.boneEs} ${zone.partEs} ${zone.headEs.orEmpty()}")
                assertEquals("$muscle «$label»: se pierde", emptySet<String>(), words(label) - now)
                assertEquals("$muscle «$label»: se añade", emptySet<String>(), now - words(label) - allowedNew)
            }
        }
    }

    @Test fun partsStartWithACapitalOrANumber() {
        for ((muscle, list) in zones) for (zone in list) {
            for (text in listOfNotNull(zone.boneEs, zone.partEs, zone.headEs)) {
                assertTrue("$muscle: «$text»", text == text.trim() && !text.first().isLowerCase())
            }
        }
    }

    // --- agrupar por porción ---

    private fun rows(muscle: Muscle, kind: ZoneKind) =
        zoneGroups(zones.getValue(muscle), kind).map { group -> group.headEs to group.zones.map { it.index to it.value.boneEs } }

    @Test fun quadricepsIsGroupedByHead() {
        assertEquals(
            listOf("Recto femoral" to listOf(0 to "Ilion"), "Vastos" to listOf(1 to "Fémur")),
            rows(Muscle.QUADRICEPS, ZoneKind.ORIGIN),
        )
        assertEquals(listOf(null to listOf(2 to "Rótula", 3 to "Tibia")), rows(Muscle.QUADRICEPS, ZoneKind.INSERTION))
    }

    @Test fun tricepsIsGroupedByHead() {
        assertEquals(
            listOf("Cabeza larga" to listOf(0 to "Escápula"), "Cabezas lateral y medial" to listOf(1 to "Húmero")),
            rows(Muscle.TRICEPS_BRACHII, ZoneKind.ORIGIN),
        )
        assertEquals(listOf(null to listOf(2 to "Cúbito")), rows(Muscle.TRICEPS_BRACHII, ZoneKind.INSERTION))
    }

    @Test fun zonesWithoutHeadGoFirstThenHeadsInOrderOfAppearance() {
        fun zone(head: String?, kind: ZoneKind = ZoneKind.ORIGIN) = MuscleZone(kind, "femur_R", Vec3(0f, 0f, 0f), 5f, "H", "P", head)
        val list = listOf(zone("B"), zone(null), zone("A"), zone("B"), zone(null, ZoneKind.INSERTION), zone(null))
        val groups = zoneGroups(list, ZoneKind.ORIGIN)
        assertEquals(listOf(null, "B", "A"), groups.map { it.headEs })
        assertEquals(listOf(listOf(1, 5), listOf(0, 3), listOf(2)), groups.map { group -> group.zones.map { it.index } })
        assertEquals(emptyList<ZoneGroup>(), zoneGroups(emptyList(), ZoneKind.ORIGIN))
    }

    // --- lectura ---

    @Test fun parsesAWellFormedZone() {
        val parsed = parseZones(zoneJson())
        val zone = parsed.getValue(Muscle.BICEPS_BRACHII).single()
        assertEquals(ZoneKind.ORIGIN, zone.kind)
        assertEquals("scapula_R", zone.pieceId)
        assertEquals(Vec3(-139f, -97f, 1324f), zone.center)
        assertEquals(12.5f, zone.radius, 0f)
        assertEquals("Escápula", zone.boneEs)
        assertEquals("Apófisis coracoides", zone.partEs)
        assertNull(zone.headEs)
    }

    @Test fun headIsReadWhenPresent() {
        assertEquals("Cabeza larga", parseZones(zoneJson(head = "Cabeza larga")).getValue(Muscle.BICEPS_BRACHII).single().headEs)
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
        assertRejected(zoneJson(bone = " "))
        assertRejected(zoneJson(bone = ""))
        assertRejected(zoneJson(part = " "))
        assertRejected(zoneJson(part = ""))
        assertRejected(zoneJson(head = " "))
        assertRejected(zoneJson(head = ""))
        assertRejected(zoneJson().replace("scapula_R", ""))
    }

    // --- Lado izquierdo y piezas que pinta cada zona ---

    @Test fun mirroredZoneFlipsXAndSide() {
        val zone = MuscleZone(ZoneKind.ORIGIN, "scapula_R", Vec3(-138.4f, -99.1f, 1323.8f), 27.2f, "Escápula", "Borde")
        val left = zone.mirrored()
        assertEquals("scapula_L", left.pieceId)
        assertEquals(Vec3(138.4f, -99.1f, 1323.8f), left.center)
        assertEquals(zone.radius, left.radius, 0f)
        assertEquals(zone.kind, left.kind)
        assertEquals(zone.boneEs, left.boneEs)
        assertEquals(zone.partEs, left.partEs)
        assertEquals(zone.headEs, left.headEs)
    }

    @Test fun mirroredZoneKeepsCentralPieces() {
        val zone = MuscleZone(ZoneKind.ORIGIN, "t9_C", Vec3(-1.5f, -8.5f, 1124.1f), 60f, "Vértebras", "Apófisis")
        val left = zone.mirrored()
        assertEquals("t9_C", left.pieceId)
        assertEquals(1.5f, left.center.x, 0f)
    }

    @Test fun mirroringTwiceGivesTheOriginal() {
        for ((_, list) in zones) for (zone in list) assertEquals(zone, zone.mirrored().mirrored())
    }

    @Test fun zoneMasksMarkOnlyThePieceOfEachZone() {
        val list = listOf(
            MuscleZone(ZoneKind.ORIGIN, "scapula_R", Vec3(0f, 0f, 0f), 10f, "a", "p"),
            MuscleZone(ZoneKind.INSERTION, "humerus_R", Vec3(0f, 0f, 0f), 10f, "b", "p"),
            MuscleZone(ZoneKind.INSERTION, "humerus_R", Vec3(1f, 0f, 0f), 10f, "c", "p"),
        )
        val masks = zoneMasks(model.pieces, list)
        assertEquals(model.pieces.size, masks.size)
        assertEquals(0b001, masks[model.byId("scapula_R")!!.index])
        assertEquals(0b110, masks[model.byId("humerus_R")!!.index])
        assertEquals(0, masks[model.byId("humerus_L")!!.index])
        assertEquals(2, masks.count { it != 0 })
    }

    @Test fun zoneMasksIgnoreZonesBeyondTheLimitAndUnknownPieces() {
        val list = List(MAX_PAINTED_ZONES + 2) { MuscleZone(ZoneKind.ORIGIN, "femur_R", Vec3(0f, 0f, 0f), 5f, "z$it", "p") } +
            MuscleZone(ZoneKind.ORIGIN, "no_existe", Vec3(0f, 0f, 0f), 5f, "x", "p")
        val mask = zoneMasks(model.pieces, list)[model.byId("femur_R")!!.index]
        assertEquals((1 shl MAX_PAINTED_ZONES) - 1, mask)
    }

    @Test fun everyRealMuscleFitsInThePaintedZoneLimit() {
        for ((muscle, list) in zones) assertTrue("$muscle: ${list.size} zonas", list.size <= MAX_PAINTED_ZONES)
    }
}
