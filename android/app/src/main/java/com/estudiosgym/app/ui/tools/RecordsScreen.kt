package com.estudiosgym.app.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.domain.progress.ExerciseRecords
import com.estudiosgym.app.ui.components.BackTopBar
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-ES"))

private fun dayText(date: LocalDate) = DAY.format(date)

/** Las líneas de un récord, con su fecha («1RM estimado: 93,5 kg · 8 oct 2026»). */
fun recordLines(record: ExerciseRecords): List<String> = listOfNotNull(
    record.oneRm?.let { "1RM estimado: ${kgText(it.value)} · ${dayText(it.date)}" },
    record.maxReps?.let { "Más repeticiones: ${it.value} · ${dayText(it.date)}" },
    record.bestSeconds?.let { "Mejor tiempo: ${it.value} s · ${dayText(it.date)}" },
)

/** Mis récords: una tarjeta por ejercicio; tocarla abre su ficha con la gráfica. */
@Composable
fun RecordsScreen(viewModel: RecordsViewModel, onBack: () -> Unit, onExercise: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { BackTopBar("Mis récords", onBack) }) { padding ->
        if (!state.loaded) return@Scaffold
        if (state.records.isEmpty()) {
            Text(
                "Aún no hay récords. Aparecerán en cuanto termines un entreno con series hechas.",
                Modifier.padding(padding).padding(16.dp),
            )
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "El 1RM es una estimación a partir de tus series. Toca un ejercicio para ver su gráfica.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(state.records, key = { it.exerciseId }) { record ->
                Card(Modifier.fillMaxWidth().clickable { onExercise(record.exerciseId) }) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(record.name, style = MaterialTheme.typography.titleMedium)
                        recordLines(record).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}
