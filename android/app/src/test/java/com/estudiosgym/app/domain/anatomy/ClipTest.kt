package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.contact
import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.distance
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** El formato de los clips y [Clip.poseAt], con los clips de `src/test/resources/clips.json`. */
class ClipTest {

    private val text = File("src/test/resources/clips.json").readText()

    private fun clips(s: Skeleton) = parseClips(text, s).associateBy { it.id }

    private fun one(json: String, s: Skeleton = MeasuredSkeleton.body) = parseClips("[$json]", s).single()

    private fun clip(keys: String, equipment: String = "", loop: String = "pingpong", duration: Float = 1f, id: String = "prueba") =
        one("""{"id":"$id","nameEs":"Prueba","loop":"$loop","durationS":$duration,"equipment":[$equipment],"keys":[$keys]}""")

    private fun Clip.at(seconds: Float, s: Skeleton = MeasuredSkeleton.body) = poseAt(seconds, s, scene())
    private fun BodyPose.angle(joint: String, axis: String) = angles.filter { it.joint == joint && it.axis == axis }.sumOf { it.deg.toDouble() }.toFloat()

    // --- Los clips de muestra ---

    @Test fun sampleClipsHaveNoProblems() {
        for (s in MeasuredSkeleton.all) for (clip in clips(s).values) assertEquals(clip.id, emptyList<String>(), clip.check(s, 61))
    }

    /** Comprobado con [solve], aparte del código que coloca: las manos no resbalan de la barra ni los pies del suelo. */
    @Test fun pinnedLimbsStayOnTheirPoints() {
        val pins = mapOf(
            "press" to mapOf(Limb.HAND_L to "barra.grip_L", Limb.HAND_R to "barra.grip_R"),
            "dominada" to mapOf(Limb.HAND_L to "barra.grip_L", Limb.HAND_R to "barra.grip_R"),
            "sentadilla" to mapOf(Limb.HAND_L to "barra.grip_L", Limb.HAND_R to "barra.grip_R"),
        )
        for (s in MeasuredSkeleton.all) for ((id, limbs) in pins) {
            val clip = clips(s).getValue(id)
            val scene = clip.scene()
            for (k in 0..60) {
                val pose = clip.poseAt(clip.periodS * k / 60, s, scene)
                for ((limb, point) in limbs) {
                    val d = distance(contact(s, pose, limb), scene.point(point))
                    assertTrue("$id $limb a $d mm en $k/60", d < 2f)
                }
                assertEquals("$id $k", emptyList<String>(), s.checkLimits(pose))
            }
        }
    }

    @Test fun feetAreFlatOnTheFloorInADeepSquat() {
        for (s in MeasuredSkeleton.all) {
            val clip = clips(s).getValue("sentadilla")
            val scene = clip.scene()
            for (k in 0..30) {
                val pose = clip.poseAt(clip.durationS * k / 30, s, scene)
                for (limb in listOf(Limb.FOOT_L, Limb.FOOT_R)) for (point in listOf("sole", "heel", "ball", "toe")) {
                    assertEquals("$limb $point $k", 0f, contact(s, pose, limb, point).z, 2f)
                }
            }
            // Profunda de verdad: la cadera por debajo de la rodilla.
            val bottom = s.solve(clip.poseAt(clip.durationS, s, scene))
            fun z(id: String) = bottom[s.indexOf(id)].apply(s.joints[s.indexOf(id)].center).z
            assertTrue("cadera ${z("hip_R")}, rodilla ${z("knee_R")}", z("hip_R") < z("knee_R"))
        }
    }

    /** Ni saltos de codo ni vueltas de 360°: entre cuadros cercanos nada se mueve mucho y ningún cuaternión cambia de signo. */
    @Test fun motionIsContinuous() {
        for (s in MeasuredSkeleton.all) for (clip in clips(s).values) {
            val scene = clip.scene()
            val steps = (clip.periodS * 120).toInt()
            var last = s.solve(clip.poseAt(0f, s, scene))
            var top = 0f
            for (k in 1..steps) {
                val now = s.solve(clip.poseAt(clip.periodS * k / steps, s, scene))
                for (i in now.indices) {
                    val a = last[i].real; val b = now[i].real
                    val turn = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
                    // cos(5°/2): menos de 5° por cuadro, y con el mismo signo.
                    assertTrue("${clip.id} ${s.joints[i].id} salta en $k/$steps (cos $turn)", turn > 0.99905f)
                    top = max(top, distance(last[i].apply(s.joints[i].center), now[i].apply(s.joints[i].center)))
                }
                last = now
            }
            assertTrue("${clip.id}: $top mm en un cuadro", top < 25f)
        }
    }

    @Test fun dumbbellFollowsItsHand() {
        for (s in MeasuredSkeleton.all) {
            val clip = clips(s).getValue("remo")
            val scene = clip.scene()
            for (k in 0..20) {
                val pose = clip.poseAt(clip.durationS * k / 20, s, scene)
                assertTrue(distance(contact(s, pose, Limb.HAND_R), scene.point("mancuerna.grip")) < 0.1f)
                assertTrue(distance(contact(s, pose, Limb.HAND_L, "palm"), scene.point("banco.head")) < 2f)
            }
        }
    }

    // --- Tiempo ---

    @Test fun pingpongReturnsToTheFirstFrame() {
        val c = clip("""{"t":0,"angles":{"neck.flex":-10}},{"t":1,"angles":{"neck.flex":30}}""")
        assertEquals(2f, c.periodS)
        assertEquals(-10f, c.at(0f).angle("neck", "flex"), 1e-3f)
        assertEquals(30f, c.at(1f).angle("neck", "flex"), 1e-3f)
        assertEquals(-10f, c.at(2f).angle("neck", "flex"), 1e-3f)
        assertEquals(c.at(0.3f).angle("neck", "flex"), c.at(1.7f).angle("neck", "flex"), 0.01f)
        assertEquals(c.at(0.3f).angle("neck", "flex"), c.at(20.3f).angle("neck", "flex"), 0.01f)
        assertEquals(-10f, c.at(-1f).angle("neck", "flex"), 1e-3f)
        assertEquals(-10f, c.at(Float.NaN).angle("neck", "flex"), 1e-3f)
    }

    @Test fun easingStartsAndEndsSlowly() {
        fun at(ease: String, s: Float) = clip("""{"t":0,"ease":"$ease"},{"t":1,"angles":{"neck.flex":40}}""").at(s).angle("neck", "flex")
        assertEquals(20f, at("smooth", .5f), 0.01f)
        assertTrue(at("smooth", .1f) < 2f && at("smooth", .9f) > 38f)
        assertEquals(4f, at("linear", .1f), 0.01f)
        assertTrue(at("in", .1f) < 1f && at("in", .9f) < 34f)
        assertTrue(at("out", .9f) > 39f && at("out", .1f) > 6f)
    }

    @Test fun loopWrapsAround() {
        val c = clip("""{"t":0},{"t":0.5,"angles":{"neck.rot":40}}""", loop = "loop")
        assertEquals(1f, c.periodS)
        assertEquals(40f, c.at(.5f).angle("neck", "rot"), 1e-3f)
        assertEquals(20f, c.at(.75f).angle("neck", "rot"), 0.01f)
        assertEquals(0f, c.at(1f).angle("neck", "rot"), 1e-3f)
        assertTrue(abs(c.at(.999f).angle("neck", "rot")) < 0.1f)
    }

    /** Lo que no sale en el primer fotograma empieza en reposo; lo que falta en uno de en medio sigue de largo. */
    @Test fun missingValuesAreFilledPerAxis() {
        val c = clip("""{"t":0,"ease":"linear","angles":{"neck.flex":10,"neck.rot":-20}},{"t":0.5,"ease":"linear","angles":{"neck.abd":10}},{"t":1,"angles":{"neck.flex":30}}""")
        assertEquals(5f, c.at(.25f).angle("neck", "abd"), 0.01f)
        assertEquals(10f, c.at(1f).angle("neck", "abd"), 0.01f)
        assertEquals(20f, c.at(.5f).angle("neck", "flex"), 0.01f)
        assertEquals(-20f, c.at(.8f).angle("neck", "rot"), 0.01f)
    }

    @Test fun rootIsThePelvisInTheWorldAndDefaultsToStanding() {
        for (s in MeasuredSkeleton.all) {
            val standing = one("""{"id":"a","nameEs":"A","durationS":1,"keys":[{"t":0}]}""", s).at(0f, s)
            for (limb in listOf(Limb.FOOT_L, Limb.FOOT_R)) assertEquals(0f, contact(s, standing, limb).z, 0.01f)
            val lying = one("""{"id":"a","nameEs":"A","durationS":1,"keys":[{"t":0,"root":{"position":[10,20,540],"rotationDeg":[-90,0,0]}}]}""", s).at(0f, s)
            val dq = s.solve(lying)
            assertTrue(distance(v(10f, 20f, 540f), dq[0].apply(s.joints[0].center)) < 0.01f)
            val neck = dq[s.indexOf("neck")].apply(s.joints[s.indexOf("neck")].center)
            assertTrue("boca arriba con la cabeza hacia +y: $neck", neck.y > 500 && abs(neck.z - 540) < 60)
            // El pecho (−y del cuerpo) mira arriba.
            assertTrue(dq[0].applyDirection(v(0f, -1f, 0f)).z > 0.99f)
        }
    }

    // --- Manos y pies ---

    @Test fun handPinnedToAWorldPointStaysWhileTheBodyMoves() {
        for (s in MeasuredSkeleton.all) {
            val c = one(
                """{"id":"a","nameEs":"A","durationS":1,"keys":[{"t":0,"ik":[{"limb":"hand_R","target":"world:-250,-450,1150"}]},
                {"t":1,"root":{"position":[0,-60,820],"rotationDeg":[15,0,10]},"angles":{"thoracic.rot":20,"lumbar.flex":15}}]}""", s,
            )
            for (k in 0..40) assertTrue("$k", distance(contact(s, c.at(k / 20f, s), Limb.HAND_R), v(-250f, -450f, 1150f)) < 2f)
        }
    }

    @Test fun aLimbCanBeReleased() {
        val c = clip(
            """{"t":0,"ik":[{"limb":"hand_L","target":"world:200,-400,1200"}]},
               {"t":1,"angles":{"shoulder_L.flex":30},"ik":[{"limb":"hand_L","target":"free"}]}""",
        )
        assertTrue(distance(contact(MeasuredSkeleton.body, c.at(0f), Limb.HAND_L), v(200f, -400f, 1200f)) < 2f)
        assertEquals(30f, c.at(1f).angle("shoulder_L", "flex"), 1e-3f)
        assertEquals(0f, c.at(1f).angle("elbow_L", "flex"), 1e-3f)
    }

    /** La barra va en la mano derecha (prona: su x mira a la derecha del cuerpo) y la izquierda se agarra a ella, en ese orden. */
    @Test fun oneHandCanHoldWhatTheOtherCarries() {
        val s = MeasuredSkeleton.body
        val c = clip(
            """{"t":0,"ik":[{"limb":"hand_L","target":"barra.grip_R"},{"limb":"hand_R","target":"world:-150,-350,1100","orient":"over","dir":[1,0,0]}]},
               {"t":1,"ik":[{"limb":"hand_R","target":"world:-150,-400,1300"}]}""",
            """{"id":"barra","kind":"BARBELL","attachTo":"hand_R","position":[-150,0,0],"params":{"lengthMm":600,"plates":0,"gripMm":150}}""",
        )
        val scene = c.scene()
        for (k in 0..10) {
            val pose = c.poseAt(k / 10f, s, scene)
            assertTrue(distance(contact(s, pose, Limb.HAND_R), scene.point("barra.grip_L")) < 1f)
            assertTrue("$k", distance(contact(s, pose, Limb.HAND_L), scene.point("barra.grip_R")) < 2f)
        }
    }

    @Test fun cableAndLeverFollowTheClip() {
        val s = MeasuredSkeleton.body
        val c = clip(
            """{"t":0,"ik":[{"limb":"hand_R","target":"world:-250,-400,1300"}]},{"t":1,"ik":[{"limb":"hand_R","target":"world:-250,-350,1000"}],"move":{"m":{"leverDeg":80}}}""",
            """{"id":"polea","kind":"CABLE","position":[-250,-900,0],"rotationDeg":[0,0,180],"attachTo":"hand_R"},{"id":"m","kind":"MACHINE","position":[2000,0,0]}""",
        )
        val scene = c.scene()
        val low = c.poseAt(0f, s, scene).let { scene.point("m.lever") }
        val pose = c.poseAt(1f, s, scene)
        assertTrue(scene.point("m.lever").z > low.z + 200)
        val end = Mat4(scene.pieces[0].parts[1].transform).transformPoint(v(0f, 0f, 1f))
        assertTrue(distance(end, contact(s, pose, Limb.HAND_R)) < 0.1f)
    }

    // --- Encuadre ---

    @Test fun boundsHoldTheWholeRealBodyAndTheEquipmentAtEveryInstant() {
        val model = MeasuredSkeleton.model
        val s = MeasuredSkeleton.body
        val (min, max) = clip("""{"t":0}""").let { it.bounds(s, it.scene()) }
        // El cuerpo de reposo, con las plantas en z = 0 y la pelvis en x = y = 0.
        val dz = -s.joints[s.indexOf("ankle_L")].center.z + 71.4f; val dy = 78.7f
        val real = listOf(model.min.x, model.min.y + dy, model.min.z + dz) to listOf(model.max.x, model.max.y + dy, model.max.z + dz)
        listOf(min.x, min.y, min.z).zip(real.first).forEach { (box, body) -> assertTrue("$min ${real.first}", box <= body + 5 && box > body - 90) }
        listOf(max.x, max.y, max.z).zip(real.second).forEach { (box, body) -> assertTrue("$max ${real.second}", box >= body - 5 && box < body + 90) }

        val press = clips(s).getValue("press")
        val (a, b) = press.bounds(s, press.scene())
        assertTrue("$a $b", b.x - a.x >= 2199 && b.z > 1000 && a.z > -30)
        // El suelo, tan grande, no cuenta.
        assertTrue("$a $b", b.y - a.y < 2400)
    }

    // --- Errores ---

    private fun assertBad(expected: String, keys: String = """{"t":0}""", equipment: String = "", loop: String = "pingpong", duration: Float = 1f) {
        val e = assertThrows(expected, AnatomyFormatException::class.java) { clip(keys, equipment, loop, duration, id = "malo") }
        assertTrue("«${e.message}» no nombra el clip", "malo" in e.message!!)
        assertTrue("«${e.message}» no dice «$expected»", expected in e.message!!)
    }

    private val bar = """{"id":"barra","kind":"BARBELL"}"""
    private fun ik(limb: String, target: String, extra: String = "") = """{"t":0,"ik":[{"limb":"$limb","target":"$target"$extra}]}"""

    @Test fun badClipsAreRejectedNamingThem() {
        assertBad("codo_R", """{"t":0,"angles":{"codo_R.flex":10}}""")
        assertBad("elbow_R.rot", """{"t":0,"angles":{"elbow_R.rot":10}}""")
        assertBad("fuera de", """{"t":0},{"t":1,"angles":{"knee_R.flex":170}}""")
        assertBad("angulos", """{"t":0,"angulos":{}}""")
        assertBad("primer fotograma", """{"t":0.5}""")
        assertBad("orden", """{"t":0},{"t":0.5},{"t":0.5}""")
        assertBad("dura", """{"t":0},{"t":1.5}""")
        assertBad("fotograma", "")
        assertBad("durationS", duration = 0f)
        assertBad("rebote", loop = "rebote")
        assertBad("suave", """{"t":0,"ease":"suave"}""")
        assertBad("salta", """{"t":0},{"t":1,"angles":{"neck.flex":10}}""", loop = "loop")
        assertBad("SOFA", equipment = """{"id":"x","kind":"SOFA"}""")
        assertBad("tres números", """{"t":0,"root":{"position":[1,2]}}""")
    }

    @Test fun badTargetsAreRejected() {
        assertBad("mano_R", ik("mano_R", "world:0,0,0"))
        assertBad("world:1,2", ik("hand_R", "world:1,2"))
        assertBad("grip_L", ik("hand_R", "barra.agarre"), bar)
        assertBad("nada", ik("hand_R", "nada.grip_L"), bar)
        assertBad("contact", ik("hand_R", "world:0,0,0", ""","contact":"heel""""))
        assertBad("orient", ik("hand_R", "world:0,0,0", ""","orient":"flat""""))
        assertBad("orient", ik("foot_R", "world:0,0,0", ""","orient":"over""""))
        assertBad("dos veces", """{"t":0,"ik":[{"limb":"hand_R","target":"free"},{"limb":"hand_R","target":"free"}]}""")
        assertBad("shoulder_R.flex", """{"t":0,"angles":{"shoulder_R.flex":10},"ik":[{"limb":"hand_R","target":"world:0,0,0"}]}""")
        assertBad("forearm_R.pron", """{"t":0,"angles":{"forearm_R.pron":10},"ik":[{"limb":"hand_R","target":"barra.grip_R"}]}""", bar)
        assertBad("pieza", """{"t":0,"move":{"nada":{"position":[0,0,0]}}}""")
        assertBad("leverDeg", """{"t":0,"move":{"barra":{"leverDeg":10}}}""", bar)
        assertBad("rodilla", equipment = """{"id":"x","kind":"DUMBBELL","attachTo":"rodilla"}""")
    }

    @Test fun cyclesBetweenHandsAndWhatTheyHoldAreRejected() {
        val inRight = """{"id":"barra","kind":"BARBELL","attachTo":"hand_R"}"""
        assertBad("círculo", ik("hand_R", "barra.grip_R"), inRight)
        assertBad("círculo", ik("hand_R", "barra.grip_R"), """{"id":"barra","kind":"BARBELL","attachTo":"forearm_R"}""")
        assertBad(
            "círculo", """{"t":0,"ik":[{"limb":"hand_L","target":"barra.grip_L"},{"limb":"hand_R","target":"otra.grip_R"}]}""",
            """$inRight,{"id":"otra","kind":"BARBELL","attachTo":"hand_L"}""",
        )
        // Que una mano lleve la barra y la otra se agarre no es un círculo, ni que el cable acabe en la mano que lo usa.
        clip(ik("hand_L", "barra.grip_L"), inRight)
        clip(ik("hand_R", "polea.pulley"), """{"id":"polea","kind":"CABLE","attachTo":"hand_R"}""")
    }

    @Test fun repeatedIdsAndBrokenJsonAreRejected() {
        val a = """{"id":"a","nameEs":"A","durationS":1,"keys":[{"t":0}]}"""
        for (bad in listOf("[$a,$a]", "[", "{}", "[3]", """[{"nameEs":"A"}]""")) assertThrows(bad, AnatomyFormatException::class.java) { parseClips(bad, MeasuredSkeleton.body) }
    }

    /** Lo que no se cumple del todo no se esconde: [Clip.check] lo dice con el clip, el momento y los milímetros. */
    @Test fun checkReportsUnreachableTargetsAndFeetUnderTheFloor() {
        val s = MeasuredSkeleton.body
        val far = clip(ik("hand_R", "world:-900,-900,1500")).check(s)
        assertTrue("$far", far.any { "hand_R" in it && "mm" in it && "prueba" in it })
        val sunk = clip("""{"t":0,"root":{"position":[0,0,850]}}""").check(s)
        assertTrue("$sunk", sunk.any { "suelo" in it })
        // La mano da la vuelta por debajo del hombro y el codo, sin sitio, cambia de lado.
        val jump = clip("""{"t":0,"ease":"linear","ik":[{"limb":"hand_R","target":"world:-250,-100,1050","pole":[0,1,0]}]},{"t":0.02,"ik":[{"limb":"hand_R","target":"world:-250,-100,1050","pole":[0,-1,0.1]}]}""").check(s)
        assertTrue("$jump", jump.any { "salta" in it })
        assertEquals(emptyList<String>(), clip("""{"t":0}""").check(s))
    }

    @Test fun poseNeedsTheClipsOwnEquipment() {
        val c = clip("""{"t":0}""", bar)
        assertThrows(IllegalArgumentException::class.java) { c.poseAt(0f, MeasuredSkeleton.body, EquipmentScene(emptyList())) }
    }

    @Test fun shippedClipsAreValid() {
        for (s in MeasuredSkeleton.all) for (clip in parseClips(File("src/main/assets/exercise_clips.json").readText(), s)) {
            assertEquals(emptyList<String>(), clip.check(s))
        }
    }

    @Test fun aFrameIsCheap() {
        val s = MeasuredSkeleton.body
        val clip = clips(s).getValue("sentadilla")
        val scene = clip.scene()
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        @Suppress("DEPRECATION") val thread = Thread.currentThread().id
        fun run(n: Int) = repeat(n) { clip.poseAt(it * 0.016f, s, scene) }
        run(500)
        val before = allocated.invoke(bean, thread) as Long
        val start = System.nanoTime()
        run(500)
        val micros = (System.nanoTime() - start) / 500_000
        val bytes = (allocated.invoke(bean, thread) as Long - before) / 500
        println("poseAt: $bytes bytes y $micros µs por cuadro")
        assertTrue("$bytes bytes por cuadro", bytes < 8_000)
    }
}
