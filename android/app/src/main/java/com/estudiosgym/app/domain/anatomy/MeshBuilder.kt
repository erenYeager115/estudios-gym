package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Malla lista para subir a la GPU: `positions` y `normals` (x, y, z por vértice, en mm) e `indices` de triángulos (u16), con
 * la cara de delante en sentido contrario a las agujas del reloj. `solids`: en qué posición de `indices` empieza cada caja, cilindro
 * o bola, todos convexos (un suelo no es un sólido y no tiene ninguno).
 */
class EquipmentMesh internal constructor(
    val positions: FloatArray, val normals: FloatArray, val indices: ShortArray, internal val solids: IntArray,
) {
    val triangleCount: Int get() = indices.size / 3
}

/** Junta cajas, cilindros y bolas en una sola [EquipmentMesh]. */
internal class MeshBuilder {
    private val positions = ArrayList<Float>()
    private val normals = ArrayList<Float>()
    private val indices = ArrayList<Short>()
    private val solids = ArrayList<Int>()

    private fun vertex(p: DoubleArray, n: DoubleArray): Int {
        for (k in 0..2) positions += p[k].toFloat()
        for (k in 0..2) normals += n[k].toFloat()
        return positions.size / 3 - 1
    }

    private fun triangle(a: Int, b: Int, c: Int) {
        check(maxOf(a, b, c) <= 0xFFFF) { "la malla no cabe en índices de 16 bits" }
        indices += a.toShort(); indices += b.toShort(); indices += c.toShort()
    }

    /** Caja de centro `c` y tamaño total `size`; con `at`, colocada por ese movimiento. */
    fun box(c: DoubleArray, size: DoubleArray, at: Rigid? = null) {
        solids += indices.size
        for (axis in 0..2) for (sign in intArrayOf(-1, 1)) {
            val u = (axis + 1) % 3
            val v = (axis + 2) % 3
            val normal = DoubleArray(3).also { it[axis] = sign.toDouble() }
            at?.turn(normal, normal)
            val corners = IntArray(4) { k ->
                val p = c.copyOf()
                p[axis] += sign * size[axis] / 2
                p[u] += (if (k == 1 || k == 2) 0.5 else -0.5) * size[u]
                p[v] += (if (k >= 2) 0.5 else -0.5) * size[v]
                at?.apply(p, p)
                vertex(p, normal)
            }
            if (sign > 0) {
                triangle(corners[0], corners[1], corners[2]); triangle(corners[0], corners[2], corners[3])
            } else {
                triangle(corners[0], corners[2], corners[1]); triangle(corners[0], corners[3], corners[2])
            }
        }
    }

    /** Cilindro macizo de `a` a `b`, con sus dos tapas. */
    fun cylinder(a: DoubleArray, b: DoubleArray, radius: Double, around: Int = 16) {
        solids += indices.size
        val d = doubleArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2])
        normalize(d)
        val u = cross(if (kotlin.math.abs(d[2]) < 0.9) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0), d)
        normalize(u)
        val v = cross(d, u) // u × v = d
        val minus = doubleArrayOf(-d[0], -d[1], -d[2])
        val side = IntArray(2 * around)
        val caps = IntArray(2 * around)
        for (k in 0 until around) {
            val t = 2 * PI * k / around
            val n = DoubleArray(3) { u[it] * cos(t) + v[it] * sin(t) }
            val low = DoubleArray(3) { a[it] + n[it] * radius }
            val high = DoubleArray(3) { b[it] + n[it] * radius }
            side[2 * k] = vertex(low, n); side[2 * k + 1] = vertex(high, n)
            caps[2 * k] = vertex(low, minus); caps[2 * k + 1] = vertex(high, d)
        }
        for (k in 0 until around) {
            val next = (k + 1) % around
            triangle(side[2 * k], side[2 * next], side[2 * next + 1])
            triangle(side[2 * k], side[2 * next + 1], side[2 * k + 1])
            if (k in 1 until around - 1) {
                triangle(caps[0], caps[2 * next], caps[2 * k])
                triangle(caps[1], caps[2 * k + 1], caps[2 * next + 1])
            }
        }
    }

    fun sphere(c: DoubleArray, radius: Double, around: Int = 20, rings: Int = 12) {
        solids += indices.size
        val grid = Array(rings + 1) { r ->
            val lat = PI * r / rings
            IntArray(around) { k ->
                val lon = 2 * PI * k / around
                val n = doubleArrayOf(sin(lat) * cos(lon), sin(lat) * sin(lon), -cos(lat))
                vertex(DoubleArray(3) { c[it] + n[it] * radius }, n)
            }
        }
        for (r in 0 until rings) for (k in 0 until around) {
            val next = (k + 1) % around
            if (r < rings - 1) triangle(grid[r][k], grid[r + 1][next], grid[r + 1][k])
            if (r > 0) triangle(grid[r][k], grid[r][next], grid[r + 1][next])
        }
    }

    /** Un rectángulo horizontal que mira hacia arriba. */
    fun quad(sizeX: Double, sizeY: Double) {
        val up = doubleArrayOf(0.0, 0.0, 1.0)
        val c = IntArray(4) { k ->
            vertex(doubleArrayOf((if (k == 1 || k == 2) 0.5 else -0.5) * sizeX, (if (k >= 2) 0.5 else -0.5) * sizeY, 0.0), up)
        }
        triangle(c[0], c[1], c[2]); triangle(c[0], c[2], c[3])
    }

    fun build() = EquipmentMesh(positions.toFloatArray(), normals.toFloatArray(), indices.toShortArray(), solids.toIntArray())
}
