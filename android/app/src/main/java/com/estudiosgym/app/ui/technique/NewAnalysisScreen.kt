package com.estudiosgym.app.ui.technique

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.technique.TECHNIQUE_EXERCISES
import com.estudiosgym.app.domain.technique.TechniqueTexts
import com.estudiosgym.app.ui.components.BackTopBar

private const val GENERIC_FAILURE = "No se pudo analizar el vídeo. Prueba con otro, grabado de lado y con todo el cuerpo a la vista."

/**
 * Elegir ejercicio → cómo grabar → elegir vídeo → analizando (con cancelar) → repaso.
 * «Atrás» retrocede un paso; durante el análisis pregunta si se cancela.
 */
@Composable
fun NewAnalysisScreen(
    viewModel: NewAnalysisViewModel<Uri>,
    texts: TechniqueTexts,
    onExit: () -> Unit,
    onDone: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var askCancel by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.videoPicked(uri)
    }
    val pickVideo = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

    // El móvil no se apaga mientras se analiza (puede llevar un par de minutos).
    val analyzing = state is NewAnalysisState.Analyzing
    val view = LocalView.current
    DisposableEffect(analyzing) {
        view.keepScreenOn = analyzing
        onDispose { view.keepScreenOn = false }
    }

    // Si el análisis acaba (o se cancela) con el diálogo abierto, el diálogo no se queda.
    LaunchedEffect(analyzing) { if (!analyzing) askCancel = false }

    LaunchedEffect(state) {
        (state as? NewAnalysisState.Done)?.let { onDone(it.id) }
    }

    val back: () -> Unit = {
        when (state) {
            is NewAnalysisState.Analyzing -> askCancel = true
            is NewAnalysisState.Guide, is NewAnalysisState.Failed -> viewModel.backToChoose()
            else -> onExit()
        }
    }
    BackHandler(onBack = back)

    val title = when (val s = state) {
        is NewAnalysisState.Guide -> texts.exercises[s.exerciseId]?.name ?: "Cómo grabar"
        is NewAnalysisState.Analyzing -> "Analizando…"
        is NewAnalysisState.Failed -> "No se pudo analizar"
        else -> "Nuevo análisis"
    }
    Scaffold(topBar = { BackTopBar(title, back) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val s = state) {
                NewAnalysisState.ChooseExercise -> ChooseExercise(texts, viewModel::chooseExercise)
                is NewAnalysisState.Guide -> GuideStep(texts, s.exerciseId, pickVideo)
                is NewAnalysisState.Analyzing -> AnalyzingStep(s.progress) { askCancel = true }
                is NewAnalysisState.Failed -> FailedStep(
                    texts.rejections[s.rejection] ?: GENERIC_FAILURE,
                    onPick = pickVideo,
                    onGuide = viewModel::backToGuide,
                )
                is NewAnalysisState.Done -> Text("Abriendo el repaso…")
            }
        }
    }

    if (askCancel && analyzing) {
        AlertDialog(
            onDismissRequest = { askCancel = false },
            title = { Text("¿Cancelar el análisis?") },
            text = { Text("No se guardará nada. Podrás elegir otro vídeo cuando quieras.") },
            confirmButton = {
                TextButton(onClick = { askCancel = false; viewModel.cancel() }) { Text("Cancelar análisis") }
            },
            dismissButton = { TextButton(onClick = { askCancel = false }) { Text("Seguir analizando") } },
        )
    }
}

@Composable
private fun ChooseExercise(texts: TechniqueTexts, onChoose: (String) -> Unit) {
    Text("¿Qué ejercicio has grabado?", style = MaterialTheme.typography.titleMedium)
    Column {
        TECHNIQUE_EXERCISES.forEach { id ->
            val name = texts.exercises[id]?.name ?: id
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().clickable { onChoose(id) }.padding(vertical = 14.dp),
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun GuideStep(texts: TechniqueTexts, exerciseId: String, onPick: () -> Unit) {
    val guide = texts.exercises[exerciseId]?.guide.orEmpty()
    Text("Cómo grabar", style = MaterialTheme.typography.titleMedium)
    RecordingGuide()
    guide.forEach { line -> Text("• $line", style = MaterialTheme.typography.bodyMedium) }
    Text(
        "El vídeo se queda en tu móvil: no se envía a ningún sitio.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Elegir vídeo") }
}

@Composable
private fun AnalyzingStep(progress: Float, onCancel: () -> Unit) {
    Text("Analizando el vídeo… ${(progress * 100).toInt()} %", style = MaterialTheme.typography.titleMedium)
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    Text(
        "Se copia el vídeo, se buscan los puntos del cuerpo fotograma a fotograma y se aplican las reglas. " +
            "Puede tardar un par de minutos; deja la app abierta.",
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancelar") }
}

@Composable
private fun FailedStep(message: String, onPick: () -> Unit, onGuide: () -> Unit) {
    Text(message, style = MaterialTheme.typography.bodyLarge)
    Text("No se ha guardado nada.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Elegir otro vídeo") }
    OutlinedButton(onClick = onGuide, modifier = Modifier.fillMaxWidth()) { Text("Ver cómo grabar") }
}
