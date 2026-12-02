package com.estudiosgym.app.ui.saved

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.ui.explore.StudyLazyList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(repository: CatalogRepository, onOpenStudy: (String) -> Unit) {
    // `saved` conserva el orden de la base de datos: guardados más recientes primero.
    val savedOrder by repository.saved.collectAsStateWithLifecycle()
    val byId by repository.byId.collectAsStateWithLifecycle()
    val studies = remember(savedOrder, byId) { savedOrder.mapNotNull { byId[it] } }
    val today = remember { repository.today() }
    Scaffold(topBar = { TopAppBar(title = { Text("Guardados") }) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (studies.isEmpty()) {
                Text(
                    "Aún no has guardado ningún estudio. Toca la estrella en un estudio para guardarlo aquí.",
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                StudyLazyList(studies, today, onOpenStudy)
            }
        }
    }
}
