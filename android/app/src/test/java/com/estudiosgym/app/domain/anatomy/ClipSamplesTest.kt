package com.estudiosgym.app.domain.anatomy

import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los cuatro clips de muestra, sobre el cuerpo de verdad (`anatomy.bin`). Las medidas salen de la piel ya movida y no de
 * [Clip.check], que no sabe si el cuerpo atraviesa el material.
 */
class ClipSamplesTest {
    private val model = MeasuredSkeleton.model
    private val skeleton = model.skeleton
    private val clips = parseClips(File("src/main/assets/exercise_clips.json").readText(), skeleton).associateBy { it.id }

    private class Moment(val at: Float, val pose: BodyPose, val gear: EquipmentScene, val bones: FloatArray)

    private fun moments(clip: Clip, count: Int = INSTANTS): Sequence<Moment> {
        return (0 until count).asSequence().map { i ->
            val t = clip.durationS * i / (count - 1)
            val gear = clip.scene() // uno por momento: poseAt lo mueve
            val pose = clip.poseAt(t, skeleton, gear)
            Moment(t, pose, gear, FloatArray(skeleton.joints.size * FLOATS_PER_JOINT).also { skeleton.solveInto(pose, it) })
        }
    }

    private fun Moment.skin(id: String): FloatArray {
        val piece = model.byId(id)!!
        return skinAll(model.positions(piece), model.segmentIndices(piece), model.segmentWeights(piece), bones)
    }

    private fun Moment.joint(id: String): Vec3 = skeleton.indexOf(id).let { skeleton.solve(pose)[it].apply(skeleton.joints[it].center) }

    private fun lowest(p: FloatArray) = (2 until p.size step 3).minOf { p[it] }

    /** Lo que separa el eje de una barra a lo largo de x de lo más cercano de unas piezas (en el ancho del tronco). */
    private fun Moment.fromBar(bar: String, vararg pieces: String): Float {
        val c = gear.point("$bar.center")
        return pieces.minOf { id -> skin(id).let { p -> (p.indices step 3).minOf { hypot(p[it + 1] - c.y, p[it + 2] - c.z) } } }
    }

    @Test fun theFourSamplesAreThere() {
        assertEquals(setOf("sentadilla-barra", "press-banca-barra", "dominada-pronacion", "remo-mancuerna-una-mano"), clips.keys)
    }

    @Test fun jointsStayWithinTheirLimits() {
        for (clip in clips.values) for (m in moments(clip)) assertEquals("${clip.id} ${m.at}", emptyList<String>(), skeleton.checkLimits(m.pose))
    }

    @Test fun feetStayAboveTheFloor() {
        for (clip in clips.values) for (m in moments(clip)) for (side in listOf("R", "L")) {
            val low = lowest(m.skin("foot_bones_$side"))
            assertTrue("${clip.id} t=${m.at}: el pie $side baja a $low mm", low > -5f)
        }
    }

    @Test fun handsStayOnTheirGrips() {
        fun check(id: String, limb: Limb, point: String, contact: String = "grip", mm: Double = 28.0) {
            for (m in moments(clips.getValue(id))) {
                val off = MeasuredSkeleton.distance(MeasuredSkeleton.contact(skeleton, m.pose, limb, contact, mm), m.gear.point(point))
                assertTrue("$id t=${m.at}: ${limb.id} a $off mm de $point", off < 2f)
            }
        }
        for ((id, mm) in mapOf("sentadilla-barra" to 28.0, "press-banca-barra" to 28.0, "dominada-pronacion" to 32.0)) {
            check(id, Limb.HAND_R, "barra.grip_R", mm = mm)
            check(id, Limb.HAND_L, "barra.grip_L", mm = mm)
        }
        check("remo-mancuerna-una-mano", Limb.HAND_L, "banco.head", "palm")
        check("remo-mancuerna-una-mano", Limb.HAND_R, "mancuerna.grip", mm = 30.0)
    }

    /**
     * El criterio de la piel (§4.3.2) en 31 instantes. Si falla solo por los pesos de `anatomy.bin`, se arreglan los pesos: ni el
     * margen ni el recorrido.
     */
    @Test fun theSkinKeepsItsShape() {
        val failures = clips.values.flatMap { clip ->
            moments(clip).flatMap { m -> edgeStretch(model, m.pose).violations.map { "${clip.id} t=%.2f $it".format(m.at) } }
        }
        assertTrue("fuera de margen (${failures.size}):\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    /** La piel no se mete en el material (ni en el suelo) más que donde el clip lo dice. */
    @Test fun skinStaysOutOfTheGear() {
        val found = clips.values.flatMap { clip -> skinInGear(model, clip).map { clip.id to it } }
        println(found.joinToString("\n") { (id, o) -> "$id $o" })
        val bad = found.filter { !it.second.ok }
        assertTrue("la piel entra en el material:\n${bad.joinToString("\n") { (id, o) -> "$id $o" }}", bad.isEmpty())
    }

    /** El remo de la primera versión: la mancuerna subía por dentro del muslo. Ni declarándolo se perdona. */
    @Test fun aDumbbellThroughTheThighIsFound() {
        fun row(contacts: String) = skinInGear(model, parseClips("""[{"id":"r","nameEs":"R","durationS":1.2,"contacts":[$contacts],
            "equipment":[{"id":"mancuerna","kind":"DUMBBELL","attachTo":"hand_R"}],"keys":[
            {"t":0,"root":{"position":[0,0,790],"rotationDeg":[74,0,0]},"ik":[{"limb":"foot_R","target":"world:-160,-60,0","pole":[-0.2,-1,0]},
             {"limb":"hand_R","target":"world:-190,-490,370","orient":"over","dir":[0,-1,0],"pole":[-0.2,0.6,1]}]},
            {"t":1.2,"ik":[{"limb":"hand_R","target":"world:-205,-210,735"}]}]}]""", skeleton).single())
        val thigh = row("").filter { it.joint == "hip_R" }
        assertTrue("$thigh", thigh.single().let { it.piece == "mancuerna" && "quadriceps" in it.muscle && it.mm > 25f && !it.ok })
        assertTrue("ni declarándolo", row("""{"piece":"mancuerna","body":["hip_R"],"mm":12}""").single { it.joint == "hip_R" }.let { !it.ok })
        assertTrue("la mano que la agarra sí puede", row("").filter { it.joint == "wrist_R" }.all { it.ok })
    }

    /** Un cuerpo quieto con una pieza sujeta a una articulación. */
    private fun still(gear: String, contacts: String = "", angles: String = "", root: String = "\"position\":[0,0,881]") = skinInGear(model, parseClips("""[{"id":"q","nameEs":"Q",
        "durationS":1,"equipment":[$gear],"contacts":[$contacts],"keys":[{"t":0,"root":{$root},"angles":{$angles}}]}]""", skeleton).single(), 2)

    private fun bar(joint: String, y: Int, z: Int, turn: String = "[0,0,0]") = """{"id":"barra","kind":"BARBELL","attachTo":"$joint","position":[0,$y,$z],"rotationDeg":$turn}"""

    /** Una barra tiene 14 mm de radio: declarar el contacto no puede tapar que atraviese el cuerpo, por ningún sitio. */
    @Test fun aBarThroughTheBodyFailsEvenIfDeclared() {
        val touching = """{"piece":"barra","body":["thoracic","lumbar","neck","scapula_R","scapula_L","shoulder_R","shoulder_L","root","hip_R","hip_L"],"mm":12}"""
        for (y in -100..60 step 20) {
            val chest = still(bar("thoracic", y, 150), touching)
            assertTrue("pecho, y = $y: $chest", chest.any { it.joint == "thoracic" && !it.ok })
        }
        for (y in -80..20 step 20) assertTrue("vientre, y = $y", still(bar("root", y, 60), touching).any { it.joint == "root" && !it.ok })
    }

    @Test fun gearThatRestsOnTheBodyPassesWhenDeclared() {
        val traps = """{"piece":"barra","body":["thoracic","scapula_R","scapula_L"]}"""
        val hips = """{"piece":"barra","body":["root","hip_R","hip_L"]}"""
        val seated = "\"hip_R.flex\":90,\"hip_L.flex\":90,\"knee_R.flex\":90,\"knee_L.flex\":90"
        val bench = """{"id":"banco","kind":"FLAT_BENCH"}"""
        val back = """{"piece":"banco","body":["thoracic","scapula_R","scapula_L","root","lumbar","neck","shoulder_R","shoulder_L"]}"""
        fun lying(z: Int) = still(bench, back, seated, "\"position\":[0,-240,$z],\"rotationDeg\":[-90,0,0]").filter { "hip" !in it.joint && "knee" !in it.joint }
        for ((what, found) in listOf(
            "trapecio" to still(bar("thoracic", 104, 265), traps, "\"thoracic.flex\":10"),
            "ingle" to still(bar("root", -140, 57), hips, seated), "pelvis" to still(bar("root", -120, 40), hips),
            "espalda" to lying(535),
        )) {
            assertTrue("$what: $found", found.any { it.piece in setOf("barra", "banco") } && found.all { it.ok })
        }
        assertTrue("sin declararlo no pasa", still(bar("thoracic", 104, 265), "", "\"thoracic.flex\":10").any { !it.ok })
        assertTrue("la espalda hundida en el banco", lying(515).any { !it.ok })
    }

    /** A la mano que agarra se le perdona la palma y los dedos, no que la pieza le cruce la muñeca o el antebrazo. */
    @Test fun aGripGoesThroughThePalmOnly() {
        val held = still(bar("hand_R", 0, 0)).filter { it.joint.endsWith("_R") } // la otra mano no la agarra
        assertTrue("$held", held.all { it.ok })
        for (z in listOf(70, 100, 200)) assertTrue("a $z mm del agarre", still(bar("hand_R", 0, z)).any { !it.ok && it.joint.endsWith("_R") })
        val along = still("""{"id":"mancuerna","kind":"DUMBBELL","attachTo":"hand_R","rotationDeg":[0,90,0]}""")
        assertTrue("a lo largo del antebrazo: $along", along.any { !it.ok })
    }

    /** En la sentadilla y en el press, los pies abiertos y la rodilla sobre la línea del pie en todo el recorrido. */
    @Test fun kneesStayOverTheToes() {
        for (id in listOf("sentadilla-barra", "press-banca-barra")) for (m in moments(clips.getValue(id))) for (side in listOf("R", "L")) {
            val out = if (side == "R") -1f else 1f
            val ankle = m.joint("ankle_$side"); val knee = m.joint("knee_$side"); val toe = MeasuredSkeleton.contact(skeleton, m.pose, Limb.of("foot_$side")!!, "toe")
            val toes = Math.toDegrees(kotlin.math.atan2(((toe.x - ankle.x) * out).toDouble(), (ankle.y - toe.y).toDouble()))
            assertTrue("$id t=${m.at} $side: punta a $toes°", toes in 15.0..30.0)
            // La rodilla nunca por dentro de la recta de la cadera al tobillo y, doblada, encima de la línea del pie.
            val hip = m.joint("hip_$side"); val s = (knee.z - ankle.z) / (hip.z - ankle.z)
            if (hip.z > knee.z + 50) assertTrue("$id t=${m.at} $side: rodilla metida", (knee.x - (ankle.x + (hip.x - ankle.x) * s)) * out > -5f)
            if (m.pose.angles.filter { it.joint == "knee_$side" }.sumOf { it.deg.toDouble() } < 60) continue
            // A la altura de la rodilla, por dónde pasa la línea del pie vista desde arriba.
            val line = ankle.x + (toe.x - ankle.x) * (knee.y - ankle.y) / (toe.y - ankle.y)
            assertTrue("$id t=${m.at} $side: la rodilla se aparta ${(knee.x - line) * out} mm del pie", kotlin.math.abs(knee.x - line) < 35f)
        }
        for (clip in clips.values) for (turn in clip.toesOutsideKnee(skeleton).values) {
            println("${clip.id} ${turn.limb.id}: punta %.0f°, rodilla %.0f°, diferencia %.0f°, rodilla %.0f mm fuera".format(turn.toesDeg, turn.kneeDeg, turn.outsideKneeDeg, turn.kneeOutsideMm))
        }
    }

    // --- La técnica (los pasos de la ficha de cada ejercicio) ---

    @Test fun squatRestsOnTheTrapeziusAndGoesDownToHorizontalThighs() {
        val all = moments(clips.getValue("sentadilla-barra")).toList()
        for (m in all) {
            val gap = m.fromBar("barra", "traps_mid_R", "traps_mid_L", "traps_upper_R", "traps_upper_L") - BAR_RADIUS
            assertTrue("t=${m.at}: la barra está a $gap mm del trapecio", gap in -3f..15f)
            // La barra se queda encima del medio del pie.
            assertTrue("t=${m.at}: barra en y = ${m.gear.point("barra.center").y}", m.gear.point("barra.center").y in -130f..40f)
        }
        val bottom = all.last()
        assertEquals("muslos casi horizontales", bottom.joint("knee_R").z, bottom.joint("hip_R").z, 80f)
        assertTrue(all.first().joint("hip_R").z > 850f)
    }

    @Test fun benchPressKeepsBackAndHeadOnTheBenchAndTouchesTheChest() {
        val all = moments(clips.getValue("press-banca-barra")).toList()
        for (m in all) {
            val top = m.gear.point("banco.top").z
            for (id in listOf("skull_C", "traps_mid_R", "glute_max_R")) {
                assertEquals("t=${m.at}: $id sobre el banco", 0f, lowest(m.skin(id)) - top, 12f)
            }
            val gap = m.fromBar("barra", "chest_mid_R", "chest_mid_L", "sternum_C") - BAR_RADIUS
            assertTrue("t=${m.at}: la barra se mete $gap mm en el pecho", gap > -2f)
        }
        val up = all.first(); val down = all.last()
        assertEquals("arriba, encima de los hombros", up.joint("shoulder_R").y, up.gear.point("barra.center").y, 30f)
        assertTrue("abajo toca el pecho", down.fromBar("barra", "chest_mid_R", "chest_mid_L", "sternum_C") - BAR_RADIUS < 15f)
        val elbow = down.joint("elbow_R"); val wrist = down.joint("wrist_R")
        assertTrue("antebrazo vertical", hypot(elbow.x - wrist.x, elbow.y - wrist.y) < 50f)
    }

    @Test fun pullUpStartsHangingAndEndsWithTheChinOverTheBar() {
        val all = moments(clips.getValue("dominada-pronacion")).toList()
        for (m in all) assertTrue("t=${m.at}: la barra toca la cabeza o el tronco", m.fromBar("barra", "skull_C", "mandible_C", "sternum_C", "chest_upper_R") > 40f)
        val angles = all.first().pose.angles.first { it.joint == "elbow_R" && it.axis == "flex" }
        assertTrue("cuelga con los brazos rectos: ${angles.deg}°", angles.deg < 5f)
        // Antes de doblar los codos, los hombros bajan: se alejan de las orejas con los brazos todavía rectos.
        fun shrug(m: Moment) = m.joint("shoulder_R").z - m.joint("neck").z
        val set = all.filter { m -> m.pose.angles.first { it.joint == "elbow_R" && it.axis == "flex" }.deg < 10f }
        assertTrue("los hombros bajan solo ${shrug(all.first()) - shrug(set.last())} mm", shrug(all.first()) - shrug(set.last()) > 30f)
        assertTrue("la barbilla pasa la barra", lowest(all.last().skin("mandible_C")) > all.last().gear.point("barra.center").z)
    }

    @Test fun rowBringsTheDumbbellFromUnderTheShoulderToTheWaist() {
        val all = moments(clips.getValue("remo-mancuerna-una-mano")).toList()
        for (m in all) {
            val lean = m.joint("shoulder_R").let { s -> val h = m.joint("hip_R"); Math.toDegrees(kotlin.math.atan2((s.z - h.z).toDouble(), (h.y - s.y).toDouble())) }
            assertTrue("t=${m.at}: tronco a $lean° del suelo", lean in 0.0..25.0)
        }
        val down = all.first(); val up = all.last()
        assertEquals("cuelga bajo el hombro", down.joint("shoulder_R").y, down.gear.point("mancuerna.grip").y, 40f)
        assertTrue("empieza con el brazo recto", down.pose.angles.first { it.joint == "elbow_R" && it.axis == "flex" }.deg < 5f)
        for (m in all) {
            val support = m.pose.angles.first { it.joint == "elbow_L" && it.axis == "flex" }.deg
            assertTrue("t=${m.at}: el brazo de apoyo está doblado $support°", support < 6f)
        }
        assertTrue("el codo pasa del tronco", up.joint("elbow_R").z > up.joint("shoulder_R").z)
        assertTrue("acaba en la cintura", up.gear.point("mancuerna.grip").y in -260f..-120f)
    }

    private companion object {
        const val INSTANTS = 31
        const val BAR_RADIUS = 14f
    }
}
