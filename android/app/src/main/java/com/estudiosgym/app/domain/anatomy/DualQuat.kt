package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Cuaternión `x·i + y·j + z·k + w`; la parte real (`w`) va la última, como en un `vec4` de GLSL. */
data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {

    /** `this · o`: se aplica primero `o` y después `this`, como en [Mat4.times]. */
    operator fun times(o: Quat) = Quat(
        w * o.x + o.w * x + y * o.z - z * o.y,
        w * o.y + o.w * y + z * o.x - x * o.z,
        w * o.z + o.w * z + x * o.y - y * o.x,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    /** `v` girado; el cuaternión tiene que ser unitario. */
    fun rotate(v: Vec3): Vec3 {
        // v + 2·u × (u × v + w·v)
        val ax = y * v.z - z * v.y + w * v.x
        val ay = z * v.x - x * v.z + w * v.y
        val az = x * v.y - y * v.x + w * v.z
        return Vec3(v.x + 2 * (y * az - z * ay), v.y + 2 * (z * ax - x * az), v.z + 2 * (x * ay - y * ax))
    }

    internal fun length(): Double =
        sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z + w.toDouble() * w)

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        /**
         * Giro de `degrees` grados alrededor de `axis` (no hace falta que sea unitario), con la regla de la mano derecha.
         * Un eje nulo o no finito, o un ángulo no finito, dan la identidad, como [Mat4.rotationAbout].
         */
        fun about(axis: Vec3, degrees: Float): Quat {
            val len = sqrt(axis.x.toDouble() * axis.x + axis.y.toDouble() * axis.y + axis.z.toDouble() * axis.z)
            if (!len.isFinite() || len < 1e-9 || !degrees.isFinite()) return IDENTITY
            val half = halfAngle(degrees.toDouble())
            val s = sin(half) / len
            return Quat((axis.x * s).toFloat(), (axis.y * s).toFloat(), (axis.z * s).toFloat(), cos(half).toFloat())
        }
    }
}

/** Medio ángulo en radianes. `% 720` y no `% 360`: 360° más cambian el signo del cuaternión, que aquí importa (ver [blend]). */
internal fun halfAngle(degrees: Double): Double = (degrees % 720.0) * PI / 360.0

/**
 * Movimiento rígido (giro y traslación) como cuaternión dual `real + ε·dual`, con `dual = ½·(t, 0)·real` y `t` la
 * traslación en mm. Se guarda normalizado (|real| = 1) y **conserva el signo**: `q` y `−q` son el mismo movimiento, pero no
 * se mezclan igual. Una parte real nula o no finita es un `IllegalArgumentException`.
 */
class DualQuat(real: Quat, dual: Quat) {
    val real: Quat
    val dual: Quat

    init {
        val n = real.length()
        require(n.isFinite() && n > MIN_REAL_LENGTH) { "un cuaternión dual necesita una parte real no nula" }
        fun Quat.scaled() = Quat((x / n).toFloat(), (y / n).toFloat(), (z / n).toFloat(), (w / n).toFloat())
        this.real = real.scaled()
        this.dual = dual.scaled()
    }

    /** Punto movido: `rotate(p) + 2·(rw·d − dw·r + r × d)`, con `r` y `d` las partes vectoriales. */
    fun apply(p: Vec3): Vec3 {
        val r = real
        val d = dual
        val turned = r.rotate(p)
        return Vec3(
            turned.x + 2 * (r.w * d.x - d.w * r.x + r.y * d.z - r.z * d.y),
            turned.y + 2 * (r.w * d.y - d.w * r.y + r.z * d.x - r.x * d.z),
            turned.z + 2 * (r.w * d.z - d.w * r.z + r.x * d.y - r.y * d.x),
        )
    }

    /** Dirección (p. ej. una normal) girada, sin trasladar. */
    fun applyDirection(v: Vec3): Vec3 = real.rotate(v)

    companion object {
        val IDENTITY = DualQuat(Quat.IDENTITY, Quat(0f, 0f, 0f, 0f))

        /** Giro alrededor de la recta que pasa por `center` con dirección `axis`; el mismo que [Mat4.rotationAbout]. */
        fun rotationAbout(axis: Vec3, degrees: Float, center: Vec3): DualQuat {
            val q = Quat.about(axis, degrees)
            // ½·(c − R·c)·q = ½·(c·q − q·c) = c × q (parte vectorial), sin restar números grandes.
            return DualQuat(
                q,
                Quat(center.y * q.z - center.z * q.y, center.z * q.x - center.x * q.z, center.x * q.y - center.y * q.x, 0f),
            )
        }
    }
}

private const val MIN_REAL_LENGTH = 1e-6

/**
 * Mezcla de los movimientos `dqs[idx[k]]` con pesos `w[k]` (≥ 0): suma ponderada y normalizada, así que los pesos no tienen
 * que sumar 1. Si la suma se anula (o no hay pesos) queda el movimiento de más peso; nunca da NaN.
 *
 * Con `fixSigns`, a cada movimiento se le pone el signo del de más peso, para ir entre los dos por el camino corto: es lo
 * correcto con cuaterniones de origen cualquiera. Los de [solve] ya traen el signo de la cadena del esqueleto y se mezclan
 * **sin** corregir (`fixSigns = false`, ver [skinVertex]).
 */
fun blend(dqs: Array<DualQuat>, idx: IntArray, w: FloatArray, fixSigns: Boolean = true): DualQuat {
    require(idx.isNotEmpty() && idx.size == w.size) { "${idx.size} índices y ${w.size} pesos" }
    var top = 0
    for (k in w.indices) if (w[k] > w[top]) top = k
    val pivot = dqs[idx[top]]
    val sum = DoubleArray(8)
    for (k in idx.indices) {
        val r = dqs[idx[k]].real
        val d = dqs[idx[k]].dual
        val p = pivot.real
        val opposite = fixSigns && r.x * p.x + r.y * p.y + r.z * p.z + r.w * p.w < 0f
        val weight = if (opposite) -w[k].toDouble() else w[k].toDouble()
        sum[0] += weight * r.x; sum[1] += weight * r.y; sum[2] += weight * r.z; sum[3] += weight * r.w
        sum[4] += weight * d.x; sum[5] += weight * d.y; sum[6] += weight * d.z; sum[7] += weight * d.w
    }
    val n = sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2] + sum[3] * sum[3])
    if (!n.isFinite() || n <= MIN_REAL_LENGTH * w[top]) return pivot
    fun at(k: Int) = (sum[k] / n).toFloat()
    return DualQuat(Quat(at(0), at(1), at(2), at(3)), Quat(at(4), at(5), at(6), at(7)))
}
