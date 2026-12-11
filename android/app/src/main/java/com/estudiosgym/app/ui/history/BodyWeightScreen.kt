package com.estudiosgym.app.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.training.MAX_BODY_KG
import com.estudiosgym.app.domain.training.MIN_WEIGHT_KG
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.NumberWheel
import kotlinx.coroutines.launch

private val WEIGHTS = ((MIN_WEIGHT_KG * 2).toInt()..(MAX_BODY_KG * 2).toInt()).map { it / 2.0 }
private const val DEFAULT_KG = 70.0

@Composable
fun BodyWeightScreen(repository: TrainingRepository, onBack: () -> Unit) {
    val loaded by repository.bodyWeights.collectAsStateWithLifecycle(initialValue = null as List<BodyWeight>?)
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf<Double?>(null) }
    Scaffold(topBar = { BackTopBar("Mi peso", onBack) }) { padding ->
        // La rueda se coloca en el último peso, así que espera a que se lea.
        val weights = loaded ?: return@Scaffold
        val start = (Math.round((weights.firstOrNull()?.kg ?: DEFAULT_KG) * 2) / 2.0).coerceIn(MIN_WEIGHT_KG, MAX_BODY_KG)
        val value = chosen ?: start
        LazyColumn(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { NumberWheel(WEIGHTS, value, { "${formatKg(it)} kg" }) { chosen = it } }
            item {
                Button(
                    onClick = { scope.launch { repository.addBodyWeight(value) } },
                    modifier = Modifier.padding(12.dp),
                ) { Text("Apuntar") }
            }
            items(weights, key = { it.id }) { entry ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(dayText(entry.at))
                    Text("${formatKg(entry.kg)} kg")
                    IconButton(onClick = { scope.launch { repository.deleteBodyWeight(entry.id) } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Borrar ${formatKg(entry.kg)} kg")
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
