package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.technique.AnalysisSummary
import com.estudiosgym.app.data.technique.TechniqueRepository
import com.estudiosgym.app.domain.technique.NO_SCORE
import com.estudiosgym.app.domain.technique.TechniqueTexts
import com.estudiosgym.app.ui.megabytes
import com.estudiosgym.app.ui.components.SectionTopBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val ES = Locale.forLanguageTag("es-ES")
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", ES)
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", ES)

/** «18 dic» (con el año si no es el actual). */
fun analysisDate(epochMs: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val formatter = if (date.year == today.year) DAY_MONTH else DAY_MONTH_YEAR
    return formatter.format(date).replace(".", "")
}

/** Nota para la lista y el repaso: «7/10», «7/10 · poco fiable» o «sin nota» ([NO_SCORE] = no se vio lo bastante). */
fun scoreLabel(score: Int, reliable: Boolean): String = when {
    score == NO_SCORE -> "sin nota"
    reliable -> "$score/10"
    else -> "$score/10 · poco fiable"
}

/** «18 dic · 5 reps · 7/10», con «· poco fiable» / «sin nota» y «· sin vídeo» cuando corresponda. */
fun summaryLine(a: AnalysisSummary, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val reps = if (a.repCount == 1) "1 rep" else "${a.repCount} reps"
    val base = "${analysisDate(a.createdAt, today, zone)} · $reps · ${scoreLabel(a.score, a.reliable)}"
    return base + (if (a.hasMedia) "" else " · sin vídeo")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TechniqueScreen(
    repository: TechniqueRepository,
    texts: TechniqueTexts,
    /** Ámbito que sobrevive a salir de la pestaña: un borrado empezado no se corta. */
    scope: CoroutineScope,
    onNew: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val analyses by repository.analyses().collectAsState(initial = null)
    val total by repository.totalBytes().collectAsState(initial = 0L)
    var toDelete by remember { mutableStateOf<AnalysisSummary?>(null) }
    val list = analyses

    Scaffold(topBar = { SectionTopBar("Técnica") }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Button(
                onClick = onNew,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text("Analizar un vídeo")
            }
            when {
                list == null -> Box(Modifier.fillMaxSize())
                list.isEmpty() -> EmptyExplanation()
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.id }) { analysis ->
                        AnalysisRow(
                            name = texts.exercises[analysis.exerciseId]?.name ?: analysis.exerciseId,
                            line = summaryLine(analysis),
                            onOpen = { onOpen(analysis.id) },
                            onDelete = { toDelete = analysis },
                        )
                        HorizontalDivider()
                    }
                    item {
                        Text(
                            "Ocupan ${megabytes(total)} en el móvil",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }

    toDelete?.let { analysis ->
        val name = texts.exercises[analysis.exerciseId]?.name ?: analysis.exerciseId
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar este análisis?") },
            text = {
                Text(
                    "Se borrará el análisis de «$name» del ${analysisDate(analysis.createdAt)}" +
                        (if (analysis.hasMedia) " y su copia del vídeo (${megabytes(analysis.videoBytes)})" else "") +
                        ". El vídeo original de tu galería no se toca.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch { repository.delete(analysis.id) }
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnalysisRow(name: String, line: String, onOpen: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClickLabel = "Borrar análisis", onLongClick = onDelete)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones de $name") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Borrar") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EmptyExplanation() {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Cómo funciona", style = MaterialTheme.typography.titleMedium)
        Text("1. Elige el ejercicio y graba una serie de lado, con todo el cuerpo a la vista.")
        Text("2. La app busca los puntos del cuerpo en cada fotograma y cuenta las repeticiones, todo en tu móvil.")
        Text("3. Repasas el vídeo con las marcas de lo que conviene mejorar y una nota orientativa.")
        Spacer(Modifier.height(4.dp))
        Text(
            "Estimación educativa a partir del vídeo; no es consejo médico.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
