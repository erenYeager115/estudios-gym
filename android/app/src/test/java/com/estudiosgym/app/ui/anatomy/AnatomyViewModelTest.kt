package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Joint2
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Skeleton
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnatomyViewModelTest {

    // --- Modelo pequeño hecho a mano ---

    private fun piece(
        index: Int, id: String, kind: PieceKind, muscle: Muscle?, side: Side, layer: Int,
    ) = Piece(
        index, id, "Pieza $id", kind, muscle, side, layer, false,
        Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), 0, 0, 0, 0,
    )

    private val pieces = listOf(
        piece(0, "biceps_brachii_L", PieceKind.MUSCLE, Muscle.BICEPS_BRACHII, Side.LEFT, 0),
        piece(1, "biceps_brachii_R", PieceKind.MUSCLE, Muscle.BICEPS_BRACHII, Side.RIGHT, 0),
        piece(2, "serratus_anterior_L", PieceKind.MUSCLE, Muscle.SERRATUS, Side.LEFT, 1),
        piece(3, "serratus_anterior_R", PieceKind.MUSCLE, Muscle.SERRATUS, Side.RIGHT, 1),
        piece(4, "pectoralis_minor_L", PieceKind.MUSCLE, null, Side.LEFT, 1),
        piece(5, "pectoralis_minor_R", PieceKind.MUSCLE, null, Side.RIGHT, 1),
        piece(6, "skull_C", PieceKind.BONE, null, Side.CENTER, 2),
        piece(7, "rib_7_L", PieceKind.BONE, null, Side.LEFT, 2),
        piece(8, "rib_7_R", PieceKind.BONE, null, Side.RIGHT, 2),
        piece(9, "body_base_0_C", PieceKind.BASE, null, Side.CENTER, 0),
        piece(10, "body_base_1_C", PieceKind.BASE, null, Side.CENTER, 1),
        piece(11, "body_base_2_C", PieceKind.BASE, null, Side.CENTER, 2),
    )
    private val tiny = AnatomyModel(
        pieces, Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), ByteBuffer.allocate(0), ByteBuffer.allocate(0), 18, Skeleton(listOf(Joint2("root", null, Vec3(0f, 0f, 0f), emptyMap(), emptyMap()))),
    )

    private fun styles(
        selected: Muscle? = null, other: Piece? = null, layer: Int = 0,
    ) = sceneStyles(tiny, selected, other, layer).toList()

    @Test fun withoutSelectionEverythingVisibleIsNormal() {
        // Todo normal salvo el cuerpo base de las otras capas.
        assertEquals(List(9) { PieceStyle.NORMAL } + listOf(PieceStyle.NORMAL, PieceStyle.HIDDEN, PieceStyle.HIDDEN), styles())
    }

    @Test fun selectedMuscleHighlightsBothSides() {
        val s = styles(selected = Muscle.BICEPS_BRACHII)
        assertEquals(PieceStyle.SELECTED, s[0])
        assertEquals(PieceStyle.SELECTED, s[1])
        assertTrue(s.drop(2).none { it == PieceStyle.SELECTED })
        assertEquals(PieceStyle.NORMAL, s[2])
    }

    @Test fun layerOneHidesLayerZeroMuscles() {
        val s = styles(layer = 1)
        assertEquals(PieceStyle.HIDDEN, s[0])
        assertEquals(PieceStyle.HIDDEN, s[1])
        assertEquals(PieceStyle.NORMAL, s[2])
        assertEquals(PieceStyle.NORMAL, s[4])
    }

    @Test fun layerTwoHidesBothMuscleLayers() {
        val s = styles(layer = 2)
        assertTrue(s.take(6).all { it == PieceStyle.HIDDEN })
        assertEquals(PieceStyle.NORMAL, s[6])
    }

    @Test fun onlyTheBaseBodyOfTheChosenLayerIsShown() {
        for (layer in 0..2) {
            val s = styles(layer = layer)
            for (own in 0..2) {
                val expected = if (own == layer) PieceStyle.NORMAL else PieceStyle.HIDDEN
                assertEquals("base $own desde $layer", expected, s[9 + own])
            }
        }
    }

    @Test fun selectedMuscleHiddenByLayerDoesNotBreak() {
        val s = styles(selected = Muscle.BICEPS_BRACHII, layer = 1)
        assertEquals(PieceStyle.HIDDEN, s[0]) // lo oculto manda sobre lo seleccionado
        assertEquals(PieceStyle.HIDDEN, s[1])
        assertEquals(pieces.size, s.size)
        assertTrue(s.none { it == PieceStyle.SELECTED })
    }

    @Test fun unlistedMuscleIsHighlightedOnBothSides() {
        val s = styles(other = pieces[4])
        assertEquals(PieceStyle.SELECTED, s[4])
        assertEquals(PieceStyle.SELECTED, s[5])
        assertEquals(PieceStyle.NORMAL, s[3])
    }

    @Test fun selectedBoneHighlightsBothSides() {
        val s = styles(other = pieces[7])
        assertEquals(PieceStyle.SELECTED, s[7])
        assertEquals(PieceStyle.SELECTED, s[8])
        assertEquals(PieceStyle.NORMAL, s[6])
    }

    @Test fun centralPieceIsHighlightedAlone() {
        val s = styles(other = pieces[6])
        assertEquals(PieceStyle.SELECTED, s[6])
        assertEquals(1, s.count { it == PieceStyle.SELECTED })
    }

    // --- Buscador ---

    @Test fun emptyQueryGivesAll27InOrder() {
        assertEquals(Muscle.entries.toList(), searchMuscles(""))
        assertEquals(Muscle.entries.toList(), searchMuscles("   "))
        assertEquals(27, searchMuscles("").size)
    }

    @Test fun searchIgnoresAccentsAndCase() {
        assertEquals(listOf(Muscle.BICEPS_BRACHII), searchMuscles("bíceps"))
        assertEquals(searchMuscles("bíceps"), searchMuscles("BICEPS"))
        assertEquals(searchMuscles("bíceps"), searchMuscles("  Biceps "))
    }

    @Test fun searchMatchesPartOfTheLabelAndKeepsOrder() {
        // «Glúteo mayor», «Glúteo medio»
        assertEquals(listOf(Muscle.GLUTE_MAX, Muscle.GLUTE_MED), searchMuscles("gluteo"))
        // Varias palabras en cualquier orden.
        assertEquals(listOf(Muscle.CHEST_MID), searchMuscles("medio pectoral"))
    }

    @Test fun searchWithNoMatchIsEmpty() {
        assertTrue(searchMuscles("xyz").isEmpty())
    }

    // --- Estado de la pantalla ---

    @Test fun pickingAListedMusclePieceSelectsTheMuscle() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[1])
        assertEquals(Muscle.BICEPS_BRACHII, vm.state.value.selectedMuscle)
        assertNull(vm.state.value.selectedPieceIndex)
    }

    @Test fun pickingAnUnlistedPieceSelectsOnlyThePiece() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        vm.pick(pieces[4])
        assertNull(vm.state.value.selectedMuscle)
        assertEquals(4, vm.state.value.selectedPieceIndex)
    }

    @Test fun pickingNothingClearsTheSelection() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        vm.pick(null)
        assertNull(vm.state.value.selectedMuscle)
        assertNull(vm.state.value.selectedPieceIndex)
    }

    @Test fun layerIsKeptInsideItsRange() {
        val vm = AnatomyViewModel()
        vm.setLayer(2)
        assertEquals(2, vm.state.value.visibleFromLayer)
        vm.setLayer(9)
        assertEquals(2, vm.state.value.visibleFromLayer)
        vm.setLayer(-3)
        assertEquals(0, vm.state.value.visibleFromLayer)
    }

    @Test fun changingLayerKeepsTheSelection() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        vm.setLayer(1)
        assertEquals(Muscle.BICEPS_BRACHII, vm.state.value.selectedMuscle)
    }

    @Test fun selectingFromTheListUncoversAHiddenMuscle() {
        val vm = AnatomyViewModel()
        vm.setLayer(2) // todo lo de los 27 queda oculto
        vm.selectFromList(Muscle.SERRATUS, tiny)
        assertEquals(Muscle.SERRATUS, vm.state.value.selectedMuscle)
        assertEquals(1, vm.state.value.visibleFromLayer)
        // Un músculo superficial vuelve a mostrarse y quita lo que lo tapaba.
        vm.selectFromList(Muscle.BICEPS_BRACHII, tiny)
        assertEquals(0, vm.state.value.visibleFromLayer)
        val s = sceneStyles(tiny, vm.state.value.selectedMuscle, null, vm.state.value.visibleFromLayer)
        assertEquals(PieceStyle.SELECTED, s[0])
    }

    @Test fun selectingFromTheListWithoutModelStillSelects() {
        val vm = AnatomyViewModel()
        vm.setLayer(1)
        vm.selectFromList(Muscle.LATS, null)
        assertEquals(Muscle.LATS, vm.state.value.selectedMuscle)
        assertEquals(1, vm.state.value.visibleFromLayer)
    }

    @Test fun selectingFromTheListReplacesAPieceSelection() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[4])
        vm.selectFromList(Muscle.SERRATUS, tiny)
        assertNull(vm.state.value.selectedPieceIndex)
    }

    // --- El lado elegido y lo acercado ---

    @Test fun pickingKeepsTheSideTouched() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        assertEquals(Side.LEFT, vm.state.value.selectedSide)
        vm.pick(pieces[1])
        assertEquals(Side.RIGHT, vm.state.value.selectedSide)
        vm.pick(pieces[7]) // también una pieza sin ficha
        assertEquals(Side.LEFT, vm.state.value.selectedSide)
    }

    @Test fun selectingFromTheListHasNoSide() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        vm.selectFromList(Muscle.SERRATUS, tiny)
        assertNull(vm.state.value.selectedSide)
    }

    @Test fun theBackgroundAndClearingForgetTheSide() {
        val vm = AnatomyViewModel()
        vm.pick(pieces[0])
        vm.pick(null)
        assertNull(vm.state.value.selectedSide)
        vm.pick(pieces[0])
        vm.clearSelection()
        assertNull(vm.state.value.selectedSide)
    }

    @Test fun focusKeyTellsSidesAndPiecesApart() {
        fun key(muscle: Muscle?, side: Side?, piece: Piece?) = focusKey(real, AnatomyUiState(selectedMuscle = muscle, selectedSide = side), piece)
        val biceps = Muscle.BICEPS_BRACHII
        // Sin lado se acerca el derecho: tocarlo después no es elegir otra cosa.
        assertEquals(key(biceps, null, null), key(biceps, Side.RIGHT, null))
        assertNotEquals(key(biceps, Side.LEFT, null), key(biceps, Side.RIGHT, null))
        assertNotEquals(key(null, Side.LEFT, pieces[7]), key(null, Side.RIGHT, pieces[8]))
        // En los de la línea media, sin lado se encuadran los dos: tocar después un lado sí es otra cosa.
        assertNotEquals(key(Muscle.RHOMBOIDS, null, null), key(Muscle.RHOMBOIDS, Side.RIGHT, null))
        assertNull(key(null, null, null))
    }

    // --- Con el modelo real ---

    private val real = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())

    @Test fun musclesAreTurnedToTheSideWhereTheyAreSeen() {
        val front = listOf(
            Muscle.BICEPS_BRACHII, Muscle.QUADRICEPS, Muscle.RECTUS_ABDOMINIS, Muscle.CHEST_UPPER,
        )
        val back = listOf(Muscle.LATS, Muscle.GLUTE_MAX, Muscle.HAMSTRING_MUSCLES, Muscle.ERECTORS, Muscle.TRICEPS_BRACHII)
        for (m in front) assertEquals("$m", 0f, facingYaw(real, m), 0f)
        for (m in back) assertEquals("$m", PI.toFloat(), facingYaw(real, m), 0f)
    }

    @Test fun everyMuscleCanBeSelectedFromTheListAndEndsUpVisible() {
        for (m in Muscle.entries) {
            val vm = AnatomyViewModel()
            vm.setLayer(2)
            vm.selectFromList(m, real)
            val st = vm.state.value
            val s = sceneStyles(real, st.selectedMuscle, null, st.visibleFromLayer)
            assertTrue("$m", real.piecesOf(m).all { s[it.index] == PieceStyle.SELECTED })
        }
    }
}
