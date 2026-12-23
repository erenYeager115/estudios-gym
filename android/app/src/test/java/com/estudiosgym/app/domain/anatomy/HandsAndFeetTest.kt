package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.contact
import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.distance
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las manos que se cierran solas al agarrar y los pies que apuntan hacia donde dobla la rodilla, en cualquier clip. */
class HandsAndFeetTest {
    private val model = MeasuredSkeleton.model
    private val s = model.skeleton

    private fun clip(keys: String, equipment: String = "", more: String = "", duration: Float = 1f) =
        parseClips("""[{"id":"c","nameEs":"C","durationS":$duration,"equipment":[$equipment]$more,"keys":[$keys]}]""", s).single()

    private fun Clip.at(t: Float) = poseAt(t, s, scene())
    private fun BodyPose.flex(joint: String) = angles.filter { it.joint == joint && it.axis == "flex" }.sumOf { it.deg.toDouble() }
    private fun BodyPose.hand(side: String = "R") = doubleArrayOf(flex("fingers_$side"), flex("fingertips_$side"), flex("thumb_$side"))
    private fun grip(mm: Double) = DoubleArray(3).also { HandGrip.close(mm, it) }
    private fun drape(mm: Double) = DoubleArray(3).also { HandGrip.drape(mm, it) }

    private fun assertHand(what: String, expected: DoubleArray, pose: BodyPose, side: String = "R") {
        val limits = HandGrip.JOINTS.map { s.joints[s.indexOf("${it}_$side")].limits.getValue("flex").endInclusive.toDouble() }
        assertArrayEquals("$what: ${pose.hand(side).toList()}", DoubleArray(3) { minOf(expected[it], limits[it]) }, pose.hand(side), 0.01)
    }

    // --- Las manos ---

    @Test fun theHandClosesByTheHandle() {
        assertArrayEquals(doubleArrayOf(60.0, 50.0, 42.0), grip(28.0), 1e-9)
        assertArrayEquals(doubleArrayOf(50.0, 55.0, 48.0), grip(35.0), 1e-9)
        assertArrayEquals(doubleArrayOf(55.0, 52.5, 45.0), grip(31.5), 1e-9)
        assertArrayEquals("más fino que la tabla", grip(20.0), grip(5.0), 1e-9)
        assertArrayEquals("más grueso", grip(200.0), grip(300.0), 1e-9)
        for (mm in 20..99) for (k in 0..2) assertTrue("salto en $mm", abs(grip(mm + 1.0)[k] - grip(mm.toDouble())[k]) < 2.0)
        for (mm in 20..100) assertTrue("los nudillos se abren con el grosor", grip(mm + 1.0)[0] <= grip(mm.toDouble())[0])
    }

    @Test fun theGripPointLeavesRoomForTheHandle() {
        for (mm in listOf(28.0, 35.0, 60.0)) for (limb in listOf(Limb.HAND_R, Limb.HAND_L)) {
            val f = EndFrame(s, limb)
            val p = Contacts.rest(s, limb, "grip", mm)
            fun along(axis: DoubleArray) = (0..2).sumOf { (p[it] - f.center[it]) * axis[it] }
            assertEquals(0.0, along(f.first), 0.01); assertEquals(11 + mm / 2, along(f.second), 0.01); assertEquals(66.0, along(f.third), 0.01)
        }
    }

    /** Todo lo que se puede agarrar, sin que el clip diga nada de los dedos. */
    @Test fun everyHandleClosesTheHand() {
        val handles = mapOf(
            "BARBELL" to ("grip_R" to 28.0), "EZ_BAR" to ("grip_R" to 28.0), "DUMBBELL" to ("grip" to 30.0), "KETTLEBELL" to ("grip" to 32.0),
            "PULLUP_BAR" to ("grip_R" to 32.0), "DIP_BARS" to ("grip_R" to 36.0), "RACK" to ("hook_R" to 28.0),
        )
        for ((kind, handle) in handles) {
            val pose = clip("""{"t":0,"ik":[{"limb":"hand_R","target":"p.${handle.first}"}]}""", """{"id":"p","kind":"$kind"}""").at(0f)
            assertHand(kind, grip(handle.second), pose)
            assertHand("$kind, la otra", HandGrip.RELAXED, pose, "L")
        }
        val lever = """{"id":"p","kind":"MACHINE","params":{"pad":0}}"""
        assertHand("palanca lisa", grip(28.0), clip("""{"t":0,"ik":[{"limb":"hand_R","target":"p.lever_R"}]}""", lever).at(0f))
    }

    @Test fun aHandClosesOnWhatItCarries() {
        for ((kind, mm) in mapOf("DUMBBELL" to 30.0, "KETTLEBELL" to 32.0, "CABLE" to 30.0, "BARBELL" to 28.0)) {
            val gear = """{"id":"p","kind":"$kind","attachTo":"hand_R"}"""
            assertHand(kind, grip(mm), clip("""{"t":0}""", gear).at(0f))
            assertHand("$kind con objetivo", grip(mm), clip("""{"t":0,"ik":[{"limb":"hand_R","target":"world:-250,-300,1100"}]}""", gear).at(0f))
        }
        val shifted = """{"id":"p","kind":"BARBELL","attachTo":"hand_R","position":[-150,0,0]}"""
        assertHand("cogida por un lado", grip(28.0), clip("""{"t":0}""", shifted).at(0f))
        val bare = """{"id":"p","kind":"CABLE","attachTo":"hand_R","params":{"handle":0}}"""
        assertHand("cable sin agarre", HandGrip.RELAXED, clip("""{"t":0}""", bare).at(0f))
    }

    @Test fun aHandThatDoesNotGripStaysOpen() {
        val bench = """{"id":"b","kind":"FLAT_BENCH"},{"id":"p","kind":"BARBELL","position":[0,-300,1100]}"""
        for (ik in listOf(
            """"target":"b.top"""", """"target":"b.edge_R"""", """"target":"p.grip_R","contact":"palm"""", """"target":"p.grip_R","contact":"wrist"""", """"target":"world:-250,-300,1100"""",
        )) assertHand(ik, HandGrip.OPEN, clip("""{"t":0,"ik":[{"limb":"hand_R",$ik}]}""", bench).at(0f))
    }

    /** Al coger y al soltar, la mano se cierra a la vez que llega o se va, sin saltos. */
    @Test fun closingFollowsTheContact() {
        val c = clip(
            """{"t":0,"ease":"linear","ik":[{"limb":"hand_R","target":"p.grip_R"}]},{"t":1,"ease":"linear","ik":[{"limb":"hand_R","target":"world:-300,-300,1000","dir":[1,0,0]}]},
               {"t":2,"ease":"linear","ik":[{"limb":"hand_R","target":"free"}]}""",
            """{"id":"p","kind":"BARBELL","position":[0,-300,1100]}""", duration = 2f,
        )
        assertHand("cogida", grip(28.0), c.at(0f))
        assertHand("a medias", DoubleArray(3) { grip(28.0)[it] / 2 }, c.at(0.5f))
        assertHand("abierta", HandGrip.OPEN, c.at(1f))
        assertHand("suelta", HandGrip.RELAXED, c.at(2f))
        var last = c.at(0f)
        for (k in 1..200) {
            val now = c.at(k / 100f)
            for (i in 0..2) assertTrue("salto en ${k / 100f}", abs(now.hand()[i] - last.hand()[i]) < 1.0)
            last = now
        }
        // De una barra fina a un mango más grueso, el agarre se mueve con el grosor y la mano no pierde ninguno de los dos.
        val swap = clip(
            """{"t":0,"ik":[{"limb":"hand_R","target":"p.grip_R"}]},{"t":1,"ik":[{"limb":"hand_R","target":"d.grip_R"}]}""",
            """{"id":"p","kind":"BARBELL","position":[0,-300,1100]},{"id":"d","kind":"PULLUP_BAR","position":[0,-300,0],"params":{"heightMm":1300}}""",
        )
        val scene = swap.scene()
        assertTrue(distance(contact(s, swap.poseAt(0f, s, scene), Limb.HAND_R, handleMm = 28.0), scene.point("p.grip_R")) < 1f)
        assertTrue(distance(contact(s, swap.poseAt(1f, s, scene), Limb.HAND_R, handleMm = 32.0), scene.point("d.grip_R")) < 1f)
    }

    /** Un eje que escribe el autor es suyo; los otros dos se siguen cerrando solos. */
    @Test fun theAuthorMayPlaceTheFingers() {
        val gear = """{"id":"p","kind":"DUMBBELL","attachTo":"hand_R"}"""
        val pose = clip("""{"t":0,"angles":{"thumb_R.flex":5}}""", gear).at(0f)
        assertHand("gancho", grip(30.0).also { it[2] = 5.0 }, pose)
        val open = clip("""{"t":0,"angles":{"fingers_R.flex":0}},{"t":1,"angles":{"fingers_R.flex":30}}""", gear)
        assertEquals(0.0, open.at(0f).flex("fingers_R"), 0.01); assertEquals(30.0, open.at(1f).flex("fingers_R"), 0.01)
        assertThrows(AnatomyFormatException::class.java) { clip("""{"t":0,"angles":{"fingers_R.flex":130}}""") }
    }

    @Test fun mirrorSwapsTheHandsAndTheFeet() {
        val c = clip(
            """{"t":0,"root":{"position":[0,0,860]},"angles":{"thumb_R.flex":20,"fingertips_R.flex":33},"ik":[{"limb":"hand_R","target":"p.grip_R"},{"limb":"foot_R","target":"world:-170,0,0","toes":[-0.5,-1,0]}]}""",
            """{"id":"p","kind":"BARBELL","position":[0,-300,1100]}""", ""","mirror":true""",
        )
        val pose = c.at(0f)
        assertHand("derecha", doubleArrayOf(grip(28.0)[0], 33.0, 20.0), pose)
        assertHand("izquierda", pose.hand(), pose, "L")
        val turns = c.toesOutsideKnee(s)
        assertEquals(26.6f, turns.getValue(Limb.FOOT_R).toesDeg, 1f)
        assertEquals(turns.getValue(Limb.FOOT_R).toesDeg, turns.getValue(Limb.FOOT_L).toesDeg, 0.2f)
    }

    /** La mano cerrada, con la piel de verdad, toca cada mango sin hundirse; con los dedos o el pulgar abiertos por en medio, se nota. */
    @Test fun closedHandsTouchTheirHandle() {
        fun held(kind: String, angles: String = "", at: String = "[0,0,0]") = skinInGear(model, clip("""{"t":0,"root":{"position":[0,0,881]},"angles":{$angles}}""", """{"id":"p","kind":"$kind","attachTo":"hand_R","position":$at}"""), 2)
            .filter { it.joint.substringBefore('_') in listOf("wrist", "forearm") + HandGrip.JOINTS && it.joint.endsWith("_R") }
        for (kind in listOf("BARBELL", "DUMBBELL", "KETTLEBELL")) {
            val found = held(kind)
            println("$kind: $found")
            assertTrue("$kind: $found", found.all { it.ok && it.mm < 4f })
        }
        assertTrue("pulgar abierto", held("BARBELL", """"thumb_R.flex":15""").any { !it.ok && it.joint == "thumb_R" })
        assertTrue("puño cerrado del todo", held("BARBELL", """"fingers_R.flex":70,"fingertips_R.flex":75""").any { !it.ok })
        // A cada lado de los 8 mm de la mano que rodea su mango: 7,7 vale y 8,7 no.
        fun deepest(knuckles: Int) = held("BARBELL", """"fingers_R.flex":$knuckles,"fingertips_R.flex":60""").filter { it.allowed == HOLD_MM }.maxBy { it.mm }
        val under = deepest(64); val over = deepest(66)
        assertTrue("$under", under.ok && under.mm > 7.4f)
        assertTrue("$over", !over.ok && over.mm < 9.2f)
        assertTrue("el mango por los dedos y no por la palma", held("BARBELL", at = "[0,0,-45]").any { !it.ok })
    }

    /** `palm` es una mano apoyada, lleve lo que lleve; se curva solo sobre lo redondo. */
    @Test fun aPalmStaysOpenAndCurvesOverRoundThings() {
        val gear = """{"id":"p","kind":"DUMBBELL","attachTo":"hand_R"},{"id":"b","kind":"FLAT_BENCH"},{"id":"m","kind":"MACHINE","position":[0,0,500]},{"id":"k","kind":"KETTLEBELL","position":[0,-300,1300]}"""
        fun pose(ik: String) = clip("""{"t":0,"ik":[{"limb":"hand_R",$ik}]}""", gear).at(0f)
        assertHand("lleva una mancuerna", HandGrip.OPEN, pose(""""target":"b.top","contact":"palm""""))
        assertHand("la lleva y agarra", grip(30.0), pose(""""target":"world:-250,-300,1100","contact":"wrist""""))
        assertHand("rodillo", drape(100.0), pose(""""target":"m.pad_top_R""""))
        assertHand("bola", drape(200.0), pose(""""target":"k.cup_R""""))
    }

    /** Los dedos solo pueden tocar lo que agarran: otra pieza que los cruce sigue siendo un fallo. */
    @Test fun closedFingersDoNotGoThroughAnythingElse() {
        val c = clip(
            """{"t":0,"root":{"position":[0,0,881]}}""",
            """{"id":"p","kind":"DUMBBELL","attachTo":"hand_R"},{"id":"otra","kind":"BARBELL","attachTo":"hand_R","position":[0,-15,-25]}""",
        )
        val found = skinInGear(model, c, 2)
        assertTrue("$found", found.any { it.piece == "otra" && !it.ok && it.joint.substringBefore('_') in HandGrip.JOINTS })
    }

    // --- Los pies ---

    private fun squat(foot: String, x: Int = -180, more: String = "") = clip(
        """{"t":0,"root":{"position":[0,0,860]},"ik":[{"limb":"foot_R","target":"world:$x,0,0"$foot}]},
           {"t":1,"root":{"position":[0,240,630],"rotationDeg":[30,0,0]}$more}""",
        """{"id":"suelo","kind":"FLOOR"}""", ""","mirror":true""",
    )

    private fun Clip.turns(): List<FootTurn> = (0..20).flatMap { k -> scene().let { poseAt(durationS * k / 20, s, it); it.stage!!.footTurns() } }

    private fun assertFlat(what: String, c: Clip) {
        for (k in 0..10) for (point in listOf("sole", "heel", "ball", "toe")) assertEquals("$what $point $k", 0f, contact(s, c.at(k / 10f), Limb.FOOT_R, point).z, 2f)
    }

    @Test fun theFootFollowsTheKnee() {
        for (x in listOf(0.1, 0.3, 0.5)) {
            val c = squat(""","pole":[-$x,-1,0]""")
            assertFlat("polo $x", c)
            for (t in c.turns()) {
                assertEquals("polo $x: $t", Math.toDegrees(Math.atan(x)).toFloat(), t.toesDeg, 3f)
                assertEquals("polo $x: $t", 0f, t.outsideKneeDeg, 3f)
            }
        }
    }

    @Test fun theKneeFollowsTheToesTheClipAsksFor() {
        for ((x, stance) in listOf(0.1 to -120, 0.4 to -180)) {
            val c = squat(""","toes":[-$x,-1,0]""", stance)
            assertFlat("punta $x", c)
            for (t in c.turns()) {
                assertEquals("punta $x: $t", Math.toDegrees(Math.atan(x)).toFloat(), t.toesDeg, 3f)
                assertEquals("punta $x: $t", 0f, t.outsideKneeDeg, 3f)
            }
            assertEquals(emptyList<String>(), c.check(s).filter { "punta" in it || "rodilla" in it })
        }
    }

    /** El tobillo no gira más de lo que puede: el pie se queda en el límite, con la planta plana, y el clip avisa. */
    @Test fun theFootStopsAtTheAnklesRange() {
        val c = squat(""","pole":[0,-1,0],"toes":[-3,-1,0]""")
        assertEquals(emptyList<String>(), s.checkLimits(c.at(0f)))
        assertEquals(s.joints[s.indexOf("ankle_R")].limits.getValue("rot").endInclusive, c.at(0f).angles.filter { it.joint == "ankle_R" && it.axis == "rot" }.sumOf { it.deg.toDouble() }.toFloat(), 0.5f)
        assertEquals(0f, contact(s, c.at(0f), Limb.FOOT_R, "toe").z, 2f)
        assertTrue("${c.check(s)}", c.check(s).any { "la punta de foot_R queda" in it && "más adentro de lo pedido" in it })
    }

    @Test fun toesBelongToAFlatFootFromItsFirstTarget() {
        fun fails(vararg part: String, ik: String) {
            val e = assertThrows(AnatomyFormatException::class.java) { clip("""{"t":0,"ik":[$ik]},{"t":1,"ik":[{"limb":"foot_R","target":"world:-150,0,0","toes":[-0.4,-1,0]}]}""") }
            for (p in part) assertTrue(e.message, p in e.message!!)
        }
        fails("toes", "pie", ik = """{"limb":"hand_R","target":"world:-250,-300,1100","toes":[0,-1,0]}""")
        fails("toes", "flat", ik = """{"limb":"foot_R","target":"world:-150,0,0","orient":"none","toes":[0,-1,0]}""")
        fails("fingers", "toes", ik = """{"limb":"foot_R","target":"world:-150,0,0","fingers":[0,-1,0]}""")
        fails("toes", "primer objetivo", ik = """{"limb":"foot_R","target":"world:-150,0,0"}""")
    }

    /** «Qué hace» enseña un solo gesto: ni los dedos ni el giro del pie se mueven por su cuenta. */
    @Test fun theMovementsLeaveTheNewJointsAlone() {
        val names = HandGrip.JOINTS.flatMap { listOf("${it}_R", "${it}_L") }
        for (m in MOVEMENTS.values) for (k in 0..10) for (a in poseAt(m, k / 10f).angles) {
            assertTrue("${m.id}: $a", a.deg == 0f || a.joint !in names && !(a.joint.startsWith("ankle") && a.axis == "rot"))
        }
    }
}
