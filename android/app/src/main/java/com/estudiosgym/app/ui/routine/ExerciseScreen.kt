package com.estudiosgym.app.ui.routine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.parseWeight
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.history.ExerciseHistory
import com.estudiosgym.app.ui.profile.withArticle
import com.estudiosgym.app.ui.progress.ExerciseChart
import kotlinx.coroutines.launch

@Composable
fun ExerciseScreen(
    id: String,
    catalog: ExerciseCatalog,
    repository: TrainingRepository,
    onBack: () -> Unit,
    onStudies: (String) -> Unit,
    onMuscle: (Muscle) -> Unit,
    onHowTo: () -> Unit,
) {
    val exercise = catalog.find(id)
    // El historial solo se lee mientras la ficha está a la vista.
    val log by repository.trainingLog.collectAsStateWithLifecycle(initialValue = null as TrainingLog?)
    Scaffold(topBar = { BackTopBar(catalog.name(id), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (exercise == null) {
                Text("Este ejercicio ya no está en el catálogo. Tu historial se conserva.")
                return@Column
            }
            SectionHeader("Cómo hacerlo")
            exercise.cues.forEach { Text("• $it", style = MaterialTheme.typography.bodyLarge) }
            // A la vista aunque no haya perfil: alguna indicación normal (subir hasta los hombros) no vale con molestia.
            exercise.gentle.entries.sortedBy { it.key }.forEach { (zone, tip) ->
                Text("Si te molesta un poco ${zone.withArticle}: $tip", style = MaterialTheme.typography.bodyLarge)
            }
            OutlinedButton(onClick = onHowTo) { Text("Ver cómo se hace") }
            SectionHeader("Músculos")
            Text("Principales: " + exercise.primary.joinToString { it.label })
            if (exercise.secondary.isNotEmpty()) Text("Secundarios: " + exercise.secondary.joinToString { it.label })
            // La ficha de cada músculo principal (el 3D, qué hace y con qué trabaja).
            exercise.primary.forEach { muscle ->
                OutlinedButton(onClick = { onMuscle(muscle) }) { Text("Ver en anatomía: ${muscle.label}") }
            }
            if (exercise.load != LoadType.BODYWEIGHT || exercise.loadable) {
                SectionHeader("Incremento de peso")
                IncrementField(id, repository)
            }
            exercise.primary.firstOrNull()?.let { main ->
                OutlinedButton(onClick = { onStudies(main.group.studyCategory) }) { Text("Ver estudios") }
            }
            log?.let { ExerciseChart(exercise, it.exercises) }
            ExerciseHistory(exercise, repository)
        }
    }
}

@Composable
private fun IncrementField(id: String, repository: TrainingRepository) {
    var text by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id) { if (text == null) text = formatKg(repository.increment(id)) }
    val value = text?.let(::parseWeight)?.takeIf { it > 0 && it <= 100 }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text.orEmpty(),
            onValueChange = { text = it; saved = false },
            modifier = Modifier.width(140.dp),
            suffix = { Text("kg") },
            isError = text != null && value == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
        TextButton(
            onClick = { value?.let { scope.launch { repository.setIncrement(id, it); saved = true } } },
            enabled = value != null && !saved,
        ) { Text(if (saved) "Guardado" else "Guardar") }
    }
    Text(
        "Cuánto subir cada vez. Cada gimnasio tiene sus discos y máquinas.",
        style = MaterialTheme.typography.bodySmall,
    )
}
