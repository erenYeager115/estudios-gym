package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.components.BackTopBar

/** Ficha de un músculo. Por ahora solo el título y volver atrás; las tareas siguientes la rellenan. */
@Composable
fun MuscleScreen(muscle: Muscle, onBack: () -> Unit) {
    Scaffold(topBar = { BackTopBar(muscle.label, onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
            Text(muscle.group.label, style = MaterialTheme.typography.titleMedium)
        }
    }
}
