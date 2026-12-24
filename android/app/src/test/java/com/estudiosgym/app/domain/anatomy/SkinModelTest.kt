package com.estudiosgym.app.domain.anatomy

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `skin.bin`: una sola malla cerrada que se mueve con las posturas de `anatomy.bin`. */
class SkinModelTest {
    private val bytes = File("src/main/assets/skin.bin").readBytes()
    private val body = MeasuredSkeleton.model
    private val skin = MeasuredSkeleton.skin
    private val piece = skin.pieces.first()

    @Test fun theSkinIsASinglePiece() {
        assertEquals(1, skin.pieces.size)
        assertEquals(PieceKind.SKIN, piece.kind)
        assertNull(piece.muscle)
        assertNull(piece.group)
        assertTrue("la piel no se elige como un músculo", !piece.isPickable())
        for (layer in 0..2) assertTrue(isVisible(piece, layer))
        assertTrue("${bytes.size} bytes", bytes.size <= MAX_BYTES)
    }

    @Test fun theSkinHasTheSegmentsOfTheBodyInTheSameOrder() {
        assertEquals(body.skeleton.joints.map { it.id }, skin.skeleton.joints.map { it.id })
        assertEquals(body.skeleton.joints, skin.skeleton.joints)
    }

    @Test fun theWeightsOfEachVertexAddUpTo255() {
        val w = skin.segmentWeights(piece)
        val idx = skin.segmentIndices(piece)
        for (v in 0 until piece.vertexCount) assertEquals("vértice $v", 255, (0 until INFLUENCES).sumOf { w[INFLUENCES * v + it] })
        assertTrue(idx.all { it in skin.skeleton.joints.indices })
    }

    /** Cada arista la comparten dos triángulos, que la recorren en sentidos contrarios. */
    @Test fun theMeshIsClosed() {
        val t = skin.indices(piece)
        val seen = HashSet<Long>()
        for (k in t.indices step 3) for (e in 0..2) assertTrue("arista repetida", seen.add(key(t[k + e], t[k + (e + 1) % 3])))
        assertTrue("arista sin pareja", seen.all { key((it and 0xFFFFFFFF).toInt(), (it shr 32).toInt()) in seen })
        assertEquals("vértices sueltos", piece.vertexCount, t.toSet().size)
    }

    @Test fun aDamagedFileIsRejected() {
        val headerEnd = 8 + ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
        for (cut in listOf(0, 3, 8, headerEnd - 1, headerEnd + 1, bytes.size / 2, bytes.size - 1)) assertRejected("corte en $cut", bytes.copyOf(cut))
        assertRejected("otra marca", bytes.copyOf().also { it[0] = 'X'.code.toByte() })
        assertRejected("otro tipo", replaced("\"kind\":\"skin\"", "\"kind\":\"otro\""))
        assertRejected("no es piel", replaced("\"kind\":\"skin\"", "\"kind\":\"base\""))
        assertRejected("no es la piel", File("src/main/assets/anatomy.bin").readBytes())
    }

    /** Con otro esqueleto las posturas del cuerpo la deformarían mal: mejor quedarse sin piel. */
    @Test fun aSkinOfAnotherSkeletonIsRejected() {
        val joints = Regex("\"id\":\"(neck|head)\"")
        val swapped = header().replace(joints) { "\"id\":\"${if (it.groupValues[1] == "neck") "head" else "neck"}\"" }
        assertRejected("dos segmentos cambiados", withHeader(swapped))
    }

    private fun key(a: Int, b: Int) = a.toLong() shl 32 or b.toLong()

    private fun headerLength() = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)

    private fun header() = String(bytes, 8, headerLength(), Charsets.UTF_8)

    private fun replaced(old: String, new: String) = header().let { assertTrue(old, old in it); withHeader(it.replace(old, new)) }

    /** El mismo archivo con otra cabecera (y su longitud corregida). */
    private fun withHeader(text: String): ByteArray {
        val h = headerLength()
        val header = text.toByteArray(Charsets.UTF_8)
        val head = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("ANAT".toByteArray()).putInt(header.size).array()
        return head + header + ByteArray((4 - header.size % 4) % 4) + bytes.copyOfRange(8 + h + (4 - h % 4) % 4, bytes.size)
    }

    private fun assertRejected(what: String, file: ByteArray) {
        val error = runCatching { parseSkin(file, body.skeleton) }.exceptionOrNull()
        assertTrue("$what: $error", error is AnatomyFormatException)
    }

    private companion object {
        /** Tope del diseño para lo que añade la piel a la app. */
        const val MAX_BYTES = 1_000_000
    }
}
