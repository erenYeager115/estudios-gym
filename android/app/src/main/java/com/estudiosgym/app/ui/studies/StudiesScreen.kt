package com.estudiosgym.app.ui.studies

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.ui.components.SectionTopBar
import com.estudiosgym.app.ui.explore.ExploreScreen
import com.estudiosgym.app.ui.explore.ExploreViewModel
import com.estudiosgym.app.ui.news.NewsScreen
import com.estudiosgym.app.ui.news.NewsViewModel
import com.estudiosgym.app.ui.saved.SavedScreen

private val TITLES = listOf("Novedades", "Explorar", "Guardados")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudiesScreen(repository: CatalogRepository, onOpenStudy: (String) -> Unit, onSettings: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // Cada pestaña recuerda su posición al cambiar de una a otra.
    val tabs = rememberSaveableStateHolder()
    LaunchedEffect(selected) { if (selected == 0) repository.newsShown() }
    Scaffold(topBar = { SectionTopBar("Estudios", onSettings) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = selected) {
                TITLES.forEachIndexed { index, title ->
                    Tab(selected = selected == index, onClick = { selected = index }, text = { Text(title, maxLines = 1) })
                }
            }
            Box(Modifier.fillMaxSize()) {
                tabs.SaveableStateProvider(selected) {
                    when (selected) {
                        0 -> NewsScreen(viewModel { NewsViewModel(repository) }, onOpenStudy)
                        1 -> ExploreScreen(viewModel { ExploreViewModel(repository) }, repository.today(), onOpenStudy)
                        else -> SavedScreen(repository, onOpenStudy)
                    }
                }
            }
        }
    }
}
