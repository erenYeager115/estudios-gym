package com.estudiosgym.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.domain.training.PLATE_OPTIONS_KG
import com.estudiosgym.app.domain.training.STALE_HOURS_OPTIONS
import com.estudiosgym.app.domain.training.formatClock
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.Stepper
import com.estudiosgym.app.ui.tools.coarseStepNote

/** Ajustes › Entreno: descanso, avisos, pantalla, sugerencias, disco mínimo, entreno olvidado y primer día de la semana. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrainingSettingsSection(viewModel: TrainingSettingsViewModel) {
    val s by viewModel.settings.collectAsStateWithLifecycle()

    SectionHeader("Entreno")
    SwitchRow("Descanso según mi objetivo (recomendado)", s.restFollowsGoal, viewModel::setRestFollowsGoal)
    if (s.restFollowsGoal) {
        Text(
            "Los ejercicios nuevos descansan lo que corresponde a tu objetivo. Desmárcalo para elegir tú el tiempo.",
            style = MaterialTheme.typography.bodySmall,
        )
    } else {
        Stepper(
            "Descanso de los ejercicios nuevos", formatClock(s.defaultRestSeconds),
            { viewModel.stepRest(-1) }, { viewModel.stepRest(1) },
        )
        Text("Entre 1:00 y 5:00. Solo cuenta para los ejercicios que añadas a partir de ahora.", style = MaterialTheme.typography.bodySmall)
    }
    SwitchRow("Empezar el descanso al marcar una serie", s.autoStartRest, viewModel::setAutoStartRest)
    SwitchRow("Vibrar al acabar el descanso", s.restVibrate, viewModel::setRestVibrate)
    SwitchRow("Sonar al acabar el descanso", s.restSound, viewModel::setRestSound)
    if (s.restSound) {
        Text(
            "Usa el tono de notificación de tu móvil; sigue su volumen y no suena en silencio.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    SwitchRow("Mantener la pantalla encendida durante el entreno", s.keepScreenOn, viewModel::setKeepScreenOn)
    SwitchRow("Mostrar sugerencias de peso y repeticiones", s.showSuggestions, viewModel::setShowSuggestions)
    if (!s.showSuggestions) {
        Text(
            "Las series nuevas saldrán con el peso previsto en la rutina o vacías.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    // Una sola fuente: el más pequeño de los discos marcados en la calculadora.
    ChoiceRow("Disco más pequeño que tienes", PLATE_OPTIONS_KG, s.smallestAvailableKg, { "${formatKg(it)} kg" }, viewModel::setSmallestPlateKg)
    if (s.smallestAvailableKg !in PLATE_OPTIONS_KG) {
        Text("Según tus discos: ${formatKg(s.smallestAvailableKg)} kg (se cambian en la calculadora).", style = MaterialTheme.typography.bodySmall)
    }
    coarseStepNote(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    Text(
        "Las sugerencias de barra se redondean a lo que puedes cargar con ese disco a cada lado.",
        style = MaterialTheme.typography.bodySmall,
    )
    ChoiceRow("Avisar de un entreno olvidado tras", STALE_HOURS_OPTIONS, s.staleHours, { "$it h" }, viewModel::setStaleHours)
    ChoiceRow("La semana empieza el", listOf(true, false), s.weekStartsMonday, { if (it) "Lunes" else "Domingo" }, viewModel::setWeekStartsMonday)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceRow(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(text(option)) })
            }
        }
    }
}
