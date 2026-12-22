package com.estudiosgym.app.ui.train

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.estimateMinutes
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.SectionTopBar
import com.estudiosgym.app.ui.progress.RankEmblem
import com.estudiosgym.app.ui.routine.NameDialog

/** Todo lo que se puede abrir desde la pantalla de Entreno. */
data class TrainActions(
    val settings: () -> Unit,
    val questionnaire: () -> Unit,
    val answers: () -> Unit,
    val workout: () -> Unit,
    val routine: (Long) -> Unit,
    val history: () -> Unit,
    val bodyWeight: () -> Unit,
    val progress: () -> Unit,
    val tools: () -> Unit,
    val library: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrainScreen(viewModel: TrainViewModel, catalog: ExerciseCatalog, actions: TrainActions) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var discarding by rememberSaveable { mutableStateOf<Long?>(null) }
    var starting by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var addMenu by rememberSaveable { mutableStateOf(false) }
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(topBar = { SectionTopBar("Entreno", actions.settings) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        if (!state.loaded) return@Scaffold
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val active = state.activeSessionId
            if (active != null) {
                item {
                    Highlight("Entreno en curso", state.activeDayName.orEmpty()) {
                        Button(onClick = actions.workout) { Text("Continuar") }
                        TextButton(onClick = { discarding = active }) { Text("Descartar") }
                    }
                }
            } else {
                item {
                    Button(onClick = { starting = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.padding(end = 8.dp))
                        Text("Empezar entreno")
                    }
                }
            }
            if (state.hasProfile || state.hasHistory || state.routines.isNotEmpty()) {
                item { RankCard(state.rank, actions.progress) }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { SectionHeader("Mis rutinas") }
                    IconButton(onClick = { addMenu = true }) { Icon(Icons.Filled.Add, contentDescription = "Añadir rutina") }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Crear rutina vacía") },
                            onClick = { addMenu = false; creating = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Proponme una rutina") },
                            onClick = { addMenu = false; actions.questionnaire() },
                        )
                    }
                }
            }
            if (state.routines.isEmpty()) {
                item { NoRoutines(onCreate = { creating = true }, onPropose = actions.questionnaire) }
            } else {
                items(state.routines, key = { it.id }) { day ->
                    Card(Modifier.fillMaxWidth().clickable { actions.routine(day.id) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(day.name, style = MaterialTheme.typography.titleMedium)
                            Text(summary(day, catalog), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth().clickable(onClick = actions.library)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Biblioteca de ejercicios", style = MaterialTheme.typography.titleMedium)
                        Text("Cómo se hace cada uno y tu nota", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = actions.history) { Text("Historial") }
                    OutlinedButton(onClick = actions.bodyWeight) {
                        Text(state.bodyWeightKg?.let { "Mi peso: ${formatKg(it)} kg" } ?: "Mi peso")
                    }
                    OutlinedButton(onClick = actions.tools) { Text("Herramientas") }
                }
            }
            if (state.hasProfile) {
                item { TextButton(onClick = actions.answers) { Text("Cambiar mis respuestas") } }
            }
        }
    }

    if (starting) StartDialog(
        routines = state.startable,
        onRoutine = { id -> starting = false; viewModel.start(id, actions.workout) },
        onFree = { starting = false; viewModel.startFree(actions.workout) },
        onDismiss = { starting = false },
    )

    if (creating) NameDialog(
        title = "Crear rutina vacía",
        initial = "",
        confirm = "Crear",
        onDismiss = { creating = false },
    ) { name -> viewModel.create(name, actions.routine).also { if (it) creating = false } }

    discarding?.let { id ->
        AlertDialog(
            onDismissRequest = { discarding = null },
            title = { Text("Descartar entreno") },
            text = { Text("Se perderán las series de este entreno.") },
            confirmButton = { TextButton(onClick = { discarding = null; viewModel.discard(id) }) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = { discarding = null }) { Text("Cancelar") } },
        )
    }
}

/** Elegir con qué empezar: una de las rutinas o un entreno libre. */
@Composable
private fun StartDialog(
    routines: List<RoutineDay>,
    onRoutine: (Long) -> Unit,
    onFree: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Empezar entreno") },
        text = {
            Column {
                routines.forEach { day ->
                    TextButton(onClick = { onRoutine(day.id) }, Modifier.fillMaxWidth()) {
                        Text(day.name, Modifier.fillMaxWidth())
                    }
                }
                TextButton(onClick = onFree, Modifier.fillMaxWidth()) { Text("Entreno libre", Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun NoRoutines(onCreate: () -> Unit, onPropose: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Todavía no tienes rutinas.")
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) { Text("Crear rutina vacía") }
        OutlinedButton(onClick = onPropose, modifier = Modifier.fillMaxWidth()) { Text("Proponme una rutina") }
    }
}

@Composable
private fun RankCard(card: CardRank, onProgress: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onProgress)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RankEmblem(card.rank?.tier, Modifier.size(48.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                if (card.rank != null) Text("Estimado", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onProgress, contentPadding = PaddingValues(0.dp)) { Text("Ver progreso") }
            }
        }
    }
}

private fun summary(day: RoutineDay, catalog: ExerciseCatalog): String = when (day.exercises.size) {
    0 -> "Sin ejercicios"
    1 -> "1 ejercicio · unos ${estimateMinutes(day, catalog)} min"
    else -> "${day.exercises.size} ejercicios · unos ${estimateMinutes(day, catalog)} min"
}

@Composable
private fun Highlight(title: String, subtitle: String, buttons: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
    }
}
