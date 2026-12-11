package com.estudiosgym.app.ui.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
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
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.mistypedWeight
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.routine.ExercisePickerScreen
import java.time.Instant
import kotlinx.coroutines.delay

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

@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel,
    catalog: ExerciseCatalog,
    onExit: () -> Unit,
    onExercise: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()

    finished?.let {
        SummaryScreen(it.summary, it.rankUps, catalog, onExit)
        return
    }
    LaunchedEffect(state.loaded, state.session == null) {
        if (state.loaded && state.session == null && viewModel.gone()) onExit()
    }
    val session = state.session ?: return
    val exercise = state.exercise ?: return

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var picking by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmingFinish by rememberSaveable { mutableStateOf(false) }
    var checkingWeights by rememberSaveable { mutableStateOf(false) }

    if (picking) {
        ExercisePickerScreen(catalog.find(exercise.exerciseId), catalog, state.profile, onBack = { picking = false }) {
            viewModel.swap(exercise, it.id)
            picking = false
        }
        return
    }

    fun proceed(target: Int) {
        if (target == FINISH) viewModel.finish() else viewModel.goTo(target)
    }

    /** Antes de dejar un ejercicio con series hechas se pregunta una vez por el esfuerzo. */
    fun leave(target: Int) {
        val unanswered = exercise.effort == null && exercise.sets.any { it.done && !it.warmup }
        if (unanswered) asking = target else proceed(target)
    }

    fun finishAfterWeights() {
        val pending = session.exercises.any { e -> !e.skipped && e.sets.any { !it.done } }
        if (pending && session.exercises.any { e -> e.sets.any { it.done } }) confirmingFinish = true else leave(FINISH)
    }

    val odd = oddWeights(session.exercises, catalog)

    /** Un peso mal escrito se propondría la próxima vez: se pregunta antes de guardarlo. */
    fun requestFinish() {
        if (odd.isEmpty()) finishAfterWeights() else checkingWeights = true
    }

    Scaffold(topBar = { BackTopBar(session.header.dayName, onExit) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                key(exercise.id, exercise.exerciseId) {
                    ExerciseBlock(
                        viewModel, catalog, exercise, "${state.index + 1} de ${session.exercises.size}",
                        onExercise, onSwap = { picking = true },
                    )
                }
            }
            RestCard(viewModel)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                OutlinedButton(onClick = { leave(state.index - 1) }, enabled = state.index > 0) { Text("Anterior") }
                TextButton(onClick = { requestFinish() }) { Text("Terminar") }
                Button(onClick = { leave(state.index + 1) }, enabled = state.index < session.exercises.lastIndex) {
                    Text("Siguiente")
                }
            }
        }
    }

    asking?.let { target ->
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
    if (confirmingFinish) AlertDialog(
        onDismissRequest = { confirmingFinish = false },
        title = { Text("Terminar entreno") },
        text = { Text("Quedan series sin marcar. No se guardarán.") },
        confirmButton = { TextButton(onClick = { confirmingFinish = false; leave(FINISH) }) { Text("Terminar") } },
        dismissButton = { TextButton(onClick = { confirmingFinish = false }) { Text("Seguir") } },
    )
}

@Composable
private fun ExerciseBlock(
    viewModel: WorkoutViewModel,
    catalog: ExerciseCatalog,
    exercise: SessionExercise,
    counter: String,
    onExercise: (String) -> Unit,
    onSwap: () -> Unit,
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
    last?.let { Text("La última vez: ${describeSets(it.sets, exercise.measure)}") }
    exercise.suggestion?.let { suggestion ->
        Text("Hoy prueba: ${target(exercise, info)}", style = MaterialTheme.typography.titleMedium)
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { viewModel.addSet(exercise.id) }) { Text("+ serie") }
        OutlinedButton(onClick = onSwap) { Text("Cambiar") }
        OutlinedButton(onClick = { viewModel.setSkipped(exercise.id, !exercise.skipped) }) {
            Text(if (exercise.skipped) "Recuperar" else "Saltar")
        }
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
