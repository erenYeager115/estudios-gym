package com.estudiosgym.app.ui.news

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.domain.EvidenceAlert
import com.estudiosgym.app.domain.verdictLabel
import com.estudiosgym.app.ui.components.NoticeCard
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.StudyRow

const val NEEDS_APP_UPDATE = "Hay una versión nueva del formato de datos: actualiza la app."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen(viewModel: NewsViewModel, onOpenStudy: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { TopAppBar(title = { Text("Novedades") }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                !state.loaded || (state.empty && state.syncing) -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> NewsList(state, onOpenStudy, viewModel::retry)
            }
        }
    }
}

@Composable
private fun NewsList(state: NewsUiState, onOpenStudy: (String) -> Unit, onRetry: () -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.needsAppUpdate) item { NoticeCard(NEEDS_APP_UPDATE) }
        if (state.failedWithoutData) item {
            NoticeCard("No se ha podido descargar el catálogo. Comprueba la conexión.") {
                TextButton(onClick = onRetry) { Text("Reintentar") }
            }
        }
        if (state.stale) item { NoticeCard("El catálogo lleva más de 7 días sin actualizarse.") }

        if (state.news.alerts.isNotEmpty()) {
            item { SectionHeader("Cambios en la evidencia") }
            items(state.news.alerts, key = { "alert-" + it.older.id + it.newer.id }) { alert ->
                AlertCard(alert) { onOpenStudy(alert.older.id) }
            }
        }
        if (state.news.studies.isNotEmpty()) {
            item {
                SectionHeader(
                    if (state.news.isFallback) "Últimas publicaciones"
                    else "${state.news.studies.size} nuevos desde tu última visita",
                )
            }
            items(state.news.studies, key = { it.id }) { study ->
                StudyRow(study, state.today, onClick = { onOpenStudy(study.id) })
            }
        }
    }
}

@Composable
private fun AlertCard(alert: EvidenceAlert, onClick: () -> Unit) {
    val verb = verdictLabel(alert.evidence.verdict).lowercase()
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "Un estudio nuevo $verb uno" + if (alert.affectsSaved) " que guardaste" else "",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(alert.older.displayTitle, style = MaterialTheme.typography.bodySmall)
            Text(
                "Interpretación automática",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
