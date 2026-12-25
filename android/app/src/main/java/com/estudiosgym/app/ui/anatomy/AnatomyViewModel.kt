package com.estudiosgym.app.ui.anatomy

import androidx.lifecycle.ViewModel
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.CameraView
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.focusBox
import com.estudiosgym.app.domain.anatomy.focusYaw
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.framedSide
import com.estudiosgym.app.domain.anatomy.isVisible
import com.estudiosgym.app.domain.normalize
import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Estilo de cada pieza, en el orden de `model.pieces`. Lo que no se ve (por la capa) es `HIDDEN`
 * aunque esté seleccionado. Un músculo de los 27 (`selected`) se resalta en **todas** sus piezas
 * (izquierda y derecha); un músculo o hueso que la app no lista (`selectedOther`) se resalta junto con
 * su espejo del otro lado. Lo demás va normal: `DIMMED` se reserva para cuando haga falta apartar ruido.
 */
fun sceneStyles(
    model: AnatomyModel,
    selected: Muscle?,
    selectedOther: Piece?,
    visibleFromLayer: Int,
): Array<PieceStyle> {
    val otherKey = selectedOther?.let { mirrorKey(it) }
    return Array(model.pieces.size) { i ->
        val piece = model.pieces[i]
        when {
            !isVisible(piece, visibleFromLayer) -> PieceStyle.HIDDEN
            selected != null && piece.muscle == selected -> PieceStyle.SELECTED
            otherKey != null && piece.muscle == null && mirrorKey(piece) == otherKey -> PieceStyle.SELECTED
            else -> PieceStyle.NORMAL
        }
    }
}

/** Mismo tipo y mismo id sin el sufijo de lado (`_L`, `_R`, `_C`): une un músculo con su espejo. */
private fun mirrorKey(piece: Piece): String = piece.kind.name + ":" + piece.id.substringBeforeLast('_')

/** Los músculos de la lista cuya etiqueta contiene todas las palabras de la búsqueda (sin tildes ni mayúsculas); vacío = los 27. */
fun searchMuscles(query: String): List<Muscle> {
    val words = normalize(query).split(' ', '\t', '\n').filter { it.isNotEmpty() }
    if (words.isEmpty()) return Muscle.entries.toList()
    return Muscle.entries.filter { muscle ->
        val label = normalize(muscle.label)
        words.all { it in label }
    }
}

/**
 * Hacia qué lado hay que girar la cámara para ver un músculo: 0 (de frente) o π (de espalda).
 * Compara el centro del músculo con la mediana de los centros de todas las piezas (+y es la espalda).
 */
fun facingYaw(model: AnatomyModel, muscle: Muscle): Float = facingYaw(model, model.piecesOf(muscle))

/** Lo mismo para una pieza sin ficha (hueso o músculo que la app no lista). */
fun facingYaw(model: AnatomyModel, piece: Piece): Float = facingYaw(model, listOf(piece))

private fun facingYaw(model: AnatomyModel, own: List<Piece>): Float {
    if (own.isEmpty() || model.pieces.isEmpty()) return 0f
    // El cuerpo base no cuenta: es relleno y no una parte más del cuerpo.
    val reference = model.pieces.filter { it.kind != PieceKind.BASE }.map { centerY(it) }.sorted().let { it[it.size / 2] }
    val y = own.map { centerY(it) }.average().toFloat()
    return if (y > reference) PI.toFloat() else 0f
}

private fun centerY(piece: Piece) = (piece.min.y + piece.max.y) / 2f

/** Adónde va la cámara al elegir en la lista; `focuses` dice si queda acercada a lo elegido. */
class ListChoice(val view: CameraView, val focuses: Boolean)

/** Con la cámara a menos de esta parte de la distancia inicial se está acercado, se haya llegado como se haya llegado. */
private const val CLOSE_UP = 0.8f

/**
 * Elegir `muscle` en la lista: estando acercado (con «Acercar» o con los dedos) se va a encuadrarlo; si no, solo se gira
 * hacia él, volviendo al centro del cuerpo. `now` es la vista a la que va la cámara y `focused`, si se acercó con «Acercar».
 */
fun listChoice(model: AnatomyModel, camera: OrbitCamera, muscle: Muscle, now: CameraView, focused: Boolean): ListChoice {
    val home = camera.homeView()
    val box = focusBox(model, muscle, null, null)
    if ((focused || now.distance < CLOSE_UP * home.distance) && box != null) {
        val yaw = focusYaw(facingYaw(model, muscle), now.yaw)
        return ListChoice(camera.viewOf(box.first, box.second, yaw, home.pitch), true)
    }
    return ListChoice(CameraView(facingYaw(model, muscle), now.pitch, now.distance, home.target), false)
}

/** Lo que la pantalla de Anatomía recuerda mientras no se cierre (también al girar el móvil o cambiar de pestaña). */
data class AnatomyUiState(
    /** 0 superficial, 1 intermedia, 2 profunda: se ven los músculos de esa capa hacia dentro. */
    val visibleFromLayer: Int = 0,
    /** Un músculo de los 27 (con ficha). */
    val selectedMuscle: Muscle? = null,
    /** Una pieza sin ficha (músculo que la app no lista, o hueso): solo muestra su nombre. */
    val selectedPieceIndex: Int? = null,
    /** El lado de lo que se tocó; `null` si se eligió en la lista o no hay nada. */
    val selectedSide: Side? = null,
)

/**
 * Qué es lo elegido, para saber si ya está acercado: el músculo y el lado que se encuadra (ver `framedSide`) o la pieza
 * suelta; `null` sin selección.
 */
internal fun focusKey(model: AnatomyModel, state: AnatomyUiState, piece: Piece?): String? =
    state.selectedMuscle?.let { "${it.name}:${framedSide(model, it, state.selectedSide) ?: "BOTH"}" } ?: piece?.id

class AnatomyViewModel : ViewModel() {

    private val _state = MutableStateFlow(AnatomyUiState())
    val state: StateFlow<AnatomyUiState> = _state.asStateFlow()

    /** Un toque en el cuerpo: `null` (el fondo) quita la selección. */
    fun pick(piece: Piece?) = _state.update {
        when {
            piece == null -> it.copy(selectedMuscle = null, selectedPieceIndex = null, selectedSide = null)
            piece.muscle != null -> it.copy(selectedMuscle = piece.muscle, selectedPieceIndex = null, selectedSide = piece.side)
            else -> it.copy(selectedMuscle = null, selectedPieceIndex = piece.index, selectedSide = piece.side)
        }
    }

    /**
     * Elegir un músculo en la lista. Si el modelo está, la capa baja o sube hasta la del músculo para que
     * no quede oculto ni tapado por las capas de encima.
     */
    fun selectFromList(muscle: Muscle, model: AnatomyModel?) = _state.update {
        val layer = model?.piecesOf(muscle)?.minOfOrNull { piece -> piece.layer } ?: it.visibleFromLayer
        it.copy(selectedMuscle = muscle, selectedPieceIndex = null, selectedSide = null, visibleFromLayer = layer)
    }

    fun clearSelection() = _state.update { it.copy(selectedMuscle = null, selectedPieceIndex = null, selectedSide = null) }

    fun setLayer(layer: Int) = _state.update { it.copy(visibleFromLayer = layer.coerceIn(0, 2)) }
}
