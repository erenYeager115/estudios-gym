package com.estudiosgym.app.domain.anatomy

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * La cabeza de dibujo animado del aspecto Anatomía: el trozo de la malla de `skin.bin` de la mandíbula para arriba, cerrado
 * por debajo. Se dibuja en tono hueso, con los ojos de la piel, en lugar del cráneo y la mandíbula. No va en `anatomy.bin`
 * porque la piel se genera a partir de ese cráneo.
 */

/** La línea de corte (mm del reposo) de perfil, de la barbilla a la base del cráneo: pares (y, z). Más allá se mantiene. */
private val CUT = arrayOf(-180f to 1420f, -125f to 1426f, -95f to 1442f, -60f to 1474f, -10f to 1482f)

/** Solo se corta lo que está por encima de esto y cerca del centro: ni hombros ni manos. */
private const val HEAD_FROM_Z = 1370f
private const val HEAD_HALF_WIDTH = 110f

/** Cuánto se mete hacia arriba el centro de la tapa. */
private const val CAP_DEPTH_MM = 18f

/**
 * Hacia dónde mira la tapa: abajo y algo hacia atrás, como la inclinación del corte (hacia delante baja). Con la normal justo
 * hacia abajo, desde la espalda se veía de canto y salía blanca.
 */
private const val CAP_NY = 0.34f
private const val CAP_NZ = -0.94f

/** La altura del corte a la profundidad `y`. */
fun headCutZ(y: Float): Float {
    if (y <= CUT.first().first) return CUT.first().second
    for (i in 1 until CUT.size) {
        val (y1, z1) = CUT[i]
        if (y <= y1) {
            val (y0, z0) = CUT[i - 1]
            return z0 + (z1 - z0) * (y - y0) / (y1 - y0)
        }
    }
    return CUT.last().second
}

private class HeadVertex(val x: Float, val y: Float, val z: Float, val nx: Float, val ny: Float, val nz: Float)

/**
 * Saca la cabeza de `skin`: un modelo de una sola pieza que se hace pasar por el cráneo de `body` (mismo id y nombre, así
 * tocarla dice «Cráneo») y que se mueve rígida con el segmento que mueve el cráneo.
 */
fun cartoonHead(skin: AnatomyModel, body: AnatomyModel): AnatomyModel {
    val whole = skin.pieces.single()
    val skull = requireNotNull(body.byId(SKULL_ID)) { "el cuerpo no tiene cráneo" }
    val segment = (0 until INFLUENCES).maxBy { body.segmentWeight(skull, 0, it) }.let { body.segmentIndex(skull, 0, it) }

    val p = skin.positions(whole)
    val n = skin.normals(whole)
    val vertices = ArrayList<HeadVertex>()
    val triangles = ArrayList<Int>()
    val above = FloatArray(whole.vertexCount) { p[3 * it + 2] - headCutZ(p[3 * it + 1]) }
    val kept = HashMap<Int, Int>()
    val cuts = HashMap<Long, Int>()
    val rim = ArrayList<IntArray>() // aristas del borde: de dónde sale el triángulo recortado a dónde vuelve a entrar

    fun add(v: HeadVertex): Int = vertices.size.also { vertices.add(v) }
    fun keep(i: Int) = kept.getOrPut(i) { add(HeadVertex(p[3 * i], p[3 * i + 1], p[3 * i + 2], n[3 * i], n[3 * i + 1], n[3 * i + 2])) }
    // El punto de la arista por el que pasa el corte, el mismo para los dos triángulos que la comparten.
    fun cut(a: Int, b: Int): Int {
        val i = minOf(a, b)
        val j = maxOf(a, b)
        return cuts.getOrPut(i.toLong() shl 32 or j.toLong()) {
            val f = above[i] / (above[i] - above[j])
            fun mix(values: FloatArray, k: Int) = values[3 * i + k] + (values[3 * j + k] - values[3 * i + k]) * f
            add(HeadVertex(mix(p, 0), mix(p, 1), mix(p, 2), mix(n, 0), mix(n, 1), mix(n, 2)))
        }
    }

    val all = skin.indices(whole)
    for (t in all.indices step 3) {
        val corners = intArrayOf(all[t], all[t + 1], all[t + 2])
        if (corners.any { p[3 * it + 2] <= HEAD_FROM_Z || abs(p[3 * it]) >= HEAD_HALF_WIDTH }) continue
        if (corners.none { above[it] > 0 }) continue
        val polygon = ArrayList<Int>(4)
        var leaves = -1
        var enters = -1
        for (e in 0..2) {
            val a = corners[e]
            val b = corners[(e + 1) % 3]
            if (above[a] > 0) polygon.add(keep(a))
            if ((above[a] > 0) != (above[b] > 0)) {
                val c = cut(a, b)
                polygon.add(c)
                if (above[a] > 0) leaves = c else enters = c
            }
        }
        for (k in 1 until polygon.size - 1) triangles.addAll(listOf(polygon[0], polygon[k], polygon[k + 1]))
        if (leaves >= 0) rim.add(intArrayOf(leaves, enters))
    }
    check(rim.isNotEmpty()) { "la piel no tiene cuello que cortar" }

    // La tapa: un abanico desde el centro del borde, con vértices propios que miran hacia abajo.
    val edge = rim.map { vertices[it[0]] }
    fun mean(of: (HeadVertex) -> Float) = (edge.sumOf { of(it).toDouble() } / edge.size).toFloat()
    val centre = add(HeadVertex(mean { it.x }, mean { it.y }, mean { it.z } + CAP_DEPTH_MM, 0f, CAP_NY, CAP_NZ))
    val under = HashMap<Int, Int>()
    fun capped(v: Int) = under.getOrPut(v) { vertices[v].let { add(HeadVertex(it.x, it.y, it.z, 0f, CAP_NY, CAP_NZ)) } }
    for ((leaves, enters) in rim) triangles.addAll(listOf(capped(enters), capped(leaves), centre))

    return headModel(skin, skull, segment, vertices, triangles)
}

private const val SKULL_ID = "skull_C"

/** Empaqueta los vértices en el mismo formato que los de `skin.bin` (ver [AnatomyModel]). */
private fun headModel(skin: AnatomyModel, skull: Piece, segment: Int, vertices: List<HeadVertex>, triangles: List<Int>): AnatomyModel {
    check(vertices.size <= 65_535) { "${vertices.size} vértices en la cabeza" }
    val min = Vec3(vertices.minOf { it.x }, vertices.minOf { it.y }, vertices.minOf { it.z })
    val max = Vec3(vertices.maxOf { it.x }, vertices.maxOf { it.y }, vertices.maxOf { it.z })
    val stride = skin.vertexStride
    val vertexData = ByteBuffer.allocateDirect(vertices.size * stride).order(ByteOrder.LITTLE_ENDIAN)
    vertices.forEachIndexed { i, v ->
        val at = i * stride
        fun put(offset: Int, value: Float, low: Float, high: Float) =
            vertexData.putShort(at + offset, (((value - low) / (high - low) * 65535f).roundToInt() - 32768).toShort())
        put(0, v.x, min.x, max.x)
        put(2, v.y, min.y, max.y)
        put(4, v.z, min.z, max.z)
        val length = sqrt(v.nx * v.nx + v.ny * v.ny + v.nz * v.nz).coerceAtLeast(1e-6f)
        vertexData.put(at + 6, (v.nx / length * 127f).roundToInt().toByte())
        vertexData.put(at + 7, (v.ny / length * 127f).roundToInt().toByte())
        vertexData.put(at + 8, (v.nz / length * 127f).roundToInt().toByte())
        vertexData.put(at + SEGMENT_INDEX_OFFSET, segment.toByte())
        vertexData.put(at + SEGMENT_WEIGHT_OFFSET, 255.toByte())
    }
    val indexData = ByteBuffer.allocateDirect(triangles.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    triangles.forEachIndexed { i, v -> indexData.putShort(2 * i, v.toShort()) }
    val piece = Piece(
        0, SKULL_ID, skull.nameEs, PieceKind.BONE, null, Side.CENTER, skull.layer, true, min, max,
        vertices.size, triangles.size, 0, 0,
    )
    return AnatomyModel(listOf(piece), min, max, vertexData, indexData, stride, skin.skeleton, skin.paint)
}
