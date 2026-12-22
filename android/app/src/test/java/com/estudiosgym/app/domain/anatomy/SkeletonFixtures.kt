package com.estudiosgym.app.domain.anatomy

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Esqueleto inventado (medidas parecidas a las reales, ejes inclinados) y archivos `anatomy.bin` diminutos para las pruebas. */
internal object SkeletonFixtures {

    fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

    fun unit(x: Float, y: Float, z: Float): Vec3 {
        val n = sqrt(x * x + y * y + z * z)
        return Vec3(x / n, y / n, z / n)
    }

    /** Espejo de un punto respecto al plano x = 0. */
    fun mirror(p: Vec3) = Vec3(-p.x, p.y, p.z)

    /** Espejo de un eje de giro (vector axial): lo que trae el archivo para el lado izquierdo. */
    private fun mirrorAxis(a: Vec3) = Vec3(a.x, -a.y, -a.z)

    fun joint(id: String, parent: String?, center: Vec3, vararg axes: Pair<String, Vec3>, limit: Float = 180f) =
        Joint2(id, parent, center, linkedMapOf(*axes), axes.associate { it.first to -limit..limit })

    private val spine = arrayOf("flex" to v(1f, 0f, 0f), "abd" to v(0f, -1f, 0f), "rot" to v(0f, 0f, 1f))

    private val right = listOf(
        joint("scapula", "thoracic", v(-20f, -45f, 1400f), "elev" to unit(-0.4f, 0.9f, 0f), "retr" to v(0f, 0f, -1f), "uprot" to unit(0.5f, 0.85f, 0f)),
        joint("shoulder", "scapula", v(-170f, 5f, 1390f), "flex" to unit(-1f, 0f, 0.17f), "abd" to v(0f, 1f, 0f), "rot" to unit(-0.17f, 0f, -1f)),
        joint("elbow", "shoulder", v(-215f, 15f, 1110f), "flex" to unit(-0.97f, -0.2f, 0.1f)),
        joint("forearm", "elbow", v(-225f, 5f, 1100f), "pron" to unit(-0.1f, 0.1f, 1f)),
        joint("wrist", "forearm", v(-260f, -10f, 860f), "flex" to unit(-0.98f, -0.1f, 0.15f), "abd" to v(0f, 1f, 0f)),
        joint("hip", "root", v(-90f, 0f, 920f), "flex" to unit(-1f, 0f, -0.05f), "abd" to v(0f, 1f, 0f), "rot" to unit(0.05f, 0f, -1f)),
        joint("knee", "hip", v(-75f, 5f, 490f), "flex" to unit(0.99f, -0.05f, 0f)),
        joint("ankle", "knee", v(-80f, 25f, 80f), "flex" to unit(0.97f, -0.2f, 0f), "inv" to unit(-0.2f, -0.97f, 0f)),
        joint("toes", "ankle", v(-95f, -110f, 25f), "flex" to unit(0.97f, -0.2f, 0f)),
    ).map { if (it.id == "knee") it.copy(limits = mapOf("flex" to 0f..150f)) else it }

    /** El esqueleto entero de §4.3.1; el lado izquierdo ya viene reflejado, como en el archivo. */
    val body = Skeleton(
        listOf(
            joint("root", null, v(0f, 0f, 920f)),
            joint("lumbar", "root", v(0f, 10f, 1040f), *spine),
            joint("thoracic", "lumbar", v(0f, 15f, 1120f), *spine),
            joint("neck", "thoracic", v(0f, 20f, 1440f), *spine),
        ) + side("L") + side("R"),
    )

    private fun side(side: String) = right.map { j ->
        val parent = if (right.any { it.id == j.parent }) "${j.parent}_$side" else j.parent
        if (side == "R") j.copy(id = "${j.id}_R", parent = parent)
        else j.copy(id = "${j.id}_L", parent = parent, center = mirror(j.center), axes = j.axes.mapValues { mirrorAxis(it.value) })
    }

    /** `skeleton` de la cabecera, tal como lo escribe la herramienta. */
    fun json(skeleton: Skeleton): String {
        fun Vec3.json() = "[$x,$y,$z]"
        val joints = skeleton.joints.joinToString(",") { j ->
            """{"id":"${j.id}","parent":${j.parent?.let { "\"$it\"" }},"center":${j.center.json()},"axes":{""" +
                j.axes.entries.joinToString(",") { "\"${it.key}\":${it.value.json()}" } + "},\"limits\":{" +
                j.limits.entries.joinToString(",") { "\"${it.key}\":[${it.value.start},${it.value.endInclusive}]" } + "}}"
        }
        val segments = skeleton.joints.joinToString(",") { """{"id":"${it.id}","joint":"${it.id}"}""" }
        return """{"joints":[$joints],"segments":[$segments]}"""
    }

    /** Un vértice de prueba: posición, cuatro índices de segmento y cuatro pesos u8. */
    class V(val p: Vec3, val idx: List<Int>, val w: List<Int>)

    private const val BOX = 2000f

    /** Un `anatomy.bin` v2 de una sola pieza en la caja ±2000 mm. `skeletonJson` nulo = cabecera sin esqueleto. */
    fun file(vertices: List<V>, indices: List<Int>, skeletonJson: String?, stride: Int = 18): ByteArray {
        val skeleton = if (skeletonJson == null) "" else ""","skeleton":$skeletonJson"""
        val header = ("""{"version":2,"vertexStride":$stride,"min":[-$BOX,-$BOX,-$BOX],"max":[$BOX,$BOX,$BOX],""" +
            """"vertexBytes":${vertices.size * stride},"indexBytes":${indices.size * 2},"pieces":[{"id":"p_R","nameEs":"p",""" +
            """"kind":"bone","side":"R","layer":2,"generated":false,"min":[-$BOX,-$BOX,-$BOX],"max":[$BOX,$BOX,$BOX],""" +
            """"vertexOffset":0,"vertexCount":${vertices.size},"indexOffset":0,"indexCount":${indices.size}}]$skeleton}""").toByteArray()
        val pad = (-header.size).mod(4)
        val out = ByteBuffer.allocate(8 + header.size + pad + vertices.size * stride + indices.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        out.put("ANAT".toByteArray()).putInt(header.size).put(header).put(ByteArray(pad))
        for (vertex in vertices) {
            val start = out.position()
            for (c in listOf(vertex.p.x, vertex.p.y, vertex.p.z)) out.putShort((((c + BOX) / (2 * BOX) * 65535).roundToInt() - 32768).toShort())
            out.put(127).put(0).put(0).put(0)
            if (stride >= 18) {
                vertex.idx.forEach { out.put(it.toByte()) }
                vertex.w.forEach { out.put(it.toByte()) }
            }
            out.position(start + stride)
        }
        indices.forEach { out.putShort(it.toShort()) }
        return out.array()
    }

    /** Cilindro cerrado alrededor de `from → to` con `rings + 1` anillos; `weights` da idx y pesos según el avance 0..1. */
    fun cylinder(from: Vec3, to: Vec3, radius: Float, rings: Int, around: Int, weights: (Float) -> Pair<List<Int>, List<Int>>): Pair<List<V>, List<Int>> {
        val d = unit(to.x - from.x, to.y - from.y, to.z - from.z)
        val a = unit(d.z, 0f, -d.x) // perpendicular a d
        val b = Vec3(d.y * a.z - d.z * a.y, d.z * a.x - d.x * a.z, d.x * a.y - d.y * a.x)
        val vertices = ArrayList<V>()
        val indices = ArrayList<Int>()
        fun at(t: Float, ca: Float, sa: Float) = Vec3(
            from.x + (to.x - from.x) * t + radius * (a.x * ca + b.x * sa),
            from.y + (to.y - from.y) * t + radius * (a.y * ca + b.y * sa),
            from.z + (to.z - from.z) * t + radius * (a.z * ca + b.z * sa),
        )
        for (r in 0..rings) {
            val t = r / rings.toFloat()
            val (idx, w) = weights(t)
            for (k in 0 until around) {
                val angle = 2 * Math.PI * k / around
                vertices += V(at(t, cos(angle).toFloat(), sin(angle).toFloat()), idx, w)
            }
        }
        for (t in 0..1) weights(t.toFloat()).let { (idx, w) -> vertices += V(at(t.toFloat(), 0f, 0f), idx, w) }
        for (k in 0 until around) {
            val next = (k + 1) % around
            for (r in 0 until rings) {
                val p = r * around + k; val q = r * around + next
                indices += listOf(p, q, p + around, q, q + around, p + around)
            }
            indices += listOf(vertices.size - 2, next, k)
            indices += listOf(vertices.size - 1, rings * around + k, rings * around + next)
        }
        return vertices to indices
    }

    /** Volumen encerrado por una malla cerrada (mm³), sin signo. */
    fun volume(p: List<Vec3>, indices: List<Int>): Float {
        var sum = 0.0
        for (i in indices.indices step 3) {
            val a = p[indices[i]]; val b = p[indices[i + 1]]; val c = p[indices[i + 2]]
            sum += a.x.toDouble() * (b.y * c.z - b.z * c.y) + a.y.toDouble() * (b.z * c.x - b.x * c.z) + a.z.toDouble() * (b.x * c.y - b.y * c.x)
        }
        return kotlin.math.abs(sum / 6).toFloat()
    }
}
