package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.progress.BodyFigure
import com.estudiosgym.app.data.progress.parseBodyFigure
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.Tier
import com.estudiosgym.app.domain.progress.WorkLevel
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.progress.setsLast7Days
import com.estudiosgym.app.domain.progress.workLevel
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.contribution
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.tableSex
import com.estudiosgym.app.domain.training.weeklyTargets
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ── Textos ───────────────────────────────────────────────────────────────────

private const val NO_DATA = "sin datos"

fun strengthText(percentile: Double?): String = percentile?.let { rankFor(it).label } ?: NO_DATA

/** Sin [target] (antebrazo, o sin cuestionario) no hay con qué comparar. */
fun workText(sets: Double, target: Int?): String = when {
    target != null -> "${formatKg(sets)} de $target series · ${workLevel(sets, target).label}"
    sets <= 0 -> NO_DATA
    else -> "${formatKg(sets)} ${if (sets == 1.0) "serie" else "series"}"
}

/** Los ejercicios del grupo con alguna serie de trabajo en los últimos siete días, contando hoy. */
fun doneThisWeek(group: MuscleGroup, log: List<LoggedExercise>, today: LocalDate, catalog: ExerciseCatalog): List<String> {
    val weekAgo = today.minusDays(7)
    return log
        .filter { entry -> entry.date > weekAgo && entry.sets.any { !it.warmup } }
        .filter { entry ->
            val exercise = catalog.find(entry.exerciseId) ?: return@filter false
            // El antebrazo no suma series, pero sus ejercicios también cuentan como hechos.
            exercise.primary.any { it.group == group } || contribution(exercise, group) > 0
        }
        .map { it.exerciseId }
        .distinct()
}

// ── Colores ──────────────────────────────────────────────────────────────────

@Composable
internal fun noDataColor(): Color = if (isSystemInDarkTheme()) Color(0xFF4A5250) else Color(0xFFBBC2BF)

/** Un solo azul de menos a más. En oscuro se invierte: lo cumplido es lo que más destaca. */
@Composable
private fun workColors(): Map<WorkLevel, Color> {
    val steps = if (isSystemInDarkTheme()) {
        listOf(Color(0xFF1757AC), Color(0xFF338CED), Color(0xFF84B9F3), Color(0xFFCCE3FD))
    } else {
        listOf(Color(0xFF84B9F3), Color(0xFF338CED), Color(0xFF1B64BE), Color(0xFF0E3D7E))
    }
    return WorkLevel.entries.zip(steps).toMap()
}

// ── Pestaña ──────────────────────────────────────────────────────────────────

private enum class BodyMode(val label: String) { STRENGTH("Fuerza"), WORK("Trabajo") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyTab(state: ProgressState, catalog: ExerciseCatalog, onStudies: (String) -> Unit) {
    val log = state.log?.exercises.orEmpty()
    val profile = state.profile
    var mode by rememberSaveable { mutableStateOf(BodyMode.STRENGTH) }
    // Solo cambia el dibujo y solo aquí: la tabla de comparación se elige en Rango.
    var chosenFigure by rememberSaveable { mutableStateOf(Sex.MALE) }
    var selected by rememberSaveable { mutableStateOf<MuscleGroup?>(null) }

    val tableSex = profile?.tableSex()
    val figure = rememberFigure(tableSex ?: chosenFigure)
    val sets = remember(log, state.today) { setsLast7Days(log, state.today, catalog) }
    val targets = remember(profile) { profile?.let(::weeklyTargets).orEmpty() }

    val noData = noDataColor()
    val work = workColors()
    fun percentile(group: MuscleGroup): Double? = state.rating?.groups?.get(group)
    fun colorOf(group: MuscleGroup): Color = when (mode) {
        BodyMode.STRENGTH -> percentile(group)?.let { rankFor(it).tier.color() } ?: noData
        BodyMode.WORK -> targets[group]?.let { work.getValue(workLevel(sets.getValue(group), it)) } ?: noData
    }
    val colors = MuscleGroup.entries.associateWith(::colorOf)
    fun textOf(group: MuscleGroup): String = when (mode) {
        BodyMode.STRENGTH -> strengthText(percentile(group))
        BodyMode.WORK -> workText(sets.getValue(group), targets[group])
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            BodyMode.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = mode == option,
                    onClick = { mode = option },
                    shape = SegmentedButtonDefaults.itemShape(index, BodyMode.entries.size),
                ) { Text(option.label, maxLines = 1) }
            }
        }
        if (tableSex == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Figura")
                listOf(Sex.MALE, Sex.FEMALE).forEach { sex ->
                    FilterChip(selected = chosenFigure == sex, onClick = { chosenFigure = sex }, label = { Text(sex.label) })
                }
            }
        }
        Text(explanation(mode, state), style = MaterialTheme.typography.bodyMedium)

        Row(Modifier.fillMaxWidth()) {
            listOf("Frente" to figure?.front, "Espalda" to figure?.back).forEach { (side, parts) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    BodyMap(
                        parts = parts.orEmpty(),
                        colorOf = { colors.getValue(it) },
                        onTap = { selected = it },
                        modifier = Modifier.fillMaxWidth().height(380.dp).padding(horizontal = 4.dp)
                            .semantics { contentDescription = "Figura: $side. Los mismos datos están en la lista." },
                    )
                    Text(side, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Legend(
            when (mode) {
                BodyMode.STRENGTH -> Tier.entries.map { it.label to it.color() } + ("Sin datos" to noData)
                BodyMode.WORK -> WorkLevel.entries.map { it.label to work.getValue(it) } + ("Sin objetivo" to noData)
            },
        )

        Column {
            MuscleGroup.entries.forEach { group ->
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { selected = group }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Swatch(colors.getValue(group))
                    Text("${group.label} · ${textOf(group)}")
                }
            }
        }
    }

    selected?.let { group ->
        val done = doneThisWeek(group, log, state.today, catalog)
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(group.label, style = MaterialTheme.typography.headlineSmall)
                val rank = percentile(group)?.let { "${rankFor(it).label} (estimado)" } ?: NO_DATA
                Text("Rango: $rank")
                Text("Últimos 7 días: ${workText(sets.getValue(group), targets[group])}")
                Text("Ejercicios hechos en 7 días", style = MaterialTheme.typography.titleSmall)
                if (done.isEmpty()) Text("Ninguno")
                done.forEach { Text(catalog.name(it)) }
                Button(
                    onClick = {
                        // Se cierra antes de salir: al volver no debe reaparecer.
                        selected = null
                        onStudies(group.studyCategory)
                    },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Ver estudios") }
            }
        }
    }
}

private fun explanation(mode: BodyMode, state: ProgressState): String = when (mode) {
    BodyMode.STRENGTH -> when {
        state.needsProfile -> "Para ver tu fuerza, contesta el cuestionario desde la pestaña Rango."
        state.needsTableChoice -> "Para ver tu fuerza, elige en la pestaña Rango con qué tabla compararte."
        else -> "Rango estimado de cada grupo, con tus mejores marcas de los últimos 6 meses."
    }
    BodyMode.WORK -> if (state.needsProfile) {
        "Series de los últimos 7 días. Sin el cuestionario no hay objetivo con el que comparar."
    } else {
        "Series de los últimos 7 días frente a tu objetivo semanal."
    }
}

/** El dibujo se lee de los assets fuera del hilo de la interfaz. */
@Composable
internal fun rememberFigure(sex: Sex): BodyFigure? {
    val assets = LocalContext.current.assets
    val figure by produceState<BodyFigure?>(null, sex) {
        val name = if (sex == Sex.FEMALE) "body_female.json" else "body_male.json"
        value = withContext(Dispatchers.IO) { parseBodyFigure(assets.open(name).bufferedReader().use { it.readText() }) }
    }
    return figure
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(entries: List<Pair<String, Color>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.forEach { (label, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Swatch(color)
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Swatch(color: Color) {
    Box(Modifier.size(12.dp).background(color, CircleShape))
}
