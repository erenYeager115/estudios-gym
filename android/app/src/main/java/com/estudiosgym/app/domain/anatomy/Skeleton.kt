package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Una articulación del esqueleto completo y el segmento que mueve, que tiene su mismo id.
 * `center` (mm) y `axes` (unitarios) están en coordenadas del modelo en reposo; `limits`, en grados, tiene los mismos ejes.
 */
data class Joint2(
    val id: String,
    val parent: String?,
    val center: Vec3,
    val axes: Map<String, Vec3>,
    val limits: Map<String, ClosedFloatingPointRange<Float>>,
)

/** Los índices de segmento de los vértices son u8. */
/** Los que caben en la matriz de uniformes del sombreador del cuerpo (dos `vec4` por segmento). */
internal const val MAX_JOINTS = 32
private const val AXIS_UNIT_TOLERANCE = 1e-3

/**
 * Las articulaciones de `anatomy.bin`, cada padre antes que sus hijos y la raíz (la única sin padre) la primera. La posición
 * en `joints` es también el índice de segmento de los vértices.
 *
 * **Lados:** los centros y ejes de cada lado vienen del archivo, con los del izquierdo ya reflejados (centro `(−x, y, z)`,
 * eje `(x, −y, −z)`), así que el mismo ángulo hace el mismo movimiento anatómico en los dos. Aquí no se distingue el lado.
 *
 * Es inmutable y se puede usar desde varios hilos. Un dato incoherente es una [AnatomyFormatException].
 */
class Skeleton(val joints: List<Joint2>) {
    private val indexById = HashMap<String, Int>()

    /** Índice del padre de cada articulación (−1 en la raíz). */
    internal val parents = IntArray(joints.size)

    /** Nombres de los ejes de cada articulación, en el orden de [AXIS_ORDER]. */
    internal val axisNames: Array<Array<String>>

    /** x, y, z de esos mismos ejes, normalizados. */
    internal val axisVectors: Array<DoubleArray>

    init {
        if (joints.isEmpty()) failSkeleton("sin articulaciones")
        if (joints.size > MAX_JOINTS) failSkeleton("${joints.size} articulaciones; caben $MAX_JOINTS")
        joints.forEachIndexed { i, j -> if (indexById.put(j.id, i) != null) failSkeleton("${j.id}: repetida") }
        joints.forEachIndexed { i, j ->
            parents[i] = if (j.parent == null) -1 else indexById[j.parent] ?: failSkeleton("${j.id}: el padre ${j.parent} no existe")
            // Con los padres siempre delante no puede haber ciclos.
            if (parents[i] >= i) failSkeleton("${j.id}: su padre ${j.parent} no va antes (o hay un ciclo)")
            if ((i == 0) != (j.parent == null)) failSkeleton("${j.id}: la raíz tiene que ser una sola y la primera")
            check(j)
        }
        axisNames = Array(joints.size) { i -> AXIS_ORDER.filter { it in joints[i].axes }.toTypedArray() }
        axisVectors = Array(joints.size) { i ->
            val out = DoubleArray(axisNames[i].size * 3)
            axisNames[i].forEachIndexed { k, name ->
                val a = joints[i].axes.getValue(name)
                val n = length(a)
                out[3 * k] = a.x / n; out[3 * k + 1] = a.y / n; out[3 * k + 2] = a.z / n
            }
            out
        }
    }

    /** Posición de la articulación en [joints], o −1 si no existe. No reserva memoria. */
    fun indexOf(id: String): Int = indexById[id] ?: -1

    private fun check(j: Joint2) {
        if (!j.center.x.isFinite() || !j.center.y.isFinite() || !j.center.z.isFinite()) failSkeleton("${j.id}: centro no válido")
        for ((name, a) in j.axes) {
            if (name !in AXIS_ORDER) failSkeleton("${j.id}: eje «$name» desconocido")
            val n = length(a)
            if (!(abs(n - 1) <= AXIS_UNIT_TOLERANCE)) failSkeleton("${j.id}.$name: el eje no es unitario (longitud $n)")
        }
        if (j.limits.keys != j.axes.keys) failSkeleton("${j.id}: los límites ${j.limits.keys} no son los de sus ejes ${j.axes.keys}")
        for ((name, range) in j.limits) {
            if (!range.start.isFinite() || !range.endInclusive.isFinite() || range.start > range.endInclusive) {
                failSkeleton("${j.id}.$name: límites ${range.start} a ${range.endInclusive} no válidos")
            }
        }
    }

    private fun length(a: Vec3): Double = sqrt(a.x.toDouble() * a.x + a.y.toDouble() * a.y + a.z.toDouble() * a.z)
}

internal fun failSkeleton(message: String): Nothing = throw AnatomyFormatException("esqueleto: $message")
