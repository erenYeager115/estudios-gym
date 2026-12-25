package com.estudiosgym.app.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.anatomy.AnatomyRepository
import com.estudiosgym.app.domain.anatomy.AnatomyFormatException
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.isVisible
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.ui.anatomy.AnatomyDebug
import com.estudiosgym.app.ui.anatomy.BodyCredits
import com.estudiosgym.app.ui.anatomy.ClipPlayer
import com.estudiosgym.app.ui.anatomy.ClipUnavailable

const val NO_CLIP_TEXT = "Este ejercicio todavía no tiene animación."

/** Los principales del ejercicio resaltados, los secundarios en tono suave y los demás músculos apagados. */
fun exerciseStyles(pieces: List<Piece>, exercise: Exercise): Array<PieceStyle> = Array(pieces.size) { i ->
    val piece = pieces[i]
    when {
        !isVisible(piece, 0) -> PieceStyle.HIDDEN
        piece.kind == PieceKind.BONE -> PieceStyle.NORMAL
        piece.muscle != null && piece.muscle in exercise.primary -> PieceStyle.SELECTED
        piece.muscle != null && piece.muscle in exercise.secondary -> PieceStyle.SECONDARY
        else -> PieceStyle.DIMMED
    }
}

/** El clip de un ejercicio dentro de una página que se desplaza, con sus músculos resaltados. */
@Composable
fun ExerciseClipView(model: AnatomyModel, clip: Clip, exercise: Exercise, onUnavailable: (String) -> Unit, modifier: Modifier) {
    val styles = remember(model, exercise) { exerciseStyles(model.pieces, exercise) }
    ClipPlayer(model, clip, modifier, embedded = true, styles = styles, onUnavailable = onUnavailable, name = exercise.name)
}

private sealed interface ClipState {
    data object Loading : ClipState
    data object Missing : ClipState
    data class Ready(val model: AnatomyModel, val clip: Clip) : ClipState
    data class Failed(val reason: String) : ClipState
}

/** Lo que sale en lugar de la animación cuando el ejercicio no la tiene. */
@Composable
fun NoClipLine() {
    Text(
        NO_CLIP_TEXT,
        Modifier.padding(vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** La animación de un ejercicio que la tiene: cargando, el reproductor, o un aviso corto si no hay 3D. */
@Composable
fun ExerciseAnimation(anatomy: AnatomyRepository, exercise: Exercise, height: Dp) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) } // cambia con «Reintentar»
    val state by produceState<ClipState>(ClipState.Loading, anatomy, exercise.id, attempt) {
        value = ClipState.Loading
        val result = anatomy.clipFor(exercise.id).mapCatching { clip ->
            when {
                clip == null -> ClipState.Missing
                AnatomyDebug.forcedBadModel(context) -> throw AnatomyFormatException("modelo dañado simulado (solo en depuración)")
                else -> ClipState.Ready(anatomy.model().getOrThrow(), clip)
            }
        }
        value = result.getOrElse { ClipState.Failed(it.message ?: "Error desconocido.") }
    }
    var no3d by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = no3d?.let { ClipState.Failed(it) } ?: state

    when (shown) {
        // Con el pie de atribución ya puesto: la carga mide lo mismo que el reproductor y la página no se mueve.
        ClipState.Loading -> {
            Box(Modifier.fillMaxWidth().height(height), Alignment.Center) { CircularProgressIndicator() }
            BodyCredits(Modifier.padding(top = 4.dp))
        }
        ClipState.Missing -> NoClipLine()
        is ClipState.Failed -> ClipUnavailable(shown.reason, Modifier.fillMaxWidth()) {
            no3d = null
            // Con el clip ya cargado solo hay que volver a dibujarlo: cargar otra vez montaría el 3D dos veces.
            if (state is ClipState.Failed) attempt++
        }
        is ClipState.Ready -> {
            ExerciseClipView(shown.model, shown.clip, exercise, { no3d = it }, Modifier.fillMaxWidth().height(height))
            BodyCredits(Modifier.padding(top = 4.dp))
        }
    }
}
