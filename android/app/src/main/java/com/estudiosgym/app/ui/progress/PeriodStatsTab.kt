package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.training.StatsPeriod
import com.estudiosgym.app.domain.training.WorkoutStatsAt
import com.estudiosgym.app.domain.training.periodStart
import com.estudiosgym.app.domain.training.periodStats
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.workout.GroupBarRow
import com.estudiosgym.app.ui.workout.Metric
import com.estudiosgym.app.ui.workout.densityText
import com.estudiosgym.app.ui.workout.groupBars
import com.estudiosgym.app.ui.workout.tonnageText
import com.estudiosgym.app.ui.settings.LocalTrainingSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val SPANISH = Locale.forLanguageTag("es-ES")
private const val MS_PER_MINUTE = 60_000L

// ── Textos y navegación (puros, con pruebas) ─────────────────────────────────

/** «Semana del 15 dic» (con el año si no es el de hoy), «Diciembre 2026», «4.º trimestre 2026». */
fun periodLabel(start: LocalDate, period: StatsPeriod, today: LocalDate): String = when (period) {
    StatsPeriod.WEEK ->
        "Semana del " + if (start.year == today.year) DAY_OF_YEAR.format(start) else fullDayText(start)
    StatsPeriod.MONTH -> start.month.getDisplayName(TextStyle.FULL, SPANISH).replaceFirstChar { it.uppercase() } + " ${start.year}"
    StatsPeriod.QUARTER -> "${ordinal((start.monthValue - 1) / 3 + 1)} trimestre ${start.year}"
}

private fun ordinal(n: Int) = when (n) {
    1 -> "1.er"
    3 -> "3.er"
    else -> "$n.º"
}

/** Lo corto que cabe bajo la gráfica: «14 dic», «dic 2026», «T4 2026». */
fun periodAxisLabel(start: LocalDate, period: StatsPeriod): String = when (period) {
    StatsPeriod.WEEK -> DAY_OF_YEAR.format(start)
    StatsPeriod.MONTH -> MONTH_OF_YEAR.format(start)
    StatsPeriod.QUARTER -> "T${(start.monthValue - 1) / 3 + 1} ${start.year}"
}

fun shiftPeriod(start: LocalDate, period: StatsPeriod, delta: Int): LocalDate = when (period) {
    StatsPeriod.WEEK -> start.plusWeeks(delta.toLong())
    StatsPeriod.MONTH -> start.plusMonths(delta.toLong())
    StatsPeriod.QUARTER -> start.plusMonths(3L * delta)
}

/** No se pasa de la franja actual. */
fun canGoNext(start: LocalDate, period: StatsPeriod, today: LocalDate, firstDay: DayOfWeek = DayOfWeek.MONDAY): Boolean =
    start < periodStart(today, period, firstDay)

/** No se retrocede más allá de la franja del primer entreno. */
fun canGoBack(start: LocalDate, period: StatsPeriod, sessions: List<WorkoutStatsAt>, firstDay: DayOfWeek = DayOfWeek.MONDAY): Boolean {
    val first = sessions.minOfOrNull { periodStart(it.date, period, firstDay) } ?: return false
    return start > first
}

/** Al cambiar de tipo de franja se queda en la que contiene el mismo día, sin pasar nunca de hoy. */
fun convertStart(start: LocalDate, period: StatsPeriod, today: LocalDate, firstDay: DayOfWeek = DayOfWeek.MONDAY): LocalDate =
    minOf(periodStart(start, period, firstDay), periodStart(today, period, firstDay))

/** Cuántas franjas enseñan las gráficas: 12 semanas, 12 meses u 8 trimestres. */
fun chartCount(period: StatsPeriod): Int = if (period == StatsPeriod.QUARTER) 8 else 12

fun minutesOf(ms: Long): Double = Math.rint(ms.toDouble() / MS_PER_MINUTE)

/** «45 min», «1 h 05 min». */
fun totalTimeText(ms: Long): String {
    val minutes = ms.coerceAtLeast(0) / MS_PER_MINUTE
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')} min"
}

// ── Pestaña ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsPeriodSelector(selected: StatsPeriod, onSelect: (StatsPeriod) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEachIndexed { index, period ->
            SegmentedButton(
                selected = selected == period,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index, StatsPeriod.entries.size),
            ) { Text(period.label, maxLines = 1) }
        }
    }
}

/** Semana, mes o trimestre: las cifras de la franja elegida y sus gráficas. [sessions] es null mientras se calculan. */
@Composable
fun PeriodStatsTab(sessions: List<WorkoutStatsAt>?, today: LocalDate) {
    var period by rememberSaveable { mutableStateOf(StatsPeriod.WEEK) }
    // La franja que se mira, como día de inicio guardado en días desde 1970.
    val firstDay = LocalTrainingSettings.current.firstDayOfWeek
    var startDay by rememberSaveable { mutableLongStateOf(periodStart(today, StatsPeriod.WEEK, firstDay).toEpochDay()) }
    // Al cambiar el primer día de la semana, la franja que se mira se recoloca al inicio de su semana nueva.
    LaunchedEffect(firstDay) { startDay = periodStart(LocalDate.ofEpochDay(startDay), period, firstDay).toEpochDay() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatsPeriodSelector(period) {
            startDay = convertStart(LocalDate.ofEpochDay(startDay), it, today, firstDay).toEpochDay()
            period = it
        }
        if (sessions == null) {
            Text("Calculando…")
            return@Column
        }
        if (sessions.isEmpty()) {
            Text(
                "Todavía no has terminado ningún entreno. Cuando guardes alguno, aquí verás cómo va tu semana, tu mes y tu trimestre.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
            return@Column
        }
        val start = LocalDate.ofEpochDay(startDay)
        val current = remember(sessions, period, start, firstDay) { periodStats(sessions, period, 1, start, firstDay).single() }
        val history = remember(sessions, period, today, firstDay) { periodStats(sessions, period, chartCount(period), today, firstDay) }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { startDay = shiftPeriod(start, period, -1).toEpochDay() },
                enabled = canGoBack(start, period, sessions, firstDay),
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Periodo anterior") }
            Text(
                periodLabel(start, period, today),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconButton(
                onClick = { startDay = shiftPeriod(start, period, 1).toEpochDay() },
                enabled = canGoNext(start, period, today, firstDay),
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Periodo siguiente") }
        }
        if (current.sessions == 0) Text("Sin entrenos en este periodo.", style = MaterialTheme.typography.bodyMedium)

        val metrics = listOf(
            "Entrenos" to "${current.sessions}",
            "Tiempo activo" to totalTimeText(current.activeMs),
            "Tonelaje" to tonnageText(current.tonnageKg),
            "Densidad" to densityText(current.kgPerMinute),
            "Series" to "${current.workSets}",
            "Repeticiones" to "${current.reps}",
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }

        val bars = groupBars(current.tonnageByGroup)
        if (bars.isNotEmpty()) {
            SectionHeader("Tonelaje por grupo")
            bars.forEach { GroupBarRow(it) }
        }

        val label = { date: LocalDate -> periodLabel(date, period, today) }
        val edges = { first: LocalDate, last: LocalDate -> periodAxisLabel(first, period) to periodAxisLabel(last, period) }
        val count = chartCount(period)
        val unitName = when (period) {
            StatsPeriod.WEEK -> "las últimas $count semanas"
            StatsPeriod.MONTH -> "los últimos $count meses"
            StatsPeriod.QUARTER -> "los últimos $count trimestres"
        }
        Text("Gráficas de $unitName. Toca una barra para ver su valor.", style = MaterialTheme.typography.bodySmall)

        SectionHeader("Tonelaje")
        BarChart(history.map { it.start to Math.rint(it.tonnageKg) }, "kg", Modifier.fillMaxWidth(), label, edges)
        SectionHeader("Tiempo activo")
        BarChart(history.map { it.start to minutesOf(it.activeMs) }, "min", Modifier.fillMaxWidth(), label, edges)
        SectionHeader("Series")
        BarChart(history.map { it.start to it.workSets.toDouble() }, "series", Modifier.fillMaxWidth(), label, edges)
    }
}
