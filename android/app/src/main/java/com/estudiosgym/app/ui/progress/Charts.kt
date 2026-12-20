package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.estudiosgym.app.domain.progress.Point
import com.estudiosgym.app.domain.training.formatKg
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ── Textos ───────────────────────────────────────────────────────────────────

private val SPANISH = Locale.forLanguageTag("es-ES")
private val FULL_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", SPANISH)
internal val DAY_OF_YEAR = DateTimeFormatter.ofPattern("d MMM", SPANISH)
internal val MONTH_OF_YEAR = DateTimeFormatter.ofPattern("MMM yyyy", SPANISH)

/** «11 dic 2026». */
fun fullDayText(date: LocalDate): String = FULL_DAY.format(date)

fun valueText(value: Double, unit: String): String =
    "${formatKg(value)} ${if (value == 1.0) singular(unit) else unit}"

private fun singular(unit: String) = when (unit) {
    "entrenos" -> "entreno"
    "series" -> "serie"
    else -> unit
}

/** Lo que oye quien no ve la gráfica: el primer y el último valor. */
fun chartDescription(points: List<Point>, unit: String, target: Double?, dateText: (LocalDate) -> String = ::fullDayText): String {
    fun text(point: Point) = "${valueText(point.value, unit)} (${dateText(point.date)})"
    val goal = target?.let { " Objetivo: ${valueText(it, unit)}." }.orEmpty()
    return "Gráfica. Primer valor: ${text(points.first())}. Último: ${text(points.last())}.$goal"
}

// ── Gráficas ─────────────────────────────────────────────────────────────────

private val CHART_HEIGHT = 160.dp
private val LABEL_GAP = 6.dp
/** Margen a los lados de la línea para que los puntos de los extremos no se corten. */
private val MARKER_ROOM = 6.dp
/** Dos puntos marcados no van más juntos que esto: sus aros taparían la línea. */
private val MIN_MARKER_GAP = 14.dp

/** Dónde cae cada cosa dentro del lienzo. */
private class Plot(val left: Float, val right: Float, val top: Float, val bottom: Float, private val axis: AxisRange) {
    val width get() = right - left
    fun y(value: Double): Float = bottom - ((value - axis.min) / (axis.max - axis.min)).toFloat() * (bottom - top)
}

/** Una línea en el tiempo: la distancia entre puntos es proporcional a los días que los separan. */
@Composable
fun LineChart(
    points: List<Point>,
    unit: String,
    modifier: Modifier,
    target: Double? = null,
    /** Cómo se escribe cada fecha; al agrupar por franja, la franja y no el día. */
    dateText: (LocalDate) -> String = ::fullDayText,
    edgeText: ((LocalDate, LocalDate) -> Pair<String, String>)? = null,
) {
    if (points.isEmpty()) return
    val line = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val goal = MaterialTheme.colorScheme.onSurfaceVariant
    val dates = points.map { it.date }
    fun x(index: Int, plot: Plot, room: Float): Float =
        plot.left + room + timeFraction(dates[index], dates.first(), dates.last()) * (plot.width - 2 * room)

    Column(modifier) {
        ChartFrame(
            data = points,
            axis = axisRange(points.map { it.value } + listOfNotNull(target)),
            readout = { "${dateText(dates[it])}: ${valueText(points[it].value, unit)}" },
            description = chartDescription(points, unit, target, dateText),
            xOf = { index, plot -> x(index, plot, MARKER_ROOM.toPx()) },
            edgeText = edgeText,
        ) { plot, selected ->
            val room = MARKER_ROOM.toPx()
            fun at(index: Int) = Offset(x(index, plot, room), plot.y(points[index].value))
            target?.let { dashedLine(goal, Offset(plot.left, plot.y(it)), Offset(plot.right, plot.y(it))) }
            val path = Path()
            points.indices.forEach {
                val p = at(it)
                if (it == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // Se marcan desde el último hacia atrás, saltando los que se montarían, y siempre el elegido.
            val marked = mutableListOf(points.lastIndex)
            for (index in points.lastIndex - 1 downTo 0) {
                if (at(marked.last()).x - at(index).x >= MIN_MARKER_GAP.toPx()) marked.add(index)
            }
            (marked + selected).distinct().forEach {
                // El aro del color del fondo separa el punto de la línea.
                drawCircle(surface, 6.dp.toPx(), at(it))
                drawCircle(line, (if (it == selected) 5.dp else 4.dp).toPx(), at(it))
            }
        }
        target?.let {
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(24.dp, 8.dp)) {
                    dashedLine(goal, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
                }
                Text("Objetivo: ${valueText(it, unit)}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * Una barra por semana (o por la franja que sea), desde cero. [values] va seguido, sin franjas saltadas.
 * [dateText] escribe cada franja al tocarla y [edgeText] los textos de debajo (primera y última).
 */
@Composable
fun BarChart(
    values: List<Pair<LocalDate, Double>>,
    unit: String,
    modifier: Modifier,
    dateText: (LocalDate) -> String = { "Semana del ${fullDayText(it)}" },
    edgeText: ((LocalDate, LocalDate) -> Pair<String, String>)? = null,
) {
    if (values.isEmpty()) return
    val bar = MaterialTheme.colorScheme.primary
    val points = values.map { (date, value) -> Point(date, value) }
    fun x(index: Int, plot: Plot): Float = plot.left + plot.width * (index + 0.5f) / values.size

    ChartFrame(
        data = points,
        axis = axisRange(points.map { it.value }, includeZero = true),
        readout = { "${dateText(points[it].date)}: ${valueText(points[it].value, unit)}" },
        description = chartDescription(points, unit, null, dateText),
        xOf = { index, plot -> x(index, plot) },
        edgeText = edgeText,
        modifier = modifier,
    ) { plot, _ ->
        val slot = plot.width / values.size
        // Fina, con aire entre barras; con muchas semanas, al menos que se vea.
        val width = minOf(24.dp.toPx(), slot - 2.dp.toPx()).coerceAtLeast(minOf(slot, 1.dp.toPx()))
        points.forEachIndexed { index, point ->
            val top = plot.y(point.value)
            val height = plot.bottom - top
            if (height <= 0f) return@forEachIndexed
            val radius = CornerRadius(minOf(4.dp.toPx(), width / 2, height))
            val left = x(index, plot) - width / 2
            val path = Path().apply {
                addRoundRect(RoundRect(Rect(Offset(left, top), Size(width, height)), topLeft = radius, topRight = radius))
            }
            drawPath(path, bar)
        }
    }
}

private fun DrawScope.dashedLine(color: Color, from: Offset, to: Offset) {
    drawLine(color, from, to, 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
}

/**
 * Lo común a las dos gráficas: el dato elegido (el último, o el que se toque) escrito encima,
 * las líneas del eje con sus números y las fechas de los extremos debajo.
 */
@Composable
private fun ChartFrame(
    data: List<Point>,
    axis: AxisRange,
    readout: (Int) -> String,
    description: String,
    xOf: Density.(Int, Plot) -> Float,
    modifier: Modifier = Modifier,
    edgeText: ((LocalDate, LocalDate) -> Pair<String, String>)? = null,
    draw: DrawScope.(Plot, Int) -> Unit,
) {
    var touched by remember(data) { mutableStateOf<Int?>(null) }
    val dates = data.map { it.date }
    val selected = touched ?: dates.lastIndex

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labels = axis.ticks.map { measurer.measure(formatKg(it), small) }
    val labelWidth = labels.maxOf { it.size.width }
    val labelHeight = labels.maxOf { it.size.height }
    val gutter = with(density) { labelWidth.toDp() + LABEL_GAP }
    // Con la letra grande la gráfica crece para que los números no se pisen.
    val height = max(CHART_HEIGHT, with(density) { (labelHeight * 8).toDp() })

    fun plotFor(width: Float, canvasHeight: Float, left: Float): Plot {
        val margin = labelHeight / 2f
        return Plot(left, width, margin, canvasHeight - margin, axis)
    }

    Column(modifier) {
        Text(readout(selected), style = MaterialTheme.typography.bodyMedium)
        Canvas(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(height)
                .semantics { contentDescription = description }
                .pointerInput(data) {
                    detectTapGestures { tap ->
                        val plot = plotFor(size.width.toFloat(), size.height.toFloat(), gutter.toPx())
                        touched = dates.indices.minByOrNull { abs(xOf(it, plot) - tap.x) }
                    }
                },
        ) {
            val plot = plotFor(size.width, size.height, gutter.toPx())
            axis.ticks.forEachIndexed { index, tick ->
                val y = plot.y(tick)
                drawLine(grid, Offset(plot.left, y), Offset(plot.right, y), 1.dp.toPx())
                val label = labels[index]
                drawText(label, topLeft = Offset((labelWidth - label.size.width).toFloat(), y - label.size.height / 2f))
            }
            touched?.let {
                val x = xOf(it, plot)
                drawLine(small.color, Offset(x, plot.top), Offset(x, plot.bottom), 1.dp.toPx())
            }
            draw(plot, selected)
        }
        val first = dates.first()
        val last = dates.last()
        val format = if (first.year == last.year) DAY_OF_YEAR else MONTH_OF_YEAR
        val edges = edgeText?.invoke(first, last) ?: (format.format(first) to format.format(last))
        Row(
            Modifier.fillMaxWidth().padding(start = gutter),
            horizontalArrangement = if (first == last) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            Text(edges.first, style = small)
            if (first != last) Text(edges.second, style = small)
        }
    }
}
