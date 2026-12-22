package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/**
 * Movimiento rígido mutable (`p' = r·p + t`, `r` fila a fila) en doble precisión: lo usan la cinemática inversa y el material
 * para calcular cada cuadro sin reservar memoria.
 */
internal class Rigid {
    val r = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
    val t = DoubleArray(3)

    fun set(o: Rigid) {
        o.r.copyInto(r)
        o.t.copyInto(t)
    }

    /** Giro `q` (unitario) y después traslación. */
    fun set(q: Quat, x: Double, y: Double, z: Double) {
        val n = q.length()
        val a = q.x / n; val b = q.y / n; val c = q.z / n; val w = q.w / n
        r[0] = 1 - 2 * (b * b + c * c); r[1] = 2 * (a * b - c * w); r[2] = 2 * (a * c + b * w)
        r[3] = 2 * (a * b + c * w); r[4] = 1 - 2 * (a * a + c * c); r[5] = 2 * (b * c - a * w)
        r[6] = 2 * (a * c - b * w); r[7] = 2 * (b * c + a * w); r[8] = 1 - 2 * (a * a + b * b)
        t[0] = x; t[1] = y; t[2] = z
    }

    /** Giro de `deg` grados alrededor de la recta que pasa por `center` con el eje unitario `axes[at..at+2]`. */
    fun setTurn(axes: DoubleArray, at: Int, deg: Double, center: DoubleArray) {
        val x = axes[at]; val y = axes[at + 1]; val z = axes[at + 2]
        val a = deg * PI / 180
        val c = cos(a); val s = sin(a); val k = 1 - c
        r[0] = c + x * x * k; r[1] = x * y * k - z * s; r[2] = x * z * k + y * s
        r[3] = y * x * k + z * s; r[4] = c + y * y * k; r[5] = y * z * k - x * s
        r[6] = z * x * k - y * s; r[7] = z * y * k + x * s; r[8] = c + z * z * k
        for (i in 0..2) t[i] = center[i] - (r[3 * i] * center[0] + r[3 * i + 1] * center[1] + r[3 * i + 2] * center[2])
    }

    /** `this = a · b` (primero `b`). `this` no puede ser ni `a` ni `b`. */
    fun setProduct(a: Rigid, b: Rigid) {
        for (i in 0..2) {
            val x = a.r[3 * i]; val y = a.r[3 * i + 1]; val z = a.r[3 * i + 2]
            for (j in 0..2) r[3 * i + j] = x * b.r[j] + y * b.r[3 + j] + z * b.r[6 + j]
            t[i] = x * b.t[0] + y * b.t[1] + z * b.t[2] + a.t[i]
        }
    }

    /** Punto `p[at..at+2]` movido, en `out` (que puede ser `p`). */
    fun apply(p: DoubleArray, out: DoubleArray, at: Int = 0) {
        val x = p[at]; val y = p[at + 1]; val z = p[at + 2]
        for (i in 0..2) out[i] = r[3 * i] * x + r[3 * i + 1] * y + r[3 * i + 2] * z + t[i]
    }

    /** Dirección `p[at..at+2]` girada, en `out` (que puede ser `p`). */
    fun turn(p: DoubleArray, out: DoubleArray, at: Int = 0) {
        val x = p[at]; val y = p[at + 1]; val z = p[at + 2]
        for (i in 0..2) out[i] = r[3 * i] * x + r[3 * i + 1] * y + r[3 * i + 2] * z
    }

    /** Punto del mundo llevado al sistema de partida (`rᵀ·(p − t)`), en `out` (que puede ser `p`). */
    fun undo(p: DoubleArray, out: DoubleArray) {
        val x = p[0] - t[0]; val y = p[1] - t[1]; val z = p[2] - t[2]
        for (i in 0..2) out[i] = r[i] * x + r[3 + i] * y + r[6 + i] * z
    }

    /** Dirección del mundo llevada al sistema de partida, en `out` (que puede ser `p`). */
    fun undoTurn(p: DoubleArray, out: DoubleArray) {
        val x = p[0]; val y = p[1]; val z = p[2]
        for (i in 0..2) out[i] = r[i] * x + r[3 + i] * y + r[6 + i] * z
    }

    /** Grados entre los dos giros. */
    fun degreesTo(o: Rigid): Double {
        var trace = 0.0
        for (k in 0..8) trace += r[k] * o.r[k]
        return acos(((trace - 1) / 2).coerceIn(-1.0, 1.0)) * 180 / PI
    }

    /** 16 números columna a columna, como [Mat4] y OpenGL. */
    fun writeTo(m: FloatArray) {
        for (i in 0..2) {
            for (j in 0..2) m[4 * j + i] = r[3 * i + j].toFloat()
            m[12 + i] = t[i].toFloat()
            m[4 * i + 3] = 0f
        }
        m[15] = 1f
    }
}

/**
 * Giro escrito a mano como tres ángulos en grados alrededor de los ejes **fijos** del mundo: primero x, luego y, luego z
 * (`Rz·Ry·Rx`). Lo usan la raíz y el material de los clips. Con el cuerpo mirando a −y: x = −90 lo tumba boca arriba con la
 * cabeza hacia +y, x = 90 boca abajo con la cabeza hacia −y, z = 90 lo gira a su izquierda.
 */
fun eulerDegrees(x: Float, y: Float, z: Float): Quat =
    Quat.about(Vec3(0f, 0f, 1f), z) * Quat.about(Vec3(0f, 1f, 0f), y) * Quat.about(Vec3(1f, 0f, 0f), x)
