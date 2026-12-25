package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RayCastTest {

    private val model = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
    private val zones = parseZones(File("src/main/assets/anatomy_zones.json").readText())

    /** Un modelo con una sola pieza: un cubo de 20 mm de lado centrado en el origen. */
    private fun cube(): AnatomyModel {
        val mesh = MeshBuilder().apply { box(doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(20.0, 20.0, 20.0)) }.build()
        val count = mesh.positions.size / 3
        val vertices = ByteBuffer.allocateDirect(count * STRIDE).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) for (k in 0..2) {
            val q = ((mesh.positions[3 * i + k] + 10f) / 20f * 65535f).toInt() - 32768
            vertices.putShort(i * STRIDE + 2 * k, q.toShort())
            vertices.put(i * STRIDE + 6 + k, (mesh.normals[3 * i + k] * 127f).toInt().toByte())
        }
        val indices = ByteBuffer.allocateDirect(mesh.indices.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        mesh.indices.forEachIndexed { i, v -> indices.putShort(2 * i, v) }
        val piece = Piece(
            0, "cubo_C", "Cubo", PieceKind.BONE, null, Side.CENTER, 0, false, Vec3(-10f, -10f, -10f), Vec3(10f, 10f, 10f),
            count, mesh.indices.size, 0, 0,
        )
        return AnatomyModel(
            listOf(piece), piece.min, piece.max, vertices, indices, STRIDE,
            Skeleton(listOf(Joint2("root", null, Vec3(0f, 0f, 0f), emptyMap(), emptyMap()))),
        )
    }

    private fun ray(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float) = Ray(Vec3(x, y, z), Vec3(dx, dy, dz))

    @Test fun aRayHitsTheNearFaceOfTheCube() {
        val cube = cube()
        assertEquals(90f, hit(cube, cube.pieces[0], ray(1f, -100f, 2f, 0f, 1f, 0f))!!, 0.01f)
    }

    @Test fun aRayFromInsideHitsTheWayOut() {
        val cube = cube()
        assertEquals(10f, hit(cube, cube.pieces[0], ray(1f, 0f, 2f, 0f, 1f, 0f))!!, 0.01f)
    }

    @Test fun aRayThatPassesByOrPointsAwayMisses() {
        val cube = cube()
        assertNull(hit(cube, cube.pieces[0], ray(30f, -100f, 2f, 0f, 1f, 0f)))
        assertNull(hit(cube, cube.pieces[0], ray(1f, -100f, 2f, 0f, -1f, 0f))) // el cubo queda por detrás
    }

    @Test fun zoneAtTakesTheNearestZoneInProportionToItsRadius() {
        val cube = cube()
        fun zone(x: Float, radius: Float, piece: String = "cubo_C") =
            MuscleZone(ZoneKind.ORIGIN, piece, Vec3(x, -10f, 0f), radius, "Hueso", "Parte")
        val aim = ray(0f, -100f, 0f, 0f, 1f, 0f) // toca en (0, -10, 0)
        // A 8 mm de una de radio 10 (0,8) y a 10 mm de una de radio 20 (0,5): gana la segunda.
        assertEquals(1, zoneAt(cube, listOf(zone(8f, 10f), zone(-10f, 20f)), cube.pieces[0], aim))
        // Hasta `radius + 5` mm vale; más allá no.
        assertEquals(0, zoneAt(cube, listOf(zone(14.9f, 10f)), cube.pieces[0], aim))
        assertNull(zoneAt(cube, listOf(zone(15.1f, 10f)), cube.pieces[0], aim))
        // Las zonas de otra pieza no cuentan.
        assertNull(zoneAt(cube, listOf(zone(0f, 10f, "otro_C")), cube.pieces[0], aim))
        // El rayo no toca la pieza.
        assertNull(zoneAt(cube, listOf(zone(0f, 10f)), cube.pieces[0], ray(50f, -100f, 0f, 0f, 1f, 0f)))
    }

    /** Los 16 giros de `zoneSight`, como dirección desde el cuerpo hacia la cámara. */
    private fun toEyes(): List<Vec3> = (0 until 16).map {
        val yaw = (it * Math.PI / 8).toFloat()
        Vec3(sin(yaw) * cos(ZONE_SIGHT_PITCH), -cos(yaw) * cos(ZONE_SIGHT_PITCH), sin(ZONE_SIGHT_PITCH))
    }

    /** Toda zona se puede tocar: el vértice suyo más centrado que se vea desde algún giro lleva a su índice. */
    @Test fun aRayToAVisibleVertexOfEveryZoneFindsThatZone() {
        val wrong = ArrayList<String>()
        for ((muscle, list) in zones) for ((index, zone) in list.withIndex()) {
            val piece = model.byId(zone.pieceId)!!
            val positions = model.positions(piece)
            val inside = (0 until piece.vertexCount)
                .map { Vec3(positions[3 * it], positions[3 * it + 1], positions[3 * it + 2]) }
                .map { it to distance(it, zone.center) }
                .filter { it.second < zone.radius }
                .sortedBy { it.second }
            var aim: Ray? = null
            for ((p, _) in inside) {
                aim = toEyes().map { e -> Ray(Vec3(p.x + 1000f * e.x, p.y + 1000f * e.y, p.z + 1000f * e.z), Vec3(-e.x, -e.y, -e.z)) }
                    .firstOrNull { hit(model, piece, it)?.let { t -> t > 999f } == true }
                if (aim != null) break
            }
            assertNotNull("$muscle $index: ningún vértice de la zona se ve", aim)
            val found = zoneAt(model, list, piece, aim!!)
            if (found != index) wrong += "$muscle $index -> $found"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private fun distance(a: Vec3, b: Vec3): Float {
        val x = a.x - b.x; val y = a.y - b.y; val z = a.z - b.z
        return kotlin.math.sqrt(x * x + y * y + z * z)
    }

    /** Lo que se ve en la ficha: el músculo y los huesos del lado derecho y del centro. */
    private fun sheet(muscle: Muscle, withMuscle: Boolean = true) = Array(model.pieces.size) {
        val piece = model.pieces[it]
        when {
            piece.side == Side.LEFT || piece.kind == PieceKind.BASE -> PieceStyle.HIDDEN
            piece.kind == PieceKind.BONE -> PieceStyle.DIMMED
            piece.muscle == muscle && withMuscle -> PieceStyle.SELECTED
            else -> PieceStyle.HIDDEN
        }
    }

    /** Las zonas que ni el mejor giro deja ver al menos un 15 %: con ellas elegidas se oculta el músculo. */
    private val hidingTheMuscle = listOf("SERRATUS 0", "SERRATUS 1", "DELT_SIDE 0")

    @Test fun everyZoneCanBeSeenOrAsksToHideItsMuscle() {
        val started = System.currentTimeMillis()
        val hidden = ArrayList<String>()
        val lines = ArrayList<String>()
        for ((muscle, list) in zones) for ((index, zone) in list.withIndex()) {
            val sight = zoneSight(model, sheet(muscle), zone, 0f, muscle)
            lines += "$muscle $index ${zone.pieceId} yaw=${sight.yaw} visible=${sight.visible}"
            if (sight.visible < MIN_ZONE_SIGHT) {
                hidden += "$muscle $index"
                val bare = zoneSight(model, sheet(muscle, withMuscle = false), zone, 0f, muscle)
                lines += "  sin músculo: yaw=${bare.yaw} visible=${bare.visible}"
                assertTrue("$muscle $index no se ve ni sin músculo: ${bare.visible}", bare.visible >= MIN_ZONE_SIGHT)
            }
        }
        val elapsed = System.currentTimeMillis() - started
        println(lines.joinToString("\n"))
        println("73 consultas en $elapsed ms")
        assertEquals(73, zones.values.sumOf { it.size })
        assertEquals(hidingTheMuscle, hidden)
        assertTrue("tardan $elapsed ms", elapsed < 10_000)
    }

    @Test fun betweenEquallyGoodTurnsZoneSightTakesTheOneNearestToThePreferred() {
        val cube = cube()
        // La cara delantera del cubo: se ve igual de bien (ella y un costado) desde ±π/8, ±π/4 y ±3π/8.
        val zone = MuscleZone(ZoneKind.ORIGIN, "cubo_C", Vec3(0f, -10f, 0f), 20f, "Hueso", "Parte")
        val styles = arrayOf(PieceStyle.DIMMED)
        val eighth = (Math.PI / 8).toFloat()
        for ((prefer, expected) in listOf(2 * eighth to 2 * eighth, -2 * eighth to -2 * eighth, 7 * eighth to 3 * eighth, -5 * eighth to -3 * eighth)) {
            val sight = zoneSight(cube, styles, zone, prefer)
            assertEquals("preferido $prefer", expected, sight.yaw, 0.01f)
            assertEquals(0.5f, sight.visible, 0f)
        }
    }

    /** El serrato tapa su origen en las costillas; sin él se ve. */
    @Test fun aHiddenPieceCoversNothing() {
        val muscle = Muscle.SERRATUS
        val zone = zones.getValue(muscle).first()
        val covered = zoneSight(model, sheet(muscle), zone, 0f, muscle)
        val bare = zoneSight(model, sheet(muscle, withMuscle = false), zone, 0f, muscle)
        assertTrue("tapada: ${covered.visible}", covered.visible < MIN_ZONE_SIGHT)
        assertTrue("sin músculo: ${bare.visible}", bare.visible >= 0.5f)
    }

    private companion object {
        const val STRIDE = 18
    }
}
