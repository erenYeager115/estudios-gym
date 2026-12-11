package com.estudiosgym.app.ui.train

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.progress.Rank
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.estimateMinutes
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.SectionTopBar
import com.estudiosgym.app.ui.progress.RankEmblem

/** Todo lo que se puede abrir desde la pantalla de Entreno. */
data class TrainActions(
    val settings: () -> Unit,
    val questionnaire: () -> Unit,
    val workout: () -> Unit,
    val day: (Int) -> Unit,
    val history: () -> Unit,
    val bodyWeight: () -> Unit,
    val progress: () -> Unit,
)

@Composable
fun TrainScreen(viewModel: TrainViewModel, catalog: ExerciseCatalog, actions: TrainActions) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var discarding by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(topBar = { SectionTopBar("Entreno", actions.settings) }) { padding ->
        val routine = state.routine
        if (!state.loaded) return@Scaffold
        val withoutRoutine = routine == null && state.activeSessionId == null
        if (withoutRoutine && !state.hasHistory) {
            Box(Modifier.padding(padding).fillMaxSize(), Alignment.Center) { NoRoutine(actions.questionnaire) }
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Con historial pero sin rutina (datos importados) se ve el progreso y se ofrece crearla.
            if (withoutRoutine) {
                item { Box(Modifier.fillMaxWidth(), Alignment.Center) { NoRoutine(actions.questionnaire) } }
            }
            val active = state.activeSessionId
            if (active != null) {
                item {
                    Highlight("Entreno en curso", state.activeDayName.orEmpty()) {
                        Button(onClick = actions.workout) { Text("Continuar") }
                        TextButton(onClick = { discarding = active }) { Text("Descartar") }
                    }
                }
            } else {
                routine?.days?.getOrNull(state.nextDay)?.takeIf { it.exercises.isNotEmpty() }?.let { day ->
                    item {
                        Highlight("Siguiente: ${day.name}", summary(day, catalog)) {
                            Button(onClick = { viewModel.start(state.nextDay, actions.workout) }) { Text("Empezar") }
                        }
                    }
                }
            }
            if (routine != null || state.hasHistory) {
                item { RankCard(state.rank, actions.progress) }
            }
            if (routine != null) {
                item { SectionHeader("Tu rutina") }
                itemsIndexed(routine.days) { index, day ->
                    Card(Modifier.fillMaxWidth().clickable { actions.day(index) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(day.name, style = MaterialTheme.typography.titleMedium)
                            Text(summary(day, catalog), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = actions.history) { Text("Historial") }
                    OutlinedButton(onClick = actions.bodyWeight) {
                        Text(state.bodyWeightKg?.let { "Mi peso: ${formatKg(it)} kg" } ?: "Mi peso")
                    }
                }
            }
            if (!withoutRoutine) {
                item { TextButton(onClick = actions.questionnaire) { Text("Cambiar mis respuestas") } }
            }
        }
    }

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

@Composable
private fun NoRoutine(onCreate: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Todavía no tienes rutina.")
        Button(onClick = onCreate) { Text("Crear mi rutina") }
    }
}

@Composable
private fun RankCard(rank: Rank?, onProgress: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onProgress)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RankEmblem(rank?.tier, Modifier.size(48.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Tu rango: ${rank?.label ?: "sin clasificar"}", style = MaterialTheme.typography.titleMedium)
                if (rank != null) Text("Estimado", style = MaterialTheme.typography.bodySmall)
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
