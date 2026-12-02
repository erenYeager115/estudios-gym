package com.estudiosgym.app.ui.explore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.domain.AgeFilter
import com.estudiosgym.app.domain.MUSCLES
import com.estudiosgym.app.domain.NUTRITION
import com.estudiosgym.app.domain.Sort
import com.estudiosgym.app.domain.categoryLabel
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.StudyRow
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(viewModel: ExploreViewModel, today: LocalDate, onOpenStudy: (String) -> Unit) {
    val showingList by viewModel.showingList.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    BackHandler(enabled = showingList) { viewModel.backToGrid() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (showingList) query.category?.let(::categoryLabel) ?: "Todos" else "Explorar") },
                navigationIcon = {
                    if (showingList) IconButton(onClick = viewModel::backToGrid) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (showingList) StudyList(viewModel, today, onOpenStudy) else CategoryGrid(viewModel::open)
        }
    }
}

@Composable
private fun CategoryGrid(onOpen: (String?) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(2) }) { CategoryTile("Todos los estudios") { onOpen(null) } }
        item(span = { GridItemSpan(2) }) { SectionHeader("Músculos") }
        items(MUSCLES) { code -> CategoryTile(categoryLabel(code)) { onOpen(code) } }
        item(span = { GridItemSpan(2) }) { SectionHeader("Nutrición") }
        items(NUTRITION) { code -> CategoryTile(categoryLabel(code)) { onOpen(code) } }
    }
}

@Composable
private fun CategoryTile(label: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().height(64.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text(label, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun StudyList(viewModel: ExploreViewModel, today: LocalDate, onOpenStudy: (String) -> Unit) {
    val text by viewModel.text.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = text,
            onValueChange = viewModel::setText,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Buscar por título, autor o revista") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
        )
        ChipRow {
            AgeFilter.entries.forEach { age ->
                FilterChip(selected = query.age == age, onClick = { viewModel.setAge(age) }, label = { Text(age.label) })
            }
        }
        ChipRow {
            listOf(0 to "Todas", 45 to "45+", 70 to "70+").forEach { (value, label) ->
                FilterChip(selected = query.minScore == value, onClick = { viewModel.setMinScore(value) },
                    label = { Text("Nota: $label") })
            }
            FilterChip(selected = query.sort == Sort.DATE, onClick = { viewModel.setSort(Sort.DATE) },
                label = { Text("Recientes") })
            FilterChip(selected = query.sort == Sort.SCORE, onClick = { viewModel.setSort(Sort.SCORE) },
                label = { Text("Mejor nota") })
        }
        Text(
            if (results.size == 1) "1 estudio" else "${results.size} estudios",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StudyLazyList(results, today, onOpenStudy)
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun StudyLazyList(studies: List<Study>, today: LocalDate, onOpenStudy: (String) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(studies, key = { it.id }) { study ->
            StudyRow(study, today, onClick = { onOpenStudy(study.id) })
        }
    }
}
