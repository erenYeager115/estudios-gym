package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.ui.components.BackTopBar

private val SECTIONS = listOf("Rango", "Cuerpo", "Gráficas", "Resumen")

@Composable
private fun BodyWeightInvite(onBodyWeight: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            "No tienes ningún peso corporal apuntado, así que los ejercicios con tu propio peso " +
                "(dominadas, fondos…) no suman en el volumen.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onBodyWeight) { Text("Apuntar mi peso") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onQuestionnaire: () -> Unit,
    onExercise: (String) -> Unit,
    onStudies: (String) -> Unit,
    onBodyWeight: () -> Unit,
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
            // Las gráficas y el resumen suman volumen: sin peso corporal las dominadas o los fondos no cuentan.
            if (section >= 2 && needsBodyWeight(state.log, catalog)) BodyWeightInvite(onBodyWeight)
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
