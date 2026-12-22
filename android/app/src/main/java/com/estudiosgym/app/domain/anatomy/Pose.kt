package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Ángulo (en grados) de un eje de una articulación: p. ej. `JointAngle("elbow", "flex", 90f)`. Positivo = giro positivo alrededor del eje del esqueleto. */
data class JointAngle(val joint: String, val axis: String, val deg: Float)

/**
 * Transformación afín 3D (solo giros y traslaciones en la práctica), 16 números **columna a columna**:
 * el elemento de la fila `r` y la columna `c` está en `m[c * 4 + r]`, igual que `android.opengl.Matrix`
 * (la fila de abajo es siempre 0, 0, 0, 1). Se crea una vez por pose, no por cuadro; `m` se puede pasar
 * tal cual a OpenGL y **no se debe modificar**.
 */
class Mat4(val m: FloatArray) {
    init {
        require(m.size == 16) { "una Mat4 tiene 16 números, no ${m.size}" }
    }

    /** `this · other`: a un punto se le aplica primero `other` y después `this`. */
    operator fun times(other: Mat4): Mat4 {
        val a = m
        val b = other.m
        val out = FloatArray(16)
        for (c in 0..3) for (r in 0..3) {
            var sum = 0f
            for (k in 0..3) sum += a[k * 4 + r] * b[c * 4 + k]
            out[c * 4 + r] = sum
        }
        return Mat4(out)
    }

    /** Punto transformado (con traslación). */
    fun transformPoint(p: Vec3): Vec3 {
        val out = FloatArray(3)
        transformPoint(p.x, p.y, p.z, out, 0)
        return Vec3(out[0], out[1], out[2])
    }

    /** Dirección transformada (solo la parte de giro, sin traslación; no se renormaliza). */
    fun transformDirection(d: Vec3): Vec3 {
        val out = FloatArray(3)
        transformDirection(d.x, d.y, d.z, out, 0)
        return Vec3(out[0], out[1], out[2])
    }

    /** Como [transformPoint] pero escribe `x, y, z` en `out[at..at+2]` sin asignar memoria. */
    fun transformPoint(x: Float, y: Float, z: Float, out: FloatArray, at: Int) {
        out[at] = m[0] * x + m[4] * y + m[8] * z + m[12]
        out[at + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
        out[at + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
    }

    /** Como [transformDirection] pero escribe en `out[at..at+2]` sin asignar memoria. */
    fun transformDirection(x: Float, y: Float, z: Float, out: FloatArray, at: Int) {
        out[at] = m[0] * x + m[4] * y + m[8] * z
        out[at + 1] = m[1] * x + m[5] * y + m[9] * z
        out[at + 2] = m[2] * x + m[6] * y + m[10] * z
    }

    companion object {
        fun identity(): Mat4 {
            val out = FloatArray(16)
            out[0] = 1f; out[5] = 1f; out[10] = 1f; out[15] = 1f
            return Mat4(out)
        }

        /**
         * Giro de `degrees` grados alrededor del eje `axis` (no hace falta que sea unitario) que pasa por `center`,
         * con la regla de la mano derecha. Un eje nulo o no finito, o un ángulo no finito, dan la identidad
         * (nunca NaN).
         */
        fun rotationAbout(axis: Vec3, degrees: Float, center: Vec3): Mat4 {
            val len = sqrt(axis.x.toDouble() * axis.x + axis.y.toDouble() * axis.y + axis.z.toDouble() * axis.z)
            if (!len.isFinite() || len < 1e-9 || !degrees.isFinite() ||
                !center.x.isFinite() || !center.y.isFinite() || !center.z.isFinite()
            ) return identity()
            // `% 360`: así los ángulos enormes no pierden toda la precisión del seno y el coseno.
            val angle = (degrees % 360f).toDouble() * PI / 180.0
            val c = cos(angle)
            val s = sin(angle)
            val t = 1.0 - c
            val x = axis.x / len
            val y = axis.y / len
            val z = axis.z / len
            // Rodrigues: R = c·I + s·[k]× + (1 − c)·k·kᵀ
            val r00 = c + x * x * t; val r01 = x * y * t - z * s; val r02 = x * z * t + y * s
            val r10 = y * x * t + z * s; val r11 = c + y * y * t; val r12 = y * z * t - x * s
            val r20 = z * x * t - y * s; val r21 = z * y * t + x * s; val r22 = c + z * z * t
            val cx = center.x.toDouble(); val cy = center.y.toDouble(); val cz = center.z.toDouble()
            val out = FloatArray(16)
            out[0] = r00.toFloat(); out[1] = r10.toFloat(); out[2] = r20.toFloat()
            out[4] = r01.toFloat(); out[5] = r11.toFloat(); out[6] = r21.toFloat()
            out[8] = r02.toFloat(); out[9] = r12.toFloat(); out[10] = r22.toFloat()
            // Traslación: center − R·center, para que el centro no se mueva.
            out[12] = (cx - (r00 * cx + r01 * cy + r02 * cz)).toFloat()
            out[13] = (cy - (r10 * cx + r11 * cy + r12 * cz)).toFloat()
            out[14] = (cz - (r20 * cx + r21 * cy + r22 * cz)).toFloat()
            out[15] = 1f
            return Mat4(out)
        }
    }
}

/**
 * **Orden de los ejes de una articulación**, sea cual sea el de la lista de ángulos: `L = R(primero) · R(segundo) · R(tercero)`,
 * es decir, a un punto se le aplica antes el último. Es el único sitio donde se define en la app (lo usa
 * [solveInto]) y tiene que ser igual que `ORDEN_EJES` de `tools/anatomia/rig.py`, que es también el orden de `axes` en la
 * cabecera de `anatomy.bin`. El sombreador no lo necesita: recibe los giros ya encadenados.
 */
internal val AXIS_ORDER = listOf("flex", "elev", "abd", "inv", "retr", "uprot", "rot", "pron")
