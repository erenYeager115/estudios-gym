package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AnatomyModelTest {

    private val bytes = File("src/main/assets/anatomy.bin").readBytes()
    private val model = parseAnatomy(bytes)

    @Test fun realModelIsRead() {
        assertTrue("${model.pieces.size}", model.pieces.size > 100)
        assertTrue(model.vertexStride >= 9)
        assertTrue(model.vertexData.isReadOnly && model.indexData.isReadOnly)
        assertEquals(ByteOrder.LITTLE_ENDIAN, model.vertexData.order())
        assertEquals(ByteOrder.LITTLE_ENDIAN, model.indexData.order())
        model.pieces.forEachIndexed { i, piece -> assertEquals(i, piece.index) }
        assertEquals(model.pieces.size, model.pieces.map { it.id }.toSet().size)
        assertTrue(model.min.x < 0 && model.max.x > 0)
        assertTrue(model.min.z < model.max.z)
    }

    @Test fun everyMuscleHasAtLeastOnePiece() {
        for (muscle in Muscle.entries) {
            val pieces = model.piecesOf(muscle)
            assertTrue("$muscle", pieces.isNotEmpty())
            assertTrue(pieces.all { it.kind == PieceKind.MUSCLE && it.muscle == muscle })
        }
    }

    @Test fun piecesCanBeLookedUpById() {
        val biceps = model.byId("biceps_brachii_R")
        assertNotNull(biceps)
        assertEquals(Muscle.BICEPS_BRACHII, biceps!!.muscle)
        assertEquals(Side.RIGHT, biceps.side)
        assertNull(model.byId("no_existe"))
    }

    @Test fun indicesStayInsideTheirPiece() {
        for (piece in model.pieces) {
            val indices = model.indices(piece)
            assertEquals(piece.indexCount, indices.size)
            assertEquals(piece.id, 0, indices.size % 3)
            assertTrue(piece.id, indices.all { it in 0 until piece.vertexCount })
        }
    }

    @Test fun positionsFitInThePieceBox() {
        for (piece in model.pieces) {
            val p = model.positions(piece)
            assertEquals(piece.vertexCount * 3, p.size)
            for (i in 0 until piece.vertexCount) {
                assertTrue(piece.id, p[3 * i] in piece.min.x - 0.5f..piece.max.x + 0.5f)
                assertTrue(piece.id, p[3 * i + 1] in piece.min.y - 0.5f..piece.max.y + 0.5f)
                assertTrue(piece.id, p[3 * i + 2] in piece.min.z - 0.5f..piece.max.z + 0.5f)
            }
        }
    }

    @Test fun everyPieceFitsInTheModelBox() {
        for (piece in model.pieces) {
            assertTrue(piece.id, piece.min.x >= model.min.x - 1f && piece.max.x <= model.max.x + 1f)
            assertTrue(piece.id, piece.min.y >= model.min.y - 1f && piece.max.y <= model.max.y + 1f)
            assertTrue(piece.id, piece.min.z >= model.min.z - 1f && piece.max.z <= model.max.z + 1f)
        }
    }

    @Test fun normalsAreUnitLength() {
        val piece = model.byId("biceps_brachii_R")!!
        val n = model.normals(piece)
        assertEquals(piece.vertexCount * 3, n.size)
        for (i in 0 until piece.vertexCount) {
            val len = Math.sqrt((n[3 * i] * n[3 * i] + n[3 * i + 1] * n[3 * i + 1] + n[3 * i + 2] * n[3 * i + 2]).toDouble())
            assertTrue("$len", len in 0.9..1.1 || len == 0.0)
        }
    }

    @Test fun leftPiecesAreOnPositiveXAndRightOnesOnNegativeX() {
        for (piece in model.pieces) {
            val centerX = (piece.min.x + piece.max.x) / 2
            when (piece.side) {
                Side.LEFT -> assertTrue("${piece.id} $centerX", centerX > 0)
                Side.RIGHT -> assertTrue("${piece.id} $centerX", centerX < 0)
                Side.CENTER -> Unit
            }
        }
    }

    @Test fun layersAndKindsAreCoherent() {
        for (piece in model.pieces) {
            assertTrue(piece.id, piece.layer in 0..2)
            if (piece.kind == PieceKind.BONE) assertNull(piece.id, piece.muscle)
        }
        assertTrue(model.pieces.any { it.kind == PieceKind.BONE })
        assertTrue(model.pieces.any { it.generated })
    }

    @Test fun visibilityFollowsLayersAndSkeleton() {
        val muscle = { layer: Int -> piece(PieceKind.MUSCLE, layer) }
        val bone = piece(PieceKind.BONE, 2)
        // Capa 0 superficial, 2 profunda: «visibleFromLayer» oculta las capas de arriba.
        assertTrue(isVisible(muscle(0), 0, false))
        assertTrue(isVisible(muscle(1), 0, false))
        assertTrue(isVisible(muscle(2), 0, false))
        assertTrue(!isVisible(muscle(0), 1, false))
        assertTrue(isVisible(muscle(1), 1, false))
        assertTrue(!isVisible(muscle(1), 2, false))
        assertTrue(isVisible(muscle(2), 2, false))
        // Los huesos solo salen con el esqueleto, sea cual sea la capa.
        assertTrue(!isVisible(bone, 0, false))
        assertTrue(isVisible(bone, 0, true))
        assertTrue(isVisible(bone, 2, true))
        // El esqueleto no desoculta músculos.
        assertTrue(!isVisible(muscle(0), 1, true))
    }

    @Test fun wrongMagicIsRejected() {
        val bad = bytes.copyOf().also { it[0] = 'X'.code.toByte() }
        assertFormatError { parseAnatomy(bad) }
    }

    @Test fun unknownVersionIsRejected() {
        assertFormatError { parseAnatomy(withHeader { it.replace("\"version\":1", "\"version\":99") }) }
    }

    @Test fun brokenHeaderIsRejected() {
        assertFormatError { parseAnatomy(withHeader { "{no es json" + it.drop(11) }) }
        assertFormatError { parseAnatomy(withHeader { it.replace("\"pieces\"", "\"piezas\"") }) }
        assertFormatError { parseAnatomy(withHeader { it.replaceFirst("\"muscle\":\"", "\"muscle\":\"NO_EXISTE_") }) }
        assertFormatError { parseAnatomy(withHeader { it.replaceFirst("\"kind\":\"muscle\"", "\"kind\":\"otro\"") }) }
    }

    @Test fun emptyAndTinyInputsAreRejected() {
        assertFormatError { parseAnatomy(ByteArray(0)) }
        assertFormatError { parseAnatomy("ANA".toByteArray()) }
        assertFormatError { parseAnatomy("ANAT".toByteArray()) }
        // Cabecera que dice ser más larga que el archivo.
        val lying = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).put("ANAT".toByteArray()).putInt(1_000_000).array()
        assertFormatError { parseAnatomy(lying) }
    }

    @Test fun truncatedFilesAreRejected() {
        val headerEnd = 8 + ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
        val cuts = listOf(5, 8, 100, headerEnd - 1, headerEnd + 1, bytes.size / 2, bytes.size - 1)
        for (cut in cuts) assertFormatError("corte en $cut") { parseAnatomy(bytes.copyOf(cut)) }
    }

    @Test fun pieceOutsideItsZoneIsRejected() {
        assertFormatError { parseAnatomy(withHeader { it.replaceFirst("\"vertexOffset\":0,", "\"vertexOffset\":999999999,") }) }
        assertFormatError { parseAnatomy(withHeader { it.replaceFirst("\"vertexCount\":", "\"vertexCount\":7000000") }) }
    }

    @Test fun indexPointingOutsideItsPieceIsRejected() {
        val headerEnd = 8 + ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
        val indexZone = headerEnd + (-(headerEnd - 8) % 4 + 4) % 4 + vertexBytes()
        val bad = bytes.copyOf()
        bad[indexZone] = 0xFF.toByte() // el primer índice de la primera pieza pasa a 65535 (o más)
        bad[indexZone + 1] = 0xFF.toByte()
        assertFormatError { parseAnatomy(bad) }
    }

    // --- ayudas ---

    private fun piece(kind: PieceKind, layer: Int) = Piece(
        0, "p", "p", kind, if (kind == PieceKind.MUSCLE) Muscle.LATS else null, Side.CENTER, layer, false,
        Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), 0, 0, 0, 0,
    )

    private fun headerLength() = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)

    private fun vertexBytes(): Int {
        val header = String(bytes, 8, headerLength(), Charsets.UTF_8)
        return Regex("\"vertexBytes\":(\\d+)").find(header)!!.groupValues[1].toInt()
    }

    /** El mismo archivo con la cabecera JSON transformada (y su longitud corregida). */
    private fun withHeader(change: (String) -> String): ByteArray {
        val h = headerLength()
        val padded = h + (-h % 4 + 4) % 4
        val header = change(String(bytes, 8, h, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        val padding = ByteArray((-header.size % 4 + 4) % 4)
        val head = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("ANAT".toByteArray()).putInt(header.size).array()
        return head + header + padding + bytes.copyOfRange(8 + padded, bytes.size)
    }

    private fun assertFormatError(message: String = "", block: () -> Unit) {
        try {
            block()
            fail("$message: debía lanzar AnatomyFormatException")
        } catch (_: AnatomyFormatException) {
            // lo esperado
        }
    }
}
