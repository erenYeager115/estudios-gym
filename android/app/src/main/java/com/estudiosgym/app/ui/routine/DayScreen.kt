package com.estudiosgym.app.ui.routine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.HOLD_STEP
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.REST_STEP
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.addExercise
import com.estudiosgym.app.domain.training.formatClock
import com.estudiosgym.app.domain.training.moveExercise
import com.estudiosgym.app.domain.training.removeExercise
import com.estudiosgym.app.domain.training.replaceExercise
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.updateExercise
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.Stepper

private const val ADDING = -1

@Composable
fun DayScreen(
    viewModel: RoutineViewModel,
    routineId: Long,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onExercise: (String) -> Unit,
    onStarted: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val day = state.routine?.find(routineId) ?: return

    picking?.let { position ->
        val current = day.exercises.getOrNull(position)?.let { catalog.find(it.exerciseId) }
        ExercisePickerScreen(current, catalog, state.profile, onBack = { picking = null }) { chosen ->
            val goal = state.goal
            viewModel.edit {
                if (position == ADDING) it.addExercise(routineId, chosen, goal)
                else it.replaceExercise(routineId, position, chosen, goal, catalog)
            }
            picking = null
        }
        return
    }

    Scaffold(topBar = { BackTopBar(day.name, onBack) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(day.exercises) { position, entry ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Column(Modifier.fillMaxWidth().clickable { onExercise(entry.exerciseId) }) {
                            Text(catalog.name(entry.exerciseId), style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${prescription(entry, catalog)} · descanso ${formatClock(entry.restSeconds)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { editing = null; viewModel.edit { it.moveExercise(routineId, position, position - 1) } },
                                enabled = position > 0,
                            ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Subir") }
                            IconButton(
                                onClick = { editing = null; viewModel.edit { it.moveExercise(routineId, position, position + 1) } },
                                enabled = position < day.exercises.lastIndex,
                            ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Bajar") }
                            IconButton(onClick = { editing = if (editing == position) null else position }) {
                                Icon(Icons.Filled.Tune, contentDescription = "Series y repeticiones")
                            }
                            IconButton(onClick = { editing = null; picking = position }) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = "Cambiar ejercicio")
                            }
                            IconButton(onClick = { editing = null; viewModel.edit { it.removeExercise(routineId, position) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Quitar")
                            }
                        }
                        if (editing == position) {
                            val timed = catalog.find(entry.exerciseId)?.measure == Measure.SECONDS
                            EntryEditor(entry, timed) { updated ->
                                viewModel.edit { it.updateExercise(routineId, position, updated, catalog) }
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { editing = null; picking = ADDING }, modifier = Modifier.fillMaxWidth()) {
                    Text("Añadir ejercicio")
                }
            }
            if (day.exercises.isNotEmpty() && !state.training) item {
                Button(onClick = { viewModel.start(routineId, onStarted) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Empezar este día")
                }
            }
        }
    }
}

@Composable
private fun EntryEditor(entry: RoutineExercise, timed: Boolean, onChange: (RoutineExercise) -> Unit) {
    val step = if (timed) HOLD_STEP else 1
    val unit = if (timed) "Segundos" else "Reps"
    Stepper("Series", "${entry.sets}", { onChange(entry.copy(sets = entry.sets - 1)) }) {
        onChange(entry.copy(sets = entry.sets + 1))
    }
    Stepper("$unit mínimo", "${entry.repMin}", { onChange(entry.copy(repMin = entry.repMin - step)) }) {
        onChange(entry.copy(repMin = entry.repMin + step))
    }
    Stepper("$unit máximo", "${entry.repMax}", { onChange(entry.copy(repMax = entry.repMax - step)) }) {
        onChange(entry.copy(repMax = entry.repMax + step))
    }
    Stepper("Descanso", formatClock(entry.restSeconds), { onChange(entry.copy(restSeconds = entry.restSeconds - REST_STEP)) }) {
        onChange(entry.copy(restSeconds = entry.restSeconds + REST_STEP))
    }
}
