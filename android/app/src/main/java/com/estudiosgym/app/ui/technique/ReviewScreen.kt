package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.technique.SavedAnalysis
import com.estudiosgym.app.data.technique.TechniqueRepository
import com.estudiosgym.app.domain.technique.TechniqueTexts
import com.estudiosgym.app.ui.components.BackTopBar

/** Resultado de leer un análisis: cargando, no existe o listo. */
private sealed interface Loaded {
    data object Loading : Loaded
    data object Missing : Loaded
    data class Found(val analysis: SavedAnalysis) : Loaded
}

/** Repaso del análisis. De momento solo el resumen; el vídeo con marcas llega en la tarea siguiente. */
@Composable
fun ReviewScreen(repository: TechniqueRepository, texts: TechniqueTexts, id: Long, onBack: () -> Unit) {
    val loaded by produceState<Loaded>(Loaded.Loading, id) {
        value = repository.get(id)?.let { Loaded.Found(it) } ?: Loaded.Missing
    }
    val found = (loaded as? Loaded.Found)?.analysis
    val name = found?.let { texts.exercises[it.summary.exerciseId]?.name ?: it.summary.exerciseId } ?: "Repaso"
    Scaffold(topBar = { BackTopBar(name, onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                loaded is Loaded.Missing -> Text("Este análisis ya no existe.")
                found != null -> {
                    val s = found.summary
                    Text(name, style = MaterialTheme.typography.titleLarge)
                    Text(analysisDate(s.createdAt), style = MaterialTheme.typography.bodyMedium)
                    Text(if (s.repCount == 1) "1 rep" else "${s.repCount} reps", style = MaterialTheme.typography.bodyMedium)
                    Text("Nota: ${s.score}/10", style = MaterialTheme.typography.headlineMedium)
                    if (!s.reliable) {
                        Text("Poco fiable: el ángulo o la visibilidad no eran buenos.", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (!s.hasMedia) Text("Sin vídeo en este móvil.", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Estimación educativa a partir del vídeo; no es consejo médico.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
