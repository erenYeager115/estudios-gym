package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas de [MOVEMENTS] y [anglesAt]: contrato, direcciones sobre el esqueleto real y deformación de los 27 músculos. */
class MovementsTest {

    // Compartidos entre pruebas (parsear el modelo es lo más lento).
    private companion object {
        val model by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }
        val rig by lazy { parseRig(File("src/main/assets/anatomy_rig.json").readText()) }
        val info by lazy { parseMuscleInfo(File("src/main/assets/anatomy_es.json").readText()) }
    }

    private fun mid(id: String) = MOVEMENTS.getValue(id)

    // --- contrato ---

    @Test fun movementsAreExactlyTheMovementIds() {
        assertEquals(MOVEMENT_IDS, MOVEMENTS.keys)
        assertEquals(28, MOVEMENTS.size)
        for ((key, m) in MOVEMENTS) assertEquals(key, m.id)
    }

    @Test fun everyMovementUsesJointsAndAxesTheRigHas() {
        for (m in MOVEMENTS.values) {
            assertTrue("${m.id}: sin movimiento", m.move.isNotEmpty())
            for (t in listOf(0f, 0.5f, 1f)) segmentTransforms(rig, anglesAt(m, t)) // lanza si hay articulación o eje desconocido
            for (j in m.reach) assertNotNull("${m.id}: reach «$j» no existe", rig.joint(j))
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

    /** Lo que se mueve el giro principal del movimiento. */
    private fun usedExtent(m: Movement) = m.move.maxOf { Math.abs(it.toDeg - it.fromDeg) }

    @Test fun everyMovementHasABookRange() {
        assertEquals(MOVEMENT_IDS, BOOK_RANGE_DEG.keys)
        assertTrue(BOOK_RANGE_DEG.values.all { it > 0f })
    }

    @Test fun everyNarrowedEntryIsCompleteAndMatchesTheRealRange() {
        val ids = NARROWED.map { it.movement }
        assertEquals("movimiento repetido", ids.size, ids.toSet().size)
        for (n in NARROWED) {
            val m = MOVEMENTS.getValue(n.movement)
            assertEquals("${n.movement}: rango de libro", BOOK_RANGE_DEG.getValue(n.movement), n.bookDeg, 1e-4f)
            assertEquals("${n.movement}: rango usado", usedExtent(m), n.usedDeg, 1e-4f)
            assertTrue("${n.movement}: el rango usado no es menor que el de libro", n.usedDeg < n.bookDeg)
            assertTrue("${n.movement}: sin músculo limitante", n.limitedBy.isNotBlank())
            assertTrue("${n.movement}: sin razón medida (×)", n.measured.contains('×') && n.measured.any { it.isDigit() })
            assertTrue("${n.movement}: sin motivo", n.reason.isNotBlank())
        }
    }

    @Test fun everyMovementBelowSixtyPercentOfTheBookIsInTheNarrowedTable() {
        val listed = NARROWED.map { it.movement }.toSet()
        for (m in MOVEMENTS.values) {
            val ratio = usedExtent(m) / BOOK_RANGE_DEG.getValue(m.id)
            if (ratio < NARROWED_BELOW_FRACTION) assertTrue("${m.id} está al ${(ratio * 100).toInt()} % del libro y falta en NARROWED", m.id in listed)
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
        val child = rig.segmentIds.map { rig.segment(it) }.single { it.joint == joint }
        return Ref(child.parent!!, rig.joint(joint).center)
    }

    private val shoulder get() = jointRef("shoulder")
    private val elbow get() = jointRef("elbow")
    private val wrist get() = jointRef("wrist").let { Ref("FOREARM", it.at) } // la muñeca es el final del antebrazo
    private val knee get() = jointRef("knee")
    private val ankle get() = jointRef("ankle")
    private val handCentre get() = Ref("HAND", point(model, "hand_bones_R"))
    private val footCentre get() = Ref("FOOT", point(model, "foot_bones_R"))

    /** Desplazamiento de `ref` entre `t = 0` y `t = 1` del movimiento. */
    private fun delta(id: String, ref: Ref): Vec3 {
        val m = mid(id)
        val p0 = segmentTransforms(rig, anglesAt(m, 0f)).getValue(ref.segment).transformPoint(ref.at)
        val p1 = segmentTransforms(rig, anglesAt(m, 1f)).getValue(ref.segment).transformPoint(ref.at)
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
        check("shoulder-abduction", elbow, dxNeg, dzPos)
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
            fun d(t: Float): Float {
                val tr = segmentTransforms(rig, anglesAt(m, t))
                val s = tr.getValue("SCAPULA").transformPoint(shoulder.at)
                val w = tr.getValue("FOREARM").transformPoint(wrist.at)
                return dist(s, w)
            }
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

    // --- deformación de los músculos reales ---

    private class Worst(var min: Float = Float.MAX_VALUE, var max: Float = 0f, var bad: Boolean = false)

    /** Razones de longitud de arista (deformada / original) del músculo con los movimientos de la ficha, 11 valores de t. */
    private fun worst(muscle: Muscle, movement: Movement): Worst {
        val d = DeformedMuscle(model, rig, muscle)
        val w = Worst()
        for (i in 0..10) {
            d.update(segmentTransforms(rig, anglesAt(movement, i / 10f)))
            for ((slot, piece) in d.pieces.withIndex()) {
                val src = model.positions(piece)
                val out = FloatArray(3 * piece.vertexCount)
                d.buffer.duplicate().apply { position(d.positionOffset(slot)) }.get(out)
                if (out.any { !it.isFinite() }) w.bad = true
                val idx = model.indices(piece)
                for (k in idx.indices step 3) for (e in 0..2) {
                    val a = idx[k + e]; val b = idx[k + (e + 1) % 3]
                    val before = edge(src, a, b)
                    if (before < 0.5f) continue // aristas casi nulas: la razón no significa nada
                    val ratio = edge(out, a, b) / before
                    if (ratio < w.min) w.min = ratio
                    if (ratio > w.max) w.max = ratio
                }
            }
        }
        return w
    }

    private fun edge(arr: FloatArray, a: Int, b: Int) = sqrt(
        (arr[3 * a] - arr[3 * b]).let { it * it } + (arr[3 * a + 1] - arr[3 * b + 1]).let { it * it } +
            (arr[3 * a + 2] - arr[3 * b + 2]).let { it * it },
    )

    @Test fun everyFunctionOfEveryMuscleKeepsEdgesBetweenAFifthAndTripleTheirLength() {
        val failures = ArrayList<String>()
        var cases = 0
        for (muscle in Muscle.entries) for (f in info.getValue(muscle).functions) {
            cases++
            val w = worst(muscle, mid(f.movement))
            if (w.bad || w.min < 0.2f || w.max > 3f) {
                failures += "$muscle ${f.movement}: ×${"%.2f".format(w.min)}–×${"%.2f".format(w.max)}${if (w.bad) " NaN" else ""}"
            }
        }
        assertTrue("$cases casos; fuera de 0,2–3: ${failures.joinToString("; ")}", failures.isEmpty())
    }

    @Test fun gastrocnemiusPlantarflexionStaysInsideTheGateEvenIfItBarelyMoves() {
        val w = worst(Muscle.GASTROCNEMIUS, mid("ankle-plantarflexion"))
        assertTrue("×${w.min}–×${w.max}", !w.bad && w.min >= 0.2f && w.max <= 3f)
    }

    @Test fun everyMovementOfTheSheetsExists() {
        for (i in info.values) for (f in i.functions) assertNotNull(MOVEMENTS[f.movement])
    }
}
