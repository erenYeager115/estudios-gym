package com.estudiosgym.app.domain.anatomy

import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de [MOVEMENTS], [anglesAt] y [poseAt]: contrato, recorrido de libro y direcciones sobre el esqueleto real. La
 * deformación de la piel se comprueba en `SkinStretchTest`.
 */
class MovementsTest {

    // Compartidos entre pruebas (parsear el modelo es lo más lento).
    private companion object {
        val model by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }
        val skeleton by lazy { model.skeleton }
        val info by lazy { parseMuscleInfo(File("src/main/assets/anatomy_es.json").readText()) }
    }

    private fun mid(id: String) = MOVEMENTS.getValue(id)

    // --- contrato ---

    @Test fun movementsAreExactlyTheMovementIds() {
        assertEquals(MOVEMENT_IDS, MOVEMENTS.keys)
        assertEquals(28, MOVEMENTS.size)
        for ((key, m) in MOVEMENTS) assertEquals(key, m.id)
    }

    /** Todos los instantes caben en los límites de goniometría del esqueleto (y los ejes existen: si no, lanza). */
    @Test fun everyMovementStaysInsideTheLimits() {
        for (m in MOVEMENTS.values) {
            assertTrue("${m.id}: sin movimiento", m.move.isNotEmpty())
            for (i in 0..10) assertEquals("${m.id} t=${i / 10f}", emptyList<String>(), skeleton.checkLimits(poseAt(m, i / 10f)))
            for (j in m.reach) assertTrue("${m.id}: reach «$j» no existe", skeleton.indexOf("${j}_R") >= 0)
        }
    }

    @Test fun holdAndMoveNeverShareAnAxis() {
        for (m in MOVEMENTS.values) {
            val held = m.hold.map { it.joint to it.axis }
            for (r in m.move) assertTrue("${m.id}: ${r.joint}/${r.axis} está en hold y en move", (r.joint to r.axis) !in held)
            assertEquals("${m.id}: eje repetido en move", m.move.size, m.move.map { it.joint to it.axis }.toSet().size)
        }
    }

    @Test fun anglesAtGivesHoldPlusInterpolatedMove() {
        val m = Movement(
            "x",
            hold = listOf(JointAngle("elbow", "flex", 90f)),
            move = listOf(JointRotation("shoulder", "abd", 90f, 0f), JointRotation("shoulder", "flex", 10f, 50f)),
        )
        fun List<JointAngle>.deg(joint: String, axis: String) = single { it.joint == joint && it.axis == axis }.deg
        val a0 = anglesAt(m, 0f)
        assertEquals(3, a0.size)
        assertEquals(90f, a0.deg("elbow", "flex"), 1e-5f)
        assertEquals(90f, a0.deg("shoulder", "abd"), 1e-5f)
        assertEquals(10f, a0.deg("shoulder", "flex"), 1e-5f)
        val a1 = anglesAt(m, 1f)
        assertEquals(0f, a1.deg("shoulder", "abd"), 1e-5f)
        assertEquals(50f, a1.deg("shoulder", "flex"), 1e-5f)
        assertEquals(90f, a1.deg("elbow", "flex"), 1e-5f)
        val half = anglesAt(m, 0.5f)
        assertEquals(45f, half.deg("shoulder", "abd"), 1e-4f)
        assertEquals(30f, half.deg("shoulder", "flex"), 1e-4f)
    }

    @Test fun lateRotationsHappenMostlyAtTheEnd() {
        val m = Movement("x", emptyList(), listOf(JointRotation("shoulder", "abd", 10f, 50f, late = true)))
        for ((t, deg) in listOf(0f to 10f, 0.5f to 15f, 1f to 50f)) assertEquals(deg, anglesAt(m, t).single().deg, 1e-4f)
    }

    @Test fun anglesAtClampsTAndIgnoresNaN() {
        val m = Movement("x", emptyList(), listOf(JointRotation("elbow", "flex", 0f, 100f)))
        assertEquals(0f, anglesAt(m, -3f).single().deg, 1e-5f)
        assertEquals(100f, anglesAt(m, 7f).single().deg, 1e-5f)
        assertEquals(0f, anglesAt(m, Float.NaN).single().deg, 1e-5f)
    }

    @Test fun everyMovementInterpolatesMonotonicallyFromItsStartToItsEnd() {
        for (m in MOVEMENTS.values) for ((k, r) in m.move.withIndex()) {
            var previous = r.fromDeg
            for (i in 0..10) {
                val a = anglesAt(m, i / 10f).first { it.joint == r.joint && it.axis == r.axis }
                if (r.toDeg >= r.fromDeg) assertTrue("${m.id}[$k] baja en $i", a.deg >= previous - 1e-4f)
                else assertTrue("${m.id}[$k] sube en $i", a.deg <= previous + 1e-4f)
                previous = a.deg
            }
            assertEquals(r.toDeg, previous, 1e-4f)
        }
    }

    @Test fun loopGoesUpAndDownOverOneCycleWithEasedEnds() {
        assertEquals(0f, loopT(0f), 1e-6f)
        assertEquals(1f, loopT(MOVEMENT_CYCLE_SECONDS / 2), 1e-6f)
        assertEquals(0f, loopT(MOVEMENT_CYCLE_SECONDS), 1e-5f)
        assertEquals(0.5f, loopT(MOVEMENT_CYCLE_SECONDS / 4), 1e-5f) // smoothstep(0,5) = 0,5
        // Sube sin bajar en la primera mitad y baja sin subir en la segunda; es simétrica.
        var previous = 0f
        for (i in 0..60) {
            val t = loopT(i * MOVEMENT_CYCLE_SECONDS / 120f)
            assertTrue(t in 0f..1f && t >= previous - 1e-6f)
            previous = t
        }
        for (i in 0..60) assertEquals(loopT(i * MOVEMENT_CYCLE_SECONDS / 120f), loopT(MOVEMENT_CYCLE_SECONDS - i * MOVEMENT_CYCLE_SECONDS / 120f), 1e-4f)
        // Frena en los extremos: cerca de 0 y de 1 casi no cambia.
        assertTrue(loopT(0.05f) < 0.01f)
        assertTrue(loopT(MOVEMENT_CYCLE_SECONDS / 2 - 0.05f) > 0.99f)
        // Varios ciclos, tiempos raros.
        assertEquals(loopT(0.7f), loopT(0.7f + 5 * MOVEMENT_CYCLE_SECONDS), 1e-3f)
        assertEquals(0f, loopT(Float.NaN), 0f)
        assertEquals(0f, loopT(Float.POSITIVE_INFINITY), 0f)
        assertTrue(loopT(-0.3f) in 0f..1f)
    }

    // --- recorrido de libro ---

    /** Lo que se mueve en total: se suman los tramos de la cadena (escápula y hombro, lumbar y tórax), sin lo que solo acompaña. */
    private fun usedExtent(m: Movement) = m.move.filter { !it.accompanies }.sumOf { abs(it.toDeg - it.fromDeg).toDouble() }.toFloat()

    @Test fun everyMovementReachesTheBookRange() {
        assertEquals(MOVEMENT_IDS, BOOK_RANGE_DEG.keys)
        for (m in MOVEMENTS.values) {
            val book = BOOK_RANGE_DEG.getValue(m.id)
            assertTrue("${m.id}: ${usedExtent(m)}° de $book°", usedExtent(m) >= book - 1e-3f)
        }
        // Escritas a mano, para que no se cumpla recortando la tabla.
        val expected = mapOf(
            "shoulder-flexion" to 180f, "shoulder-abduction" to 180f, "elbow-flexion" to 150f, "elbow-extension" to 150f,
            "hip-flexion" to 120f, "knee-flexion" to 135f, "knee-extension" to 135f, "trunk-flexion" to 80f, "wrist-flexion" to 80f,
        )
        for ((id, deg) in expected) assertEquals(id, deg, BOOK_RANGE_DEG.getValue(id), 0f)
    }

    /**
     * Dónde empieza y acaba cada movimiento, contado desde la postura neutra (de pie, brazos colgando) y con su signo. Que el
     * recorrido mida lo del libro no basta: puede estar al lado equivocado del neutro.
     */
    @Test fun everyMovementStartsAndEndsOnTheRightSideOfNeutral() {
        fun one(joint: String, axis: String, from: Float, to: Float) = listOf(joint to axis) to (from to to)
        fun spine(axis: String, to: Float) = listOf("lumbar" to axis, "thoracic" to axis) to (0f to to)
        val expected = mapOf(
            "shoulder-extension" to one("shoulder_R", "flex", 0f, -60f), "shoulder-adduction" to (listOf("scapula_R" to "uprot", "shoulder_R" to "abd") to (90f to 0f)),
            "shoulder-internal-rotation" to one("shoulder_R", "rot", 0f, -70f), "shoulder-external-rotation" to one("shoulder_R", "rot", 0f, 90f),
            // Con el brazo a 90° de flexión: 0 = al frente, 90 = justo al lado. El libro cuenta los dos desde el lado.
            "shoulder-horizontal-adduction" to one("shoulder_R", "abd", 90f, -40f), "shoulder-horizontal-abduction" to one("shoulder_R", "abd", 0f, 135f),
            "scapula-retraction" to one("scapula_R", "retr", 0f, 15f), "scapula-protraction" to one("scapula_R", "retr", 0f, -20f),
            "scapula-elevation" to one("scapula_R", "elev", 0f, 30f), "scapula-depression" to one("scapula_R", "elev", 15f, -15f),
            "elbow-flexion" to one("elbow_R", "flex", 0f, 150f), "elbow-extension" to one("elbow_R", "flex", 150f, 0f),
            "wrist-flexion" to one("wrist_R", "flex", 0f, 80f), "wrist-extension" to one("wrist_R", "flex", 0f, -70f),
            "trunk-flexion" to spine("flex", 80f), "trunk-extension" to spine("flex", -30f), "trunk-lateral-flexion" to spine("abd", 35f), "trunk-rotation" to spine("rot", 45f),
            "hip-flexion" to one("hip_R", "flex", 0f, 120f), "hip-extension" to one("hip_R", "flex", 0f, -30f),
            "hip-abduction" to one("hip_R", "abd", 0f, 45f), "hip-adduction" to one("hip_R", "abd", 30f, -30f), "hip-external-rotation" to one("hip_R", "rot", 0f, 45f),
            "knee-flexion" to one("knee_R", "flex", 0f, 135f), "knee-extension" to one("knee_R", "flex", 135f, 0f), "ankle-plantarflexion" to one("ankle_R", "flex", 0f, 50f),
        )
        // Los dos de levantar el brazo no van por la suma de ángulos sino por hacia dónde acaba apuntando: `raisedArmsPointStraightUp`.
        assertEquals(MOVEMENT_IDS - setOf("shoulder-flexion", "shoulder-abduction"), expected.keys)
        for ((id, e) in expected) for ((t, deg) in listOf(0f to e.second.first, 1f to e.second.second)) {
            val total = poseAt(mid(id), t).angles.filter { (it.joint to it.axis) in e.first }.sumOf { it.deg.toDouble() }
            assertEquals("$id t=$t", deg.toDouble(), total, 1e-3)
        }
    }

    /** La escápula pone 60° como mucho y la retracción no pasa de 15°: más que eso rompe la piel. */
    @Test fun theScapulaKeepsToItsShare() {
        for (m in MOVEMENTS.values) for (i in 0..10) {
            val a = poseAt(m, i / 10f).angles
            fun deg(axis: String) = a.filter { it.joint == "scapula_R" && it.axis == axis }.sumOf { it.deg.toDouble() }
            assertTrue("${m.id}: escápula", deg("uprot") <= 60.0 + 1e-3)
            assertTrue("${m.id}: retracción", deg("retr") <= 15.0)
        }
    }

    private fun armTilt(m: Movement, t: Float): Double {
        val s = shoulder.at(m, t); val e = elbow.at(m, t)
        return Math.toDegrees(kotlin.math.acos(((e.z - s.z) / dist(s, e)).toDouble()))
    }

    /** El brazo sube siempre, sin tirones, por delante (flexión) o por el lado (abducción): no solo acaba bien. */
    @Test fun raisedArmsGoUpSteadilyInTheirPlane() {
        for (id in listOf("shoulder-flexion", "shoulder-abduction")) {
            val m = mid(id)
            for (i in 1..20) {
                val step = armTilt(m, (i - 1) / 20f) - armTilt(m, i / 20f)
                assertTrue("$id t=${i / 20f}: sube $step°", step in 2.0..13.0)
            }
            for (i in 3..8) { // con el brazo ya separado del cuerpo y aún no vertical
                val s = shoulder.at(m, i / 10f); val e = elbow.at(m, i / 10f)
                val forward = s.y - e.y; val out = s.x - e.x
                if (id == "shoulder-flexion") assertTrue("$id t=${i / 10f}: delante $forward, fuera $out", forward > 2 * out)
                else assertTrue("$id t=${i / 10f}: fuera $out, delante $forward", out > 1.5f * abs(forward))
            }
        }
    }

    /** La pierna que cruza no atraviesa la otra, que espera apartada. */
    @Test fun adductedLegDoesNotRunIntoTheOther() {
        val m = mid("hip-adduction")
        for (i in 0..10) {
            val d = skeleton.solve(poseAt(m, i / 10f))
            fun at(joint: String): Vec3 { val j = skeleton.joints[skeleton.indexOf(joint)]; return d[skeleton.indexOf(j.parent!!)].apply(j.center) }
            for (joint in listOf("hip", "knee", "ankle")) {
                val gap = at("${joint}_L").x - at("${joint}_R").x
                assertTrue("t=${i / 10f} $joint: $gap mm", gap > 120f)
            }
        }
    }

    /** Con los brazos arriba del todo el brazo queda casi vertical y las manos no se cruzan delante de la cara. */
    @Test fun raisedArmsPointStraightUp() {
        for (id in listOf("shoulder-flexion", "shoulder-abduction")) {
            val w = wrist.at(mid(id), 1f)
            val tilt = armTilt(mid(id), 1f)
            println("$id: brazo a $tilt° de la vertical; muñeca $w")
            assertTrue("$id: el brazo queda a $tilt° de la vertical", tilt <= 10.0)
            assertTrue("$id: la muñeca derecha queda en x = ${w.x}", w.x < -90f)
        }
    }

    /** Los dos lados hacen lo mismo: cada articulación con lado va con el mismo ángulo a derecha e izquierda. */
    @Test fun bothSidesMoveAlike() {
        for (m in MOVEMENTS.values) {
            val a = poseAt(m, 0.7f).angles
            fun of(side: String) = a.filter { it.joint.endsWith(side) }.map { Triple(it.joint.dropLast(2), it.axis, it.deg) }
            if (m.id == "hip-adduction") continue // la otra pierna se aparta
            assertEquals(m.id, of("_R"), of("_L"))
            assertEquals(m.id, anglesAt(m, 0.7f).size, a.count { !it.joint.endsWith("_L") })
        }
    }

    // --- direcciones con el esqueleto real ---

    private fun point(model: AnatomyModel, bone: String): Vec3 {
        val piece = model.byId(bone)!!
        val p = model.positions(piece)
        var x = 0.0; var y = 0.0; var z = 0.0
        val n = p.size / 3
        for (i in 0 until n) { x += p[3 * i]; y += p[3 * i + 1]; z += p[3 * i + 2] }
        return Vec3((x / n).toFloat(), (y / n).toFloat(), (z / n).toFloat())
    }

    /** Un punto de referencia: el segmento que lo lleva y su posición en reposo. */
    private class Ref(val segment: String, val at: Vec3)

    private fun jointRef(joint: String): Ref {
        // El centro de una articulación lo lleva el padre del segmento que ella mueve.
        val j = skeleton.joints[skeleton.indexOf("${joint}_R")]
        return Ref(j.parent!!, j.center)
    }

    private fun Ref.at(m: Movement, t: Float) = skeleton.solve(poseAt(m, t))[skeleton.indexOf(segment)].apply(at)

    private val shoulder get() = jointRef("shoulder")
    private val elbow get() = jointRef("elbow")
    private val wrist get() = jointRef("wrist")
    private val knee get() = jointRef("knee")
    private val ankle get() = jointRef("ankle")
    private val handCentre get() = Ref("wrist_R", point(model, "hand_bones_R"))
    private val footCentre get() = Ref("ankle_R", point(model, "foot_bones_R"))

    /** Desplazamiento de `ref` entre `t = 0` y `t = 1` del movimiento. */
    private fun delta(id: String, ref: Ref): Vec3 {
        val m = mid(id)
        val p0 = ref.at(m, 0f)
        val p1 = ref.at(m, 1f)
        return Vec3(p1.x - p0.x, p1.y - p0.y, p1.z - p0.z)
    }

    private fun dist(a: Vec3, b: Vec3) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

    private fun check(id: String, ref: Ref, vararg conditions: Pair<String, (Vec3) -> Boolean>) {
        val d = delta(id, ref)
        for ((name, ok) in conditions) assertTrue("$id: se esperaba $name y el cambio fue (${d.x}, ${d.y}, ${d.z})", ok(d))
    }

    private val dyNeg = "Δy < 0" to { d: Vec3 -> d.y < -5f }
    private val dyPos = "Δy > 0" to { d: Vec3 -> d.y > 5f }
    private val dxNeg = "Δx < 0" to { d: Vec3 -> d.x < -5f }
    private val dxPos = "Δx > 0" to { d: Vec3 -> d.x > 5f }
    private val dzNeg = "Δz < 0" to { d: Vec3 -> d.z < -5f }
    private val dzPos = "Δz > 0" to { d: Vec3 -> d.z > 5f }

    @Test fun shoulderMovementsMoveTheElbowTheRightWay() {
        check("shoulder-flexion", elbow, dyNeg, dzPos)
        check("shoulder-extension", elbow, dyPos)
        // De arriba a abajo el brazo vuelve casi a la misma x: hacia fuera va a mitad de camino.
        check("shoulder-abduction", elbow, dzPos)
        val abduction = mid("shoulder-abduction")
        assertTrue(elbow.at(abduction, 0.5f).x < elbow.at(abduction, 0f).x - 150f)
        check("shoulder-adduction", elbow, dxPos, dzNeg)
        check("shoulder-horizontal-adduction", elbow, dyNeg, dxPos)
        check("shoulder-horizontal-abduction", elbow, dyPos, dxNeg)
    }

    @Test fun shoulderRotationsMoveTheWristInOrOut() {
        check("shoulder-internal-rotation", wrist, dxPos)
        check("shoulder-external-rotation", wrist, dxNeg)
    }

    @Test fun scapulaMovementsMoveTheShoulderCentre() {
        check("scapula-retraction", shoulder, dxPos, dyPos)
        check("scapula-protraction", shoulder, dxNeg, dyNeg)
        check("scapula-elevation", shoulder, dzPos)
        check("scapula-depression", shoulder, dzNeg)
    }

    @Test fun elbowFlexionBringsTheWristCloserToTheShoulderAndExtensionAwayFromIt() {
        for ((id, closer) in listOf("elbow-flexion" to true, "elbow-extension" to false)) {
            val m = mid(id)
            fun d(t: Float) = dist(shoulder.at(m, t), wrist.at(m, t))
            if (closer) assertTrue("$id: ${d(0f)} → ${d(1f)}", d(1f) < d(0f) - 20f)
            else assertTrue("$id: ${d(0f)} → ${d(1f)}", d(1f) > d(0f) + 20f)
        }
    }

    @Test fun wristMovesTheHandCentreForwardOrBack() {
        check("wrist-flexion", handCentre, dyNeg)
        check("wrist-extension", handCentre, dyPos)
    }

    @Test fun trunkMovesTheRightShoulder() {
        check("trunk-flexion", shoulder, dyNeg, dzNeg)
        check("trunk-extension", shoulder, dyPos)
        check("trunk-lateral-flexion", shoulder, dxNeg)
        check("trunk-rotation", shoulder, dyNeg)
    }

    @Test fun hipAndKneeMovementsMoveKneeAndAnkle() {
        check("hip-flexion", knee, dyNeg)
        check("hip-extension", knee, dyPos)
        check("hip-abduction", knee, dxNeg)
        check("hip-adduction", knee, dxPos)
        check("hip-external-rotation", ankle, dxPos)
        check("knee-flexion", ankle, dyPos)
        check("knee-extension", ankle, dyNeg)
    }

    @Test fun plantarflexionLowersTheFoot() {
        check("ankle-plantarflexion", footCentre, dzNeg)
    }

    @Test fun everyMovementOfTheSheetsExists() {
        for (i in info.values) for (f in i.functions) assertNotNull(MOVEMENTS[f.movement])
    }
}
