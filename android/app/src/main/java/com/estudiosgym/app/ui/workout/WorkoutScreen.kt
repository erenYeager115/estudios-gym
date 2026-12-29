package com.estudiosgym.app.ui.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.estudiosgym.app.ui.settings.LocalTrainingSettings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.describeSets
import com.estudiosgym.app.domain.training.effortLabel
import com.estudiosgym.app.domain.training.formatClock
import com.estudiosgym.app.domain.training.formatElapsed
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.mistypedWeight
import com.estudiosgym.app.ui.components.AdaptedNote
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.routine.ExercisePickerScreen
import java.time.Instant
import kotlinx.coroutines.delay

private enum class Picking { NONE, SWAP, ADD }

/** Qué hacer después de preguntar por el esfuerzo. */
private const val FINISH = -1

private data class OddWeight(val index: Int, val exercise: SessionExercise, val weightKg: Double, val assisted: Boolean)

private fun oddWeights(exercises: List<SessionExercise>, catalog: ExerciseCatalog): List<OddWeight> =
    exercises.mapIndexedNotNull { index, e ->
        val assisted = catalog.find(e.exerciseId)?.load == LoadType.ASSISTED
        val done = e.sets.filter { it.done }.map { SetLog(it.weightKg ?: 0.0, it.reps, it.warmup) }
        mistypedWeight(done, e.previousBestKg, e.increment, assisted)?.let { OddWeight(index, e, it, assisted) }
    }

private fun describe(odd: OddWeight, catalog: ExerciseCatalog): String {
    val unit = if (odd.assisted) " kg de ayuda" else " kg"
    val before = odd.exercise.previousBestKg?.let {
        " (hasta ahora, como ${if (odd.assisted) "poco" else "mucho"} ${formatKg(it)}$unit)"
    }.orEmpty()
    return "${catalog.name(odd.exercise.exerciseId)}: ${formatKg(odd.weightKg)}$unit$before"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel,
    catalog: ExerciseCatalog,
    onExit: () -> Unit,
    onExercise: (String) -> Unit,
    /** El entreno se ha guardado: abre su resumen. [weightsNotSaved]: no se pudieron guardar los pesos en la rutina. */
    onSummary: (sessionId: Long, weightsNotSaved: Boolean) -> Unit,
    /** «Terminar» del botón flotante: al abrir el entreno se pide terminar como con el botón de aquí. */
    finishRequested: Boolean = false,
    onFinishRequestHandled: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()

    finished?.let { result ->
        val saved = result.summary
        if (saved == null) {
            NothingToSummarizeScreen(onExit)
        } else {
            // Una sola vez: al volver atrás desde el resumen esta pantalla ya no está en la pila.
            LaunchedEffect(saved.sessionId) { onSummary(saved.sessionId, result.weightsNotSaved) }
        }
        return
    }
    LaunchedEffect(state.loaded, state.session == null) {
        if (state.loaded && state.session == null && viewModel.gone()) onExit()
    }
    val session = state.session ?: return
    // Un entreno libre empieza sin ejercicios.
    val exercise = state.exercise

    val view = LocalView.current
    // El ajuste se aplica al momento, también a mitad del entreno.
    val keepOn = LocalTrainingSettings.current.keepScreenOn
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    var picking by rememberSaveable { mutableStateOf(Picking.NONE) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var saveWeights by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmingFinish by rememberSaveable { mutableStateOf(false) }
    var checkingWeights by rememberSaveable { mutableStateOf(false) }

    if (picking != Picking.NONE) {
        val swapping = picking == Picking.SWAP && exercise != null
        ExercisePickerScreen(
            if (swapping) catalog.find(exercise.exerciseId) else null,
            catalog, state.profile, onBack = { picking = Picking.NONE },
        ) {
            if (swapping) viewModel.swap(exercise, it.id) else viewModel.addExercise(it.id)
            picking = Picking.NONE
        }
        return
    }

    val pending = session.exercises.any { e -> !e.skipped && e.sets.any { !it.done } } &&
        session.exercises.any { e -> e.sets.any { it.done } }
    val canSave = canSaveWeights(session, state.routine)

    fun proceed(target: Int) {
        if (target == FINISH) viewModel.finish(saveWeights && canSave) else viewModel.goTo(target)
    }

    /** Antes de dejar un ejercicio con series hechas se pregunta una vez por el esfuerzo. */
    fun leave(target: Int) {
        val unanswered = exercise != null && exercise.effort == null && exercise.sets.any { it.done && !it.warmup }
        if (unanswered) asking = target else proceed(target)
    }

    // Sin ninguna serie marcada, terminar borra el entreno: se pregunta antes, también en uno libre con pesos tecleados.
    val nothingDone = session.exercises.none { e -> e.sets.any { it.done } }
    val hasNotes = !session.header.note.isNullOrBlank() || session.exercises.any { !it.note.isNullOrBlank() }

    fun finishAfterWeights() {
        if (pending || canSave || nothingDone) confirmingFinish = true else leave(FINISH)
    }

    val odd = oddWeights(session.exercises, catalog)

    /** Un peso mal escrito se propondría la próxima vez: se pregunta antes de guardarlo. */
    fun requestFinish() {
        if (odd.isEmpty()) finishAfterWeights() else checkingWeights = true
    }

    // Una sola vez por petición, con el entreno ya cargado; el estado de los diálogos es el de siempre.
    LaunchedEffect(finishRequested) {
        if (finishRequested) {
            onFinishRequestHandled()
            requestFinish()
        }
    }

    Scaffold(topBar = { BackTopBar(session.header.dayName, onExit) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            ClockHeader(viewModel)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NoteSection("del entreno", session.header.note, viewModel::setSessionNote)
                if (exercise == null) {
                    EmptyWorkout(onAdd = { picking = Picking.ADD })
                } else key(exercise.id, exercise.exerciseId) {
                    ExerciseBlock(
                        viewModel, catalog, exercise, "${state.index + 1} de ${session.exercises.size}",
                        onExercise, onSwap = { picking = Picking.SWAP }, onRemove = { removing = true },
                    )
                    OutlinedButton(onClick = { picking = Picking.ADD }, modifier = Modifier.fillMaxWidth()) {
                        Text("Añadir ejercicio")
                    }
                }
            }
            RestCard(viewModel)
            // Con la letra grande los tres botones no caben en una línea: el último baja a la siguiente.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { leave(state.index - 1) }, enabled = state.index > 0) { Text("Anterior") }
                TextButton(onClick = { requestFinish() }) { Text("Terminar") }
                Button(onClick = { leave(state.index + 1) }, enabled = state.index < session.exercises.lastIndex) {
                    Text("Siguiente")
                }
            }
        }
    }

    if (removing && exercise != null) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Quitar ejercicio") },
        text = { Text("Se quitará ${catalog.name(exercise.exerciseId)} de este entreno, con sus series.") },
        confirmButton = { TextButton(onClick = { removing = false; viewModel.removeExercise(exercise) }) { Text("Quitar") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancelar") } },
    )
    if (asking != null && exercise != null) asking?.let { target ->
        EffortDialog(
            exercise.measure,
            onAnswer = { effort ->
                viewModel.setEffort(exercise.id, effort)
                asking = null
                proceed(target)
            },
            onSkip = { asking = null; proceed(target) },
            onDismiss = { asking = null },
        )
    }
    if (checkingWeights && odd.isNotEmpty()) AlertDialog(
        onDismissRequest = { checkingWeights = false },
        title = { Text("¿Están bien estos pesos?") },
        text = { Text(odd.joinToString("\n") { describe(it, catalog) }) },
        confirmButton = {
            TextButton(onClick = { checkingWeights = false; finishAfterWeights() }) { Text("Están bien") }
        },
        dismissButton = {
            TextButton(onClick = { checkingWeights = false; viewModel.goTo(odd.first().index) }) { Text("Corregir") }
        },
    )
    val error by viewModel.error.collectAsStateWithLifecycle()
    error?.let { text ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("Algo ha fallado") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = viewModel::clearError) { Text("Vale") } },
        )
    }
    if (confirmingFinish) AlertDialog(
        onDismissRequest = { confirmingFinish = false },
        title = { Text("Terminar entreno") },
        text = {
            FinishOptions(
                pending = pending,
                nothingDone = nothingDone,
                hasNotes = hasNotes,
                canSave = canSave,
                saveWeights = saveWeights,
                onSaveWeights = { saveWeights = it },
                shortenings = if (canSave) routineShortenings(session, state.routine!!) else emptyList(),
                catalog = catalog,
            )
        },
        confirmButton = { TextButton(onClick = { confirmingFinish = false; leave(FINISH) }) { Text("Terminar") } },
        dismissButton = { TextButton(onClick = { confirmingFinish = false }) { Text("Seguir") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseBlock(
    viewModel: WorkoutViewModel,
    catalog: ExerciseCatalog,
    exercise: SessionExercise,
    counter: String,
    onExercise: (String) -> Unit,
    onSwap: () -> Unit,
    onRemove: () -> Unit,
) {
    val info = catalog.find(exercise.exerciseId)
    val timed = exercise.measure == Measure.SECONDS
    val last by produceState<Performance?>(null, exercise.exerciseId) { value = viewModel.lastPerformance(exercise.exerciseId) }
    val weightStep by produceState(2.5, exercise.exerciseId) { value = viewModel.increment(exercise.exerciseId) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            catalog.name(exercise.exerciseId),
            Modifier.weight(1f).clickable { onExercise(exercise.exerciseId) },
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(counter, style = MaterialTheme.typography.labelLarge)
    }
    AdaptedNote(info, exercise.adaptedFor)
    // Sin descanso automático, un botón pequeño lo arranca a mano con el descanso de este ejercicio.
    if (!LocalTrainingSettings.current.autoStartRest && exercise.restSeconds > 0) {
        TextButton(onClick = { viewModel.startRestFor(exercise) }) {
            Text("Empezar descanso (${formatClock(exercise.restSeconds)})")
        }
    }
    last?.let { Text("La última vez: ${describeSets(it.sets, exercise.measure)}") }
    exercise.suggestion?.let { suggestion ->
        if (suggestionDiffers(exercise)) {
            // Las series vienen de los pesos previstos de la rutina: la sugerencia se enseña aparte.
            Text("La app sugiere ${target(exercise, info)}", style = MaterialTheme.typography.titleMedium)
        } else {
            Text("Hoy prueba: ${target(exercise, info)}", style = MaterialTheme.typography.titleMedium)
        }
        Text(suggestion.reason, style = MaterialTheme.typography.bodySmall)
    }
    if (exercise.skipped) Text("Saltado hoy.", color = MaterialTheme.colorScheme.error)

    Row(Modifier.fillMaxWidth()) {
        // «Serie» no cabe en esta columna con la letra grande.
        Text("Nº", Modifier.width(36.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
        Text(
            weightHeader(info?.load), Modifier.weight(1f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            if (timed) "seg" else "reps", Modifier.weight(1f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
        )
        Text("hecha", Modifier.width(48.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }
    var number = 0
    exercise.sets.forEach { set ->
        val label = if (set.warmup) "C" else "${++number}"
        key(set.id) {
            SetRow(
                number = label,
                set = set,
                measure = exercise.measure,
                weightStep = weightStep,
                hold = if (timed) holdDisplay(viewModel, set.id) else null,
                onSave = { w, r, warmup, done -> viewModel.save(exercise, set, w, r, warmup, done) },
                onRemove = { viewModel.removeSet(set.id) },
                onStartHold = { viewModel.startHold(set.id, it) },
                onStopHold = viewModel::stopHold,
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { viewModel.addSet(exercise.id) }) { Text("+ serie") }
        OutlinedButton(onClick = onSwap) { Text("Cambiar") }
        OutlinedButton(onClick = { viewModel.setSkipped(exercise.id, !exercise.skipped) }) {
            Text(if (exercise.skipped) "Recuperar" else "Saltar")
        }
        OutlinedButton(onClick = onRemove) { Text("Quitar") }
    }
    NoteSection("del ejercicio", exercise.note, { viewModel.setExerciseNote(exercise.id, it) })
}

/** Un entreno libre empieza vacío: se añaden ejercicios del catálogo sobre la marcha. */
@Composable
private fun EmptyWorkout(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Todavía no has añadido ejercicios.", style = MaterialTheme.typography.titleMedium)
        Text(
            "Añade el primero y apunta tus series; puedes seguir añadiendo más durante el entreno.",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        Button(onClick = onAdd) { Text("Añadir ejercicio") }
    }
}

/** Qué se guarda al terminar: avisos de series sin marcar y «Guardar estos pesos en la rutina». */
@Composable
private fun FinishOptions(
    pending: Boolean,
    nothingDone: Boolean,
    hasNotes: Boolean,
    canSave: Boolean,
    saveWeights: Boolean,
    onSaveWeights: (Boolean) -> Unit,
    shortenings: List<Shortening>,
    catalog: ExerciseCatalog,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pending) Text("Quedan series sin marcar. No se guardarán.")
        if (nothingDone) Text("No has marcado ninguna serie: si terminas, este entreno se descarta y no se guarda nada" + if (hasNotes) ", ni tus notas." else ".")
        if (canSave) {
            Row(
                Modifier.fillMaxWidth().toggleable(saveWeights, role = Role.Checkbox, onValueChange = onSaveWeights),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = saveWeights, onCheckedChange = null)
                Text("Guardar estos pesos en la rutina", Modifier.padding(start = 8.dp))
            }
            Text(
                "Así la próxima vez saldrán los pesos y repeticiones de hoy.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (saveWeights) shortenings.forEach {
                Text(
                    "La rutina quedará con ${seriesText(it.done)} en ${catalog.name(it.exerciseId)} (ahora tiene ${it.planned}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun seriesText(count: Int) = if (count == 1) "1 serie" else "$count series"

/** Tiempo del entreno con Pausar/Reanudar. Solo avanza mientras la pantalla se ve y no hay pausa. */
@Composable
private fun ClockHeader(viewModel: WorkoutViewModel) {
    val clock by viewModel.clock.collectAsStateWithLifecycle()
    val current = clock ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = current.pausedAt == null
    LaunchedEffect(running, current.sessionId) {
        nowMs = System.currentTimeMillis()
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(formatElapsed(viewModel.elapsedMs(current, nowMs)), style = MaterialTheme.typography.headlineMedium)
            if (!running) Text("En pausa", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick = viewModel::togglePause) { Text(if (running) "Pausar" else "Reanudar") }
    }
}

private fun weightHeader(load: LoadType?): String = when (load) {
    LoadType.DUMBBELL_PAIR -> "kg por mano"
    LoadType.BODYWEIGHT -> "lastre kg"
    LoadType.ASSISTED -> "ayuda kg"
    else -> "kg"
}

private fun target(exercise: SessionExercise, info: Exercise?): String {
    val suggestion = exercise.suggestion ?: return ""
    val unit = if (exercise.measure == Measure.SECONDS) " s" else " reps"
    val reps = if (suggestion.reps.all { it == exercise.repMin }) "${exercise.repMin}–${exercise.repMax}"
    else suggestion.reps.joinToString()
    val weight = suggestion.weightKg
    return when {
        weight == null -> "elige un peso × $reps$unit"
        info?.load == LoadType.ASSISTED -> "${formatKg(weight)} kg de ayuda × $reps$unit"
        weight == 0.0 -> "$reps$unit"
        else -> "${formatKg(weight)} kg × $reps$unit"
    }
}

/** El reloj de la pantalla; solo avanza mientras `active`. */
@Composable
private fun now(active: Boolean): Instant {
    val time by produceState(Instant.now(), active) {
        value = Instant.now()
        while (active) {
            delay(200)
            value = Instant.now()
        }
    }
    return time
}

@Composable
private fun holdDisplay(viewModel: WorkoutViewModel, setId: Long): HoldDisplay {
    val hold by viewModel.hold.collectAsStateWithLifecycle()
    val running = hold?.takeIf { it.setId == setId }
    val time = now(running != null)
    if (running == null) return HoldDisplay("", false)
    val prep = running.timer.prepSeconds(time)
    val label = if (prep > 0) "Prepárate $prep"
    else "${running.timer.heldSeconds(time)} / ${running.target} s"
    return HoldDisplay(label, true)
}

@Composable
private fun RestCard(viewModel: WorkoutViewModel) {
    val rest by viewModel.rest.collectAsStateWithLifecycle()
    val timer = rest ?: return
    val time = now(true)
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Descanso  ${formatClock(timer.remainingSeconds(time).toInt())}",
                Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = viewModel::skipRest) { Text("Omitir") }
        }
    }
}

@Composable
private fun EffortDialog(measure: Measure, onAnswer: (Effort) -> Unit, onSkip: () -> Unit, onDismiss: () -> Unit) {
    val question = if (measure == Measure.SECONDS) "¿Cuántos segundos más podrías haber aguantado?"
    else "¿Cuántas repeticiones más podrías haber hecho?"
    val options = remember(measure) { Effort.entries }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(question, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                options.forEach { effort ->
                    OutlinedButton(onClick = { onAnswer(effort) }, modifier = Modifier.fillMaxWidth()) {
                        Text(effortLabel(effort, measure))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSkip) { Text("Saltar pregunta") } },
    )
}
