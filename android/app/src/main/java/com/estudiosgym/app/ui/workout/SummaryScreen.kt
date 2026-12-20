package com.estudiosgym.app.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.WorkoutStats
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.history.dayText
import com.estudiosgym.app.ui.progress.BodyMap
import com.estudiosgym.app.ui.progress.noDataColor
import com.estudiosgym.app.ui.progress.rememberFigure

/** Al terminar sin haber marcado ninguna serie no se guarda nada y no hay resumen que enseñar. */
@Composable
fun NothingToSummarizeScreen(onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    Scaffold(topBar = { BackTopBar("Resumen", onDone) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("No has marcado ninguna serie: no se guarda el entreno.")
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
        }
    }
}

@Composable
fun SummaryScreen(
    state: SummaryState,
    catalog: ExerciseCatalog,
    onDone: () -> Unit,
    /** Se pidió guardar los pesos en la rutina y no se pudo. */
    weightsNotSaved: Boolean = false,
) {
    BackHandler(onBack = onDone)
    Scaffold(topBar = { BackTopBar("Resumen", onDone) }) { padding ->
        when (state) {
            SummaryState.Loading -> Box(Modifier.padding(padding).fillMaxSize())
            SummaryState.NotFound -> Column(Modifier.padding(padding).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No se ha podido abrir el resumen de este entreno.")
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
            }
            is SummaryState.Ready -> SummaryBody(state.content, catalog, onDone, weightsNotSaved, Modifier.padding(padding))
        }
    }
}

@Composable
private fun SummaryBody(
    content: SummaryContent,
    catalog: ExerciseCatalog,
    onDone: () -> Unit,
    weightsNotSaved: Boolean,
    modifier: Modifier,
) {
    val stats = content.stats
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(content.title, style = MaterialTheme.typography.headlineSmall)
        Text(dayText(content.startedAt), style = MaterialTheme.typography.bodyMedium)
        if (weightsNotSaved) {
            Text(
                "El entreno se ha guardado, pero no se han podido guardar los pesos en la rutina.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Metrics(stats)

        if (content.sessionNote != null || content.exerciseNotes.isNotEmpty()) {
            SectionHeader("Notas")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    content.sessionNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    content.exerciseNotes.forEach {
                        Text(catalog.name(it.exerciseId), style = MaterialTheme.typography.labelLarge)
                        Text(it.note, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        val bars = groupBars(stats.tonnageByGroup)
        if (bars.isNotEmpty()) {
            SectionHeader("Tonelaje por grupo")
            bars.forEach { GroupBarRow(it) }
        }

        if (stats.records.isNotEmpty()) {
            SectionHeader("Mejores marcas del día")
            stats.records.forEach {
                Text(catalog.name(it), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        content.rankUps.forEach {
            Text(
                "${catalog.name(it.exerciseId)}: subes a ${it.rank.label}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        content.comparison?.let { comparison ->
            SectionHeader("Frente a la última vez")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    comparisonLines(comparison).forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text("Hoy menos la última vez que hiciste esta rutina.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (stats.workedGroups.isNotEmpty()) {
            SectionHeader("Grupos trabajados")
            WorkedBody(content, bars)
        }

        if (content.rankUps.isNotEmpty()) Text("Los rangos son una estimación.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Listo") }
    }
}

@Composable
private fun Metrics(stats: WorkoutStats) {
    val items = buildList {
        add("Tiempo activo" to durationText(stats.activeMs))
        add("Tiempo total" to durationText(stats.totalMs))
        add("Tonelaje" to tonnageText(stats.tonnageKg))
        add("Densidad" to densityText(stats.kgPerMinute))
        add("Series" to "${stats.workSets}")
        add("Repeticiones" to "${stats.reps}")
        if (stats.holdSeconds > 0) add("Segundos" to "${stats.holdSeconds} s")
        add("Ejercicios" to "${stats.exercises}")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f)) }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
internal fun GroupBarRow(bar: GroupBar) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(bar.group.label, style = MaterialTheme.typography.bodyMedium)
            Text(tonnageText(bar.kg), style = MaterialTheme.typography.bodyMedium)
        }
        // La barra es decoración: el dato ya está en el texto de encima.
        Box(
            Modifier.fillMaxWidth().padding(top = 2.dp).height(10.dp).clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(bar.fraction.coerceIn(0.02f, 1f)).clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** La figura con los grupos trabajados; los que más tonelaje movieron, más intensos. */
@Composable
private fun WorkedBody(content: SummaryContent, bars: List<GroupBar>) {
    val figure = rememberFigure(content.figureSex)
    val primary = MaterialTheme.colorScheme.primary
    val untouched = noDataColor()
    val fractions = bars.associate { it.group to it.fraction }
    fun colorOf(group: MuscleGroup): Color = when {
        group in fractions -> primary.copy(alpha = 0.45f + 0.55f * fractions.getValue(group))
        group in content.stats.workedGroups -> primary.copy(alpha = 0.45f)
        else -> untouched
    }
    val colors = MuscleGroup.entries.associateWith(::colorOf)
    Row(Modifier.fillMaxWidth()) {
        listOf("Frente" to figure?.front, "Espalda" to figure?.back).forEach { (side, parts) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BodyMap(
                    parts = parts.orEmpty(),
                    colorOf = { colors.getValue(it) },
                    onTap = {},
                    modifier = Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 4.dp)
                        .semantics { contentDescription = "Figura: $side. Grupos trabajados: ${workedNames(content)}." },
                )
                Text(side, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Text("Trabajados: ${workedNames(content)}", style = MaterialTheme.typography.bodySmall)
}

private fun workedNames(content: SummaryContent): String =
    MuscleGroup.entries.filter { it in content.stats.workedGroups }.joinToString { it.label }
