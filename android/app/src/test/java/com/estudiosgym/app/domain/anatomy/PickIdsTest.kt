package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class PickIdsTest {

    @Test fun roundTripForBoundaryIndices() {
        for (index in listOf(0, 1, 255, 256, 65_535, 65_536, PickIds.MAX_PIECES - 1)) {
            assertEquals("índice $index", index, PickIds.decode(PickIds.encode(index)))
        }
    }

    @Test fun encodingIsIndexPlusOne() {
        assertEquals(1, PickIds.encode(0))
        assertEquals(0x000100, PickIds.encode(255))
        assertEquals(0x000101, PickIds.encode(256))
        assertEquals(0xFFFFFF, PickIds.encode(PickIds.MAX_PIECES - 1))
    }

    @Test fun zeroIsBackground() {
        assertNull(PickIds.decode(0))
    }

    @Test fun alphaByteIsIgnored() {
        // Al leer un píxel RGBA el que llama puede traer el alfa en el byte alto.
        assertEquals(5, PickIds.decode(0xFF000000.toInt() or PickIds.encode(5)))
        assertNull(PickIds.decode(0xFF000000.toInt()))
    }

    @Test fun muscleAndBoneAreDrawnWithTheirIndexPlusOne() {
        for (kind in listOf(PieceKind.MUSCLE, PieceKind.BONE)) {
            val id = pickId(piece(7, kind))
            assertEquals("$kind", 8, id)
            assertEquals("$kind", 7, PickIds.decode(id))
        }
    }

    @Test fun theBaseBodyIsDrawnAsNothing() {
        val id = pickId(piece(7, PieceKind.BASE))
        assertEquals(0, id)
        assertNull(PickIds.decode(id))
    }

    private fun piece(index: Int, kind: PieceKind) = Piece(
        index, "p", "p", kind, null, Side.CENTER, 0, false,
        Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), 0, 0, 0, 0,
    )

    @Test fun outOfRangeIndexIsRejected() {
        for (bad in listOf(-1, PickIds.MAX_PIECES)) {
            try {
                PickIds.encode(bad)
                fail("debía fallar con $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }
}
