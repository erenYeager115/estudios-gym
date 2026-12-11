package com.estudiosgym.app.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionSummary
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.BackTopBar

@Composable
fun SummaryScreen(summary: SessionSummary?, catalog: ExerciseCatalog, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    Scaffold(topBar = { BackTopBar("Resumen", onDone) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (summary == null) {
                Text("No has marcado ninguna serie: no se guarda el entreno.")
            } else {
                Text("Duración: ${summary.minutes} min", style = MaterialTheme.typography.titleLarge)
                Text("Series: ${summary.sets}", style = MaterialTheme.typography.titleLarge)
                Text("Volumen: ${formatKg(summary.volumeKg)} kg", style = MaterialTheme.typography.titleLarge)
                if (summary.recordExerciseIds.isNotEmpty()) {
                    Text(
                        "Nuevas marcas: " + summary.recordExerciseIds.joinToString { catalog.name(it) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
        }
    }
}
