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

    @Test fun theBaseBodyHasADarkMuscleTone() {
        val base = PieceColors.base(pieces[4])
        val muscle = PieceColors.base(pieces[0])
        // Rojizo como el músculo, pero más oscuro que el superficial.
        assertTrue(base[0] < muscle[0] && base[1] < muscle[1] && base[2] < muscle[2])
        assertTrue(base[0] > 2 * base[1])
    }

    @Test fun valuesAreTheOnesTheRendererAlwaysUsed() {
        val cache = PieceColorCache(pieces)
        // Músculo superficial: rojizo sin oscurecer; hueso: marfil; seleccionado: ámbar vivo.
        assertArrayEquals(floatArrayOf(0.74f, 0.27f, 0.25f), cache.color(pieces[0], PieceStyle.NORMAL), 1e-6f)
        assertArrayEquals(floatArrayOf(0.93f, 0.89f, 0.78f), cache.color(pieces[3], PieceStyle.NORMAL), 1e-6f)
        assertArrayEquals(floatArrayOf(1.00f, 0.60f, 0.00f), cache.color(pieces[0], PieceStyle.SELECTED), 1e-6f)
        assertArrayEquals(floatArrayOf(0.26f, 0.52f, 0.96f), cache.color(pieces[0], PieceStyle.SYNERGIST), 1e-6f)
        assertArrayEquals(floatArrayOf(0.62f, 0.36f, 0.84f), cache.color(pieces[0], PieceStyle.ANTAGONIST), 1e-6f)
        // Atenuado: 85 % hacia el gris y luego 35 % hacia un gris claro.
        val base = floatArrayOf(0.74f, 0.27f, 0.25f)
        val l = 0.299f * base[0] + 0.587f * base[1] + 0.114f * base[2]
        val expected = FloatArray(3) {
            val m = base[it] + (l - base[it]) * 0.85f
            m + (0.75f - m) * 0.35f
        }
        assertArrayEquals(expected, cache.color(pieces[0], PieceStyle.DIMMED), 1e-6f)
        // Más profundo, más oscuro; sin músculo conocido, más apagado (menos saturado).
        val deep = cache.color(pieces[1], PieceStyle.NORMAL)
        assertTrue(deep[0] < base[0] && deep[1] < base[1])
        val muted = cache.color(pieces[2], PieceStyle.NORMAL)
        assertTrue(muted[0] - muted[1] < (0.74f * 0.82f) - (0.27f * 0.82f))
    }
}
