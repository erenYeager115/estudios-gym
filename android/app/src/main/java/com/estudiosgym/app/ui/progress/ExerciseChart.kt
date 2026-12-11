package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.layout.fillMaxWidth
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
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.ui.components.SectionHeader
import java.time.LocalDate

/** Las estimaciones se redondean a medio kilo, como en «Tus marcas»: no dan para más. */
fun shownPoints(series: ExerciseSeries): List<Point> = when (series.kind) {
    SeriesKind.ONE_RM, SeriesKind.TOTAL_ONE_RM ->
        series.points.map { it.copy(value = Math.round(it.value * 2) / 2.0) }
    else -> series.points
}

/** La evolución de un ejercicio, dentro de su ficha. */
@Composable
fun ExerciseChart(exercise: Exercise, log: List<LoggedExercise>) {
    var period by rememberSaveable { mutableStateOf(Period.THREE) }
    val series = remember(exercise, log, period) { exerciseSeries(exercise, log, period.since(LocalDate.now())) }
    val points = remember(series) { shownPoints(series) }

    SectionHeader(series.kind.title)
    // Sin nada apuntado no hay periodo que elegir.
    if (log.any { it.exerciseId == exercise.id }) PeriodSelector(period) { period = it }
    if (points.size < MIN_CHART_POINTS) {
        // En dominadas y fondos las series largas sí cuentan (como 12): la nota no vale para ellos.
        Text(missingWorkoutsText(points.size, onlyShortSets = series.kind == SeriesKind.ONE_RM))
    } else {
        LineChart(points, series.kind.unit, Modifier.fillMaxWidth())
    }
}
