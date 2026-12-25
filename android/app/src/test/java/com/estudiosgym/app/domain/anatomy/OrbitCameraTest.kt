package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitCameraTest {

    private val boxMin = Vec3(-300f, -150f, 0f)
    private val boxMax = Vec3(300f, 150f, 1800f)

    /** Proyecta un punto con la matriz (columna a columna) y devuelve x, y, z, w de recorte. */
    private fun clip(m: FloatArray, p: Vec3): FloatArray = FloatArray(4) { row ->
        m[row] * p.x + m[4 + row] * p.y + m[8 + row] * p.z + m[12 + row]
    }

    private fun corners(min: Vec3, max: Vec3) = listOf(min.x, max.x).flatMap { x ->
        listOf(min.y, max.y).flatMap { y -> listOf(min.z, max.z).map { z -> Vec3(x, y, z) } }
    }

    private fun matrix(camera: OrbitCamera, aspect: Float) = FloatArray(16).also { camera.viewProjection(aspect, it) }

    @Test fun frameKeepsAllEightCornersInside() {
        for (aspect in listOf(0.45f, 0.5f, 1f, 1.8f)) {
            val camera = OrbitCamera()
            camera.frame(boxMin, boxMax, aspect)
            val m = matrix(camera, aspect)
            for (corner in corners(boxMin, boxMax)) {
                val c = clip(m, corner)
                assertTrue("w > 0 en $corner", c[3] > 0f)
                assertTrue("x en $corner, aspecto $aspect: ${c[0] / c[3]}", Math.abs(c[0] / c[3]) <= 1f)
                assertTrue("y en $corner, aspecto $aspect: ${c[1] / c[3]}", Math.abs(c[1] / c[3]) <= 1f)
            }
        }
    }

    /** Lo que ocupa en pantalla una nube de puntos: x mín., x máx., y mín., y máx. (−1 a 1). */
    private fun extent(m: FloatArray, points: FloatArray): FloatArray {
        val c = points.toList().chunked(3).map { clip(m, Vec3(it[0], it[1], it[2])) }
        assertTrue(c.all { it[3] > 0f })
        return floatArrayOf(c.minOf { it[0] / it[3] }, c.maxOf { it[0] / it[3] }, c.minOf { it[1] / it[3] }, c.maxOf { it[1] / it[3] })
    }

    @Test fun framingPointsFillsTheViewAndCentresThem() {
        // Un arco en diagonal: su caja está casi vacía. Desde arriba y girado, como las tarjetas de «Qué hace».
        val points = FloatArray(60) { i -> val a = i / 3 / 19f; when (i % 3) { 0 -> -700f * a; 1 -> -500f * a * a; else -> 900f + 500f * a } }
        for (aspect in listOf(0.5f, 1.5f)) for (pitch in listOf(0.1f, 0.9f)) for (yaw in listOf(0f, -1.57f, 2.5f)) {
            val camera = OrbitCamera(yaw = yaw, pitch = pitch)
            camera.frame(points, aspect)
            val e = extent(matrix(camera, aspect), points)
            assertTrue("${e.toList()}", e[0] >= -1f && e[1] <= 1f && e[2] >= -1f && e[3] <= 1f)
            assertEquals("centrado en x", 0f, e[0] + e[1], 0.04f)
            assertEquals("centrado en y", 0f, e[2] + e[3], 0.04f)
            if (camera.distance > camera.minDistance) assertTrue("llena un lado: ${e.toList()}", maxOf(e[1] - e[0], e[3] - e[2]) > 1.7f)
        }
    }

    @Test fun refittingPointsKeepsTheUsersTurnAndZoom() {
        val points = floatArrayOf(-300f, 0f, 0f, 300f, 0f, 1800f)
        val camera = OrbitCamera()
        camera.frame(points, 0.5f)
        camera.rotate(1f, 0.2f)
        camera.zoom(2f)
        val yaw = camera.yaw
        camera.refit(points, 2f)
        val reference = OrbitCamera().also { it.frame(points, 2f) }
        assertEquals(yaw, camera.yaw, 1e-5f)
        assertEquals(reference.distance / 2, camera.distance, 1f)
    }

    @Test fun frameDoesNotLeaveTheBodyTiny() {
        val camera = OrbitCamera()
        camera.frame(boxMin, boxMax, 0.5f)
        val m = matrix(camera, 0.5f)
        val ys = corners(boxMin, boxMax).map { clip(m, it).let { c -> c[1] / c[3] } }
        assertTrue("el cuerpo debe ocupar la mayor parte del alto: ${ys.max() - ys.min()}", ys.max() - ys.min() > 1.4f)
    }

    @Test fun frameCentersOnTheBox() {
        val camera = OrbitCamera()
        camera.frame(boxMin, boxMax, 0.5f)
        assertEquals(0f, camera.target.x, 1e-3f)
        assertEquals(0f, camera.target.y, 1e-3f)
        assertEquals(900f, camera.target.z, 1e-3f)
        assertTrue(camera.isFramed)
    }

    @Test fun refitFramesForTheRealAspectAndKeepsTheUsersView() {
        val camera = OrbitCamera()
        camera.frame(boxMin, boxMax, 0.5f)
        val portraitDistance = camera.distance
        camera.rotate(1f, 0.3f)   // el usuario gira y acerca
        camera.zoom(2f)
        val yaw = camera.yaw
        val pitch = camera.pitch
        val zoomRatio = camera.distance / portraitDistance
        // La vista pasa a ser muy ancha (p. ej. el móvil en horizontal).
        camera.refit(boxMin, boxMax, 2f)
        assertEquals(yaw, camera.yaw, 0f)
        assertEquals(pitch, camera.pitch, 0f)
        // Se conserva cuánto acercó el usuario respecto de la vista encuadrada.
        val reference = OrbitCamera().also { it.frame(boxMin, boxMax, 2f) }
        assertEquals(reference.distance * zoomRatio, camera.distance, 1e-2f)
        // Y reset vuelve al encuadre bueno para ese aspecto, de frente.
        camera.reset()
        assertEquals(reference.distance, camera.distance, 1e-2f)
        assertEquals(0f, camera.yaw, 0f)
    }

    @Test fun refitAfterTurningStillFitsTheBodyAtHome() {
        for (aspect in listOf(0.3f, 0.5f, 1f, 2f)) {
            val camera = OrbitCamera()
            camera.frame(boxMin, boxMax, 0.5f)
            camera.rotate(Math.PI.toFloat() / 2, 0f) // de perfil, donde la caja se ve más estrecha
            camera.refit(boxMin, boxMax, aspect)
            camera.reset()
            val m = matrix(camera, aspect)
            for (corner in corners(boxMin, boxMax)) {
                val c = clip(m, corner)
                assertTrue("x $aspect ${c[0] / c[3]}", Math.abs(c[0] / c[3]) <= 1f)
                assertTrue("y $aspect ${c[1] / c[3]}", Math.abs(c[1] / c[3]) <= 1f)
            }
        }
    }

    @Test fun pitchIsLimitedToEightyDegrees() {
        val limit = Math.toRadians(80.0).toFloat()
        val camera = OrbitCamera()
        camera.rotate(0f, 10f)
        assertEquals(limit, camera.pitch, 1e-5f)
        camera.rotate(0f, -100f)
        assertEquals(-limit, camera.pitch, 1e-5f)
    }

    @Test fun yawAccumulatesAndStaysNormalised() {
        val camera = OrbitCamera()
        camera.rotate(0.25f, 0f)
        assertEquals(0.25f, camera.yaw, 1e-6f)
        camera.rotate(7f, 0f)
        assertTrue(camera.yaw in (-PI.toFloat() - 1e-4f)..(PI.toFloat() + 1e-4f))
        assertEquals(Math.sin(7.25), Math.sin(camera.yaw.toDouble()), 1e-4)
    }

    @Test fun zoomRespectsLimits() {
        val camera = OrbitCamera()
        camera.zoom(1000f)
        assertEquals(camera.minDistance, camera.distance, 1e-3f)
        camera.zoom(0.0001f)
        assertEquals(camera.maxDistance, camera.distance, 1e-3f)
    }

    @Test fun zoomFactorAboveOneGetsCloser() {
        val camera = OrbitCamera(distance = 3000f)
        camera.zoom(2f)
        assertEquals(1500f, camera.distance, 1e-3f)
        camera.zoom(0.5f)
        assertEquals(3000f, camera.distance, 1e-3f)
    }

    @Test fun invalidZoomFactorIsIgnored() {
        val camera = OrbitCamera(distance = 3000f)
        camera.zoom(0f)
        camera.zoom(Float.NaN)
        camera.zoom(-2f)
        assertEquals(3000f, camera.distance, 1e-3f)
    }

    @Test fun yawZeroSeesTheChestAndYawPiTheBack() {
        // Pecho: y menor (el cuerpo mira hacia −y). Con yaw 0 la cámara está en −y y el pecho queda delante.
        val chest = Vec3(0f, -100f, 1300f)
        val back = Vec3(0f, 100f, 1300f)
        val front = OrbitCamera(yaw = 0f)
        val mFront = matrix(front, 0.5f)
        assertTrue(clip(mFront, chest)[3] < clip(mFront, back)[3])

        val behind = OrbitCamera(yaw = PI.toFloat())
        val mBehind = matrix(behind, 0.5f)
        assertTrue(clip(mBehind, back)[3] < clip(mBehind, chest)[3])
    }

    @Test fun leftOfTheBodyIsOnTheRightOfTheScreenFromTheFront() {
        val left = Vec3(300f, 0f, 900f)
        val mFront = matrix(OrbitCamera(yaw = 0f), 0.5f)
        val c = clip(mFront, left)
        assertTrue(c[0] / c[3] > 0f)
        val mBack = matrix(OrbitCamera(yaw = PI.toFloat()), 0.5f)
        val d = clip(mBack, left)
        assertTrue(d[0] / d[3] < 0f)
    }

    @Test fun positiveZIsUpOnScreen() {
        val m = matrix(OrbitCamera(), 0.5f)
        val head = clip(m, Vec3(0f, 0f, 1700f))
        val feet = clip(m, Vec3(0f, 0f, 50f))
        assertTrue(head[1] / head[3] > feet[1] / feet[3])
    }

    @Test fun matrixIsColumnMajorWithTargetAtCentre() {
        val camera = OrbitCamera()
        val c = clip(matrix(camera, 1f), camera.target)
        assertEquals(0f, c[0] / c[3], 1e-4f)
        assertEquals(0f, c[1] / c[3], 1e-4f)
    }

    @Test fun resetGoesBackToTheFramedView() {
        val camera = OrbitCamera()
        camera.frame(boxMin, boxMax, 0.5f)
        val distance = camera.distance
        camera.rotate(2f, 0.5f)
        camera.zoom(3f)
        camera.reset()
        assertEquals(0f, camera.yaw, 1e-6f)
        assertEquals(0.1f, camera.pitch, 1e-6f)
        assertEquals(distance, camera.distance, 1e-3f)
        assertEquals(900f, camera.target.z, 1e-3f)
    }

    @Test fun resetWithoutFramingGoesBackToTheConstructorValues() {
        val camera = OrbitCamera(yaw = 0f, pitch = 0.1f, distance = 3000f, target = Vec3(0f, 0f, 800f))
        camera.rotate(1f, 1f)
        camera.zoom(2f)
        camera.reset()
        assertEquals(3000f, camera.distance, 1e-3f)
        assertEquals(800f, camera.target.z, 1e-3f)
        assertFalse(camera.isFramed)
    }

    @Test fun snapshotRestoresEveryField() {
        val a = OrbitCamera()
        a.frame(boxMin, boxMax, 0.5f)
        a.rotate(1.2f, -0.3f)
        a.zoom(1.5f)
        val b = OrbitCamera()
        b.restore(a.snapshot())
        assertEquals(a.yaw, b.yaw, 0f)
        assertEquals(a.pitch, b.pitch, 0f)
        assertEquals(a.distance, b.distance, 0f)
        assertEquals(a.target, b.target)
        assertTrue(b.isFramed)
        b.reset()
        a.reset()
        assertEquals(a.distance, b.distance, 0f)
    }

    @Test fun setHomeOrientationChangesTheViewResetGoesBackToUntilFramed() {
        val camera = OrbitCamera()
        camera.setHomeOrientation(Math.PI.toFloat(), 0.4f)
        assertEquals(Math.PI.toFloat(), camera.yaw, 1e-5f)
        camera.frame(boxMin, boxMax, 0.5f)
        camera.rotate(1f, 0.1f)
        camera.reset()
        assertEquals(Math.PI.toFloat(), camera.yaw, 1e-5f)
        assertEquals(0.4f, camera.pitch, 1e-5f)
    }

    @Test fun setHomeOrientationDoesNothingOnceFramedOrWithNonFiniteValues() {
        val camera = OrbitCamera()
        camera.setHomeOrientation(Float.NaN, 0.4f)
        assertEquals(0f, camera.yaw, 0f)
        camera.frame(boxMin, boxMax, 0.5f)
        camera.setHomeOrientation(2f, 0.7f)
        assertEquals(0f, camera.yaw, 0f)
        assertEquals(0.1f, camera.pitch, 1e-6f)
    }

    /** Bytes asignados por este hilo hasta ahora (solo HotSpot, que es lo que corre las pruebas). */
    private fun allocatedBytes(): Long {
        val bean = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        @Suppress("DEPRECATION")
        return bean.getThreadAllocatedBytes(Thread.currentThread().id)
    }

    @Test fun matricesDoesNotAllocateOnceWarm() {
        val camera = OrbitCamera()
        camera.frame(boxMin, boxMax, 0.5f)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        repeat(20_000) { camera.matrices(0.5f, view, vp); camera.viewProjection(0.5f, vp) }
        val before = allocatedBytes()
        repeat(2_000) { camera.matrices(0.5f, view, vp); camera.viewProjection(0.5f, vp) }
        val used = allocatedBytes() - before
        // Cuatro mil llamadas por cuadro de arrastre no pueden dejar basura: se admite solo el ruido de medir.
        assertTrue("se asignaron $used bytes en 4000 llamadas", used < 2_000)
    }

    // --- Acercarse donde se le dice ---

    /** La caja del cuerpo de las pruebas de acercamiento. */
    private val bodyMin = Vec3(-300f, -150f, 0f)
    private val bodyMax = Vec3(300f, 150f, 1800f)

    private fun framed(aspect: Float = 0.6f, pitch: Float = 0.1f) = OrbitCamera(pitch = pitch).also {
        it.setBounds(bodyMin, bodyMax)
        it.frame(bodyMin, bodyMax, aspect)
    }

    /** Dónde se ve un punto: x e y de −1 a 1. */
    private fun onScreen(camera: OrbitCamera, p: Vec3): Pair<Float, Float> {
        val c = clip(matrix(camera, camera.aspect), p)
        assertTrue("detrás de la cámara: $p", c[3] > 0f)
        return c[0] / c[3] to c[1] / c[3]
    }

    private fun minus(a: Vec3, b: Vec3) = Vec3(a.x - b.x, a.y - b.y, a.z - b.z)
    private fun dot(a: Vec3, b: Vec3) = a.x * b.x + a.y * b.y + a.z * b.z
    private fun length(a: Vec3) = sqrt(dot(a, a))

    /** El ojo y lo lejos que está del centro: la distancia efectiva. */
    private fun eye(camera: OrbitCamera) = camera.ray(0f, 0f).origin
    private fun effective(camera: OrbitCamera) = length(minus(eye(camera), camera.target))

    private fun inside(p: Vec3) = p.x in bodyMin.x..bodyMax.x && p.y in bodyMin.y..bodyMax.y && p.z in bodyMin.z..bodyMax.z

    @Test fun aspectIsTheLastOneFramed() {
        val camera = OrbitCamera()
        assertEquals(0.5f, camera.aspect, 0f)
        camera.frame(boxMin, boxMax, 0.6f)
        assertEquals(0.6f, camera.aspect, 0f)
        camera.refit(boxMin, boxMax, 1.6f)
        assertEquals(1.6f, camera.aspect, 0f)
        camera.frame(floatArrayOf(-300f, 0f, 0f, 300f, 0f, 1800f), 0.8f)
        assertEquals(0.8f, camera.aspect, 0f)
    }

    @Test fun pinchKeepsTheBodyPointUnderTheFingers() {
        // Pecho, brazo, muslo y gemelo.
        val points = listOf(Vec3(0f, -110f, 1300f), Vec3(220f, -40f, 1250f), Vec3(100f, -80f, 700f), Vec3(-100f, 90f, 450f))
        for (point in points) for (pitch in listOf(0f, 0.6f)) for (factor in listOf(1.5f, 3f, 0.5f)) {
            val camera = framed(pitch = pitch)
            val before = onScreen(camera, point)
            camera.zoomAt(factor, before.first, before.second)
            val after = onScreen(camera, point)
            val what = "$point pitch $pitch factor $factor: $before → $after"
            assertEquals(what, before.first, after.first, 0.02f)
            assertEquals(what, before.second, after.second, 0.02f)
        }
    }

    @Test fun pinchingAgainstTheBodyDoesNotSlideTheView() {
        val camera = framed()
        repeat(40) { camera.zoomAt(1.3f, 0.2f, 0.1f) }
        val target = camera.target
        val distance = effective(camera)
        assertEquals("parado a 60 mm de la caja", 60f, -150f - eye(camera).y, 5f)
        camera.zoomAt(1.3f, 0.2f, 0.1f)
        assertEquals(target, camera.target)
        assertEquals(distance, effective(camera), 1e-2f)
        // Y alejarse responde al primer pellizco.
        camera.zoomAt(0.5f, 0f, 0f)
        assertEquals(distance * 2, effective(camera), 1e-1f)
    }

    @Test fun panMovesTheTargetPlaneWithTheFingers() {
        for (pitch in listOf(0f, 0.6f)) {
            val camera = framed(pitch = pitch)
            camera.rotate(0.7f, 0f)
            // Un punto a la misma profundidad que el centro.
            val ray = camera.ray(-0.2f, 0.3f)
            val toTarget = minus(camera.target, ray.origin)
            val s = length(toTarget) * length(toTarget) / dot(ray.direction, toTarget)
            val point = Vec3(ray.origin.x + s * ray.direction.x, ray.origin.y + s * ray.direction.y, ray.origin.z + s * ray.direction.z)
            camera.pan(0.15f, -0.1f)
            val after = onScreen(camera, point)
            assertEquals(-0.05f, after.first, 0.02f)
            assertEquals(0.2f, after.second, 0.02f)
        }
    }

    @Test fun targetStaysInsideTheBody() {
        val camera = framed(pitch = 0.6f)
        camera.rotate(0.7f, 0f)
        for ((dx, dy) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
            repeat(20) {
                camera.pan(dx, dy)
                assertTrue("pan $dx $dy: ${camera.target}", inside(camera.target))
            }
        }
        for ((x, y) in listOf(1f to 1f, -1f to -1f, 1f to -1f, -1f to 1f)) {
            repeat(20) {
                camera.zoomAt(0.8f, x, y)
                assertTrue("zoomAt $x $y: ${camera.target}", inside(camera.target))
            }
        }
        camera.moveTo(CameraView(0f, 0f, 500f, Vec3(9000f, -9000f, 9000f)))
        assertEquals(Vec3(300f, -150f, 1800f), camera.target)
    }

    @Test fun turningCloseUpStaysOutsideTheBody() {
        val camera = framed()
        camera.moveTo(CameraView(0f, 0f, 200f, Vec3(220f, 0f, 1250f)))
        val atStart = effective(camera)
        for (pitch in listOf(-1f, 0f, 1f)) {
            camera.rotate(0f, pitch - camera.pitch)
            repeat(72) {
                camera.rotate((2 * PI / 72).toFloat(), 0f)
                val at = eye(camera)
                assertFalse("ojo dentro con pitch $pitch: $at", inside(at))
                // La matriz usa el mismo ojo: el centro sigue en medio.
                val (x, y) = onScreen(camera, camera.target)
                assertEquals(0f, x, 1e-3f)
                assertEquals(0f, y, 1e-3f)
            }
        }
        assertEquals(200f, camera.distance, 0f)
        camera.rotate(0f, -camera.pitch)
        assertEquals(atStart, effective(camera), 1e-1f)
    }

    @Test fun refitKeepsAMovedTarget() {
        val camera = framed()
        val moved = Vec3(220f, 0f, 1250f)
        camera.moveTo(CameraView(0.5f, 0.2f, 300f, moved))
        val ratio = 300f / camera.homeView().distance
        camera.refit(bodyMin, bodyMax, 1.6f)
        assertEquals(moved, camera.target)
        val reference = OrbitCamera().also { it.frame(bodyMin, bodyMax, 1.6f) }
        assertEquals(reference.distance * ratio, camera.distance, 1e-2f)
        assertEquals(reference.target, camera.homeView().target)
    }

    @Test fun refitWithoutMovingStillRecentres() {
        val camera = framed()
        camera.zoom(2f)
        val max = Vec3(300f, 150f, 1400f)
        camera.refit(bodyMin, max, 1.6f)
        assertEquals(700f, camera.target.z, 1e-3f)
    }

    @Test fun viewOfFitsTheBox() {
        val min = Vec3(190f, -30f, 1100f)
        val max = Vec3(250f, 30f, 1350f)
        for (aspect in listOf(0.6f, 1.6f)) {
            val camera = framed(aspect)
            val current = camera.view()
            val home = camera.homeView()
            val view = camera.viewOf(min, max, 0.8f, 0.3f)
            assertEquals(current.distance, camera.view().distance, 0f)
            assertEquals(current.yaw, camera.view().yaw, 0f)
            assertEquals(current.target, camera.view().target)
            assertEquals(home.distance, camera.homeView().distance, 0f)
            assertEquals(home.target, camera.homeView().target)

            val free = OrbitCamera().also { it.frame(bodyMin, bodyMax, aspect) }
            free.moveTo(view)
            val seen = corners(min, max).map { onScreen(free, it) }
            val most = seen.maxOf { maxOf(abs(it.first), abs(it.second)) }
            assertTrue("aspecto $aspect: $seen", most <= 1f && most >= 0.8f)
        }
    }

    @Test fun closeViewsGoDownTo150AndSurviveRestore() {
        val camera = framed()
        val tiny = camera.viewOf(Vec3(0f, 0f, 900f), Vec3(1f, 1f, 901f), 0f, 0f)
        assertEquals(150f, tiny.distance, 0f)
        camera.moveTo(CameraView(0f, 0f, 1f, Vec3(0f, 0f, 900f)))
        assertEquals(150f, camera.distance, 0f)
        camera.moveTo(CameraView(0f, 0f, 250f, Vec3(0f, 0f, 900f)))
        val restored = OrbitCamera().also { it.restore(camera.snapshot()) }
        assertEquals(250f, restored.distance, 0f)
        // `zoom` no aleja al pedir acercar desde una vista más cercana que su mínimo.
        restored.zoom(1.2f)
        assertEquals(250f, restored.distance, 0f)
        restored.zoom(0.5f)
        assertEquals(500f, restored.distance, 1e-3f)
    }

    @Test fun moveToDoesNotChangeTheResetView() {
        val camera = framed()
        val home = camera.homeView()
        camera.moveTo(CameraView(4f, 3f, 99_000f, Vec3(0f, 0f, 500f)))
        assertEquals((4 - 2 * PI).toFloat(), camera.yaw, 1e-5f)
        assertEquals(Math.toRadians(80.0).toFloat(), camera.pitch, 1e-5f)
        assertEquals(camera.maxDistance, camera.distance, 0f)
        camera.reset()
        assertEquals(home.distance, camera.distance, 0f)
        assertEquals(home.target, camera.target)
        assertEquals(home.yaw, camera.yaw, 0f)
    }

    @Test fun rayGoesThroughTheProjectedPoint() {
        val points = listOf(Vec3(0f, -110f, 1300f), Vec3(220f, -40f, 1250f), Vec3(-100f, 90f, 450f))
        for (close in listOf(false, true)) for (point in points) {
            val camera = framed(pitch = 0.6f)
            camera.rotate(0.7f, 0f)
            // Muy cerca, con el ojo apartado por la caja.
            if (close) camera.moveTo(CameraView(0.7f, 0.6f, 150f, point))
            val (x, y) = onScreen(camera, point)
            val ray = camera.ray(x, y)
            assertEquals(1f, length(ray.direction), 1e-5f)
            val to = minus(point, ray.origin)
            val along = dot(to, ray.direction)
            val off = Vec3(to.x - along * ray.direction.x, to.y - along * ray.direction.y, to.z - along * ray.direction.z)
            assertTrue("a ${length(off)} mm de $point", along > 0f && length(off) < 1f)
        }
    }

    @Test fun nonFiniteValuesDoNothing() {
        val camera = framed()
        val before = camera.snapshot()
        val nan = Float.NaN
        val infinite = Float.POSITIVE_INFINITY
        camera.zoomAt(0f, 0f, 0f)
        camera.zoomAt(-1f, 0f, 0f)
        camera.zoomAt(nan, 0f, 0f)
        camera.zoomAt(2f, nan, 0f)
        camera.zoomAt(2f, 0f, infinite)
        camera.pan(nan, 0f)
        camera.pan(0f, infinite)
        val target = camera.target
        camera.moveTo(CameraView(nan, 0f, 500f, target))
        camera.moveTo(CameraView(0f, infinite, 500f, target))
        camera.moveTo(CameraView(0f, 0f, nan, target))
        camera.moveTo(CameraView(0f, 0f, 500f, Vec3(0f, nan, 0f)))
        camera.setBounds(Vec3(nan, 0f, 0f), bodyMax)
        camera.setBounds(bodyMax, bodyMin) // del revés
        camera.pan(0f, 0f)
        assertArrayEquals(before, camera.snapshot(), 0f)
    }

    /** El punto que se ve en (`x`, `y`) a la misma profundidad que el centro. */
    private fun atTargetDepth(camera: OrbitCamera, x: Float, y: Float): Vec3 {
        val ray = camera.ray(x, y)
        val toTarget = minus(camera.target, ray.origin)
        val s = dot(toTarget, toTarget) / dot(ray.direction, toTarget)
        return Vec3(ray.origin.x + s * ray.direction.x, ray.origin.y + s * ray.direction.y, ray.origin.z + s * ray.direction.z)
    }

    @Test fun panThereAndBackAgainstTheBodyDoesNotRatchet() {
        val quarter = (PI / 4).toFloat()
        // Pasos pequeños, como al arrastrar, y un solo salto grande.
        for (pitch in listOf(0f, 0.6f)) for ((steps, dx, dy) in listOf(Triple(20, -0.05f, 0f), Triple(20, -0.03f, -0.02f), Triple(1, -0.8f, 0f))) {
            val camera = framed()
            camera.moveTo(CameraView(quarter, pitch, 200f, Vec3(0f, 0f, 900f)))
            val target = camera.target
            val distance = effective(camera)
            assertTrue("pegado al cuerpo: $distance", distance > 210f)
            repeat(steps) { camera.pan(dx, dy) }
            val what = "pitch $pitch, $steps × ($dx, $dy)"
            assertTrue(what, length(minus(camera.target, target)) > 20f)
            repeat(steps) { camera.pan(-dx, -dy) }
            assertEquals(what, 0f, length(minus(camera.target, target)), 0.5f)
            assertEquals(what, distance, effective(camera), 0.5f)
            assertEquals(what, 200f, camera.distance, 0f)
        }
    }

    @Test fun pinchAtAnAngleAgainstTheBodyKeepsThePointUnderTheFingers() {
        val quarter = (PI / 4).toFloat()
        for (yaw in listOf(quarter, -quarter)) for (pitch in listOf(0f, 0.4f)) for (factor in listOf(3f, 10f)) {
            for ((x, y) in listOf(0.5f to 0.3f, -0.5f to -0.3f)) {
                val camera = framed()
                camera.moveTo(CameraView(yaw, pitch, 600f, Vec3(0f, 0f, 900f)))
                val point = atTargetDepth(camera, x, y)
                camera.zoomAt(factor, x, y)
                val what = "giro $yaw pitch $pitch factor $factor en ($x, $y)"
                val after = onScreen(camera, point)
                assertEquals(what, x, after.first, 0.02f)
                assertEquals(what, y, after.second, 0.02f)
                assertTrue("el centro no llega al borde de la caja: ${camera.target}", abs(camera.target.x) < 299f && abs(camera.target.y) < 149f)
                assertTrue(what, camera.distance < 350f)
                assertEquals("el ojo no se empuja: $what", camera.distance, effective(camera), 0.5f)
            }
        }
    }

    /** Con el centro en el borde de la caja el punto ya no puede seguir al dedo, pero la distancia sigue siendo coherente. */
    @Test fun pinchAtTheEdgeOfTheBoxNeitherPushesTheEyeNorMovesAway() {
        val camera = framed()
        camera.moveTo(CameraView((PI / 4).toFloat(), 0f, 600f, Vec3(295f, 0f, 900f)))
        val before = effective(camera)
        camera.zoomAt(3f, 0.8f, 0f)
        assertEquals(300f, camera.target.x, 1e-3f)
        assertTrue(camera.distance < before)
        assertEquals(camera.distance, effective(camera), 0.5f)
    }

    @Test fun zoomingOutALittleNeverJumpsFar() {
        val camera = framed()
        camera.moveTo(CameraView(-1.691f, 0f, 200f, Vec3(130f, 130f, 505f)))
        val target = camera.target
        val distance = effective(camera)
        camera.zoomAt(0.99f, -0.57f, -0.41f)
        assertEquals(distance, effective(camera), distance * 0.05f)
        assertTrue("el centro salta ${length(minus(camera.target, target))} mm", length(minus(camera.target, target)) < 10f)
    }

    /**
     * Al alejar, la distancia efectiva es la pedida (con un 10 % de margen) o la que impone la caja en el centro que
     * corresponde a la distancia pedida; nunca una raíz lejana.
     */
    @Test fun zoomingOutStaysNearTheRequestedDistance() {
        val camera = framed()
        val probe = framed()
        val tanY = tan(OrbitCamera.FOV_Y / 2)
        val centers = listOf(
            Vec3(0f, 0f, 900f), Vec3(130f, 130f, 505f), Vec3(-290f, 0f, 900f), Vec3(0f, -145f, 900f),
            Vec3(290f, 140f, 1780f), Vec3(0f, 0f, 20f),
        )
        val ndc = listOf(-0.9f, -0.57f, -0.41f, 0f, 0.5f, 0.9f)
        for (yaw in listOf(-3f, -2.4f, -1.691f, -1.5f, -0.8f, -0.1f, 0f, 0.8f, 1.6f, 2.4f, 3f))
            for (pitch in listOf(-1f, 0f, 0.6f, 1.3f)) for (center in centers) for (start in listOf(150f, 200f, 600f))
                for (x in ndc) for (y in ndc) for (factor in listOf(0.99f, 0.9f)) {
                    camera.moveTo(CameraView(yaw, pitch, start, center))
                    val from = effective(camera)
                    val requested = from / factor
                    // El centro que deja el rayo del dedo a la distancia pedida, y lo que la caja impone allí.
                    val across = x * tanY * camera.aspect * (from - requested)
                    val up = y * tanY * (from - requested)
                    val rx = cos(yaw)
                    val ry = sin(yaw)
                    val fx = -sin(yaw) * cos(pitch)
                    val fy = cos(yaw) * cos(pitch)
                    val fz = -sin(pitch)
                    val asked = Vec3(
                        center.x + across * rx + up * ry * fz,
                        center.y + across * ry - up * rx * fz,
                        center.z + up * (rx * fy - ry * fx),
                    )
                    probe.moveTo(CameraView(yaw, pitch, 150f, asked))
                    val allowed = maxOf(requested * 1.1f, effective(probe) + 1f)
                    camera.zoomAt(factor, x, y)
                    val got = effective(camera)
                    assertTrue(
                        "giro $yaw pitch $pitch centro $center desde $start factor $factor en ($x, $y): pedía $requested, sale $got",
                        got <= allowed,
                    )
                }
    }

    @Test fun zoomFactorOneMovesNothing() {
        val camera = framed()
        camera.moveTo(CameraView(-1.691f, 0f, 200f, Vec3(130f, 130f, 505f)))
        val before = camera.snapshot()
        camera.zoomAt(1f, -0.57f, -0.41f)
        assertArrayEquals(before, camera.snapshot(), 0f)
    }

    @Test fun matricesDoesNotAllocateWithBounds() {
        val camera = framed()
        camera.moveTo(CameraView(0.4f, 0.3f, 150f, Vec3(220f, 0f, 1250f)))
        val view = FloatArray(16)
        val vp = FloatArray(16)
        repeat(20_000) { camera.matrices(0.5f, view, vp) }
        val before = allocatedBytes()
        repeat(4_000) { camera.matrices(0.5f, view, vp) }
        val used = allocatedBytes() - before
        assertTrue("se asignaron $used bytes en 4000 llamadas", used < 2_000)
    }
}
