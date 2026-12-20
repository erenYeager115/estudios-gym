package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.estudiosgym.app.domain.progress.ExerciseSeries
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.progress.Period
import com.estudiosgym.app.domain.progress.Point
import com.estudiosgym.app.domain.progress.SeriesKind
import com.estudiosgym.app.domain.progress.exerciseSeries
import com.estudiosgym.app.domain.progress.groupedByPeriod
import com.estudiosgym.app.ui.settings.LocalTrainingSettings
import com.estudiosgym.app.domain.training.StatsPeriod
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.ui.components.SectionHeader
import java.time.LocalDate

/** Las estimaciones se redondean a medio kilo, como en «Tus marcas»: no dan para más. */
fun shownPoints(series: ExerciseSeries): List<Point> = when (series.kind) {
    SeriesKind.ONE_RM, SeriesKind.TOTAL_ONE_RM ->
        series.points.map { it.copy(value = Math.round(it.value * 2) / 2.0) }
    else -> series.points
}

/** Un punto por día (null) o la mejor marca de cada semana, mes o trimestre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupingSelector(selected: StatsPeriod?, onSelect: (StatsPeriod?) -> Unit) {
    val options = listOf<StatsPeriod?>(null) + StatsPeriod.entries
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(option?.label ?: "Día", maxLines = 1) }
        }
    }
}

/** La evolución de un ejercicio, dentro de su ficha. */
@Composable
fun ExerciseChart(exercise: Exercise, log: List<LoggedExercise>) {
    var period by rememberSaveable { mutableStateOf(Period.THREE) }
    // Por defecto un punto por día, como siempre; también se puede ver la mejor marca de cada franja.
    var grouping by rememberSaveable { mutableStateOf<StatsPeriod?>(null) }
    val series = remember(exercise, log, period) { exerciseSeries(exercise, log, period.since(LocalDate.now())) }
    val shown = remember(series) { shownPoints(series) }
    // Lo que habría con todo el historial: si llega, lo que falta es ampliar el periodo.
    val allPoints = remember(exercise, log) { shownPoints(exerciseSeries(exercise, log, null)).size }
    val firstDay = LocalTrainingSettings.current.firstDayOfWeek
    val points = remember(shown, grouping, firstDay) { grouping?.let { groupedByPeriod(shown, it, series.kind, firstDay) } ?: shown }

    SectionHeader(series.kind.title)
    // Sin nada apuntado no hay periodo que elegir.
    if (log.any { it.exerciseId == exercise.id }) {
        PeriodSelector(period) { period = it }
        Text("Agrupar por", style = MaterialTheme.typography.labelMedium)
        GroupingSelector(grouping) { grouping = it }
    }
    val group = grouping
    if (group != null && shown.size >= MIN_CHART_POINTS && points.size < MIN_CHART_POINTS) {
        Text("Con este agrupado solo hay un periodo con marcas: elige uno más corto o amplía los meses.")
    } else if (points.size < MIN_CHART_POINTS) {
        // En dominadas y fondos las series largas sí cuentan (como 12): la nota no vale para ellos.
        Text(missingWorkoutsText(points.size, onlyShortSets = series.kind == SeriesKind.ONE_RM, total = if (grouping == null) allPoints else points.size))
    } else {
        if (group == null) {
            LineChart(points, series.kind.unit, Modifier.fillMaxWidth())
        } else {
            LineChart(
                points, series.kind.unit, Modifier.fillMaxWidth(),
                dateText = { periodLabel(it, group, LocalDate.now()) },
                edgeText = { first, last -> periodAxisLabel(first, group) to periodAxisLabel(last, group) },
            )
        }
    }
}
