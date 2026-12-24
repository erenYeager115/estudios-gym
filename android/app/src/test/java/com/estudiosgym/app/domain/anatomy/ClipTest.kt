package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.contact
import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.distance
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        for (s in MeasuredSkeleton.all) for (clip in clips(s).values) assertEquals(clip.id, emptyList<String>(), clip.check(s))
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
                    val d = distance(contact(s, pose, limb, handleMm = if (id == "dominada") 32.0 else 28.0), scene.point(point))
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
                assertTrue(distance(contact(s, pose, Limb.HAND_R, handleMm = 30.0), scene.point("mancuerna.grip")) < 0.1f)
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

    /** El suavizado es del clip, no de cada cosa: lo que se salta el fotograma de en medio va al paso de lo que no. */
    @Test fun valuesThatSkipAKeyFollowTheClipsEasing() {
        val z = { t: Int -> 880 - 100 * t / 10 }
        val c = clip(
            """{"t":0,"ease":"in","root":{"position":[0,0,${z(0)}]}},{"t":0.4,"ease":"out","root":{"position":[0,0,${z(4)}]}},
               {"t":1,"root":{"position":[0,0,${z(10)}]},"angles":{"neck.flex":40}}""",
        )
        val start = c.at(0f).rootPosition.z
        for (k in 0..50) {
            val pose = c.at(k / 50f)
            assertEquals("$k", (start - pose.rootPosition.z) / 100, pose.angle("neck", "flex") / 40, 1e-3f)
        }
        // Arranca y llega parado: en el primer y el último 2 % del tiempo recorre mucho menos del 2 %.
        assertTrue("${c.at(.02f).angle("neck", "flex")}", c.at(.02f).angle("neck", "flex") < 0.1f)
        assertTrue("${c.at(.98f).angle("neck", "flex")}", c.at(.98f).angle("neck", "flex") > 39.9f)
        // Con smooth y smooth, en cambio, todo se para en el de en medio.
        val pause = clip("""{"t":0},{"t":0.5},{"t":1,"angles":{"neck.flex":40}}""")
        assertEquals(20f, pause.at(.5f).angle("neck", "flex"), 0.01f)
        assertEquals(20f, pause.at(.52f).angle("neck", "flex"), 0.15f)
    }

    /** En `loop`, el tramo del último fotograma al final también lleva su suavizado para todo. */
    @Test fun loopingValuesThatSkipAKeyFollowTheClipsEasing() {
        val c = clip("""{"t":0},{"t":0.25,"ease":"linear","angles":{"neck.rot":40}},{"t":0.5,"ease":"in","angles":{"neck.flex":20}}""", loop = "loop")
        // neck.rot baja de 40 a 0 entre 0,25 y 1; a mitad del tramo «in» de 0,5 a 1 lleva 0,25 de tiempo lineal y un cuarto del resto.
        assertEquals(40f * (1 - (0.25f + 0.125f) / 0.75f), c.at(.75f).angle("neck", "rot"), 0.01f)
        assertEquals(15f, c.at(.75f).angle("neck", "flex"), 0.01f)
        assertTrue(abs(c.at(.9999f).angle("neck", "rot")) < 0.05f)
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
            """{"t":0,"ik":[{"limb":"hand_L","target":"world:200,-400,1190"}]},
               {"t":1,"root":{"position":[0,900,881]},"angles":{"shoulder_L.flex":30},"ik":[{"limb":"hand_L","target":"free"}]}""",
        )
        assertTrue(distance(contact(MeasuredSkeleton.body, c.at(0f), Limb.HAND_L), v(200f, -400f, 1190f)) < 2f)
        assertEquals(30f, c.at(1f).angle("shoulder_L", "flex"), 1e-3f)
        assertEquals(0f, c.at(1f).angle("elbow_L", "flex"), 1e-3f)
        // Soltándose, la mano se aparta de su objetivo a propósito: no es un fallo.
        assertEquals(emptyList<String>(), c.check(MeasuredSkeleton.body))
        // Pero mientras está fijada del todo, sí.
        val far = clip("""{"t":0,"ik":[{"limb":"hand_L","target":"world:900,-900,1200"}]},{"t":1,"ik":[{"limb":"hand_L","target":"free"}]}""").check(MeasuredSkeleton.body)
        assertTrue("$far", far.any { "mm de su objetivo" in it && "t = 0.00" in it })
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
        assertTrue(distance(end, contact(s, pose, Limb.HAND_R, handleMm = 30.0)) < 0.1f)
    }

    /** De 170 a −170 la palanca no da los 20° cortos: barre 340° hacia atrás. */
    @Test fun aLeverThatJumpsBetweenKeysIsReported() {
        fun jumps(a: Int, b: Int) = leverJumps(
            clip("""{"t":0,"move":{"m":{"leverDeg":$a}}},{"t":1,"move":{"m":{"leverDeg":$b}}}""", """{"id":"m","kind":"MACHINE"}"""),
        )
        assertEquals(1, jumps(170, -170).size)
        assertEquals(emptyList<String>(), jumps(10, 170))
    }

    /** En un bucle también cuenta la vuelta de la última clave a la primera; en `pingpong` se desanda el camino. */
    @Test fun aLeverThatJumpsWhenTheLoopClosesIsReported() {
        fun jumps(loop: String) = leverJumps(
            clip(
                """{"t":0,"move":{"m":{"leverDeg":100}}},{"t":0.3,"move":{"m":{"leverDeg":0}}},{"t":0.6,"move":{"m":{"leverDeg":-100}}}""",
                """{"id":"m","kind":"MACHINE"}""", loop = loop,
            ),
        )
        assertEquals(1, jumps("loop").size)
        assertEquals(emptyList<String>(), jumps("pingpong"))
    }

    // --- Encuadre ---

    /** Caja de unos puntos: x, y, z mínimos y después máximos. */
    private fun box(p: FloatArray) = FloatArray(6) { k -> if (k < 3) (k until p.size step 3).minOf { p[it] } else (k - 3 until p.size step 3).maxOf { p[it] } }

    @Test fun framePointsHoldTheWholeRealBodyAndTheEquipmentAtEveryInstant() {
        val model = MeasuredSkeleton.model
        val s = MeasuredSkeleton.body
        val body = box(clip("""{"t":0}""").let { it.framePoints(s, it.scene()) })
        // El cuerpo de reposo, con las plantas en z = 0 y la pelvis en x = y = 0.
        val dz = -s.joints[s.indexOf("ankle_L")].center.z + 71.4f; val dy = 78.7f
        val low = listOf(model.min.x, model.min.y + dy, model.min.z + dz); val high = listOf(model.max.x, model.max.y + dy, model.max.z + dz)
        for (k in 0..2) {
            assertTrue("${body.toList()} $low", body[k] <= low[k] + 5 && body[k] > low[k] - 90)
            assertTrue("${body.toList()} $high", body[3 + k] >= high[k] - 5 && body[3 + k] < high[k] + 90)
        }

        val press = clips(s).getValue("press")
        val all = box(press.framePoints(s, press.scene()))
        assertTrue("${all.toList()}", all[3] - all[0] >= 2199 && all[5] > 1000 && all[2] > -30)
        // El suelo, tan grande, no cuenta.
        assertTrue("${all.toList()}", all[4] - all[1] < 2400)
    }

    /** Con los postes de la barra de dominadas dentro, el cuerpo se quedaba en un tercio de la vista. */
    @Test fun tallStructuresDoNotShrinkTheBody() {
        val s = MeasuredSkeleton.body
        val all = box(clip("""{"t":0}""", """{"id":"barra","kind":"PULLUP_BAR"},{"id":"polea","kind":"CABLE","attachTo":"hand_R","position":[0,400,0],"params":{"heightMm":1200}}""").let { it.framePoints(s, it.scene()) })
        assertTrue("${all.toList()}", all[3] < 400 && all[0] > -400)
        assertEquals("la barra sí", 2300f, all[5], 1f)
        assertTrue("la polea sí: ${all.toList()}", all[4] >= 399f)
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
        val pin = { t: String, extra: String -> """{"t":$t,"ik":[{"limb":"hand_R","target":"world:-250,-300,1200","orient":"flat"$extra}]}""" }
        val all = ""","pole":[0,1,-1],"dir":[0,-1,0],"fingers":[0,0,1]"""
        for (other in listOf(""","pole":[1,0,0]""", ""","dir":[0,-1,0.1]""", ""","fingers":[0.1,0,1]""")) {
            assertBad("salta", "${pin("0", all)},${pin("0.5", other)},${pin("1", "")}", loop = "loop")
        }
        clip("${pin("0", all)},${pin("0.5", ""","pole":[1,0,0]""")},${pin("1", all)}", loop = "loop")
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

    // --- Simetría ---

    private fun Clip.assertSameAs(o: Clip) {
        val s = MeasuredSkeleton.body
        for (k in 0..10) {
            val a = s.solve(at(durationS * k / 10)); val b = s.solve(o.at(durationS * k / 10))
            for (i in a.indices) for (p in listOf(v(0f, 0f, 0f), v(0f, 900f, 0f))) assertTrue("${s.joints[i].id} $k", distance(a[i].apply(p), b[i].apply(p)) < 0.01f)
        }
    }

    private fun mirrored(keys: String, equipment: String = "", duration: Float = 1f) =
        one("""{"id":"espejo","nameEs":"Espejo","durationS":$duration,"mirror":true,"equipment":[$equipment],"keys":[$keys]}""")

    /** Los clips de muestra a dos manos, escritos solo con el lado derecho, dan lo mismo que enteros. */
    @Test fun mirrorFillsTheLeftSide() {
        for (id in listOf("sentadilla", "press", "dominada", "flexion")) {
            val dto = Json.parseToJsonElement(text).jsonArray.map { it.jsonObject }.first { it.getValue("id").jsonPrimitive.content == id }
            val keys = dto.getValue("keys").jsonArray.map { key ->
                JsonObject(key.jsonObject.mapValues { (name, value) ->
                    when (name) {
                        "angles" -> JsonObject(value.jsonObject.filterKeys { "_L" !in it })
                        "ik" -> JsonArray(value.jsonArray.filter { "_L" !in it.jsonObject.getValue("limb").jsonPrimitive.content })
                        else -> value
                    }
                })
            }
            one(JsonObject(dto + mapOf("keys" to JsonArray(keys), "mirror" to JsonPrimitive(true))).toString()).assertSameAs(clips(MeasuredSkeleton.body).getValue(id))
        }
    }

    @Test fun whatTheLeftSideSaysWinsForTheWholeClip() {
        val c = mirrored(
            """{"t":0,"angles":{"knee_R.flex":20,"hip_R.flex":10},"ik":[{"limb":"hand_R","target":"world:-250,-400,1200"},{"limb":"hand_L","target":"free"}]},
               {"t":1,"angles":{"knee_R.flex":60,"knee_L.flex":30,"hip_R.flex":30,"shoulder_L.abd":40}}""",
        )
        assertEquals(0f, c.at(0f).angle("knee_L", "flex"), 1e-3f)
        assertEquals(30f, c.at(1f).angle("knee_L", "flex"), 1e-3f)
        assertEquals(30f, c.at(1f).angle("hip_L", "flex"), 1e-3f)
        assertEquals(40f, c.at(1f).angle("shoulder_L", "abd"), 1e-3f)
    }

    /** Dos piezas `_R` y `_L` también son pareja. */
    @Test fun mirrorPairsPiecesByTheirId() {
        val steps = """{"id":"cajon_R","kind":"FLAT_BENCH","position":[-300,-300,0]},{"id":"cajon_L","kind":"FLAT_BENCH","position":[300,-300,0]}"""
        val keys = """{"t":0,"root":{"position":[0,0,900]},"ik":[{"limb":"foot_R","target":"cajon_R.top"}]}"""
        mirrored(keys, steps).assertSameAs(clip("""{"t":0,"root":{"position":[0,0,900]},"ik":[{"limb":"foot_R","target":"cajon_R.top"},{"limb":"foot_L","target":"cajon_L.top"}]}""", steps))
    }

    @Test fun ambiguousMirrorsAreRejected() {
        fun bad(expected: String, keys: String, equipment: String = "") {
            val e = assertThrows(expected, AnatomyFormatException::class.java) { mirrored(keys, equipment) }
            assertTrue("«${e.message}» no dice «$expected»", expected in e.message!! && "espejo" in e.message!!)
        }
        bad("nada que copiar", """{"t":0,"angles":{"neck.flex":10}}""")
        bad("knee_L.flex", """{"t":0,"angles":{"knee_L.flex":10,"hip_R.flex":10}}""")
        bad("foot_L", """{"t":0,"ik":[{"limb":"foot_L","target":"world:100,0,0"},{"limb":"hand_R","target":"world:-250,-300,1200"}]}""")
        bad("barra.center", ik("hand_R", "barra.center"), bar)
        bad("hand_R: «world:1,2»", ik("hand_R", "world:1,2"))
        bad("hand_R: pole", ik("hand_R", "world:-250,-300,1200", ""","pole":[1,2]"""))
        bad("centrada", """{"t":0,"root":{"position":[50,0,880]},"ik":[{"limb":"foot_R","target":"world:-100,0,0"}]}""")
        bad("centrada", """{"t":0,"root":{"rotationDeg":[0,0,30]},"ik":[{"limb":"foot_R","target":"world:-100,0,0"}]}""")
        val hold = ik("hand_R", "world:-250,-300,1200")
        bad("mancuerna", hold, """{"id":"mancuerna","kind":"DUMBBELL","attachTo":"hand_R"}""")
        // El material que se agarra también tiene que ser simétrico: si no, la mano izquierda iría a un sitio inventado.
        val grip = ik("hand_R", "barra.grip_R")
        fun barbell(rest: String) = """{"id":"barra","kind":"BARBELL",$rest}"""
        bad("«barra» no está centrada", grip, barbell(""""position":[60,-300,1200]"""))
        bad("«barra» no está centrada", grip, barbell(""""position":[0,-300,1200],"rotationDeg":[0,0,20]"""))
        bad("«barra» no está centrada", """$grip,{"t":1,"move":{"barra":{"position":[80,-300,1200]}}}""", barbell(""""position":[0,-300,1200]"""))
        bad("«barra» va en hand_L", ik("foot_R", "barra.grip_R"), barbell(""""attachTo":"hand_L""""))
        fun boxes(left: String) = """{"id":"cajon_R","kind":"FLAT_BENCH","position":[-300,0,0],"rotationDeg":[0,0,10]},{"id":"cajon_L","kind":"FLAT_BENCH",$left}"""
        val step = ik("foot_R", "cajon_R.top")
        bad("«cajon_R» y «cajon_L»", step, boxes(""""position":[340,0,0],"rotationDeg":[0,0,-10]"""))
        bad("«cajon_R» y «cajon_L»", step, boxes(""""position":[300,0,0],"rotationDeg":[0,0,10]"""))
        bad("«cajon_R» y «cajon_L»", """$step,{"t":1,"move":{"cajon_R":{"position":[-350,0,0]}}}""", boxes(""""position":[300,0,0],"rotationDeg":[0,0,-10]"""))
        mirrored(step, boxes(""""position":[300,0,0],"rotationDeg":[0,0,-10]"""))
        mirrored("""$grip,{"t":1,"move":{"barra":{"position":[0,-300,1400],"rotationDeg":[15,0,0]}}}""", barbell(""""position":[0,-300,1200]"""))
        // De espaldas, o con la pareja puesta, sí se entiende.
        mirrored("""{"t":0,"root":{"rotationDeg":[0,0,180]},"ik":[{"limb":"foot_R","target":"world:100,0,0"}]}""")
        mirrored(hold, """{"id":"a","kind":"DUMBBELL","attachTo":"hand_R"},{"id":"b","kind":"DUMBBELL","attachTo":"hand_L"}""")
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

    @Test fun checkReportsTiltedHandsAndImpossiblePoles() {
        val s = MeasuredSkeleton.body
        // El brazo por delante, la palma al frente y los dedos hacia abajo: no hay muñeca que lo haga.
        val tilt = clip(ik("hand_R", "world:-200,-500,1250", ""","orient":"flat","dir":[0,1,0],"fingers":[0,0,-1]""")).check(s)
        assertTrue("$tilt", tilt.any { "hand_R queda girado" in it && "muñeca" in it })
        assertTrue("$tilt", tilt.none { "mm de su objetivo" in it })
        val foot = clip("""{"t":0,"root":{"position":[0,250,480]},"ik":[{"limb":"foot_R","target":"world:-100,250,0"}]}""").check(s)
        assertTrue("$foot", foot.any { "foot_R queda girado" in it && "tobillo" in it })
        val pole = clip(ik("hand_R", "world:-164,-456,1300", ""","pole":[1,0,1]""")).check(s)
        assertTrue("$pole", pole.any { "hand_R se aparta" in it && "polo" in it })
    }

    /** Seis grados en 1/120 s ya son 720° por segundo: ningún ejercicio va tan deprisa. */
    @Test fun checkReportsJumpsBetweenFrames() {
        val s = MeasuredSkeleton.body
        fun turning(deg: Int) = clip("""{"t":0,"ease":"linear","angles":{"neck.rot":-${deg / 2}}},{"t":0.1,"angles":{"neck.rot":${deg / 2}}}""", duration = .1f).check(s)
        assertEquals(emptyList<String>(), turning(60))
        assertTrue(turning(90).any { "neck salta 7°" in it })
    }

    @Test fun checkLooksForTheFloorUnderTheTrunkAndTheEquipment() {
        val s = MeasuredSkeleton.body
        fun lying(z: Int, turn: Int) = clip("""{"t":0,"root":{"position":[0,0,$z],"rotationDeg":[$turn,0,0]},"angles":{"ankle_L.flex":45,"ankle_R.flex":45}}""").check(s)
        // Tumbado en el suelo boca arriba no es un fallo; 60 mm más abajo, sí.
        assertEquals(emptyList<String>(), lying(105, -90))
        val sunk = lying(45, -90)
        assertTrue("$sunk", sunk.any { "pelvis" in it } && sunk.any { "pecho" in it })

        fun bar(z: Int, turn: Int = 0) = clip("""{"t":0}""", """{"id":"barra","kind":"BARBELL","position":[0,-900,$z],"rotationDeg":[$turn,0,0]}""").check(s)
        // Los discos (radio 225) en el suelo, también girados: cuenta la malla, no su caja.
        assertEquals(emptyList<String>(), bar(225))
        assertEquals(emptyList<String>(), bar(225, 45))
        assertTrue("${bar(200)}", bar(200).any { "barra queda 25 mm bajo el suelo" in it })
        assertEquals(emptyList<String>(), clip("""{"t":0}""", """{"id":"suelo","kind":"FLOOR"},{"id":"rack","kind":"RACK","position":[0,900,0]}""").check(s))
    }

    @Test fun poseNeedsTheClipsOwnEquipment() {
        val c = clip("""{"t":0}""", bar)
        assertThrows(IllegalArgumentException::class.java) { c.poseAt(0f, MeasuredSkeleton.body, EquipmentScene(emptyList())) }
    }

    @Test fun shippedClipsAreValid() {
        for (s in MeasuredSkeleton.all) {
            val shipped = parseClips(File("src/main/assets/exercise_clips.json").readText(), s)
            assertTrue(shipped.size >= 4)
            for (clip in shipped) assertEquals(emptyList<String>(), clip.check(s))
        }
    }

    /** Desde dónde se mira al empezar: lo dice el clip; sin decirlo, de frente y un poco de lado. */
    @Test fun viewIsReadAndChecked() {
        fun view(v: String) = one("""{"id":"v","nameEs":"V","durationS":1,$v"keys":[{"t":0}]}""").view
        assertEquals(ViewDto(-140f, 12f), view(""""view":{"yawDeg":-140,"pitchDeg":12},"""))
        assertEquals(ViewDto(), view(""))
        for (wrong in listOf("""{"yawDeg":200}""", """{"pitchDeg":85}""")) {
            assertTrue("view" in assertThrows(AnatomyFormatException::class.java) { view(""""view":$wrong,""") }.message!!)
        }
    }

    @Test fun contactsAreReadAndChecked() {
        fun contacts(c: String) = one("""{"id":"malo","nameEs":"M","durationS":1,"equipment":[$bar],"contacts":[$c],"keys":[{"t":0}]}""").contacts
        assertEquals(listOf(ContactDto("barra", listOf("thoracic"), 8f)), contacts("""{"piece":"barra","body":["thoracic"],"mm":8}"""))
        for ((wrong, word) in listOf(
            """{"piece":"disco","body":["thoracic"]}""" to "disco", """{"piece":"barra","body":["pecho"]}""" to "pecho",
            """{"piece":"barra","body":[]}""" to "parte del cuerpo", """{"piece":"barra","body":["neck"],"mm":13}""" to "mm",
        )) assertTrue(wrong, word in assertThrows(wrong, AnatomyFormatException::class.java) { contacts(wrong) }.message!!)
    }

    /** La dominada de la primera versión: la muñeca topa con su límite y el codo salta adelante y atrás a mitad de subida. */
    @Test fun checkReportsAnElbowThatGoesBackAndForth() {
        val s = MeasuredSkeleton.model.skeleton
        fun pull(grip: Int, end: String) = parseClips("""[{"id":"tirón","nameEs":"T","durationS":1.5,"mirror":true,
            "equipment":[{"id":"barra","kind":"PULLUP_BAR","params":{"gripMm":$grip}}],"keys":[
            {"t":0,"root":{"position":[0,20,1184]},"angles":{"scapula_R.uprot":55},"ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-1,0,-0.6]}]},
            {"t":1.5,"root":{"position":[0,45,1715],"rotationDeg":[-14,0,0]},"angles":{"scapula_R.uprot":15}$end}]}]""", s).single().check(s)
        val bad = pull(300, "")
        assertTrue("$bad", bad.any { "codo de hand_R va y viene" in it })
        val end = ""","ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-0.6,0,-1]}]"""
        val fast = pull(300, end)
        assertTrue("$fast", fast.any { "codo de hand_R va a" in it && "mm/s" in it })
        val good = pull(340, end)
        assertTrue("$good", good.none { "va y viene" in it || "mm/s" in it })
    }

    private fun arm(flex: Int, turn: Int = 0) = """"root":{"position":[0,0,1500],"rotationDeg":[$turn,0,0]},"angles":{"shoulder_R.flex":$flex}"""

    private fun swing(vararg keys: String) = MeasuredSkeleton.model.skeleton.let { s ->
        parseClips("""[{"id":"v","nameEs":"V","durationS":${keys.size - 1},"keys":[${keys.withIndex().joinToString { (i, a) -> """{"t":$i,$a}""" }}]}]""", s)
            .single().check(s).filter { "va y viene" in it }
    }

    /** El vaivén repartido: una vuelta en cada tramo, ninguna en el fotograma de en medio. También en un brazo puesto con ángulos. */
    @Test fun reversalsAreCountedOverTheWholePath() {
        // Subir el brazo de abajo a arriba por delante lleva el codo hacia delante y lo devuelve (una vuelta en y): eso vale.
        assertEquals(emptyList<String>(), swing(arm(0), arm(100)))
        // De −40° a 220° (160 del hombro y 60 del cuerpo) sin parar en ningún extremo: en altura, abajo (0°) y arriba (180°), una en cada tramo.
        val split = swing(arm(-40), arm(60), arm(160, turn = -60))
        assertTrue("$split", split.any { "codo de hand_R va y viene 2 veces" in it })
        // Ir y volver con el cambio de sentido en el fotograma es del autor.
        assertEquals(emptyList<String>(), swing(arm(0), arm(120), arm(0), arm(120)))
    }

    /** De frente y con signo: hacia fuera es positivo en los dos lados. Con `toes` y `pole` cada uno va por su cuenta. */
    @Test fun toesAndKneeAreMeasuredFromTheFront() {
        val s = MeasuredSkeleton.model.skeleton
        fun turn(pole: String, toes: String = "") = parseClips("""[{"id":"pie","nameEs":"P","durationS":1,"mirror":true,"keys":[
            {"t":0,"root":{"position":[0,0,700]},"ik":[{"limb":"foot_R","target":"world:-87,-60,0","pole":$pole$toes}]}]}]""", s).single().toesOutsideKnee(s)
        val ahead = turn("[0,-1,0]"); val out = turn("[-0.7,-1,0]")
        assertEquals(setOf(Limb.FOOT_L, Limb.FOOT_R), ahead.keys)
        assertEquals("simétrico", ahead.getValue(Limb.FOOT_L).toesDeg, ahead.getValue(Limb.FOOT_R).toesDeg, 0.1f)
        assertEquals(0f, ahead.getValue(Limb.FOOT_R).kneeDeg, 3f)
        assertEquals(35f, out.getValue(Limb.FOOT_R).kneeDeg, 4f)
        assertEquals("sin toes, la punta va con la rodilla", 0f, ahead.getValue(Limb.FOOT_R).outsideKneeDeg, 3f)
        val apart = turn("[0,-1,0]", ""","toes":[-0.364,-1,0]""")
        for (limb in apart.keys) assertEquals("$limb", 20f, apart.getValue(limb).outsideKneeDeg, 3f)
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
