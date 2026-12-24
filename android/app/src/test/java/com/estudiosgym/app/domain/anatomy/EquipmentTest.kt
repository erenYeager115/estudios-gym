package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.contact
import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.distance
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EquipmentTest {

    private fun item(kind: String, id: String = "x", at: List<Float> = listOf(0f, 0f, 0f), turn: List<Float> = listOf(0f, 0f, 0f), attachTo: String? = null, vararg params: Pair<String, Float>) =
        EquipmentDto(id, kind, at, turn, attachTo, mapOf(*params))

    private fun one(kind: String, vararg params: Pair<String, Float>) = EquipmentScene(listOf(item(kind, attachTo = if (kind == "CABLE") "hand_R" else null, params = params)))

    private fun assertNear(expected: Vec3, actual: Vec3, tol: Float = 0.01f, what: String = "") =
        assertTrue("$what: $expected ≠ $actual", distance(expected, actual) <= tol)

    private fun EquipmentPart.vertices() = List(mesh.positions.size / 3) { i ->
        Mat4(transform).transformPoint(v(mesh.positions[3 * i], mesh.positions[3 * i + 1], mesh.positions[3 * i + 2]))
    }

    private fun EquipmentScene.box(): Pair<Vec3, Vec3> {
        val all = pieces.flatMap { it.parts }.flatMap { it.vertices() }
        return v(all.minOf { it.x }, all.minOf { it.y }, all.minOf { it.z }) to v(all.maxOf { it.x }, all.maxOf { it.y }, all.maxOf { it.z })
    }

    @Test fun olympicBarHasRealSizeAndGrips() {
        val scene = one("BARBELL")
        val (min, max) = scene.box()
        assertEquals(2200f, max.x - min.x, 0.1f)
        assertEquals(450f, max.z - min.z, 1f)
        assertNear(v(400f, 0f, 0f), scene.point("x.grip_L"))
        assertNear(v(-400f, 0f, 0f), scene.point("x.grip_R"))
        val wide = one("BARBELL", "gripMm" to 550f)
        assertNear(v(550f, 0f, 0f), wide.point("x.grip_L"))
        assertNear(v(-550f, 0f, 0f), wide.point("x.grip_R"))
    }

    @Test fun pointsFollowThePlacement() {
        // Girada 90° alrededor de z, la mano izquierda (+x) queda hacia +y.
        val scene = EquipmentScene(listOf(item("BARBELL", "bar", listOf(10f, 20f, 1000f), listOf(0f, 0f, 90f))))
        assertNear(v(10f, 420f, 1000f), scene.point("bar.grip_L"))
        // El orden es x, después y, después z, alrededor de ejes fijos: +y → (x 90) +z → (z 90) +z.
        val turned = EquipmentScene(listOf(item("FLAT_BENCH", "b", turn = listOf(90f, 0f, 90f))))
        assertNear(v(440f, 0f, 450f), turned.point("b.head"))
    }

    @Test fun everyKindIsAValidOutwardMeshOnTheFloor() {
        for (kind in EquipmentKind.entries) {
            val scene = one(kind.name)
            for ((k, part) in scene.pieces.single().parts.withIndex()) {
                val m = part.mesh
                val what = "$kind[$k]"
                assertEquals(what, m.positions.size, m.normals.size)
                assertTrue(what, m.positions.all { it.isFinite() } && m.indices.isNotEmpty() && m.indices.size % 3 == 0)
                val used = m.indices.map { it.toInt() and 0xFFFF }
                assertTrue(what, used.all { it < m.positions.size / 3 })
                fun p(i: Int) = v(m.positions[3 * i], m.positions[3 * i + 1], m.positions[3 * i + 2])
                fun n(i: Int) = v(m.normals[3 * i], m.normals[3 * i + 1], m.normals[3 * i + 2])
                for (t in used.indices step 3) {
                    val (a, b, c) = listOf(p(used[t]), p(used[t + 1]), p(used[t + 2]))
                    val g = cross(
                        doubleArrayOf((b.x - a.x).toDouble(), (b.y - a.y).toDouble(), (b.z - a.z).toDouble()),
                        doubleArrayOf((c.x - a.x).toDouble(), (c.y - a.y).toDouble(), (c.z - a.z).toDouble()),
                    )
                    assertTrue("$what: triángulo ${t / 3} degenerado", normalize(g) > 1e-3)
                    for (i in 0..2) {
                        val normal = n(used[t + i]).toArray()
                        assertEquals(what, 1.0, dot(normal, normal), 1e-3)
                        assertTrue("$what: triángulo ${t / 3} mira hacia dentro", dot(g, normal) > 0.5)
                    }
                }
            }
            if (kind !in listOf(EquipmentKind.BARBELL, EquipmentKind.EZ_BAR, EquipmentKind.DUMBBELL, EquipmentKind.KETTLEBELL, EquipmentKind.CABLE)) {
                assertEquals("$kind no se apoya en el suelo", 0f, scene.box().first.z, 0.01f)
            }
        }
    }

    /** Un punto de superficie está en la malla y uno de barra, dentro de su tubo: si no, la mano flotaría. */
    @Test fun namedPointsLieOnTheMesh() {
        val checks = mapOf(
            "FLAT_BENCH" to listOf("top", "head", "foot"), "INCLINE_BENCH" to listOf("seat", "back_low", "back_mid", "back_high"),
            "MACHINE" to listOf("seat", "back_mid", "lever"), "BARBELL" to listOf("grip_L", "center"), "EZ_BAR" to listOf("grip_L", "grip_R"),
            "PULLUP_BAR" to listOf("grip_R"), "DIP_BARS" to listOf("grip_L"), "KETTLEBELL" to listOf("grip", "bottom", "cup_L"),
            "DUMBBELL" to listOf("grip", "end_L", "cup_L", "cup_R"), "FLOOR" to listOf("center"),
        )
        for ((kind, names) in checks) {
            val scene = if (kind == "MACHINE") one(kind, "pad" to 0f, "leverDeg" to 50f) else one(kind)
            for (name in names + if (kind == "MACHINE") listOf("lever_L") else emptyList()) {
                val d = distanceToMesh(scene, scene.point("x.$name"))
                assertTrue("$kind.$name está a $d mm de la malla", d <= 18.5)
            }
        }
    }

    /** Distancia a los triángulos, muestreándolos con puntos cada ~10 mm. */
    private fun distanceToMesh(scene: EquipmentScene, p: Vec3): Double {
        var best = Double.MAX_VALUE
        for (part in scene.pieces.single().parts) {
            val vs = part.vertices()
            val idx = part.mesh.indices.map { it.toInt() and 0xFFFF }
            for (t in idx.indices step 3) {
                val a = vs[idx[t]]; val b = vs[idx[t + 1]]; val c = vs[idx[t + 2]]
                val n = (maxOf(distance(a, b), distance(a, c)) / 10).toInt().coerceIn(1, 150)
                for (i in 0..n) for (j in 0..n - i) {
                    val u = i / n.toFloat(); val w = j / n.toFloat()
                    val q = v(a.x + (b.x - a.x) * u + (c.x - a.x) * w, a.y + (b.y - a.y) * u + (c.y - a.y) * w, a.z + (b.z - a.z) * u + (c.z - a.z) * w)
                    best = minOf(best, distance(p, q).toDouble())
                }
            }
        }
        return best
    }

    @Test fun attachedPieceFollowsTheHand() {
        for (skeleton in MeasuredSkeleton.all) for ((id, limb) in listOf("hand_R" to Limb.HAND_R, "hand_L" to Limb.HAND_L)) {
            val scene = EquipmentScene(listOf(item("DUMBBELL", "d", attachTo = id), item("KETTLEBELL", "k", attachTo = id)))
            val side = id.last()
            scene.follow(skeleton, BodyPose())
            assertNear(contact(skeleton, BodyPose(), limb, handleMm = 30.0), scene.point("d.grip"), 0.05f)
            // Con el brazo colgando, los ejes de la mano son los del mundo: el mango a lo largo de x y la bola hacia abajo.
            val handle = scene.point("d.end_L")
            assertTrue("$handle", handle.x - scene.point("d.grip").x > 135f)
            assertTrue(scene.point("k.grip").z - scene.point("k.bottom").z > 230f)

            val pose = BodyPose(v(0f, 50f, -100f), eulerDegrees(20f, 0f, 30f), listOf(JointAngle("shoulder_$side", "flex", 80f), JointAngle("elbow_$side", "flex", 60f), JointAngle("wrist_$side", "abd", 10f)))
            scene.follow(skeleton, pose)
            assertNear(contact(skeleton, pose, limb, handleMm = 30.0), scene.point("d.grip"), 0.05f)
            assertEquals(145f, distance(scene.point("d.grip"), scene.point("d.end_L")), 0.01f)
        }
    }

    @Test fun pieceOnTheTrunkKeepsItsPlace() {
        val s = MeasuredSkeleton.body
        val c = s.joints[s.indexOf("thoracic")].center
        val scene = EquipmentScene(listOf(item("BARBELL", "bar", listOf(0f, 120f, 280f), attachTo = "thoracic")))
        scene.follow(s, BodyPose())
        assertNear(v(c.x, c.y + 120, c.z + 280), scene.point("bar.center"))
        val pose = BodyPose(v(0f, 0f, 10f), angles = listOf(JointAngle("lumbar", "flex", 40f)))
        scene.follow(s, pose)
        assertNear(s.solve(pose)[s.indexOf("thoracic")].apply(v(c.x, c.y + 120, c.z + 280)), scene.point("bar.center"))
    }

    @Test fun cableJoinsThePulleyAndTheHandWithoutNewMeshes() {
        val s = MeasuredSkeleton.body
        val scene = EquipmentScene(listOf(item("CABLE", "c", at = listOf(-600f, 0f, 0f), attachTo = "hand_R")))
        val cable = scene.pieces.single().parts[1]
        val mesh = cable.mesh
        for (deg in listOf(0f, 50f, 120f)) {
            val pose = BodyPose(angles = listOf(JointAngle("shoulder_R", "flex", deg)))
            scene.follow(s, pose)
            val m = Mat4(cable.transform)
            assertNear(scene.point("c.pulley"), m.transformPoint(v(0f, 0f, 0f)), 0.01f, "polea")
            assertNear(contact(s, pose, Limb.HAND_R, handleMm = 30.0), m.transformPoint(v(0f, 0f, 1f)), 0.05f, "mano")
            // Sigue midiendo 4 mm de radio y su cara de fuera sigue fuera.
            assertEquals(4f, distance(m.transformPoint(v(4f, 0f, 0f)), scene.point("c.pulley")), 0.01f)
            val x = m.transformDirection(v(1f, 0f, 0f)).toArray(); val y = m.transformDirection(v(0f, 1f, 0f)).toArray(); val z = m.transformDirection(v(0f, 0f, 1f)).toArray()
            assertTrue("reflejado", dot(cross(x, y), z) > 0)
            assertTrue(cable.mesh === mesh)
        }
    }

    @Test fun cableCanEndOnAnotherPiece() {
        val scene = EquipmentScene(
            listOf(
                item("CABLE", "c", attachTo = "bar.center"),
                item("BARBELL", "bar", at = listOf(0f, -300f, 1500f), params = arrayOf("lengthMm" to 1200f, "plates" to 0f)),
            ),
        )
        assertEquals(2, scene.pieces[0].parts.size) // sin agarre propio
        assertNear(scene.point("bar.center"), Mat4(scene.pieces[0].parts[1].transform).transformPoint(v(0f, 0f, 1f)))
    }

    @Test fun leverTurnsForwardAndUp() {
        fun lever(deg: Float) = one("MACHINE", "pad" to 0f, "leverDeg" to deg).point("x.lever_L")
        assertNear(v(200f, -420f, 90f), lever(0f))
        assertNear(v(200f, -770f, 440f), lever(90f))
    }

    @Test fun backWidthOnlyWidensTheBackrest() {
        for (kind in listOf("INCLINE_BENCH", "MACHINE")) {
            fun vertices(scene: EquipmentScene) = scene.pieces.flatMap { it.parts }.flatMap { it.vertices() }
            val usual = vertices(one(kind))
            // 280 mm es el ancho de siempre: sin el parámetro, la misma geometría.
            assertEquals(usual, vertices(one(kind, "backWidthMm" to 280f)))
            val wide = vertices(one(kind, "backWidthMm" to 540f))
            assertEquals(usual.size, wide.size)
            val moved = usual.zip(wide).filter { (a, b) -> distance(a, b) > 0.01f }
            assertTrue("$kind: no se ensancha nada", moved.isNotEmpty())
            for ((a, b) in moved) {
                assertEquals(kind, 140f, kotlin.math.abs(a.x), 0.01f)
                assertEquals(kind, 270f, kotlin.math.abs(b.x), 0.01f)
                assertNear(v(b.x, a.y, a.z), b, what = kind)
            }
        }
    }

    @Test fun trianglesFitTheBudget() {
        // Las dos escenas más cargadas que se me ocurren con 148 ejercicios, y todo a la vez.
        val bench = EquipmentScene(listOf(item("BARBELL", "bar", params = arrayOf("plates" to 3f)), item("FLAT_BENCH", "bench"), item("RACK", "rack"), item("FLOOR", "floor")))
        val cables = EquipmentScene(
            listOf(
                item("CABLE", "a", attachTo = "hand_L"), item("CABLE", "b", attachTo = "hand_R"), item("INCLINE_BENCH", "i"), item("FLOOR", "floor"),
                item("DUMBBELL", "d1", attachTo = "hand_L"), item("DUMBBELL", "d2", attachTo = "hand_R"),
            ),
        )
        val everything = EquipmentScene(EquipmentKind.entries.map { item(it.name, it.name.lowercase(), attachTo = if (it == EquipmentKind.CABLE) "hand_R" else null) })
        println("triángulos: banca ${bench.triangleCount}, poleas ${cables.triangleCount}, todo ${everything.triangleCount}")
        for (scene in listOf(bench, cables, everything)) assertTrue("${scene.triangleCount}", scene.triangleCount in 1..6_000)
    }

    @Test fun badEquipmentIsRejectedNamingIt() {
        fun bad(expected: String, vararg items: EquipmentDto) {
            val e = assertThrows(AnatomyFormatException::class.java) { EquipmentScene(items.toList()) }
            assertTrue("«${e.message}» no dice «$expected»", expected in e.message!!)
        }
        bad("SOFA", item("SOFA"))
        bad("repetido", item("FLOOR"), item("FLOOR"))
        bad("gripmm", item("BARBELL", params = arrayOf("gripmm" to 1f)))
        bad("gripMm", item("BARBELL", params = arrayOf("gripMm" to 900f)))
        bad("position", item("FLOOR", at = listOf(1f)))
        bad("reservado", item("FLOOR", "hand_R"))
        bad("attachTo", item("CABLE"))
        bad("solo un cable", item("BARBELL", "bar", attachTo = "f.center"), item("FLOOR", "f"))
        bad("no existe", item("CABLE", "c", attachTo = "f.nada"), item("FLOOR", "f"))
        bad("no caben", item("BARBELL", params = arrayOf("lengthMm" to 900f, "plates" to 5f)))
    }

    @Test fun unknownPointsListTheKnownOnes() {
        val scene = one("BARBELL")
        for (name in listOf("nada.grip_L", "x.grip", "x", "grip_L")) assertThrows(name, IllegalArgumentException::class.java) { scene.point(name) }
        val e = assertThrows(IllegalArgumentException::class.java) { scene.point("x.agarre") }
        assertTrue(e.message!!, "grip_L" in e.message!!)
    }

    /** Los puntos de contacto son los de las mallas de verdad: la planta y la palma. */
    @Test fun contactsMatchTheRealFeetAndHands() {
        for (s in MeasuredSkeleton.all) for (side in listOf("L", "R")) {
            val foot = MeasuredSkeleton.model.byId("foot_bones_$side")!!
            val hand = MeasuredSkeleton.model.byId("hand_bones_$side")!!
            for (name in listOf("sole", "heel", "ball", "toe")) {
                val c = contact(s, BodyPose(), Limb.of("foot_$side")!!, name)
                assertEquals("$name $side", foot.min.z, c.z, 2.5f)
                assertTrue("$name $side: $c", c.x in foot.min.x..foot.max.x && c.y in foot.min.y..foot.max.y)
            }
            val p = MeasuredSkeleton.model.positions(hand)
            for (name in listOf("grip", "palm")) {
                val c = contact(s, BodyPose(), Limb.of("hand_$side")!!, name)
                val d = (0 until hand.vertexCount).minOf { distance(c, v(p[3 * it], p[3 * it + 1], p[3 * it + 2])) }
                assertTrue("$name $side a $d mm de la mano", d in 0f..25f)
            }
        }
    }
}
