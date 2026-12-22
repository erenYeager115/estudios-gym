package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.V
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.body
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.file
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.joint
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.json
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.mirror
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import java.io.File
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** [Skeleton], [BodyPose] y la lectura de `skeleton` y de los pesos, con un cuerpo inventado y con el modelo real. */
class SkeletonTest {

    private fun pose(vararg angles: JointAngle) = BodyPose(angles = angles.toList())

    private fun distance(a: Vec3, b: Vec3) =
        sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

    private fun assertNear(expected: Vec3, actual: Vec3, tol: Float, what: String = "") =
        assertTrue("$what: $expected ≠ $actual (${distance(expected, actual)} mm)", distance(expected, actual) <= tol)

    private operator fun Vec3.plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)

    private fun Skeleton.index(id: String) = joints.indexOfFirst { it.id == id }

    private val offsets = listOf(v(0f, 0f, 0f), v(-60f, -40f, -250f), v(35f, 80f, 120f), v(0f, -200f, 0f))

    // --- Postura ---

    @Test fun emptyPoseIsTheIdentity() = assertRestIsIdentity(body)

    private fun assertRestIsIdentity(skeleton: Skeleton) {
        val dqs = skeleton.solve(BodyPose())
        assertEquals(skeleton.joints.size, dqs.size)
        skeleton.joints.forEachIndexed { i, j -> for (o in offsets) assertNear(j.center + o, dqs[i].apply(j.center + o), 1e-3f, j.id) }
    }

    @Test fun oneTurnMatchesTheMatrix() {
        for (j in body.joints) for ((name, axis) in j.axes) for (deg in listOf(-45f, 30f, 90f, 150f)) {
            val q = body.solve(pose(JointAngle(j.id, name, deg)))[body.index(j.id)]
            val m = Mat4.rotationAbout(axis, deg, j.center)
            for (o in offsets) assertNear(m.transformPoint(j.center + o), q.apply(j.center + o), 0.01f, "${j.id}.$name $deg")
        }
    }

    /** Escrito a mano: es el mismo orden que `ORDEN_EJES` de la herramienta y el de la cabecera de `anatomy.bin`. */
    @Test fun axisOrderIsTheOneOfTheTool() {
        assertEquals(listOf("flex", "elev", "abd", "inv", "retr", "uprot", "rot", "pron"), AXIS_ORDER)
    }

    /** La cadena, hecha aparte con matrices: `T = T_padre · R(primer eje) · R(segundo) · R(tercero)`. */
    @Test fun chainAndAxisOrderMatchTheProductOfMatrices() {
        // Todos los ejes de todas las articulaciones a la vez, y en la lista en orden contrario.
        val angles = body.joints.flatMap { j -> j.axes.keys.mapIndexed { k, a -> JointAngle(j.id, a, 25f + 13f * k) } }.reversed()
        val expected = HashMap<String, Mat4>()
        for (j in body.joints) {
            var m = j.parent?.let(expected::getValue) ?: Mat4.identity()
            for (axis in listOf("flex", "elev", "abd", "inv", "retr", "uprot", "rot", "pron")) {
                val deg = angles.firstOrNull { it.joint == j.id && it.axis == axis }?.deg ?: continue
                m *= Mat4.rotationAbout(j.axes.getValue(axis), deg, j.center)
            }
            expected[j.id] = m
        }
        val actual = body.solve(BodyPose(angles = angles))
        body.joints.forEachIndexed { i, j ->
            for (o in offsets) assertNear(expected.getValue(j.id).transformPoint(j.center + o), actual[i].apply(j.center + o), 0.01f, j.id)
        }
    }

    /**
     * Valores calculados a mano (Rodrigues), fuera del código: punto 200 mm bajo el hombro; abd +90° alrededor de y lo lleva a
     * (−200, 0, 0) y flex +90° alrededor de f = (−0,9859; 0; 0,1675) a (0; −33,5; 0) + 197,18·f = (−194,40; −33,50; 33,03).
     */
    @Test fun shoulderFlexion90PlusAbduction90GivesAHandComputedPoint() {
        val s = MeasuredSkeleton.body
        val c = s.joints[s.index("shoulder_R")].center
        val q = s.solve(pose(JointAngle("shoulder_R", "flex", 90f), JointAngle("shoulder_R", "abd", 90f)))[s.index("shoulder_R")]
        assertNear(v(c.x - 194.40f, c.y - 33.50f, c.z + 33.03f), q.apply(v(c.x, c.y, c.z - 200f)), 0.2f)
    }

    @Test fun boneMatricesMoveLikeTheDualQuaternions() {
        val p = BodyPose(v(5f, 60f, 7f), Quat.about(v(0f, 0f, 1f), 40f), listOf(JointAngle("hip_L", "flex", 80f), JointAngle("knee_L", "flex", 70f)))
        val packed = FloatArray(body.joints.size * FLOATS_PER_JOINT)
        body.solveInto(p, packed)
        val matrices = Array(body.joints.size) { FloatArray(16) }
        boneMatrices(packed, matrices)
        body.solve(p).forEachIndexed { i, q -> for (o in offsets) assertNear(q.apply(o), Mat4(matrices[i]).transformPoint(o), 0.01f) }
    }

    @Test fun rootMovesTheWholeBody() {
        val turn = Quat.about(v(1f, 0f, 0f), 90f)
        val move = v(100f, -50f, -800f)
        val root = body.joints[0].center
        val dqs = body.solve(BodyPose(move, turn))
        for (i in dqs.indices) for (o in offsets) assertNear(root + move + turn.rotate(o), dqs[i].apply(root + o), 0.01f)
        // Un cuaternión sin normalizar gira igual; uno que no es un giro no gira (y nunca da NaN).
        val long = body.solve(BodyPose(move, Quat(turn.x * 2, turn.y * 2, turn.z * 2, turn.w * 2)))
        assertNear(dqs[3].apply(v(1f, 2f, 3f)), long[3].apply(v(1f, 2f, 3f)), 0.01f)
        val bad = body.solve(BodyPose(v(Float.NaN, 0f, 0f), Quat(0f, 0f, 0f, 0f)))
        assertNear(v(1f, 2f, 3f), bad[3].apply(v(1f, 2f, 3f)), 1e-3f)
    }

    @Test fun repeatedAnglesAddUpAndNonFiniteOnesCountAsZero() {
        val once = body.solve(pose(JointAngle("elbow_R", "flex", 70f)))
        val twice = body.solve(pose(JointAngle("elbow_R", "flex", 30f), JointAngle("elbow_R", "flex", 40f), JointAngle("elbow_R", "flex", Float.NaN)))
        val p = v(-260f, -10f, 860f)
        assertNear(once[body.index("wrist_R")].apply(p), twice[body.index("wrist_R")].apply(p), 0.01f)
    }

    @Test fun unknownJointOrAxisIsAnError() {
        for (bad in listOf(JointAngle("elbow", "flex", 1f), JointAngle("elbow_R", "rot", 1f))) {
            assertThrows(IllegalArgumentException::class.java) { body.solve(pose(bad)) }
            assertThrows(IllegalArgumentException::class.java) { body.checkLimits(pose(bad)) }
        }
    }

    @Test fun packedFormIsRealThenDualWithScalarLast() {
        val p = BodyPose(v(5f, 6f, 7f), Quat.about(v(0f, 0f, 1f), 40f), listOf(JointAngle("hip_L", "flex", 80f)))
        val out = FloatArray(body.joints.size * 8 + 3) { 9f }
        body.solveInto(p, out)
        body.solve(p).forEachIndexed { i, q ->
            val expected = floatArrayOf(q.real.x, q.real.y, q.real.z, q.real.w, q.dual.x, q.dual.y, q.dual.z, q.dual.w)
            assertArrayEquals(expected, out.copyOfRange(i * 8, i * 8 + 8), 1e-3f)
        }
        assertEquals(9f, out.last()) // lo que sobra no se toca
        assertThrows(IllegalArgumentException::class.java) { body.solveInto(p, FloatArray(body.joints.size * 8 - 1)) }
    }

    @Test fun solveIntoDoesNotAllocate() {
        val angles = body.joints.flatMap { j -> j.axes.keys.map { JointAngle(j.id, it, 20f) } }
        val p = BodyPose(v(1f, 2f, 3f), Quat.about(v(0f, 0f, 1f), 40f), angles)
        val out = FloatArray(body.joints.size * 8)
        // Por reflexión: estas clases son de la JVM y no están en android.jar.
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        @Suppress("DEPRECATION") val thread = Thread.currentThread().id
        repeat(2_000) { body.solveInto(p, out) }
        val before = allocated.invoke(bean, thread) as Long
        repeat(2_000) { body.solveInto(p, out) }
        val bytes = allocated.invoke(bean, thread) as Long - before
        assertTrue("$bytes bytes en 2000 llamadas", bytes < 16_000)
    }

    // --- Espejo y direcciones ---

    @Test fun leftSideMirrorsTheRightOne() = assertMirrored(body)

    /** Articulación, eje, grados, punto respecto al centro (lado derecho) y hacia dónde va (x, y, z). */
    private class Direction(val joint: String, val axis: String, val deg: Float, val from: Vec3, val towards: Vec3)

    private val down = v(0f, 0f, -200f)
    private val outwards = v(-200f, 0f, 0f)
    private val directions = listOf(
        Direction("elbow", "flex", 90f, down, v(0f, -1f, 0f)),
        Direction("shoulder", "flex", 90f, down, v(0f, -1f, 0f)),
        Direction("shoulder", "abd", 90f, down, v(-1f, 0f, 0f)),
        Direction("shoulder", "rot", 90f, v(0f, -200f, 0f), v(-1f, 0f, 0f)),
        Direction("hip", "flex", 90f, down, v(0f, -1f, 0f)),
        Direction("hip", "abd", 45f, down, v(-1f, 0f, 0f)),
        Direction("hip", "rot", 45f, v(0f, -200f, 0f), v(-1f, 0f, 0f)),
        Direction("knee", "flex", 90f, down, v(0f, 1f, 0f)),
        Direction("scapula", "elev", 30f, outwards, v(0f, 0f, 1f)),
        Direction("scapula", "retr", 25f, outwards, v(0f, 1f, 0f)),
        Direction("scapula", "uprot", 60f, outwards, v(0f, 0f, 1f)),
        Direction("forearm", "pron", 90f, outwards, v(0f, -1f, 0f)),
    )

    private fun assertMirrored(skeleton: Skeleton) {
        for (d in directions) {
            val right = skeleton.index("${d.joint}_R")
            val left = skeleton.index("${d.joint}_L")
            val r = skeleton.solve(pose(JointAngle("${d.joint}_R", d.axis, d.deg)))
            val l = skeleton.solve(pose(JointAngle("${d.joint}_L", d.axis, d.deg)))
            val centre = skeleton.joints[right].center
            for (o in offsets + d.from) {
                val p = centre + o
                assertNear(mirror(r[right].apply(p)), l[left].apply(mirror(p)), 0.5f, "${d.joint}.${d.axis}")
            }
            // Y el movimiento es el anatómico, no solo simétrico: al menos la mitad del brazo de palanca.
            val p = centre + d.from
            val q = r[right].apply(p)
            val moved = (q.x - p.x) * d.towards.x + (q.y - p.y) * d.towards.y + (q.z - p.z) * d.towards.z
            assertTrue("${d.joint}.${d.axis} se mueve $moved mm", moved > 100f * kotlin.math.sin(Math.toRadians(d.deg.toDouble())))
        }
        // Todo a la vez, hasta el final de cada miembro.
        fun all(side: String) = BodyPose(angles = directions.map { JointAngle("${it.joint}_$side", it.axis, it.deg * 0.4f) })
        val r = skeleton.solve(all("R"))
        val l = skeleton.solve(all("L"))
        for (end in listOf("wrist", "toes")) for (o in offsets) {
            val p = skeleton.joints[skeleton.index("${end}_R")].center + o
            assertNear(mirror(r[skeleton.index("${end}_R")].apply(p)), l[skeleton.index("${end}_L")].apply(mirror(p)), 0.5f, end)
        }
    }

    // --- Límites ---

    @Test fun anglesOutsideTheirLimitsAreReported() {
        assertEquals(emptyList<String>(), body.checkLimits(BodyPose()))
        assertEquals(emptyList<String>(), body.checkLimits(pose(JointAngle("knee_R", "flex", 150f), JointAngle("knee_L", "flex", 0f))))
        assertEquals(listOf("knee_R.flex: 170° fuera de [0°, 150°]"), body.checkLimits(pose(JointAngle("knee_R", "flex", 170f))))
        assertEquals(
            listOf("knee_L.flex: -0,5° fuera de [0°, 150°]"),
            body.checkLimits(pose(JointAngle("elbow_L", "flex", 20f), JointAngle("knee_L", "flex", -0.5f))),
        )
        // Cuenta la suma, que es lo que se dibuja, y un ángulo que no es un número también se dice.
        assertEquals(1, body.checkLimits(pose(JointAngle("knee_R", "flex", 90f), JointAngle("knee_R", "flex", 80f))).size)
        assertEquals(listOf("knee_R.flex: ángulo no válido"), body.checkLimits(pose(JointAngle("knee_R", "flex", Float.NaN))))
        // No se recorta: el giro es el pedido.
        val p = body.joints[body.index("knee_R")].center + down
        val m = Mat4.rotationAbout(body.joints[body.index("knee_R")].axes.getValue("flex"), 170f, body.joints[body.index("knee_R")].center)
        assertNear(m.transformPoint(p), body.solve(pose(JointAngle("knee_R", "flex", 170f)))[body.index("knee_R")].apply(p), 0.01f)
    }

    // --- Esqueletos mal hechos ---

    @Test fun badSkeletonsAreRejected() {
        val x = v(1f, 0f, 0f)
        val root = joint("root", null, v(0f, 0f, 0f))
        val a = joint("a", "root", v(0f, 0f, 0f), "flex" to x)
        fun bad(what: String, vararg joints: Joint2) {
            val e = assertThrows(what, AnatomyFormatException::class.java) { Skeleton(joints.toList()) }
            assertTrue("$what: ${e.message}", e.message!!.startsWith("esqueleto: "))
        }
        Skeleton(listOf(root, a)) // el bueno
        bad("vacío")
        bad("sin raíz", a.copy(parent = "a"))
        bad("dos raíces", root, a.copy(parent = null))
        bad("id repetido", root, a, a)
        bad("padre desconocido", root, a.copy(parent = "nadie"))
        bad("ciclo", root, a.copy(parent = "b"), a.copy(id = "b", parent = "a"))
        bad("padre después", root, a.copy(parent = "b"), a.copy(id = "b"))
        bad("centro no finito", root, a.copy(center = v(0f, Float.NaN, 0f)))
        bad("eje no finito", root, a.copy(axes = mapOf("flex" to v(Float.POSITIVE_INFINITY, 0f, 0f))))
        bad("eje no unitario", root, a.copy(axes = mapOf("flex" to v(1.01f, 0f, 0f))))
        bad("eje nulo", root, a.copy(axes = mapOf("flex" to v(0f, 0f, 0f))))
        bad("eje desconocido", root, joint("a", "root", v(0f, 0f, 0f), "torsion" to x))
        bad("sin límites", root, a.copy(limits = emptyMap()))
        bad("límites de otro eje", root, a.copy(limits = a.limits + ("rot" to 0f..1f)))
        bad("mínimo mayor que máximo", root, a.copy(limits = mapOf("flex" to 10f..-10f)))
        bad("límite no finito", root, a.copy(limits = mapOf("flex" to 0f..Float.POSITIVE_INFINITY)))
        bad("demasiadas", root, *Array(256) { a.copy(id = "j$it") })
    }

    // --- Archivo ---

    private val segments = body.joints.size
    private val triangle = listOf(0, 1, 2)
    private fun vertex(idx: List<Int> = listOf(1, 2, 0, 0), w: List<Int> = listOf(200, 55, 0, 0)) = V(v(10f, 20f, 1200f), idx, w)
    private fun fileWith(skeletonJson: String? = json(body), first: V = vertex(), stride: Int = 18) =
        file(listOf(first, vertex(), vertex()), triangle, skeletonJson, stride)

    @Test fun skeletonAndWeightsAreRead() {
        val model = parseAnatomy(fileWith(first = vertex(listOf(segments - 1, 3, 2, 1), listOf(128, 100, 20, 7))))
        assertEquals(body.joints, model.skeleton.joints)
        assertArrayEquals(intArrayOf(segments - 1, 3, 2, 1, 1, 2, 0, 0, 1, 2, 0, 0), model.segmentIndices(model.pieces[0]))
        assertArrayEquals(intArrayOf(128, 100, 20, 7, 200, 55, 0, 0, 200, 55, 0, 0), model.segmentWeights(model.pieces[0]))
        assertNear(v(10f, 20f, 1200f), model.position(model.pieces[0], 1), 0.1f)
        assertArrayEquals(model.positions(model.pieces[0]).copyOfRange(3, 6), model.position(model.pieces[0], 1).let { floatArrayOf(it.x, it.y, it.z) }, 0f)
    }

    @Test fun badSkeletonHeadersAreFormatErrors() {
        val good = json(body)
        fun bad(what: String, first: V = vertex(), stride: Int = 18, change: (String) -> String = { it }) {
            val changed = change(good)
            if (first.idx == vertex().idx && first.w == vertex().w && stride == 18) assertTrue("$what: no cambia nada", changed != good)
            assertThrows(what, AnatomyFormatException::class.java) { parseAnatomy(fileWith(changed, first, stride)) }
        }
        parseAnatomy(fileWith(good))
        bad("padre desconocido") { it.replaceFirst("\"parent\":\"lumbar\"", "\"parent\":\"nadie\"") }
        bad("padre después") { it.replaceFirst("\"parent\":\"root\"", "\"parent\":\"neck\"") }
        bad("eje de dos números") { it.replaceFirst("[1.0,0.0,0.0]", "[1.0,0.0]") }
        bad("eje no unitario") { it.replaceFirst("[1.0,0.0,0.0]", "[2.0,0.0,0.0]") }
        bad("número enorme") { it.replaceFirst("[1.0,0.0,0.0]", "[1e999,0.0,0.0]") }
        bad("límites al revés") { it.replaceFirst("[-180.0,180.0]", "[180.0,-180.0]") }
        bad("límite de un número") { it.replaceFirst("[-180.0,180.0]", "[180.0]") }
        bad("sin límites") { it.replaceFirst("\"limits\"", "\"limites\"") }
        bad("ejes en otro orden") { it.replaceFirst("\"flex\":[1.0,0.0,0.0],\"abd\":[0.0,-1.0,0.0]", "\"abd\":[0.0,-1.0,0.0],\"flex\":[1.0,0.0,0.0]") }
        bad("segmento sin articulación") { it.replaceFirst("""{"id":"lumbar","joint":"lumbar"}""", """{"id":"lumbar"}""") }
        bad("segmento de una articulación que no existe") { it.replaceFirst("\"joint\":\"lumbar\"", "\"joint\":\"nadie\"") }
        bad("falta un segmento") { it.replaceFirst("""{"id":"root","joint":"root"},""", "") }
        bad("no es un objeto") { "7" }
        bad("los pesos no suman 255", first = vertex(w = listOf(200, 54, 0, 0)))
        bad("índice fuera", first = vertex(idx = listOf(1, segments, 0, 0)))
        bad("índice fuera con peso 0", first = vertex(idx = listOf(1, 2, 255, 0)))
        bad("vértice sin sitio para los pesos", stride = 10)
    }

    @Test fun fileWithoutSkeletonIsRejected() {
        for (stride in listOf(10, 18)) assertThrows(AnatomyFormatException::class.java) { parseAnatomy(fileWith(skeletonJson = null, stride = stride)) }
    }

    // --- Piel ---

    @Test fun twistingTheForearmDoesNotCollapseTheVolume() {
        val elbow = body.index("elbow_R")
        val forearm = body.index("forearm_R")
        val axis = body.joints[forearm].axes.getValue("pron")
        val top = body.joints[forearm].center
        val bottom = v(top.x - axis.x * 240f, top.y - axis.y * 240f, top.z - axis.z * 240f)
        val (vertices, indices) = SkeletonFixtures.cylinder(top, bottom, 40f, 24, 32) { t ->
            val w = (t * 255).toInt()
            listOf(elbow, forearm, 0, 0) to listOf(255 - w, w, 0, 0)
        }
        val model = parseAnatomy(file(vertices, indices, json(body)))
        val piece = model.pieces[0]
        val rest = SkeletonFixtures.volume(List(piece.vertexCount) { model.position(piece, it) }, indices)
        val dqs = model.skeleton.solve(pose(JointAngle("forearm_R", "pron", 90f)))
        val twisted = SkeletonFixtures.volume(List(piece.vertexCount) { skinVertex(model, PieceVertex(piece, it), dqs) }, indices)
        assertTrue("volumen ${twisted / rest}", twisted / rest in 0.9f..1.1f)
    }

    @Test fun skinUsesTheSignsOfTheChain() {
        // Brazo arriba del todo: escápula 60° + hombro 180° = 240° respecto al tórax. A medio camino (120°) el vértice sube por
        // fuera; por el camino corto (−60°) se metería en el cuerpo.
        val axis = v(0f, 1f, 0f)
        val flat = Skeleton(
            listOf(joint("root", null, v(0f, 0f, 0f)), joint("scapula_R", "root", v(0f, 0f, 0f), "uprot" to axis), joint("shoulder_R", "scapula_R", v(0f, 0f, 0f), "abd" to axis)),
        )
        val vertex = V(v(0f, 0f, -100f), listOf(0, 2, 0, 0), listOf(128, 127, 0, 0))
        val model = parseAnatomy(file(listOf(vertex, vertex, vertex), triangle, json(flat)))
        val dqs = flat.solve(pose(JointAngle("scapula_R", "uprot", 60f), JointAngle("shoulder_R", "abd", 180f)))
        val expected = Mat4.rotationAbout(axis, 120f, v(0f, 0f, 0f)).transformPoint(vertex.p)
        assertNear(expected, skinVertex(model, PieceVertex(model.pieces[0], 0), dqs), 1.5f)
        assertTrue(expected.x < 0)
    }

    // --- Modelo real ---

    private val real by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }

    @Test fun realSkeletonRestsInTheIdentity() = assertRestIsIdentity(real.skeleton)

    @Test fun realSkeletonIsMirrored() = assertMirrored(real.skeleton)
}
