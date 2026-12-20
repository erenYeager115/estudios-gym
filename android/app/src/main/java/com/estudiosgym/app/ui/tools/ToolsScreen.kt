package com.estudiosgym.app.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.domain.training.BAR_OPTIONS_KG
import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.PLATE_CHOICES_KG
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.parseWeight
import com.estudiosgym.app.domain.training.platesPerSide
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.settings.TrainingSettingsViewModel

/** El menú de herramientas del gimnasio. */
@Composable
fun ToolsScreen(onBack: () -> Unit, onPlates: () -> Unit, onPercent: () -> Unit, onRecords: () -> Unit) {
    Scaffold(topBar = { BackTopBar("Herramientas", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolCard("Calculadora de discos", "Qué discos poner a cada lado de la barra para un peso.", onPlates)
            ToolCard("Porcentajes", "Pesos del 50 al 95 % de tu 1RM estimado, listos para cargar.", onPercent)
            ToolCard("Mis récords", "Tu mejor 1RM estimado, más repeticiones y mejor tiempo de cada ejercicio.", onRecords)
        }
    }
}

@Composable
private fun ToolCard(title: String, description: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** La calculadora de discos: barra y discos salen de Ajustes (se cambian aquí mismo y se guardan). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatesScreen(settings: TrainingSettingsViewModel, onBack: () -> Unit) {
    val s by settings.settings.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val target = parseWeight(text)
    val error = weightInputError(text)

    Scaffold(topBar = { BackTopBar("Calculadora de discos", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_INPUT_CHARS) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Peso total que quieres cargar") },
                suffix = { Text("kg") },
                // Solo se marca en rojo lo escrito mal; vacío no es un error, solo falta el peso.
                isError = text.isNotBlank() && error != null,
                supportingText = { Text("La barra va incluida. Hasta ${formatKg(MAX_WEIGHT_KG)} kg.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
            )

            SectionHeader("Barra")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BAR_OPTIONS_KG.forEach { bar ->
                    FilterChip(selected = bar == s.barKg, onClick = { settings.setBarKg(bar) }, label = { Text("${formatKg(bar)} kg") })
                }
            }

            SectionHeader("Discos que tienes")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PLATE_CHOICES_KG.forEach { plate ->
                    val on = plate in s.availablePlates
                    FilterChip(selected = on, onClick = { settings.setPlateAvailable(plate, !on) }, label = { Text(kgText(plate)) })
                }
            }
            Text(
                "Se guardan en el móvil. El más pequeño que marques sirve también para redondear las sugerencias de barra.",
                style = MaterialTheme.typography.bodySmall,
            )

            coarseStepNote(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

            if (target == null) {
                Text(error.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            } else {
                val result = remember(target, s.barKg, s.availablePlates) {
                    platesText(platesPerSide(target, s.barKg, s.availablePlates), target, s.barKg)
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(result.title, style = MaterialTheme.typography.titleMedium)
                        result.perSide.forEach { Text(it, style = MaterialTheme.typography.headlineSmall) }
                        Text(result.note, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Lo escrito no pasa de aquí: sobra con un peso de 500 kg y dos decimales. */
internal const val MAX_INPUT_CHARS = 12
