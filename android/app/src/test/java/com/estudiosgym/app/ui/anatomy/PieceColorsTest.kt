package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.training.Muscle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceColorsTest {

    private fun piece(index: Int, kind: PieceKind, muscle: Muscle?, layer: Int) = Piece(
        index, "p$index", "Pieza $index", kind, muscle, Side.CENTER, layer, false,
        Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), 0, 0, 0, 0,
    )

    private val pieces = listOf(
        piece(0, PieceKind.MUSCLE, Muscle.entries.first(), 0),
        piece(1, PieceKind.MUSCLE, Muscle.entries.first(), 2),
        piece(2, PieceKind.MUSCLE, null, 1),
        piece(3, PieceKind.BONE, null, 2),
        piece(4, PieceKind.BASE, null, 0),
    )

    @Test fun cacheReturnsTheSameInstanceForTheSameStyle() {
        val cache = PieceColorCache(pieces)
        for (style in PieceStyle.entries) for (p in pieces) {
            assertSame("$style ${p.index}", cache.color(p, style), cache.color(p, style))
        }
    }

    @Test fun differentStylesGiveDifferentColors() {
        val cache = PieceColorCache(pieces)
        val p = pieces[0]
        assertNotSame(cache.color(p, PieceStyle.NORMAL), cache.color(p, PieceStyle.DIMMED))
        assertTrue(!cache.color(p, PieceStyle.NORMAL).contentEquals(cache.color(p, PieceStyle.SELECTED)))
    }

    @Test fun cachedValuesEqualTheUncachedOnes() {
        val cache = PieceColorCache(pieces)
        for (style in PieceStyle.entries) for (p in pieces) {
            val expected = PieceColors.styled(p, style, PieceColors.base(p))
            assertArrayEquals("$style ${p.index}", expected, cache.color(p, style), 0f)
        }
    }

    private fun rgb(hex: Int) = floatArrayOf(((hex shr 16) and 0xFF) / 255f, ((hex shr 8) and 0xFF) / 255f, (hex and 0xFF) / 255f)

    private val oneLevel = 1f / 255f + 1e-6f

    @Test fun baseColorsAreTheApprovedOnes() {
        val coral = rgb(0xE2786A)
        val deep = rgb(0xC99088)
        for (muscle in listOf(Muscle.entries.first(), null)) { // la app no distingue por color los músculos sin ficha
            assertArrayEquals(coral, PieceColors.base(piece(0, PieceKind.MUSCLE, muscle, 0)), oneLevel)
            assertArrayEquals(deep, PieceColors.base(piece(0, PieceKind.MUSCLE, muscle, 1)), oneLevel)
            assertArrayEquals(deep, PieceColors.base(piece(0, PieceKind.MUSCLE, muscle, 2)), oneLevel)
        }
        assertArrayEquals(rgb(0xF4EFE4), PieceColors.base(pieces[3]), oneLevel)
        for (layer in 0..2) assertArrayEquals(rgb(0x9A5249), PieceColors.base(piece(0, PieceKind.BASE, null, layer)), oneLevel)
    }

    @Test fun styledColors() {
        val cache = PieceColorCache(pieces)
        assertArrayEquals(PieceColors.base(pieces[0]), cache.color(pieces[0], PieceStyle.NORMAL), 0f)
        assertArrayEquals(PieceColors.SELECTED, cache.color(pieces[0], PieceStyle.SELECTED), 0f)
        assertArrayEquals(floatArrayOf(0.26f, 0.52f, 0.96f), cache.color(pieces[0], PieceStyle.SYNERGIST), 1e-6f)
        assertArrayEquals(floatArrayOf(0.62f, 0.36f, 0.84f), cache.color(pieces[0], PieceStyle.ANTAGONIST), 1e-6f)
        // Atenuado: 85 % hacia el gris y luego 35 % hacia un gris claro.
        val base = PieceColors.base(pieces[0])
        val l = 0.299f * base[0] + 0.587f * base[1] + 0.114f * base[2]
        val expected = FloatArray(3) {
            val m = base[it] + (l - base[it]) * 0.85f
            m + (0.75f - m) * 0.35f
        }
        assertArrayEquals(expected, cache.color(pieces[0], PieceStyle.DIMMED), 1e-6f)
    }
}
