package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.MeasuredSkeleton.distance
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IkTest {

    private operator fun Vec3.plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    private operator fun Vec3.minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    private fun unit(a: Vec3) = a.toArray().also { normalize(it) }
    private fun between(a: Vec3, b: Vec3) = Math.toDegrees(kotlin.math.acos(dot(unit(a), unit(b)).coerceIn(-1.0, 1.0)))

    // --- Dos huesos sueltos ---

    private val root = v(-164f, -76f, 1313f)
    private val mid = v(-209f, -66f, 1049f)
    private val end = v(-254f, -119f, 805f)

    private fun bones(target: Vec3, pole: Vec3): Pair<Vec3, Vec3> {
        val (a, b) = solveTwoBone(root, mid, end, target, pole)
        val newMid = root + a.rotate(mid - root)
        return newMid to newMid + (a * b).rotate(end - mid)
    }

    @Test fun twoBonesReachTheTargetWithTheElbowTowardsThePole() {
        val random = Random(1)
        repeat(300) {
            fun direction() = Quat.about(v(random.nextFloat() - .5f, random.nextFloat() - .5f, random.nextFloat() - .5f), 360 * random.nextFloat()).rotate(v(0f, 0f, 1f))
            val d = direction(); val r = 60 + 430 * random.nextFloat(); val pole = direction()
            val target = root + v(d.x * r, d.y * r, d.z * r)
            if (between(d, pole) !in 5.0..175.0) return@repeat
            val (m, e) = bones(target, pole)
            assertTrue("a ${distance(e, target)} mm", distance(e, target) < 1f)
            // El codo, perpendicular a la recta, sale justo hacia el polo.
            val line = unit(d); val elbow = (m - root).toArray(); val p = unit(pole)
            val along = dot(elbow, line); val q = dot(p, line)
            val side = DoubleArray(3) { elbow[it] - along * line[it] }; val wanted = DoubleArray(3) { p[it] - q * line[it] }
            normalize(side); normalize(wanted)
            assertTrue("el codo no va al polo", dot(side, wanted) > 0.999)
        }
    }

    @Test fun twoBonesStretchTowardsAFarTargetAndNeverGiveNaN() {
        val far = root + v(900f, -900f, 900f)
        val (m, e) = bones(far, v(0f, 0f, -1f))
        assertEquals(distance(root, mid) + distance(mid, end), distance(root, e), 0.5f)
        assertTrue(between(e - root, far - root) < 0.1 && between(m - root, far - root) < 0.5)
        for (target in listOf(root, mid, end, far, root + v(0f, 0f, 1e-7f))) for (pole in listOf(v(0f, 0f, 0f), target - root, v(0f, 1f, 0f))) {
            val (x, y) = bones(target, pole)
            for (c in listOf(x, y)) assertTrue("$target $pole → $c", c.x.isFinite() && c.y.isFinite() && c.z.isFinite())
        }
    }

    // --- Miembros del esqueleto ---

    private class Solved(val pose: BodyPose, val result: LimbResult)

    private fun solve(
        s: Skeleton, limb: Limb, target: Vec3, pole: Vec3? = null, contact: String = if (limb.hand) "grip" else "sole",
        base: BodyPose = BodyPose(), orient: Orient = Orient.NONE, aim: Vec3? = null, fingers: Vec3? = null,
    ): Solved {
        val body = BodyState(s).also { it.set(base) }
        val solver = LimbSolver(body, limb, contact)
        val poleArray = pole?.toArray() ?: DoubleArray(3).also(solver::defaultPole)
        solver.solve(target.toArray(), poleArray, orient, aim?.toArray(), fingers?.toArray())
        solver.write(1.0)
        return Solved(body.toPose(), LimbResult(limb, solver.residualMm, solver.orientationErrorDeg, solver.swivelDeg))
    }

    private fun joint(s: Skeleton, pose: BodyPose, id: String) = s.solve(pose)[s.indexOf(id)].apply(s.joints[s.indexOf(id)].center)

    private fun shoulder(s: Skeleton, side: String) = s.joints[s.indexOf("shoulder_$side")].center

    @Test fun restTargetsGiveTheRestPose() {
        for (s in MeasuredSkeleton.all) for (limb in Limb.entries) {
            // Un poco más cerca que del todo estirado.
            val rest = MeasuredSkeleton.contact(s, BodyPose(), limb)
            val r = solve(s, limb, rest)
            assertTrue("$limb ${r.result}", r.result.residualMm < 0.1f)
            if (!limb.hand) for (a in r.pose.angles) assertTrue("$limb $a", abs(a.deg) < 3f)
        }
    }

    /** Barrido por delante, por fuera, por encima y por debajo: la mano llega y nada se sale de sus límites. */
    @Test fun handReachesAroundTheBodyWithinLimits() {
        for (s in MeasuredSkeleton.all) for (side in listOf("L", "R")) {
            val out = if (side == "L") 1f else -1f
            val limb = Limb.of("hand_$side")!!
            for (up in -80..80 step 20) for (around in 0..80 step 20) for (reach in listOf(300f, 420f, 540f)) {
                val e = Math.toRadians(up.toDouble()); val a = Math.toRadians(around.toDouble())
                val d = v((out * cos(e) * sin(a)).toFloat(), (-cos(e) * cos(a)).toFloat(), sin(e).toFloat())
                val target = shoulder(s, side) + v(d.x * reach, d.y * reach, d.z * reach)
                // Con el ritmo del omóplato, como lo pondrá el autor.
                val base = BodyPose(angles = listOf(JointAngle("scapula_$side", "uprot", ((up + 90) / 3f).coerceIn(0f, 60f))))
                val r = solve(s, limb, target, base = base)
                val what = "$side arriba $up fuera $around a $reach: ${r.result}"
                assertTrue(what, r.result.residualMm < 1f)
                assertTrue(what, distance(target, MeasuredSkeleton.contact(s, r.pose, limb)) < 1f)
                assertEquals(what, emptyList<String>(), s.checkLimits(r.pose))
            }
        }
    }

    /**
     * Subir el brazo por delante, por el lado y en diagonal, y cruzarlo por delante del pecho: ni el codo da la vuelta ni ningún
     * cuaternión cambia de signo (en la piel se vería un salto).
     */
    @Test fun sweepsAreContinuous() {
        val s = MeasuredSkeleton.body
        val steps = 400
        fun sweep(what: String, target: (Double) -> Vec3, uprot: (Double) -> Double) {
            var last: Array<DualQuat>? = null
            for (k in 0..steps) {
                val x = k / steps.toDouble()
                val r = solve(s, Limb.HAND_R, shoulder(s, "R") + target(x), base = BodyPose(angles = listOf(JointAngle("scapula_R", "uprot", uprot(x).toFloat()))))
                val now = s.solve(r.pose)
                assertEquals("$what $x", emptyList<String>(), s.checkLimits(r.pose))
                last?.let { before ->
                    for (i in now.indices) {
                        val a = before[i].real; val b = now[i].real
                        val c = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
                        // cos(4°/2)
                        assertTrue("$what: ${s.joints[i].id} salta en $x (cos $c) ${r.result} ${r.pose.angles}", c > 0.99939)
                    }
                }
                last = now
            }
        }
        for (reach in listOf(350.0, 500.0)) for (around in listOf(0, 30, 60, 85)) {
            // Con la mano pegada al costado y el codo muy doblado el polo natural cae donde el hombro no llega; ahí salta (lo dice Clip.check).
            if (reach < 400 && around > 60) continue
            val a = Math.toRadians(around.toDouble())
            sweep("subir a $around° ($reach mm)", { x ->
                val e = Math.toRadians(-80 + 155 * x)
                v((-reach * cos(e) * sin(a)).toFloat(), (-reach * cos(e) * cos(a)).toFloat(), (reach * sin(e)).toFloat())
            }, { x -> 55 * x })
        }
        sweep("cruzar", { x -> Math.toRadians(80 - 110 * x).let { v((-430 * sin(it)).toFloat(), (-430 * cos(it)).toFloat(), -30f) } }, { 25.0 })
    }

    @Test fun jointsPointTowardsThePole() {
        val s = MeasuredSkeleton.body
        // Hacia abajo y hacia fuera, con la mano delante del pecho.
        val target = shoulder(s, "R") + v(60f, -350f, -60f)
        val low = joint(s, solve(s, Limb.HAND_R, target, v(0f, 0f, -1f)).pose, "elbow_R")
        val wide = joint(s, solve(s, Limb.HAND_R, target, v(-1f, 0f, -.3f)).pose, "elbow_R")
        assertTrue("$low $wide", low.z < wide.z - 80 && wide.x < low.x - 80)
        val foot = MeasuredSkeleton.contact(s, BodyPose(), Limb.FOOT_R) + v(0f, 0f, 300f)
        val front = joint(s, solve(s, Limb.FOOT_R, foot, v(0f, -1f, 0f)).pose, "knee_R")
        val out = joint(s, solve(s, Limb.FOOT_R, foot, v(-.6f, -1f, 0f)).pose, "knee_R")
        assertTrue("$front $out", front.y < -250 && out.x < front.x - 80)
    }

    /** Cuántas de `count` posturas al azar dentro de los límites no se recuperan a partir de su contacto, su polo y su agarre. */
    private fun misses(limb: Limb, orient: Orient, count: Int, seed: Int, abduction: ClosedFloatingPointRange<Float>? = null): List<Float> {
        val s = MeasuredSkeleton.body
        val random = Random(seed)
        val out = ArrayList<Float>()
        val (ball, hinge) = limb.joints
        repeat(count) {
            var angles: List<JointAngle>
            do {
                angles = limb.joints.flatMap { id ->
                    s.joints[s.indexOf(id)].limits.map { (axis, limits) ->
                        val r = if (id == ball && axis == "abd" && abduction != null) abduction else limits
                        JointAngle(id, axis, r.start + (r.endInclusive - r.start) * random.nextFloat())
                    }
                }
                // Las dos a la vez no son un hombro posible (ver la prueba de los hombros disfrazados).
            } while (angles.filter { it.joint == ball && it.axis != "rot" }.all { it.deg > 90 })
            val pose = BodyPose(angles = angles)
            val dq = s.solve(pose)
            fun at(id: String) = dq[s.indexOf(id)].apply(s.joints[s.indexOf(id)].center)
            val a = at(ball); val b = at(hinge); val c = at(limb.joints.last())
            val pole = b - v((a.x + c.x) / 2, (a.y + c.y) / 2, (a.z + c.z) / 2)
            val thumb = EndFrame(s, limb).first.let { v(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }
            // Se le da lo que pondría el autor: con agarre, la flexión de muñeca; sin él, todo lo de más abajo del codo.
            val given = angles.filter { if (orient == Orient.GRIP) it.joint.startsWith("wrist") && it.axis == "flex" else it.joint != ball && it.joint != hinge }
            val r = solve(s, limb, MeasuredSkeleton.contact(s, pose, limb), pole, base = BodyPose(angles = given), orient = orient, aim = dq[s.indexOf(limb.joints.last())].applyDirection(thumb))
            assertEquals(emptyList<String>(), s.checkLimits(r.pose))
            if (r.result.residualMm > 2) out += r.result.residualMm
        }
        println("ida y vuelta $limb $orient ${abduction ?: ""}: ${out.size} de $count, ${out.sortedDescending().take(5)}")
        return out
    }

    /**
     * Ida y vuelta: de una postura posible sale un contacto que se puede alcanzar. Lo difícil es la abducción del hombro cerca de
     * 90°, donde flexión y rotación giran casi lo mismo y se topan con sus límites. Fija la tasa de fallos: si sube, algo empeoró.
     */
    @Test fun reachablePosesAreFoundAgain() {
        assertTrue(misses(Limb.HAND_R, Orient.NONE, 6000, 1).size <= 2)
        assertTrue(misses(Limb.HAND_R, Orient.NONE, 6000, 2, 84f..96f).size <= 4)
        assertTrue(misses(Limb.FOOT_R, Orient.NONE, 6000, 3).size <= 2)
        // Con agarre se puede girar la mano de dos maneras; con el brazo recto, la elegida puede quedarse a unos milímetros.
        val grip = misses(Limb.HAND_R, Orient.GRIP, 6000, 4) + misses(Limb.HAND_R, Orient.GRIP, 6000, 5, 84f..96f)
        assertTrue("$grip", grip.size <= 90 && grip.count { it > 7 } <= 6)
    }

    /** Fuera del alcance: el brazo se estira hacia allí, lo que falta se dice y no se inventa nada fuera de límites. */
    @Test fun unreachableTargetsStretchAndReportTheGap() {
        for (s in MeasuredSkeleton.all) for (d in listOf(v(-300f, -1200f, 200f), v(-1500f, -300f, -100f), v(-100f, -200f, -2000f))) {
            val target = shoulder(s, "R") + d
            val r = solve(s, Limb.HAND_R, target)
            val hand = MeasuredSkeleton.contact(s, r.pose, Limb.HAND_R)
            assertEquals(distance(hand, target), r.result.residualMm, 0.2f)
            assertTrue("$d ${r.result}", r.result.residualMm > 100f)
            assertTrue("$d: ${between(hand - shoulder(s, "R"), d)}°", between(hand - shoulder(s, "R"), d) < 1.0)
            assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        }
        // Detrás de la espalda y arriba: lo impide el hombro, no la distancia. Se acerca, y lo dice.
        val s = MeasuredSkeleton.body
        val behind = shoulder(s, "R") + v(400f, 250f, -150f)
        val r = solve(s, Limb.HAND_R, behind)
        assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        val rest = distance(MeasuredSkeleton.contact(s, BodyPose(), Limb.HAND_R), behind)
        assertTrue("${r.result} y en reposo $rest", r.result.residualMm > 5f && r.result.residualMm < rest / 2)
    }

    /**
     * Flexión y abducción por encima de 90° a la vez caben en los límites de cada eje, pero son un hombro del revés (180, 167,
     * −65 = 115° de rotación externa) y con el cuaternión del otro signo: no puede salir nunca, ni con la mano tras la nuca.
     */
    @Test fun impossibleShouldersAreNotDisguisedAsOtherAngles() {
        val s = MeasuredSkeleton.body
        val random = Random(3)
        repeat(1500) {
            val target = shoulder(s, "R") + v(-100f - 350 * random.nextFloat(), -150f + 330 * random.nextFloat(), -150f + 500 * random.nextFloat())
            val r = solve(s, Limb.HAND_R, target, v(-.5f * random.nextFloat(), .5f, -1f), orient = Orient.GRIP, aim = v(1f, 0f, 0f))
            fun deg(axis: String) = r.pose.angles.firstOrNull { it.joint == "shoulder_R" && it.axis == axis }?.deg ?: 0f
            assertTrue("$target ${r.pose.angles}", minOf(deg("flex"), deg("abd")) <= 90.01f)
            assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        }
    }

    @Test fun theOtherLimitsAlsoWinOverThePole() {
        // Un polo imposible (codo hacia arriba y hacia dentro) no rompe el hombro: el codo se queda lo más cerca que puede.
        val s = MeasuredSkeleton.body
        val r = solve(s, Limb.HAND_R, shoulder(s, "R") + v(0f, -380f, -100f), v(1f, 0f, 1f))
        assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        assertTrue("${r.result}", r.result.residualMm < 1f && abs(r.result.swivelDeg) > 20f)
    }

    /** La barra queda a lo largo de la mano, con el pulgar hacia donde se pide, en los dos lados. */
    @Test fun gripAlignsTheHandWithTheBar() {
        for (s in MeasuredSkeleton.all) for (side in listOf("L", "R")) for (sign in listOf(1f, -1f)) {
            val out = if (side == "L") 1f else -1f
            val limb = Limb.of("hand_$side")!!
            val target = shoulder(s, side) + v(0f, -350f, -200f)
            // Pulgar hacia dentro (prono) y hacia fuera (supino).
            val aim = v(-out * sign, 0f, 0f)
            val r = solve(s, limb, target, v(out * .4f, .3f, -1f), orient = Orient.GRIP, aim = aim)
            val what = "$side pulgar $aim ${r.result} ${r.pose.angles}"
            assertTrue(what, r.result.residualMm < 1f && r.result.orientationErrorDeg < 1f)
            val frame = EndFrame(s, limb)
            val thumb = s.solve(r.pose)[s.indexOf("wrist_$side")].applyDirection(v(frame.first[0].toFloat(), frame.first[1].toFloat(), frame.first[2].toFloat()))
            assertTrue(what, between(thumb, aim) < 1.0)
            assertEquals(what, emptyList<String>(), s.checkLimits(r.pose))
            val pron = r.pose.angles.firstOrNull { it.joint == "forearm_$side" }?.deg ?: 0f
            assertTrue(what, if (sign > 0) pron > 100 else pron < 50)
        }
    }

    @Test fun footStaysFlatWithTheKneeBent() {
        for (s in MeasuredSkeleton.all) for (limb in listOf(Limb.FOOT_L, Limb.FOOT_R)) for (lift in listOf(20f, 60f, 150f)) {
            val target = MeasuredSkeleton.contact(s, BodyPose(), limb) + v(0f, -60f - lift, lift)
            val r = solve(s, limb, target, orient = Orient.FLAT, aim = v(0f, 0f, 1f))
            val dq = s.solve(r.pose)[s.indexOf("ankle_${limb.side}")]
            assertTrue("$limb $lift ${r.result} ${r.pose.angles}", between(dq.applyDirection(v(0f, 0f, 1f)), v(0f, 0f, 1f)) < 0.5)
            assertTrue("$limb $lift ${r.result}", r.result.residualMm < 1f)
            assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        }
    }

    @Test fun palmGoesFlatOnASurface() {
        // Mano apoyada delante, a la altura de la cintura, en una superficie horizontal y con los dedos hacia delante.
        for (s in MeasuredSkeleton.all) for (side in listOf("L", "R")) {
            val limb = Limb.of("hand_$side")!!
            val target = shoulder(s, side) + v(0f, -330f, -260f)
            val r = solve(s, limb, target, contact = "palm", orient = Orient.FLAT, aim = v(0f, 0f, -1f), fingers = v(0f, -1f, 0f))
            val f = EndFrame(s, limb)
            val dq = s.solve(r.pose)[s.indexOf("wrist_$side")]
            fun turned(a: DoubleArray) = dq.applyDirection(v(a[0].toFloat(), a[1].toFloat(), a[2].toFloat()))
            assertTrue("$side ${r.result} ${r.pose.angles}", between(turned(f.second), v(0f, 0f, -1f)) < 1.0)
            assertTrue("$side dedos ${turned(f.third)}", between(turned(f.third), v(0f, -1f, 0f)) < 10.0)
            assertEquals(emptyList<String>(), s.checkLimits(r.pose))
        }
    }

    @Test fun leftIsTheMirrorOfTheRight() {
        val s = MeasuredSkeleton.body
        val offset = v(-150f, -300f, 150f)
        val right = solve(s, Limb.HAND_R, shoulder(s, "R") + offset, orient = Orient.GRIP, aim = v(1f, 0f, 0f)).pose
        val left = solve(s, Limb.HAND_L, shoulder(s, "L") + v(150f, -300f, 150f), orient = Orient.GRIP, aim = v(-1f, 0f, 0f)).pose
        assertEquals(right.angles.size, left.angles.size)
        for (a in right.angles) {
            val b = left.angles.first { it.joint == a.joint.dropLast(1) + "L" && it.axis == a.axis }
            assertEquals("${a.joint}.${a.axis}", a.deg, b.deg, 0.3f)
        }
    }

    /** Las fórmulas de [BodyState] son las de [solveInto]. */
    @Test fun bodyStateMatchesTheSkeleton() {
        val s = MeasuredSkeleton.body
        val random = Random(7)
        repeat(20) {
            val pose = BodyPose(
                v(random.nextFloat() * 300, -40f, 80f), eulerDegrees(random.nextFloat() * 360, 20f, random.nextFloat() * 360),
                s.joints.flatMap { j -> j.limits.map { (axis, r) -> JointAngle(j.id, axis, r.start + (r.endInclusive - r.start) * random.nextFloat()) } },
            )
            val body = BodyState(s).also { it.set(pose) }
            s.solve(pose).forEachIndexed { i, dq ->
                val p = s.joints[i].center + v(30f, -50f, 70f)
                val q = p.toArray().also { body.world[i].apply(it, it) }
                assertTrue(s.joints[i].id, distance(dq.apply(p), v(q[0].toFloat(), q[1].toFloat(), q[2].toFloat())) < 0.02f)
            }
            assertEquals(pose.angles.size, body.toPose().angles.size)
        }
    }
}
