package com.estudiosgym.app.domain.anatomy

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La cabeza de dibujo animado del aspecto Anatomía, sacada de `skin.bin` al cargar. */
class CartoonHeadTest {
    private val body = MeasuredSkeleton.model
    private val skin = MeasuredSkeleton.skin
    private val head = cartoonHead(skin, body)
    private val piece = head.pieces.single()

    @Test fun itTakesThePlaceOfTheSkull() {
        assertEquals("skull_C", piece.id)
        assertEquals("Cráneo", piece.nameEs)
        assertEquals(PieceKind.BONE, piece.kind)
        assertTrue("lleva los ojos de la piel", head.paint === skin.paint)
        assertEquals(skin.pieces.single().max.z, piece.max.z, 0.1f)
        assertTrue("baja hasta ${piece.min.z}", piece.min.z in 1410f..1425f)
        assertTrue("con hombros: ${piece.max.x}", piece.max.x < 100f)
    }

    /** Entera con el cuello, como el cráneo: no se deforma. */
    @Test fun itMovesRigidlyWithTheSkull() {
        val skull = body.byId("skull_C")!!
        val segment = body.segmentIndex(skull, 0, 0)
        assertEquals("neck", head.skeleton.joints[segment].id)
        for (v in 0 until piece.vertexCount) {
            assertEquals(segment, head.segmentIndex(piece, v, 0))
            assertEquals(255, head.segmentWeight(piece, v, 0))
        }
    }

    /** Cerrada por debajo: cada arista (por posición) la comparten dos triángulos que la recorren en sentidos contrarios. */
    @Test fun itIsClosed() {
        val p = head.positions(piece)
        fun point(v: Int) = Triple((p[3 * v] * 100).roundToInt(), (p[3 * v + 1] * 100).roundToInt(), (p[3 * v + 2] * 100).roundToInt())
        val count = HashMap<Pair<Any, Any>, Int>()
        val t = head.indices(piece)
        for (k in t.indices step 3) for (e in 0..2) {
            val a = point(t[k + e])
            val b = point(t[k + (e + 1) % 3])
            if (a == b) continue
            count.merge(a to b, 1, Int::plus)
            count.merge(b to a, -1, Int::plus)
        }
        assertEquals("aristas sin pareja", 0, count.values.count { it != 0 })
    }

    /** Los músculos del cuello que suben por encima del corte quedan bajo la cáscara: no atraviesan la cabeza. */
    @Test fun theNeckMusclesDoNotComeThroughIt() {
        val p = head.positions(piece)
        // Sin la tapa de abajo (sus tres vértices miran igual): por ella entran los músculos.
        val normals = head.normals(piece)
        val t = head.indices(piece).toList().chunked(3).filterNot { tri -> tri.map { listOf(normals[3 * it], normals[3 * it + 1], normals[3 * it + 2]) }.distinct().size == 1 }.flatten().toIntArray()
        var checked = 0
        val outside = HashMap<String, Int>()
        for (muscle in body.pieces.filter { it.kind == PieceKind.MUSCLE }) {
            val m = body.positions(muscle)
            for (v in 0 until muscle.vertexCount) {
                val x = m[3 * v]; val y = m[3 * v + 1]; val z = m[3 * v + 2]
                if (z < headCutZ(y) + 4f) continue
                checked++
                if (crossingsAbove(p, t, x + 0.013f, y + 0.017f, z) % 2 == 0) outside.merge(muscle.id, 1, Int::plus)
            }
        }
        assertTrue("no se miró nada", checked > 100)
        assertEquals("vértices fuera de la cabeza, de $checked", emptyMap<String, Int>(), outside)
    }

    /** Cuántos triángulos corta la semirrecta que sube desde el punto. */
    private fun crossingsAbove(p: FloatArray, t: IntArray, x: Float, y: Float, z: Float): Int {
        var n = 0
        for (k in t.indices step 3) {
            val a = 3 * t[k]; val b = 3 * t[k + 1]; val c = 3 * t[k + 2]
            val d = (p[b] - p[a]) * (p[c + 1] - p[a + 1]) - (p[c] - p[a]) * (p[b + 1] - p[a + 1])
            if (d == 0f) continue
            val u = ((x - p[a]) * (p[c + 1] - p[a + 1]) - (p[c] - p[a]) * (y - p[a + 1])) / d
            val v = ((p[b] - p[a]) * (y - p[a + 1]) - (x - p[a]) * (p[b + 1] - p[a + 1])) / d
            if (u < 0 || v < 0 || u + v > 1) continue
            if (p[a + 2] + u * (p[b + 2] - p[a + 2]) + v * (p[c + 2] - p[a + 2]) > z) n++
        }
        return n
    }
}
