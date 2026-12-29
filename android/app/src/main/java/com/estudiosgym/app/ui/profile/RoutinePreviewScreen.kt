package com.estudiosgym.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.RoutineWarning
import com.estudiosgym.app.domain.training.estimateMinutes
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.targetNotice
import com.estudiosgym.app.ui.components.AdaptedNote
import com.estudiosgym.app.ui.components.NoticeCard
import com.estudiosgym.app.ui.routine.prescription

private const val EMPTY_ROUTINE = "Con tu material y tus molestias no hay ejercicios suficientes. Cambia las respuestas."

fun warningText(warning: RoutineWarning): String = when (warning) {
    is RoutineWarning.Shortfall ->
        "${warning.group.label}: ${formatKg(warning.planned)} series por semana" +
            if (warning.reducedByPain) ", menos a propósito por tu molestia"
            else " de ${warning.target} recomendadas con tu tiempo"
    is RoutineWarning.NoExercise -> "${warning.group.label}: ningún ejercicio encaja con tu material y molestias"
}

@Composable
fun RoutinePreview(
    preview: Preview,
    catalog: ExerciseCatalog,
    modifier: Modifier = Modifier,
    onSave: () -> Unit,
    /** Solo al corregir las respuestas: guardarlas sin añadir rutinas. */
    onSaveAnswersOnly: (() -> Unit)? = null,
) {
    val profile = preview.profile
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val notices = painNotices(profile, preview.routine)
        if (notices.isNotEmpty()) item { NoticeCard(notices.joinToString("\n\n")) }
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
                            AdaptedNote(
                                catalog.find(entry.exerciseId), entry.adaptedFor,
                                Modifier.padding(top = 2.dp, bottom = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                targetNotice(profile.goal, profile.weightKg, profile.targetWeightKg)?.let { Text(it) }
                preview.warnings.forEach { Text(warningText(it), style = MaterialTheme.typography.bodySmall) }
                Text("Series, repeticiones y descansos son orientativos.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onSaveAnswersOnly != null) {
                    OutlinedButton(onClick = onSaveAnswersOnly, modifier = Modifier.fillMaxWidth()) {
                        Text("Guardar solo mis respuestas")
                    }
                }
                if (!preview.routine.isEmpty) {
                    Text("Las rutinas se añadirán a las tuyas; no se borra ninguna.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                        Text(if (onSaveAnswersOnly != null) "Guardar y añadir rutinas nuevas" else "Añadir a mis rutinas")
                    }
                }
            }
        }
    }
}
