package com.estudiosgym.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.SyncResult
import com.estudiosgym.app.data.SyncUiState
import com.estudiosgym.app.data.technique.TechniqueRepository
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.ScoreBand
import com.estudiosgym.app.ui.anatomy.BODYPARTS3D_CREDIT
import com.estudiosgym.app.ui.anatomy.CLIP_PREVIEW_TITLE
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.news.NEEDS_APP_UPDATE
import com.estudiosgym.app.ui.theme.color
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private const val BODY_LICENSE = "licenses/react-native-body-highlighter.txt"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: CatalogRepository,
    training: TrainingRepository,
    technique: TechniqueRepository,
    trainingSettings: TrainingSettingsViewModel,
    onBack: () -> Unit,
    onOverlay: () -> Unit = {},
    onClips: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generatedAt by repository.generatedAt.collectAsStateWithLifecycle()
    val studies by repository.studies.collectAsStateWithLifecycle()
    val sync by repository.syncState.collectAsStateWithLifecycle()
    var pdfCount by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(topBar = { BackTopBar("Ajustes", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("Catálogo")
            Text(
                "Catálogo actualizado: " +
                    (generatedAt?.atZone(ZoneId.systemDefault())?.format(DATE) ?: "todavía no"),
            )
            Text("${studies.size} estudios")
            Button(
                onClick = { repository.syncInBackground() },
                enabled = sync != SyncUiState.Running,
            ) { Text(if (sync == SyncUiState.Running) "Actualizando…" else "Actualizar ahora") }
            (sync as? SyncUiState.Done)?.let {
                Text(syncMessage(it.result), style = MaterialTheme.typography.bodySmall)
            }

            SectionHeader("PDF descargados")
            OutlinedButton(onClick = {
                scope.launch {
                    val count = repository.downloads().size
                    if (count == 0) message = "No hay PDF descargados por la app." else pdfCount = count
                }
            }) { Text("Borrar PDF descargados") }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

            TrainingSettingsSection(trainingSettings)

            MyData(training, technique)

            SectionHeader("Cronómetro del entreno")
            Text("El tiempo del entreno puede verse en una burbuja encima de otras apps y en una notificación.")
            OutlinedButton(onClick = onOverlay) { Text("Cronómetro sobre otras apps") }

            SectionHeader("Ejercicios en 3D")
            Text("Unos pocos ejercicios hechos por el cuerpo en 3D, para probar cómo se ven.")
            OutlinedButton(onClick = onClips) { Text(CLIP_PREVIEW_TITLE) }

            SectionHeader("Cómo se calcula la nota")
            ScoreExplanation()

            SectionHeader("Fuentes y licencias")
            Sources()
        }
    }

    pdfCount?.let { count ->
        AlertDialog(
            onDismissRequest = { pdfCount = null },
            title = { Text("Borrar PDF") },
            text = {
                Text(if (count == 1) "¿Borrar el PDF descargado por la app?" else "¿Borrar los $count PDF descargados por la app?")
            },
            confirmButton = {
                TextButton(onClick = {
                    pdfCount = null
                    scope.launch {
                        val deleted = deleteDownloads(context, repository)
                        message = if (deleted == 1) "Se ha borrado 1 PDF." else "Se han borrado $deleted PDF."
                    }
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { pdfCount = null }) { Text("Cancelar") } },
        )
    }
}

private fun syncMessage(result: SyncResult): String = when (result) {
    SyncResult.UpToDate -> "Ya estaba al día."
    is SyncResult.Updated -> "Catálogo actualizado."
    SyncResult.NeedsAppUpdate -> NEEDS_APP_UPDATE
    is SyncResult.Failed -> "No se ha podido actualizar: ${result.message}."
}

/** Borra solo los ficheros que guardó la app; devuelve cuántos se borraron. */
private suspend fun deleteDownloads(context: Context, repository: CatalogRepository): Int {
    val uris = repository.downloads()
    val deleted = withContext(Dispatchers.IO) {
        uris.count { uri ->
            try {
                val parsed = Uri.parse(uri)
                if (parsed.scheme == "file") java.io.File(parsed.path.orEmpty()).delete()
                else context.contentResolver.delete(parsed, null, null) > 0
            } catch (e: Exception) {
                false
            }
        }
    }
    repository.clearDownloads()
    return deleted
}

@Composable
private fun Sources() {
    val assets = LocalContext.current.assets
    val bodyLicense by produceState("") {
        value = withContext(Dispatchers.IO) {
            val text = assets.open(BODY_LICENSE).bufferedReader().use { it.readText() }
            // Sin los saltos de línea del fichero, que en el móvil parten las frases.
            text.lines().joinToString("\n") { it.trim() }.trim()
                .split("\n\n").joinToString("\n\n") { it.replace('\n', ' ') }
        }
    }
    Text(
        "Rangos de fuerza: calculados con datos de competición del proyecto OpenPowerlifting " +
            "(openpowerlifting.org), de dominio público, ajustados a gente que entrena.",
    )
    Text(
        "Figura del cuerpo: dibujos de react-native-body-highlighter " +
            "(github.com/HichamELBSI/react-native-body-highlighter), con licencia MIT:",
    )
    Text(bodyLicense, style = MaterialTheme.typography.bodySmall)
    Text("Cuerpo humano en 3D (pantalla Anatomía): modelo BodyParts3D, con licencia CC BY 4.0 (creativecommons.org/licenses/by/4.0).")
    Text(BODYPARTS3D_CREDIT, style = MaterialTheme.typography.bodySmall)
    Text(
        "Análisis de técnica por vídeo: detección de postura con MediaPipe Tasks Vision de Google, " +
            "con licencia Apache 2.0 (github.com/google-ai-edge/mediapipe). Funciona en el móvil, sin conexión.",
    )
    Text(
        "Modelo de postura «Pose Landmarker (heavy)», basado en BlazePose GHUM 3D, de Google, con licencia " +
            "Apache 2.0 según su ficha de modelo (ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker).",
    )
    Text(
        "Reproductor de vídeo: AndroidX Media3, con licencia Apache 2.0 (developer.android.com/media/media3).",
    )
}

@Composable
private fun ScoreExplanation() {
    val rows = listOf(
        "Tipo" to "Metaanálisis 50, revisión sistemática 45, ensayo aleatorizado 38, otro ensayo 28, " +
            "observacional 18, revisión narrativa o tipo desconocido 10, caso u opinión 5",
        "Participantes (hasta 20)" to "menos de 10: 2; 10–19: 6; 20–39: 11; 40–99: 16; 100 o más: 20; sin dato: 0",
        "Duración (hasta 10), ensayos y observacionales" to
            "menos de 4 semanas: 2; 4–7: 5; 8–11: 8; 12 o más: 10; sesión única o sin dato: 0",
        "Estudios incluidos (hasta 10), revisiones y metaanálisis" to
            "menos de 5: 3; 5–9: 6; 10 o más: 10; sin dato: 0",
        "Citas por año (hasta 20)" to
            "0: 0; más de 0 y menos de 2: 5; 2 a menos de 5: 10; 5 a menos de 10: 15; 10 o más: 20",
    )
    Text("Nota de 0 a 100. Es orientativa: no mide la calidad completa del estudio.")
    rows.forEach { (factor, points) ->
        Column {
            Text(factor, fontWeight = FontWeight.SemiBold)
            Text(points, style = MaterialTheme.typography.bodySmall)
        }
    }
    Text("Publicado hace menos de 12 meses: las citas valen 10 fijos («demasiado reciente»).",
        style = MaterialTheme.typography.bodySmall)
    Text("Retractado: nota 0 y aviso destacado.", style = MaterialTheme.typography.bodySmall)
    Text("Un asterisco (*) indica nota provisional: faltan datos que se completan al resumir el estudio.",
        style = MaterialTheme.typography.bodySmall)
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Legend(ScoreBand.GREEN.color(), "70 o más")
    Legend(ScoreBand.AMBER.color(), "45 a 69")
    Legend(ScoreBand.RED.color(), "menos de 45")
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.size(16.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
