package com.estudiosgym.app.ui.library

import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.parseClipIds
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.realCatalog
import com.estudiosgym.app.domain.training.tappedRating
import com.estudiosgym.app.ui.anatomy.PieceColors
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExercisePageTest {

    @Test fun tappingTheCurrentStarRemovesTheRating() {
        assertEquals(4, tappedRating(null, 4))
        assertEquals(2, tappedRating(4, 2))
        assertNull(tappedRating(4, 4))
    }

    private fun piece(index: Int, kind: PieceKind, muscle: Muscle?, layer: Int = 0) = Piece(
        index, "p$index", "Pieza $index", kind, muscle, Side.CENTER, layer, false,
        Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), 0, 0, 0, 0,
    )

    @Test fun primaryMusclesStandOutAndSecondaryOnesAreSofter() {
        val bench = realCatalog().find("press-banca-barra")!!
        val pieces = listOf(
            piece(0, PieceKind.MUSCLE, bench.primary.first()),
            piece(1, PieceKind.MUSCLE, bench.secondary.first()),
            piece(2, PieceKind.MUSCLE, Muscle.GASTROCNEMIUS),
            piece(3, PieceKind.BONE, null, 2),
            piece(4, PieceKind.BASE, null),
        )
        assertEquals(
            listOf(PieceStyle.SELECTED, PieceStyle.SECONDARY, PieceStyle.DIMMED, PieceStyle.NORMAL, PieceStyle.DIMMED),
            exerciseStyles(pieces, bench).toList(),
        )
    }

    @Test fun theSoftToneIsBetweenDimmedAndSelected() {
        val muscle = piece(0, PieceKind.MUSCLE, Muscle.GASTROCNEMIUS)
        fun color(style: PieceStyle) = PieceColors.styled(muscle, style, PieceColors.base(muscle))
        val dimmed = color(PieceStyle.DIMMED)
        val soft = color(PieceStyle.SECONDARY)
        val strong = color(PieceStyle.SELECTED)
        // Más naranja que lo apagado (menos azul) pero sin llegar al de los principales.
        assertTrue(soft[2] < dimmed[2] && soft[2] > strong[2])
    }

    /** La lista entera de los que no tienen la vigila `ClipCatalogTest`. */
    @Test fun theClipIdsAreReadWithoutTheModel() {
        val ids = parseClipIds(File("src/main/assets/exercise_clips.json").readText())
        assertTrue("$ids", ids.containsAll(listOf("sentadilla-barra", "press-banca-barra", "dominada-pronacion", "remo-mancuerna-una-mano")))
    }
}
