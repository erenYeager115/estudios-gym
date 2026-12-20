package com.estudiosgym.app.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SessionSummary
import com.estudiosgym.app.domain.progress.RankUp
import com.estudiosgym.app.domain.training.WorkoutStats
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.BackTopBar

@Composable
fun SummaryScreen(
    summary: SessionSummary?,
    rankUps: List<RankUp>,
    catalog: ExerciseCatalog,
    onDone: () -> Unit,
    stats: WorkoutStats? = null,
) {
    BackHandler(onBack = onDone)
    Scaffold(topBar = { BackTopBar("Resumen", onDone) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (summary == null) {
                Text("No has marcado ninguna serie: no se guarda el entreno.")
            } else {
                // El tonelaje sale de las cifras del entreno (cuenta el peso corporal como Progreso), no de `summary.volumeKg`.
                val minutes = stats?.let { (it.activeMs / 60_000).toInt() } ?: summary.minutes
                Text("Duración: $minutes min", style = MaterialTheme.typography.titleLarge)
                Text("Series: ${summary.sets}", style = MaterialTheme.typography.titleLarge)
                Text("Volumen: ${formatKg(stats?.tonnageKg ?: summary.volumeKg)} kg", style = MaterialTheme.typography.titleLarge)
                if (summary.recordExerciseIds.isNotEmpty()) {
                    Text(
                        "Nuevas marcas: " + summary.recordExerciseIds.joinToString { catalog.name(it) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                rankUps.forEach {
                    Text(
                        "${catalog.name(it.exerciseId)}: subes a ${it.rank.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (rankUps.isNotEmpty()) Text("Los rangos son una estimación.", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
        }
    }
}
