package com.estudiosgym.app.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.parseWeight
import com.estudiosgym.app.domain.training.percentTable
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.settings.TrainingSettingsViewModel

/** El texto de siempre de las estimaciones: nunca se invita a probar el máximo. */
const val ESTIMATE_NOTICE = "Estimación: no hace falta probar tu máximo."

/** Porcentajes de un 1RM: el estimado de un ejercicio con historial o uno escrito a mano. */
@Composable
fun PercentScreen(settings: TrainingSettingsViewModel, records: RecordsViewModel, onBack: () -> Unit) {
    val s by settings.settings.collectAsStateWithLifecycle()
    val state by records.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val oneRm = parseWeight(text)?.takeIf { it > 0 }

    Scaffold(topBar = { BackTopBar("Porcentajes", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(ESTIMATE_NOTICE, style = MaterialTheme.typography.titleSmall)
            Text(
                "Elige un ejercicio de barra con 1RM estimado de tu historial o escribe uno (la tabla cuenta el peso de la barra).",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (state.withOneRm.isNotEmpty()) {
                OutlinedButton(onClick = { menu = true }, Modifier.fillMaxWidth()) {
                    Text(state.withOneRm.firstOrNull { it.exerciseId == picked }?.name ?: "Elegir ejercicio")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    state.withOneRm.forEach { record ->
                        val estimate = record.oneRm?.value ?: return@forEach
                        DropdownMenuItem(
                            text = { Text("${record.name} · ${kgText(estimate)}") },
                            onClick = {
                                menu = false
                                picked = record.exerciseId
                                text = formatKg(estimate)
                            },
                        )
                    }
                }
            } else if (state.loaded) {
                Text(
                    "Todavía no hay ejercicios de barra con 1RM estimado (hace falta alguna serie de 1 a 12 repeticiones con peso). Escribe uno.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(
                value = text,
                // Si se escribe a mano, ya no es el del ejercicio elegido.
                onValueChange = { text = it.take(MAX_INPUT_CHARS); picked = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("1RM estimado") },
                suffix = { Text("kg") },
                isError = text.isNotBlank() && oneRm == null,
                supportingText = { Text("Hasta ${formatKg(MAX_WEIGHT_KG)} kg, con coma para los decimales.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
            )

            if (oneRm == null) {
                Text(
                    if (text.isBlank()) "Escribe un 1RM o elige un ejercicio para ver la tabla."
                    else "Escribe un peso válido: un número mayor que 0 y de hasta ${formatKg(MAX_WEIGHT_KG)} kg.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                // Lo que se puede cargar: la barra más pares de discos del más pequeño que se tiene.
                val table = percentTable(oneRm, s.barbellStepKg, s.barKg)
                table.forEach { (percent, kg) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(percentLabel(percent), style = MaterialTheme.typography.bodyLarge)
                        Text(kgText(kg), style = MaterialTheme.typography.titleMedium)
                    }
                    HorizontalDivider()
                }
                Text(
                    "Pesos redondeados a lo que puedes cargar con una barra de ${kgText(s.barKg)} y discos de " +
                        "${kgText(s.smallestAvailableKg)} como mínimo. Cambia la barra en la calculadora de discos.",
                    style = MaterialTheme.typography.bodySmall,
                )
                coarseStepNote(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
