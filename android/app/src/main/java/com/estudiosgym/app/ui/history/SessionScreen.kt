package com.estudiosgym.app.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.workout.NoteSection
import com.estudiosgym.app.ui.workout.SetRow

@Composable
fun SessionScreen(
    viewModel: SessionViewModel,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onExercise: (String) -> Unit,
    onSummary: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf(false) }
    // Borrado (aquí o quitando la última serie): no queda nada que enseñar.
    LaunchedEffect(state.loaded, state.session == null) { if (state.loaded && state.session == null) onBack() }
    val session = state.session ?: return

    Scaffold(topBar = { BackTopBar(session.header.dayName, onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(dayText(session.header.startedAt), style = MaterialTheme.typography.titleMedium)
            NoteSection("del entreno", session.header.note, { viewModel.setSessionNote(session.header.id, it) })
            // Un entreno aún abierto no tiene resumen todavía.
            if (session.header.endedAt != null) {
                Button(onClick = onSummary, modifier = Modifier.fillMaxWidth()) { Text("Ver resumen") }
            }
            Text("Toca el número de una serie para borrarla.", style = MaterialTheme.typography.bodySmall)
            session.exercises.forEach { exercise ->
                key(exercise.id) {
                    val step by produceState(2.5, exercise.exerciseId) { value = viewModel.increment(exercise.exerciseId) }
                    SectionHeader(catalog.name(exercise.exerciseId), Modifier.clickable { onExercise(exercise.exerciseId) })
                    Text(
                        if (exercise.measure == Measure.SECONDS) "kg · segundos" else "kg · repeticiones",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    NoteSection("del ejercicio", exercise.note, { viewModel.setExerciseNote(exercise.id, it) })
                    var number = 0
                    exercise.sets.forEach { set ->
                        val label = if (set.warmup) "C" else "${++number}"
                        key(set.id) {
                            SetRow(
                                number = label,
                                set = set,
                                measure = exercise.measure,
                                weightStep = step,
                                hold = null,
                                onSave = { w, r, warmup, _ -> viewModel.save(set.id, w, r, warmup) },
                                onRemove = { viewModel.removeSet(set.id) },
                                onStartHold = {},
                                onStopHold = { 0 },
                                showDone = false,
                            )
                        }
                    }
                }
            }
            OutlinedButton(onClick = { deleting = true }) { Text("Borrar entreno") }
        }
    }

    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Borrar entreno") },
        text = { Text("Se borrará para siempre.") },
        confirmButton = { TextButton(onClick = { deleting = false; viewModel.delete(session.header.id) }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancelar") } },
    )
}
