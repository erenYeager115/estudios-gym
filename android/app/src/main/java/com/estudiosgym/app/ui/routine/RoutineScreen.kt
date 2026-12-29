package com.estudiosgym.app.ui.routine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.HOLD_STEP
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.REST_STEP
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.VolumeDirection
import com.estudiosgym.app.domain.training.addExercise
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.formatClock
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.moveExercise
import com.estudiosgym.app.domain.training.parseWeight
import com.estudiosgym.app.domain.training.plannedSets
import com.estudiosgym.app.domain.training.removeExercise
import com.estudiosgym.app.domain.training.replaceExercise
import com.estudiosgym.app.domain.training.updateExercise
import com.estudiosgym.app.ui.components.AdaptedNote
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.Stepper
import com.estudiosgym.app.ui.settings.LocalTrainingSettings

private const val ADDING = -1

/** La ficha de una rutina: series previstas editables, volumen, renombrar, duplicar y borrar. */
@Composable
fun RoutineScreen(
    viewModel: RoutineViewModel,
    routineId: Long,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onExercise: (String) -> Unit,
    onStarted: () -> Unit,
    onOpenRoutine: (Long) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val defaultRest = LocalTrainingSettings.current.newExerciseRestSeconds

    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            current.text,
            actionLabel = if (current.canUndo) "Deshacer" else null,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoVolume() else viewModel.clearNotice()
    }

    val day = state.routine.find(routineId)
    if (day == null) {
        // Rutina borrada (o enlace viejo): se vuelve atrás una vez cargada la lista.
        if (state.loaded) LaunchedEffect(Unit) { onBack() }
        return
    }

    picking?.let { position ->
        val current = day.exercises.getOrNull(position)?.let { catalog.find(it.exerciseId) }
        ExercisePickerScreen(current, catalog, state.profile, onBack = { picking = null }) { chosen ->
            val goal = state.goal
            viewModel.edit {
                if (position == ADDING) it.addExercise(routineId, chosen, goal, defaultRest)
                else it.replaceExercise(routineId, position, chosen, goal, catalog, defaultRest)
            }
            picking = null
        }
        return
    }

    Scaffold(
        topBar = {
            BackTopBar(day.name, onBack) {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Más volumen") },
                        onClick = { menuOpen = false; viewModel.adjustVolume(routineId, VolumeDirection.UP) },
                    )
                    DropdownMenuItem(
                        text = { Text("Menos volumen") },
                        onClick = { menuOpen = false; viewModel.adjustVolume(routineId, VolumeDirection.DOWN) },
                    )
                    DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menuOpen = false; renaming = true })
                    DropdownMenuItem(
                        text = { Text("Duplicar") },
                        onClick = { menuOpen = false; viewModel.duplicate(routineId, onOpenRoutine) },
                    )
                    DropdownMenuItem(text = { Text("Borrar") }, onClick = { menuOpen = false; deleting = true })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(day.exercises) { position, entry ->
                ExerciseCard(
                    entry = entry,
                    position = position,
                    last = day.exercises.lastIndex,
                    routineId = routineId,
                    catalog = catalog,
                    viewModel = viewModel,
                    editing = editing == position,
                    onToggleEditing = { editing = if (editing == position) null else position },
                    onSwap = { editing = null; picking = position },
                    onExercise = onExercise,
                )
            }
            item {
                OutlinedButton(onClick = { editing = null; picking = ADDING }, modifier = Modifier.fillMaxWidth()) {
                    Text("Añadir ejercicio")
                }
            }
            if (day.exercises.isNotEmpty()) item {
                if (state.training) Text(
                    "Ya tienes un entreno en curso.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else Button(onClick = { viewModel.start(routineId, onStarted) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Empezar esta rutina")
                }
            }
        }
    }

    if (renaming) NameDialog(
        title = "Renombrar rutina",
        initial = day.name,
        confirm = "Guardar",
        onDismiss = { renaming = false },
    ) { name -> viewModel.rename(routineId, name).also { if (it) renaming = false } }

    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Borrar rutina") },
        text = { Text("Se borrará «${day.name}». El historial se conserva.") },
        confirmButton = {
            TextButton(onClick = { deleting = false; viewModel.delete(routineId) }) { Text("Borrar") }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun ExerciseCard(
    entry: RoutineExercise,
    position: Int,
    last: Int,
    routineId: Long,
    catalog: ExerciseCatalog,
    viewModel: RoutineViewModel,
    editing: Boolean,
    onToggleEditing: () -> Unit,
    onSwap: () -> Unit,
    onExercise: (String) -> Unit,
) {
    val timed = catalog.find(entry.exerciseId)?.measure == Measure.SECONDS
    val sets = entry.plannedSets()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Column(Modifier.fillMaxWidth().clickable { onExercise(entry.exerciseId) }) {
                Text(catalog.name(entry.exerciseId), style = MaterialTheme.typography.titleMedium)
                AdaptedNote(catalog.find(entry.exerciseId), entry.adaptedFor, Modifier.padding(vertical = 4.dp))
                Text(
                    "${prescription(entry, catalog)} · descanso ${formatClock(entry.restSeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Serie", Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
                Text(if (timed) "Segundos" else "Repeticiones", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("Peso (kg)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("", Modifier.width(48.dp))
            }
            sets.forEachIndexed { index, set ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", Modifier.width(44.dp), style = MaterialTheme.typography.bodyLarge)
                    SetField(
                        stored = "${set.reps}",
                        description = "${if (timed) "Segundos" else "Repeticiones"} de la serie ${index + 1}",
                        keyboard = KeyboardType.Number,
                        canonical = { it.trim().toIntOrNull()?.toString() },
                        onCommit = { viewModel.setReps(routineId, position, index, it) },
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    SetField(
                        stored = set.weightKg?.let(::formatKg).orEmpty(),
                        description = "Peso de la serie ${index + 1}",
                        keyboard = KeyboardType.Decimal,
                        canonical = { if (it.isBlank()) "" else parseWeight(it)?.let(::formatKg) },
                        onCommit = { viewModel.setWeight(routineId, position, index, it) },
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    IconButton(onClick = { viewModel.removeSet(routineId, position, index) }, enabled = sets.size > 1) {
                        Icon(Icons.Filled.Close, contentDescription = "Quitar la serie ${index + 1}")
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { viewModel.addSet(routineId, position) }) { Text("Añadir serie") }
            }
            Row {
                IconButton(onClick = { viewModel.edit { it.moveExercise(routineId, position, position - 1) } }, enabled = position > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Subir")
                }
                IconButton(onClick = { viewModel.edit { it.moveExercise(routineId, position, position + 1) } }, enabled = position < last) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Bajar")
                }
                IconButton(onClick = onToggleEditing) { Icon(Icons.Filled.Tune, contentDescription = "Rango y descanso") }
                IconButton(onClick = onSwap) { Icon(Icons.Filled.SwapHoriz, contentDescription = "Cambiar ejercicio") }
                IconButton(onClick = { viewModel.edit { it.removeExercise(routineId, position) } }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Quitar ejercicio")
                }
            }
            if (editing) RangeEditor(entry, timed) { updated ->
                viewModel.edit { it.updateExercise(routineId, position, updated, catalog) }
            }
        }
    }
}

/**
 * Un campo numérico que guarda cada cambio válido. Con texto no válido se marca el error y no se guarda
 * nada; si el valor guardado cambia desde fuera (p. ej. se quita otra serie) se muestra el nuevo.
 */
@Composable
private fun SetField(
    stored: String,
    description: String,
    keyboard: KeyboardType,
    canonical: (String) -> String?,
    onCommit: (String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf(stored) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(stored) {
        if (canonical(text) != stored) {
            text = stored
            invalid = false
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            invalid = !onCommit(it)
        },
        modifier = modifier.semantics { contentDescription = description },
        singleLine = true,
        isError = invalid,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text("—") },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun RangeEditor(entry: RoutineExercise, timed: Boolean, onChange: (RoutineExercise) -> Unit) {
    val step = if (timed) HOLD_STEP else 1
    val unit = if (timed) "Segundos" else "Reps"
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

/** Pide el nombre de una rutina. [onConfirm] devuelve false si no vale: el diálogo sigue abierto con un aviso. */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; invalid = false },
                singleLine = true,
                label = { Text("Nombre") },
                isError = invalid,
                supportingText = { if (invalid) Text("Escribe un nombre de hasta $MAX_NAME letras.") },
            )
        },
        confirmButton = { TextButton(onClick = { if (!onConfirm(name)) invalid = true }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
