package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.ui.components.BackTopBar

private val SECTIONS = listOf("Rango", "Cuerpo", "Gráficas", "Resumen")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onQuestionnaire: () -> Unit,
    onExercise: (String) -> Unit,
    onStudies: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableIntStateOf(0) }
    // Guarda lo elegido en cada pestaña (y por dónde iba) mientras se mira otra.
    val sections = rememberSaveableStateHolder()

    Scaffold(topBar = { BackTopBar("Progreso", onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = section) {
                SECTIONS.forEachIndexed { index, title ->
                    Tab(selected = section == index, onClick = { section = index }, text = { Text(title, maxLines = 1) })
                }
            }
            if (!state.loaded) return@Column
            sections.SaveableStateProvider(section) {
                when (section) {
                    0 -> RankTab(state, catalog, viewModel::compareAs, onQuestionnaire, onExercise)
                    1 -> BodyTab(state, catalog, onStudies)
                    2 -> ChartsTab(state, catalog, onExercise)
                    else -> {
                        val sessions by viewModel.periodSessions.collectAsStateWithLifecycle()
                        PeriodStatsTab(sessions, state.today)
                    }
                }
            }
        }
    }
}
