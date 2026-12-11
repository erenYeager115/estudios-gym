package com.estudiosgym.app.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.HistoryEntry
import com.estudiosgym.app.ui.components.BackTopBar
import java.time.Duration

fun durationText(entry: HistoryEntry): String {
    val end = entry.header.endedAt ?: return ""
    return "${Duration.between(entry.header.startedAt, end).toMinutes()} min"
}

@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    Scaffold(topBar = { BackTopBar("Historial", onBack) }) { padding ->
        val list = entries ?: return@Scaffold
        if (list.isEmpty()) {
            Text("Todavía no has guardado ningún entreno.", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(list, key = { it.header.id }) { entry ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(entry.header.id) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(dayText(entry.header.startedAt), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${entry.header.dayName} · ${durationText(entry)} · " +
                            if (entry.sets == 1) "1 serie" else "${entry.sets} series",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
