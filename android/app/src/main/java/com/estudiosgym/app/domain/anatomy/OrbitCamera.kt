package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Cámara que orbita alrededor de un punto del cuerpo. Ejes del modelo en milímetros: +x a la
 * izquierda del cuerpo, +y hacia la espalda, +z arriba; el cuerpo mira hacia −y.
 * Con `yaw = 0` la cámara está en −y y ve el frente; con `yaw = π` ve la espalda. `pitch` > 0 la sube.
 *
 * Los métodos que cambian o leen el estado son atómicos entre sí (el dedo mueve la cámara en el hilo
 * principal y el dibujador la lee en el hilo de OpenGL).
 */
class OrbitCamera(
    var yaw: Float = 0f,
    var pitch: Float = 0.1f,
    var distance: Float = 3000f,
    var target: Vec3 = Vec3(0f, 0f, 800f),
) {
    val minDistance = 400f
    val maxDistance = 8000f

    // Vista a la que vuelve `reset()`: la orientación inicial, y la distancia y el centro que dejó `frame`.
    private var homeYaw = yaw
    private var homePitch = pitch
    private var homeDistance = distance
    private var homeTarget = target

    /** `true` cuando ya se llamó a [frame] (así la pantalla encuadra una sola vez y conserva el giro). */
    var isFramed = false
        private set

    /** Gira la cámara. `dxRad` suma al giro horizontal; `dyRad` sube (positivo) o baja la cámara, hasta ±80°. */
    @Synchronized
    fun rotate(dxRad: Float, dyRad: Float) {
        if (!dxRad.isFinite() || !dyRad.isFinite()) return
        yaw = wrapAngle(yaw + dxRad)
        pitch = (pitch + dyRad).coerceIn(-MAX_PITCH, MAX_PITCH)
    }

    /** `factor` > 1 acerca (la distancia se divide), < 1 aleja; se queda entre [minDistance] y [maxDistance]. */
    @Synchronized
    fun zoom(factor: Float) {
        if (!factor.isFinite() || factor <= 0f) return
        distance = (distance / factor).coerceIn(minDistance, maxDistance)
    }

    /**
     * Centra la cámara en la caja y la aleja lo justo para que sus ocho esquinas quepan con la
     * orientación actual en una vista de proporción `aspect` (ancho / alto). Esa vista pasa a ser
     * la de [reset].
     */
    @Synchronized
    fun frame(min: Vec3, max: Vec3, aspect: Float = 0.5f) {
        val ratio = if (aspect.isFinite() && aspect > 0.05f) aspect else 0.5f
        val center = Vec3((min.x + max.x) / 2, (min.y + max.y) / 2, (min.z + max.z) / 2)
        computeBasis()
        val basis = basisScratch
        val tanY = tan(FOV_Y / 2) * FIT_MARGIN
        val tanX = tanY * ratio
        var needed = minDistance
        for (x in listOf(min.x, max.x)) for (y in listOf(min.y, max.y)) for (z in listOf(min.z, max.z)) {
            val dx = x - center.x
            val dy = y - center.y
            val dz = z - center.z
            val across = dx * basis[0] + dy * basis[1] + dz * basis[2]
            val up = dx * basis[3] + dy * basis[4] + dz * basis[5]
            val ahead = dx * basis[6] + dy * basis[7] + dz * basis[8] // hacia donde mira: más lejos de la cámara
            needed = max(needed, max(abs(across) / tanX, abs(up) / tanY) - ahead)
        }
        target = center
        distance = needed.coerceIn(minDistance, maxDistance)
        homeDistance = distance
        homeTarget = center
        isFramed = true
    }

    /**
     * Como el otro [frame], pero ajustado a unos puntos (x, y, z seguidos) y no a las esquinas de una caja: con la cámara
     * inclinada o con lo que se mueve en diagonal, las esquinas están vacías y el dibujo quedaba pequeño y descentrado.
     */
    @Synchronized
    fun frame(points: FloatArray, aspect: Float = 0.5f) {
        require(points.size >= 3 && points.size % 3 == 0) { "faltan puntos que encuadrar" }
        val ratio = if (aspect.isFinite() && aspect > 0.05f) aspect else 0.5f
        computeBasis()
        val b = basisScratch
        val tanY = tan(FOV_Y / 2) * FIT_MARGIN
        val tanX = tanY * ratio
        // En los ejes de la cámara: `seen` son los puntos y `middle`, el centro de la vista.
        val seen = FloatArray(points.size) { i -> val p = i - i % 3; val k = 3 * (i % 3); points[p] * b[k] + points[p + 1] * b[k + 1] + points[p + 2] * b[k + 2] }
        val low = FloatArray(3) { k -> (k until seen.size step 3).minOf { seen[it] } }
        val high = FloatArray(3) { k -> (k until seen.size step 3).maxOf { seen[it] } }
        val middle = FloatArray(3) { (low[it] + high[it]) / 2 }
        fun needed(): Float {
            var d = minDistance
            for (i in seen.indices step 3) {
                d = max(d, max(abs(seen[i] - middle[0]) / tanX, abs(seen[i + 1] - middle[1]) / tanY) - (seen[i + 2] - middle[2]))
            }
            return d
        }
        var d = needed()
        // Lo cercano se ve más grande, así que el centro en pantalla no es el de los puntos: se corrige unas pocas veces.
        repeat(6) {
            for (k in 0..1) {
                var least = Float.MAX_VALUE
                var most = -Float.MAX_VALUE
                for (i in seen.indices step 3) {
                    val at = (seen[i + k] - middle[k]) / (d + seen[i + 2] - middle[2])
                    least = min(least, at); most = max(most, at)
                }
                middle[k] += (least + most) / 2 * d
            }
            d = needed()
        }
        target = Vec3(
            middle[0] * b[0] + middle[1] * b[3] + middle[2] * b[6],
            middle[0] * b[1] + middle[1] * b[4] + middle[2] * b[7],
            middle[0] * b[2] + middle[1] * b[5] + middle[2] * b[8],
        )
        distance = d.coerceIn(minDistance, maxDistance)
        homeDistance = distance
        homeTarget = target
        isFramed = true
    }

    /**
     * Vuelve a encuadrar para una vista de proporción `aspect` (p. ej. al girar la pantalla o cambiar el
     * espacio disponible) sin perder lo que hizo el usuario: conserva el giro actual y cuánto acercó o
     * alejó respecto de la vista encuadrada. [reset] vuelve al nuevo encuadre.
     */
    @Synchronized
    fun refit(min: Vec3, max: Vec3, aspect: Float) = refit { frame(min, max, aspect) }

    /** Lo mismo con el encuadre ajustado a unos puntos. */
    @Synchronized
    fun refit(points: FloatArray, aspect: Float) = refit { frame(points, aspect) }

    private inline fun refit(frame: () -> Unit) {
        val zoomRatio = if (isFramed && homeDistance > 0f) distance / homeDistance else 1f
        val userYaw = yaw
        val userPitch = pitch
        // El encuadre se calcula con la orientación inicial, no con la que tenga ahora el cuerpo.
        yaw = homeYaw
        pitch = homePitch
        frame()
        yaw = userYaw
        pitch = userPitch
        distance = (homeDistance * zoomRatio).coerceIn(minDistance, maxDistance)
    }

    /** Vuelve a la vista inicial (de frente, o la encuadrada por [frame]). */
    @Synchronized
    fun reset() {
        yaw = homeYaw
        pitch = homePitch
        distance = homeDistance
        target = homeTarget
    }

    /**
     * Cambia la orientación inicial (la de [reset] y la del encuadre) y la actual, mientras todavía no se haya
     * encuadrado ([isFramed] falso); después no hace nada. Así quien crea la cámara antes de conocer el modelo puede
     * decidir más tarde hacia dónde mira (de frente o de espalda).
     */
    @Synchronized
    fun setHomeOrientation(yaw: Float, pitch: Float = this.pitch) {
        if (isFramed || !yaw.isFinite() || !pitch.isFinite()) return
        this.yaw = wrapAngle(yaw)
        this.pitch = pitch.coerceIn(-MAX_PITCH, MAX_PITCH)
        homeYaw = this.yaw
        homePitch = this.pitch
    }

    /** `view` (16 floats) y `viewProjection` (16 floats), columna a columna, calculadas a la vez con el mismo estado. */
    @Synchronized
    fun matrices(aspect: Float, view: FloatArray, viewProjection: FloatArray) {
        require(view.size >= 16 && viewProjection.size >= 16)
        computeBasis()
        computeEye()
        val b = basisScratch
        // Filas: derecha, arriba y −adelante; la traslación lleva el ojo al origen. Sin arreglos temporales:
        // esto corre en cada cuadro mientras el dedo arrastra.
        for (row in 0..2) {
            val sign = if (row == 2) -1f else 1f
            val x = sign * b[row * 3]
            val y = sign * b[row * 3 + 1]
            val z = sign * b[row * 3 + 2]
            view[row] = x
            view[4 + row] = y
            view[8 + row] = z
            view[12 + row] = -(x * eyeX + y * eyeY + z * eyeZ)
        }
        view[3] = 0f; view[7] = 0f; view[11] = 0f; view[15] = 1f

        val near = max(10f, distance * 0.05f)
        val far = distance + FAR_MARGIN
        val f = 1f / tan(FOV_Y / 2)
        val p = projectionScratch
        p.fill(0f)
        p[0] = f / aspect
        p[5] = f
        p[10] = (far + near) / (near - far)
        p[11] = -1f
        p[14] = 2f * far * near / (near - far)
        // viewProjection = proyección · vista
        for (col in 0..3) for (row in 0..3) {
            var sum = 0f
            for (k in 0..3) sum += p[k * 4 + row] * view[col * 4 + k]
            viewProjection[col * 4 + row] = sum
        }
    }

    /** Proyección · vista (16 floats, columna a columna). */
    @Synchronized
    fun viewProjection(aspect: Float, out: FloatArray) = matrices(aspect, viewScratch, out)

    /** Estado completo, para guardarlo al girar la pantalla (ver [restore]). */
    @Synchronized
    fun snapshot(): FloatArray = floatArrayOf(
        yaw, pitch, distance, target.x, target.y, target.z,
        homeYaw, homePitch, homeDistance, homeTarget.x, homeTarget.y, homeTarget.z,
        if (isFramed) 1f else 0f,
    )

    @Synchronized
    fun restore(values: FloatArray) {
        if (values.size != 13 || values.any { !it.isFinite() }) return
        yaw = values[0]
        pitch = values[1].coerceIn(-MAX_PITCH, MAX_PITCH)
        distance = values[2].coerceIn(minDistance, maxDistance)
        target = Vec3(values[3], values[4], values[5])
        homeYaw = values[6]
        homePitch = values[7]
        homeDistance = values[8]
        homeTarget = Vec3(values[9], values[10], values[11])
        isFramed = values[12] != 0f
    }

    // Reutilizados en cada llamada (todos los métodos que los usan son @Synchronized).
    private val basisScratch = FloatArray(9)
    private val projectionScratch = FloatArray(16)
    private val viewScratch = FloatArray(16)
    private var eyeX = 0f
    private var eyeY = 0f
    private var eyeZ = 0f

    private fun computeEye() {
        val cp = cos(pitch)
        eyeX = target.x + distance * sin(yaw) * cp
        eyeY = target.y - distance * cos(yaw) * cp
        eyeZ = target.z + distance * sin(pitch)
    }

    /** Deja en `basisScratch` derecha, arriba y adelante (9 números, unitarios) de la cámara. */
    private fun computeBasis() {
        val cp = cos(pitch)
        val fx = -sin(yaw) * cp
        val fy = cos(yaw) * cp
        val fz = -sin(pitch)
        // derecha = adelante × (0, 0, 1); como |pitch| ≤ 80° nunca se anula.
        var rx = fy
        var ry = -fx
        val rl = sqrt(rx * rx + ry * ry)
        rx /= rl
        ry /= rl
        // arriba = derecha × adelante
        val b = basisScratch
        b[0] = rx; b[1] = ry; b[2] = 0f
        b[3] = ry * fz; b[4] = -rx * fz; b[5] = rx * fy - ry * fx
        b[6] = fx; b[7] = fy; b[8] = fz
    }

    private fun wrapAngle(a: Float): Float {
        val twoPi = (2 * PI).toFloat()
        var r = a % twoPi
        if (r > PI) r -= twoPi
        if (r < -PI) r += twoPi
        return r
    }

    companion object {
        /** Campo de visión vertical (40°). */
        const val FOV_Y = (40.0 * PI / 180.0).toFloat()
        private val MAX_PITCH = (80.0 * PI / 180.0).toFloat()
        private const val FIT_MARGIN = 0.92f
        private const val FAR_MARGIN = 4000f
    }
}
