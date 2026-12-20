package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.BodyWeight
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.Period
import com.estudiosgym.app.domain.progress.Point
import com.estudiosgym.app.domain.progress.weeklyTotals
import com.estudiosgym.app.ui.settings.LocalTrainingSettings
import com.estudiosgym.app.ui.components.SectionHeader
import java.time.LocalDate
import java.time.ZoneId

/** Con menos datos no se dibuja nada. */
const val MIN_CHART_POINTS = 2

// ── Textos y datos ───────────────────────────────────────────────────────────

/**
 * [have] cuenta lo que hay en el periodo elegido y [total] lo que hay en todo el historial: si con todo
 * sí llegaría, no faltan entrenos, falta ampliar el periodo.
 */
fun missingWorkoutsText(have: Int, onlyShortSets: Boolean = false, total: Int = have): String {
    if (total >= MIN_CHART_POINTS && have < total) {
        return "Hay más entrenos fuera de este periodo: elige uno más largo para ver la gráfica"
    }
    val missing = MIN_CHART_POINTS - have
    val workouts = if (missing == 1) "Falta 1 entreno" else "Faltan $missing entrenos"
    val note = if (onlyShortSets) " (cuentan las series de 12 repeticiones o menos)" else ""
    return "$workouts para ver la gráfica$note"
}

fun missingWeighInsText(have: Int): String {
    val missing = MIN_CHART_POINTS - have
    val days = if (missing == 1) "Falta 1 día" else "Faltan $missing días"
    return "$days con el peso apuntado para ver la gráfica"
}

/**
 * Sin ningún peso corporal apuntado, los ejercicios de peso corporal (dominadas, fondos…) no suman volumen:
 * entonces conviene invitar a apuntarlo. Solo si hay alguno de esos ejercicios en el historial.
 */
fun needsBodyWeight(log: TrainingLog?, catalog: ExerciseCatalog): Boolean =
    log != null && log.bodyWeights.isEmpty() &&
        log.exercises.any { catalog.find(it.exerciseId)?.load == LoadType.BODYWEIGHT }

/** Un punto por día con el último peso apuntado, del más antiguo al más reciente. */
fun bodyWeightPoints(weights: List<BodyWeight>, since: LocalDate?, zone: ZoneId): List<Point> =
    weights
        .groupBy { it.at.atZone(zone).toLocalDate() }
        .filterKeys { since == null || it >= since }
        .map { (date, ofDay) -> Point(date, ofDay.maxBy { it.at }.kg) }
        .sortedBy { it.date }

/**
 * Los ejercicios con historial y la última vez que se hicieron, del más reciente al más antiguo.
 * Los que ya no están en el catálogo ([isInCatalog] falso) no salen: no se podría abrir su ficha ni su gráfica.
 */
fun exercisesByRecency(log: List<LoggedExercise>, isInCatalog: (String) -> Boolean = { true }): List<Pair<String, LocalDate>> =
    log.filter { isInCatalog(it.exerciseId) }.groupBy { it.exerciseId }
        .map { (id, entries) -> id to entries.maxOf { it.date } }
        .sortedByDescending { it.second }

// ── Pestaña ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodSelector(selected: Period, onSelect: (Period) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Period.entries.forEachIndexed { index, period ->
            SegmentedButton(
                selected = selected == period,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index, Period.entries.size),
            ) { Text(period.label, maxLines = 1) }
        }
    }
}

@Composable
fun ChartsTab(state: ProgressState, catalog: ExerciseCatalog, onExercise: (String) -> Unit) {
    var period by rememberSaveable { mutableStateOf(Period.THREE) }
    val log = state.log?.exercises.orEmpty()
    val bodyWeights = state.log?.bodyWeights.orEmpty()
    val since = period.since(state.today)
    val firstDay = LocalTrainingSettings.current.firstDayOfWeek
    val weeks = remember(log, bodyWeights, since, state.today, firstDay) { weeklyTotals(log, since, state.today, catalog, bodyWeights, firstDay) }
    val weights = remember(bodyWeights, since) { bodyWeightPoints(bodyWeights, since, ZoneId.systemDefault()) }
    val exercises = remember(log) { exercisesByRecency(log) { catalog.find(it) != null } }
    val workouts = weeks.sumOf { it.sessions }
    val allWorkouts = remember(log) { log.distinctBy { it.sessionId }.size }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PeriodSelector(period) { period = it }

        SectionHeader("Entrenos por semana")
        if (workouts < MIN_CHART_POINTS) Text(missingWorkoutsText(workouts, total = allWorkouts))
        else BarChart(weeks.map { it.start to it.sessions.toDouble() }, "entrenos", Modifier.fillMaxWidth())

        SectionHeader("Volumen por semana")
        if (workouts < MIN_CHART_POINTS) Text(missingWorkoutsText(workouts, total = allWorkouts))
        else BarChart(weeks.map { it.start to Math.rint(it.volumeKg) }, "kg", Modifier.fillMaxWidth())

        SectionHeader("Peso corporal")
        if (weights.size < MIN_CHART_POINTS) Text(missingWeighInsText(weights.size))
        else LineChart(weights, "kg", Modifier.fillMaxWidth(), target = state.profile?.targetWeightKg)

        SectionHeader("Por ejercicio")
        if (exercises.isEmpty()) Text("Todavía no has guardado ningún entreno.")
        Column {
            exercises.forEach { (id, date) ->
                HorizontalDivider()
                Column(
                    Modifier.fillMaxWidth().clickable { onExercise(id) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                ) {
                    Text(catalog.name(id), style = MaterialTheme.typography.titleMedium)
                    Text("Último: ${fullDayText(date)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
