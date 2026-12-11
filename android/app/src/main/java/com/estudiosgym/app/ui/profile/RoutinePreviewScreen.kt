package com.estudiosgym.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.RoutineWarning
import com.estudiosgym.app.domain.training.estimateMinutes
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.targetNotice
import com.estudiosgym.app.ui.components.NoticeCard
import com.estudiosgym.app.ui.routine.prescription

private const val EMPTY_ROUTINE = "Con tu material y tus molestias no hay ejercicios suficientes. Cambia las respuestas."

fun warningText(warning: RoutineWarning): String = when (warning) {
    is RoutineWarning.Shortfall ->
        "${warning.group.label}: ${formatKg(warning.planned)} series por semana de ${warning.target} recomendadas con tu tiempo"
    is RoutineWarning.NoExercise -> "${warning.group.label}: ningún ejercicio encaja con tu material y molestias"
}

@Composable
fun RoutinePreview(
    preview: Preview,
    catalog: ExerciseCatalog,
    replacesRoutine: Boolean,
    modifier: Modifier = Modifier,
    onSave: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val profile = preview.profile
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (preview.routine.isEmpty) {
            item { NoticeCard(EMPTY_ROUTINE) }
        } else {
            items(preview.routine.days) { day ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(day.name, style = MaterialTheme.typography.titleMedium)
                        if (day.exercises.isEmpty()) Text("Sin ejercicios para este día")
                        else Text("Unos ${estimateMinutes(day, catalog)} min", style = MaterialTheme.typography.labelMedium)
                        day.exercises.forEach { entry ->
                            Text(
                                "${catalog.name(entry.exerciseId)} · ${prescription(entry, catalog)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                targetNotice(profile.goal, profile.weightKg, profile.targetWeightKg)?.let { Text(it) }
                if (profile.pains.isNotEmpty()) Text(
                    "Se han quitado los ejercicios que más cargan esas zonas, pero otros también las usan: " +
                        "si algo duele, para. Con molestias conviene consultar a un profesional.",
                )
                preview.warnings.forEach { Text(warningText(it), style = MaterialTheme.typography.bodySmall) }
                Text("Series, repeticiones y descansos son orientativos.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!preview.routine.isEmpty) item {
            Button(
                onClick = { if (replacesRoutine) confirming = true else onSave() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Guardar rutina") }
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Guardar rutina") },
        text = { Text("Se sustituirá tu rutina actual. El historial se conserva.") },
        confirmButton = { TextButton(onClick = { confirming = false; onSave() }) { Text("Sustituir") } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancelar") } },
    )
}
