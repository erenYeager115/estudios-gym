package com.estudiosgym.app.domain.anatomy

import kotlin.math.sqrt

/**
 * Deforma un músculo (posiciones y normales en mm, de tres en tres) según las transformaciones de los segmentos:
 * cada vértice recibe un parámetro `t` (0 a 1) = su proyección sobre el eje `axisFrom → axisTo`, y se mezclan las
 * transformaciones de los segmentos de la cadena del músculo (`MuscleRig.chain`, del origen a la inserción).
 *
 * - **Segmentos contiguos** (cadena de dos): `lerp(T_origen · p, T_inserción · p, smoothstep(t))`, la fórmula de
 *   la tarea; los vértices de `t = 0` siguen al origen y los de `t = 1` a la inserción.
 * - **Con segmentos intermedios** (p. ej. bíceps: escápula → brazo → antebrazo) mezclar solo origen e inserción giraría
 *   la parte media un poco alrededor de la articulación equivocada. Se mezclan entonces los segmentos consecutivos
 *   con un smoothstep centrado en el parámetro de cada articulación intermedia (`MuscleRig.jointParams`) y de
 *   anchura `2 · CHAIN_HALF_WIDTH` del eje: los vértices de entre dos transiciones siguen **del todo** a su segmento.
 *
 * Las normales usan solo la parte de giro de las mismas matrices, se mezclan igual y se renormalizan (si la mezcla
 * se anula se queda la normal del segmento de origen). Con `axisFrom == axisTo` todo sigue al origen. Sin NaN con
 * ángulos extremos. Las cuatro tablas deben tener el mismo tamaño y múltiplo de 3 (`IllegalArgumentException`).
 *
 * Esta versión reserva memoria en cada llamada; para el dibujo cuadro a cuadro se usa un [MuscleDeformer] que no reserva.
 */
fun deformMuscle(
    positions: FloatArray,
    normals: FloatArray,
    rig: MuscleRig,
    transforms: Map<String, Mat4>,
    outPositions: FloatArray,
    outNormals: FloatArray,
) {
    MuscleDeformer(rig).deform(positions, normals, transforms, outPositions, outNormals)
}

/**
 * [deformMuscle] para un músculo concreto con las tablas de trabajo ya reservadas: `deform` no asigna memoria
 * (solo lee `transforms` por clave), así que se puede llamar en cada cuadro. No es seguro entre hilos.
 */
class MuscleDeformer(rig: MuscleRig) {
    private val chain = rig.chain
    private val transitions = rig.chain.size - 1
    private val from = rig.axisFrom
    private val dx = rig.axisTo.x - rig.axisFrom.x
    private val dy = rig.axisTo.y - rig.axisFrom.y
    private val dz = rig.axisTo.z - rig.axisFrom.z

    /** 1 / |eje|², o 0 si el eje es nulo (entonces `t` vale siempre 0). */
    private val invLength2: Float = (dx * dx + dy * dy + dz * dz).let { if (it > MIN_AXIS_LENGTH_SQUARED && it.isFinite()) 1f / it else 0f }

    /** Dónde empieza la transición hacia el segmento `k + 1` (solo con cadena de tres o más). */
    private val start = FloatArray(maxOf(transitions, 0)) { rig.jointParams[it] - CHAIN_HALF_WIDTH }
    private val invWidth = 1f / (2f * CHAIN_HALF_WIDTH)

    /** Las matrices (16 números cada una) de los segmentos de la cadena, copiadas en cada llamada. */
    private val mats = FloatArray(chain.size * 16)

    fun deform(
        positions: FloatArray,
        normals: FloatArray,
        transforms: Map<String, Mat4>,
        outPositions: FloatArray,
        outNormals: FloatArray,
    ) {
        val n = positions.size
        require(n % 3 == 0 && normals.size == n && outPositions.size == n && outNormals.size == n) {
            "las tablas de posiciones y normales deben tener el mismo tamaño, múltiplo de 3 " +
                "(${positions.size}, ${normals.size}, ${outPositions.size}, ${outNormals.size})"
        }
        loadMatrices(transforms)
        val m = mats
        val last = transitions
        var i = 0
        while (i < n) {
            val x = positions[i]
            val y = positions[i + 1]
            val z = positions[i + 2]
            val nx = normals[i]
            val ny = normals[i + 1]
            val nz = normals[i + 2]

            // Segmento de origen.
            var px = m[0] * x + m[4] * y + m[8] * z + m[12]
            var py = m[1] * x + m[5] * y + m[9] * z + m[13]
            var pz = m[2] * x + m[6] * y + m[10] * z + m[14]
            val ox = m[0] * nx + m[4] * ny + m[8] * nz
            val oy = m[1] * nx + m[5] * ny + m[9] * nz
            val oz = m[2] * nx + m[6] * ny + m[10] * nz
            var qx = ox
            var qy = oy
            var qz = oz

            if (last > 0) {
                var t = ((x - from.x) * dx + (y - from.y) * dy + (z - from.z) * dz) * invLength2
                if (!(t > 0f)) t = 0f else if (t > 1f) t = 1f // NaN también acaba en 0
                for (k in 0 until last) {
                    // Con un solo tramo: smoothstep(t) sobre todo el eje (la fórmula de la tarea).
                    var u = if (last == 1) t else (t - start[k]) * invWidth
                    if (!(u > 0f)) break // los tramos siguientes empiezan más tarde: tampoco han empezado
                    if (u > 1f) u = 1f
                    val s = u * u * (3f - 2f * u)
                    val b = (k + 1) * 16
                    val tx = m[b] * x + m[b + 4] * y + m[b + 8] * z + m[b + 12]
                    val ty = m[b + 1] * x + m[b + 5] * y + m[b + 9] * z + m[b + 13]
                    val tz = m[b + 2] * x + m[b + 6] * y + m[b + 10] * z + m[b + 14]
                    px += (tx - px) * s
                    py += (ty - py) * s
                    pz += (tz - pz) * s
                    val ux = m[b] * nx + m[b + 4] * ny + m[b + 8] * nz
                    val uy = m[b + 1] * nx + m[b + 5] * ny + m[b + 9] * nz
                    val uz = m[b + 2] * nx + m[b + 6] * ny + m[b + 10] * nz
                    qx += (ux - qx) * s
                    qy += (uy - qy) * s
                    qz += (uz - qz) * s
                }
            }
            outPositions[i] = px
            outPositions[i + 1] = py
            outPositions[i + 2] = pz

            val len = sqrt(qx * qx + qy * qy + qz * qz)
            if (len > 1e-6f) {
                val inv = 1f / len
                outNormals[i] = qx * inv
                outNormals[i + 1] = qy * inv
                outNormals[i + 2] = qz * inv
            } else {
                // Normales opuestas que se anulan: se queda la del origen.
                outNormals[i] = ox
                outNormals[i + 1] = oy
                outNormals[i + 2] = oz
            }
            i += 3
        }
    }

    /** Copia las matrices de la cadena; un segmento que falte en `transforms` cuenta como identidad. */
    private fun loadMatrices(transforms: Map<String, Mat4>) {
        for (k in chain.indices) {
            val source = transforms[chain[k]]?.m
            val base = k * 16
            if (source == null) {
                for (j in 0 until 16) mats[base + j] = if (j % 5 == 0) 1f else 0f
            } else {
                System.arraycopy(source, 0, mats, base, 16)
            }
        }
    }
}
