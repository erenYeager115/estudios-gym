package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.App
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.SceneState

/** Guarda la cámara al girar la pantalla para que el cuerpo siga como el usuario lo dejó. */
private val CameraSaver = Saver<OrbitCamera, FloatArray>(
    save = { it.snapshot() },
    restore = { OrbitCamera().also { camera -> camera.restore(it) } },
)

/** Pantalla mínima de Anatomía: carga el modelo, lo muestra a pantalla completa y dice qué pieza se tocó. */
@Composable
fun AnatomyScreen() {
    val app = LocalContext.current.applicationContext as App
    val loaded by produceState<Result<AnatomyModel>?>(null) { value = app.anatomy.model() }

    Box(Modifier.fillMaxSize()) {
        val result = loaded
        when {
            result == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            result.isFailure -> Message("No se pudo cargar el modelo 3D: ${result.exceptionOrNull()?.message ?: "error desconocido"}")
            else -> Body(result.getOrThrow())
        }
    }
}

@Composable
private fun BoxScope.Body(model: AnatomyModel) {
    val camera = rememberSaveable(saver = CameraSaver) { OrbitCamera() }
    var picked by rememberSaveable { mutableIntStateOf(-1) }
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }

    val reason = unavailable
    if (reason != null) {
        Message(reason)
        return
    }

    // Lo tocado se resalta junto con el mismo músculo del otro lado.
    val scene = remember(model, picked) {
        val piece = model.pieces.getOrNull(picked)
        val selected = when {
            piece == null -> emptySet()
            piece.muscle != null -> model.piecesOf(piece.muscle).map { it.index }.toSet()
            else -> setOf(piece.index)
        }
        SceneState(Array(model.pieces.size) { if (it in selected) PieceStyle.SELECTED else PieceStyle.NORMAL })
    }

    AnatomyView(
        model = model,
        scene = scene,
        camera = camera,
        modifier = Modifier.fillMaxSize(),
        onPick = { picked = it?.index ?: -1 },
        onUnavailable = { unavailable = it },
    )
    Text(
        model.pieces.getOrNull(picked)?.nameEs ?: "Toca una pieza",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
    )
}

@Composable
private fun BoxScope.Message(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.align(Alignment.Center).padding(24.dp),
    )
}
