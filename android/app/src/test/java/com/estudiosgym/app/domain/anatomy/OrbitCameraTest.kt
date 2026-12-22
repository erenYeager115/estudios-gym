package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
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
}
