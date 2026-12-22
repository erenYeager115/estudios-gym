package com.estudiosgym.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.estudiosgym.app.data.technique.TechniqueRepository
import com.estudiosgym.app.data.training.Backup
import com.estudiosgym.app.data.training.BackupResult
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.data.training.decodeBackup
import com.estudiosgym.app.ui.megabytes
import com.estudiosgym.app.ui.components.SectionHeader
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_BYTES = 20 * 1024 * 1024
private const val NOT_A_BACKUP = "Este fichero no es una copia de esta app. No se ha cambiado nada."
private const val TOO_NEW = "La copia es de una versión más nueva: actualiza la app."

/** Lo que se avisa al importar; con un entreno en marcha, que también se descarta (con su cronómetro y su notificación). */
fun importWarning(workoutInProgress: Boolean): String =
    "Se sustituirán tus datos de entreno y, si la copia los trae, tus ajustes de entreno (descanso, barra, discos…) y las estrellas de los ejercicios; " +
        "los análisis de técnica se conservan." +
        if (workoutInProgress) " El entreno en curso se descartará: se perderán sus series y se parará el cronómetro." else ""

/** Exportar, importar y borrar los datos del usuario. */
@Composable
fun MyData(training: TrainingRepository, technique: TechniqueRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Backup?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    var clearingTechnique by rememberSaveable { mutableStateOf(false) }
    val workoutOpen by training.activeHeader.collectAsState(initial = null)
    val analysisCount by technique.count().collectAsState(initial = 0)
    val analysisBytes by technique.totalBytes().collectAsState(initial = 0L)

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            message = runCatching { write(context, uri, training.export()) }
                .fold({ "Datos exportados." }, { "No se ha podido exportar." })
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            message = null
            val result = runCatching { read(context, uri)?.let(::decodeBackup) }.getOrNull() ?: BackupResult.NotABackup
            when (result) {
                is BackupResult.Ok -> pending = result.backup
                BackupResult.NotABackup -> message = NOT_A_BACKUP
                BackupResult.TooNew -> message = TOO_NEW
            }
        }
    }

    SectionHeader("Mis datos")
    Text(
        "Tus datos de entreno se quedan en el móvil. Haz una copia para llevarlos a otro.",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedButton(onClick = { create.launch("gym-${LocalDate.now()}.json") }) { Text("Exportar mis datos") }
    // Muchos gestores de ficheros no marcan el tipo de un .json: se admite cualquiera y se comprueba al leerlo.
    OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }) { Text("Importar") }
    OutlinedButton(onClick = { clearing = true }) { Text("Borrar datos de entreno") }
    OutlinedButton(onClick = { clearingTechnique = true }) { Text("Borrar análisis de técnica") }
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

    pending?.let { backup ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Importar copia") },
            text = { Text(importWarning(workoutOpen != null)) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        message = runCatching { training.import(backup) }
                            .fold({ "Datos importados." }, { "No se ha podido importar. No se ha cambiado nada." })
                    }
                }) { Text("Sustituir") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar") } },
        )
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text("Borrar datos de entreno") },
        text = { Text("Se borrarán tu rutina, tus respuestas, el historial, el peso apuntado y las estrellas de los ejercicios. No se puede deshacer.") },
        confirmButton = {
            TextButton(onClick = {
                clearing = false
                scope.launch {
                    training.clearTraining()
                    message = "Datos de entreno borrados."
                }
            }) { Text("Borrar") }
        },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancelar") } },
    )
    if (clearingTechnique) AlertDialog(
        onDismissRequest = { clearingTechnique = false },
        title = { Text("Borrar análisis de técnica") },
        text = {
            Text(
                if (analysisCount == 0) "No hay análisis de técnica guardados."
                else "Se borrarán $analysisCount análisis y sus vídeos " +
                    "(${megabytes(analysisBytes)}). No se puede deshacer.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                clearingTechnique = false
                scope.launch {
                    message = runCatching { technique.deleteAll() }
                        .fold({ "Análisis de técnica borrados." }, { "No se han podido borrar los análisis." })
                }
            }) { Text("Borrar") }
        },
        dismissButton = { TextButton(onClick = { clearingTechnique = false }) { Text("Cancelar") } },
    )
}

private suspend fun write(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    val output = requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "sin acceso" }
    output.use { it.write(text.toByteArray()) }
}

/** null si el fichero es demasiado grande para ser una copia. */
private suspend fun read(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (bytes.size() + count > MAX_BYTES) return@withContext null
            bytes.write(buffer, 0, count)
        }
        bytes.toString("UTF-8")
    }
}
