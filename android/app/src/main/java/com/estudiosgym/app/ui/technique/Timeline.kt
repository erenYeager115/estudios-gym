package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.technique.Marker
import com.estudiosgym.app.domain.technique.Verdict
import kotlin.math.roundToInt

/**
 * Índice del fotograma analizado que se está viendo en [positionMs]: el último cuyo instante es
 * menor o igual (búsqueda binaria). Antes del primero devuelve 0; con la lista vacía, -1.
 */
fun frameIndexAt(positionMs: Long, timesMs: LongArray): Int {
    if (timesMs.isEmpty()) return -1
    var lo = 0
    var hi = timesMs.size - 1
    var found = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (timesMs[mid] <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
    }
    return found
}

/** Posición horizontal (en píxeles) de un instante en una línea de tiempo de [widthPx] de ancho. */
fun markerX(timeMs: Long, durationMs: Long, widthPx: Float): Float {
    if (durationMs <= 0L) return 0f
    return (timeMs.toFloat() / durationMs).coerceIn(0f, 1f) * widthPx
}

/** Instante (ms) que corresponde a una posición horizontal; el inverso de [markerX]. */
fun timeAtX(x: Float, durationMs: Long, widthPx: Float): Long {
    if (widthPx <= 0f || durationMs <= 0L) return 0L
    return ((x / widthPx).coerceIn(0f, 1f) * durationMs).toLong()
}

/** Glifo de una marca: ✓ acierto, ✗ fallo (el color solo refuerza). */
fun markerGlyph(m: Marker): String = if (m.verdict == Verdict.GOOD) "✓" else "✗"

private val GOOD_COLOR = Color(0xFF2E7D32)
private val FAULT_COLOR = Color(0xFFC62828)

/**
 * Línea de tiempo con la posición actual y las marcas ✓/✗ tocables. Tocar o arrastrar la barra
 * mueve el vídeo; tocar una marca salta a ella. Bajo cada marca va su repetición.
 */
@Composable
fun Timeline(
    markers: List<Marker>,
    durationMs: Long,
    positionMs: Long,
    selected: Int?,
    onSeek: (Long) -> Unit,
    onMarker: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val seek by rememberUpdatedState(onSeek)
    val track = MaterialTheme.colorScheme.outlineVariant
    val progress = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier.fillMaxWidth().height(72.dp)) {
        val widthPx = with(density) { maxWidth.toPx() }
        // Barra y zona de arrastre.
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics { contentDescription = "Línea de tiempo del vídeo" }
                .pointerInput(durationMs, widthPx) {
                    detectTapGestures { seek(timeAtX(it.x, durationMs, widthPx)) }
                }
                .pointerInput(durationMs, widthPx) {
                    detectDragGestures { change, _ -> seek(timeAtX(change.position.x, durationMs, widthPx)) }
                },
        ) {
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(4.dp).background(track, CircleShape))
            val px = markerX(positionMs, durationMs, widthPx)
            Box(
                Modifier.align(Alignment.CenterStart).height(4.dp).size(width = with(density) { px.toDp() }, height = 4.dp)
                    .background(progress, CircleShape),
            )
            Box(
                Modifier.align(Alignment.CenterStart)
                    .offset { IntOffset((px - 2.dp.toPx()).roundToInt(), 0) }
                    .size(width = 4.dp, height = 28.dp)
                    .background(progress),
            )
        }
        markers.forEachIndexed { i, m ->
            val x = markerX(m.timeMs, durationMs, widthPx)
            val good = m.verdict == Verdict.GOOD
            val isSelected = i == selected
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset((x - 24.dp.toPx()).roundToInt().coerceIn(-24.dp.roundToPx(), (widthPx - 24.dp.toPx()).roundToInt()), 0) }
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "Ir a la marca") { onMarker(i) }
                    .semantics { contentDescription = (if (good) "Acierto" else "Fallo") + " en la repetición ${m.rep}" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(if (isSelected) 30.dp else 24.dp).clip(CircleShape)
                        .background((if (good) GOOD_COLOR else FAULT_COLOR).copy(alpha = if (isSelected) 1f else 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(markerGlyph(m), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(
                "rep ${m.rep}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.TopStart)
                    .offset { IntOffset((x - 14.dp.toPx()).roundToInt().coerceIn(0, (widthPx - 28.dp.toPx()).roundToInt().coerceAtLeast(0)), 50.dp.roundToPx()) },
            )
        }
    }
}
