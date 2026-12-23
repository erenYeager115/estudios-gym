package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.V
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import com.estudiosgym.app.ui.anatomy.PieceShaping
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La piel con el modelo real: el criterio de estirado, que nada se despegue y que las cajas sigan al cuerpo. */
class SkinStretchTest {

    private companion object {
        val model by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }
        const val INSTANTS = 10
        val armsUp = both("scapula" to ("uprot" to 60f), "shoulder" to ("flex" to 120f))
        val armsUpSide = both("scapula" to ("uprot" to 60f), "shoulder" to ("abd" to 120f))
        val squat = both(
            "hip" to ("flex" to 115f), "hip" to ("abd" to 25f), "knee" to ("flex" to 125f), "ankle" to ("flex" to -20f),
            "shoulder" to ("flex" to 70f), "scapula" to ("uprot" to 20f),
        ).let { BodyPose(angles = it.angles + JointAngle("lumbar", "flex", 10f)) }

        fun both(vararg angles: Pair<String, Pair<String, Float>>) = BodyPose(
            angles = angles.flatMap { (j, a) -> listOf("R", "L").map { JointAngle("${j}_$it", a.first, a.second) } },
        )
    }

    private fun bones(pose: BodyPose) = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT).also { model.skeleton.solveInto(pose, it) }

    private fun skin(piece: Piece, bones: FloatArray) = skinAll(model.positions(piece), model.segmentIndices(piece), model.segmentWeights(piece), bones)

    // --- La medida ---

    @Test fun restDoesNotStretch() {
        val report = edgeStretch(model, BodyPose())
        assertEquals(1f, report.worst, 0.05f)
        assertEquals(emptyList<String>(), report.violations + report.exceptions)
    }

    /** Un triángulo entre dos segmentos que se separan: sin esto, una medida que nunca protesta pasaría igual. */
    @Test fun tornSkinIsReported() {
        // El tórax no se mueve y el brazo sube 90°; `x` es lo lejos que está el triángulo del centro del hombro.
        fun report(x: Float): StretchReport {
            val s = SkeletonFixtures.body
            val c = s.joints[s.indexOf("shoulder_R")].center
            val fixed = s.indexOf("thoracic"); val arm = s.indexOf("shoulder_R")
            fun at(dx: Float, dz: Float, segment: Int) = V(v(c.x + x + dx, c.y, c.z + dz), listOf(segment, 0, 0, 0), listOf(255, 0, 0, 0))
            val file = SkeletonFixtures.file(listOf(at(0f, 0f, fixed), at(-10f, 0f, arm), at(0f, 10f, fixed)), listOf(0, 1, 2), SkeletonFixtures.json(s))
            return edgeStretch(parseAnatomy(file), BodyPose(angles = listOf(JointAngle("shoulder_R", "abd", 90f))))
        }
        val far = report(-100f)
        assertEquals("$far", 1, far.violations.size)
        assertTrue("$far", far.worst > 5f)
        val near = report(-20f)
        assertEquals("$near", emptyList<String>(), near.violations)
        assertEquals("$near", 1, near.exceptions.size)
    }

    @Test fun fastSkinningIsTheReferenceOne() {
        val dqs = model.skeleton.solve(armsUp)
        val packed = bones(armsUp)
        for (id in listOf("lats_R", "delt_side_L", "humerus_R")) {
            val piece = model.byId(id)!!
            val fast = skin(piece, packed)
            for (i in 0 until piece.vertexCount step 7) {
                val p = skinVertex(model, PieceVertex(piece, i), dqs)
                assertEquals(p.x, fast[3 * i], 0.05f); assertEquals(p.y, fast[3 * i + 1], 0.05f); assertEquals(p.z, fast[3 * i + 2], 0.05f)
            }
        }
    }

    // --- «Qué hace» ---

    @Test fun everyMovementKeepsTheSkinInShape() {
        val failures = ArrayList<String>()
        val exceptions = LinkedHashMap<String, String>()
        for (m in MOVEMENTS.values) for (i in 0..INSTANTS) {
            val report = edgeStretch(model, poseAt(m, i / INSTANTS.toFloat()))
            report.violations.forEach { failures += "${m.id} t=${i / 10f} $it" }
            report.exceptions.forEach { exceptions["${m.id} ${it.substringBefore(':')}"] = "${m.id} t=${i / 10f} $it" }
        }
        // Las excepciones junto al hombro y la cadera se enseñan siempre (salen en el informe de la prueba).
        exceptions.values.forEach { println("excepción: $it") }
        assertTrue("fuera de margen: ${failures.joinToString("; ")}", failures.isEmpty())
    }

    /** Con la muñeca del todo doblada los flexores se quedaban en pinchos separados de la mano. */
    @Test fun wristMusclesStayAttachedToTheHandAtFullBend() {
        val hand = model.byId("hand_bones_R")!!
        val handRest = model.positions(hand)
        for (deg in listOf(80f, -90f)) {
            val bones = bones(both("wrist" to ("flex" to deg)))
            val handMoved = skin(hand, bones)
            for (id in listOf("forearm_flexors_R", "forearm_extensors_R")) {
                val piece = model.byId(id)!!
                val rest = model.positions(piece)
                val moved = skin(piece, bones)
                var checked = 0
                for (i in 0 until piece.vertexCount) {
                    val before = nearest(rest, i, handRest)
                    if (before > 4f) continue
                    checked++
                    val after = nearest(moved, i, handMoved)
                    assertTrue("$id con $deg°: a $before mm de la mano en reposo y a $after doblada", after < before + 10f)
                }
                assertTrue("$id no toca la mano", checked > 5)
            }
        }
    }

    private fun nearest(p: FloatArray, i: Int, cloud: FloatArray): Float {
        var best = Float.MAX_VALUE
        for (k in cloud.indices step 3) {
            val x = p[3 * i] - cloud[k]; val y = p[3 * i + 1] - cloud[k + 1]; val z = p[3 * i + 2] - cloud[k + 2]
            best = minOf(best, x * x + y * y + z * z)
        }
        return sqrt(best)
    }

    // --- Lados ---

    /** Cada eje de cada articulación, a sus dos límites: lo que hace el lado derecho es el espejo de lo que hace el izquierdo. */
    @Test fun everyJointAndAxisIsMirrored() {
        val s = model.skeleton
        val rights = s.joints.filter { it.id.endsWith("_R") }
        var axes = 0
        for (right in rights) {
            val left = s.joints[s.indexOf(right.id.dropLast(2) + "_L")]
            assertEquals(right.axes.keys, left.axes.keys)
            assertEquals(right.limits, left.limits)
            for ((axis, range) in right.limits) {
                axes++
                for (deg in listOf(range.start, range.endInclusive)) {
                    val r = s.solve(BodyPose(angles = listOf(JointAngle(right.id, axis, deg))))
                    val l = s.solve(BodyPose(angles = listOf(JointAngle(left.id, axis, deg))))
                    for (o in listOf(v(0f, 0f, 0f), v(-60f, -40f, -250f), v(35f, 80f, 120f))) for (end in rights) {
                        val p = Vec3(end.center.x + o.x, end.center.y + o.y, end.center.z + o.z)
                        val a = r[s.indexOf(end.id)].apply(p)
                        val b = l[s.indexOf(end.id.dropLast(2) + "_L")].apply(Vec3(-p.x, p.y, p.z))
                        val off = maxOf(abs(a.x + b.x), abs(a.y - b.y), abs(a.z - b.z))
                        assertTrue("${right.id}.$axis $deg°: $off mm en ${end.id}", off < 0.1f)
                    }
                }
            }
        }
        // escápula 3, hombro 3, codo 1, antebrazo 1, muñeca 2, cadera 3, rodilla 1, tobillo 3, dedos del pie 1; de la mano, nudillos 1, falanges 1 y pulgar 1
        assertEquals(21, axes)
    }

    /** Y también la piel: las dos mitades no son la misma malla, pero moverse no las separa más de lo que ya difieren en reposo. */
    @Test fun leftMusclesDeformLikeTheRightOnes() {
        val problems = ArrayList<String>()
        fun difference(right: Piece, bones: FloatArray): Float {
            val r = box(skin(right, bones)); val l = box(skin(model.byId(right.id.dropLast(2) + "_L")!!, bones))
            return listOf(r[0] + l[3], r[3] + l[0], r[1] - l[1], r[4] - l[4], r[2] - l[2], r[5] - l[5]).maxOf { abs(it) }
        }
        val rest = bones(BodyPose())
        for (m in listOf("shoulder-flexion", "wrist-flexion", "hip-flexion", "ankle-plantarflexion")) {
            val bones = bones(poseAt(MOVEMENTS.getValue(m), 1f))
            for (right in model.pieces.filter { it.side == Side.RIGHT && it.kind == PieceKind.MUSCLE }) {
                val off = difference(right, bones) - difference(right, rest)
                if (off > 10f) problems += "$m ${right.id}: $off mm más"
            }
        }
        assertTrue("$problems", problems.isEmpty())
    }

    private fun emptyBox() = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)

    private fun box(p: FloatArray): FloatArray {
        val b = emptyBox()
        for (i in p.indices) { b[i % 3] = minOf(b[i % 3], p[i]); b[3 + i % 3] = maxOf(b[3 + i % 3], p[i]) }
        return b
    }

    // --- Cajas ---

    /** La piel posada cabe en las cajas de sus segmentos crecidas lo que dice [SkinBoxes.bulge]: de ahí sale el recorte en pantalla. */
    @Test fun skinBoxesContainThePosedBody() {
        val lying = BodyPose(v(100f, -50f, -300f), Quat.about(v(1f, 0f, 0f), 80f), squat.angles)
        // Al azar, a medias y con todas las articulaciones a la vez: `bulge` es una estimación y aquí se ve si se queda corta.
        val random = kotlin.random.Random(7)
        val mixed = List(60) {
            BodyPose(angles = model.skeleton.joints.flatMap { j ->
                j.limits.map { (axis, range) -> JointAngle(j.id, axis, range.start + (range.endInclusive - range.start) * random.nextFloat()) }
            })
        }
        val poses = MOVEMENTS.values.flatMap { listOf(poseAt(it, 0.5f), poseAt(it, 1f)) } + listOf(armsUp, armsUpSide, squat, lying) + mixed
        val boxes = model.skinBoxes
        val matrices = Array(model.skeleton.joints.size) { FloatArray(16) }
        for ((n, pose) in poses.withIndex()) {
            val bones = bones(pose)
            boneMatrices(bones, matrices)
            for (piece in model.pieces) {
                val world = emptyBox()
                val grow = boxes.bulge(piece.index, bones)
                for (k in 0 until boxes.count(piece.index)) {
                    val m = Mat4(matrices[boxes.segment(piece.index, k)])
                    for (c in 0..7) {
                        fun side(axis: Int) = boxes.edge(piece.index, k, if (c shr axis and 1 == 0) axis else axis + 3)
                        val q = m.transformPoint(Vec3(side(0), side(1), side(2)))
                        for ((axis, value) in listOf(q.x, q.y, q.z).withIndex()) {
                            world[axis] = minOf(world[axis], value - grow)
                            world[axis + 3] = maxOf(world[axis + 3], value + grow)
                        }
                    }
                }
                val real = box(skin(piece, bones))
                for (c in 0..2) {
                    assertTrue(
                        "postura $n ${piece.id} eje $c: ${real[c]}..${real[c + 3]} fuera de ${world[c]}..${world[c + 3]}",
                        real[c] >= world[c] - 0.1f && real[c + 3] <= world[c + 3] + 0.1f,
                    )
                }
            }
        }
    }

    /** En reposo las cajas no crecen: el recorte de la pasada de líneas sigue siendo ajustado. */
    @Test fun skinBoxesDoNotGrowAtRest() {
        val bones = bones(BodyPose())
        for (piece in model.pieces) assertEquals(piece.id, 0f, model.skinBoxes.bulge(piece.index, bones), 0.05f)
    }

    // --- La línea del centro ---

    /**
     * Los bordes unidos en el centro (ver [PieceShaping]) siguen juntos al moverse el cuerpo: en una postura simétrica, los del
     * lado derecho no se separan del plano x = 0. Si se separaran saldría la línea del centro que el usuario no quiere.
     */
    @Test fun weldedHalvesStayTogetherWhileMoving() {
        val poses = mapOf(
            "brazos arriba" to armsUp, "brazos arriba de lado" to armsUpSide, "sentadilla" to squat,
            "escápulas adelante" to both("scapula" to ("retr" to -25f)), "escápulas juntas" to both("scapula" to ("retr" to 15f)),
            "tronco" to BodyPose(angles = listOf(JointAngle("lumbar", "flex", 50f), JointAngle("thoracic", "flex", 30f))),
        )
        val problems = ArrayList<String>()
        for ((name, pose) in poses) {
            val bones = bones(pose)
            for (piece in model.pieces) {
                if (PieceShaping.weldSide(piece) != -1f) continue
                val rest = model.positions(piece)
                val welded = (0 until piece.vertexCount).filter { rest[3 * it] > -PieceShaping.WELD_REACH_MM }
                for (i in welded) rest[3 * i] = PieceShaping.WELD_OVERLAP_MM
                val moved = skinAll(rest, model.segmentIndices(piece), model.segmentWeights(piece), bones)
                val gap = welded.maxOf { -moved[3 * it] }
                if (gap > 0f) problems += "$name ${piece.id}: $gap mm"
            }
        }
        assertTrue("se separan del centro: $problems", problems.isEmpty())
    }
}
