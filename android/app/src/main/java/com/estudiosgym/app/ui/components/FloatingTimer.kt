package com.estudiosgym.app.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.estudiosgym.app.data.training.ActiveClock
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val BUTTON_SIZE = 68.dp
private val BUTTON_MARGIN = 12.dp

/**
 * Botón redondo con el tiempo del entreno, encima de todas las pantallas de la app. Se arrastra a otra esquina
 * (la posición se recuerda en `onPositionChanged`); al tocarlo abre un panel con Pausar/Reanudar, Volver al
 * entreno y Terminar. Quien lo pone decide cuándo se ve (`floatingTimerVisible`); ocupa todo el espacio que
 * se le da pero solo el botón recoge toques.
 */
@Composable
fun FloatingTimer(
    clock: ActiveClock,
    initial: FloatingPosition,
    onPositionChanged: (FloatingPosition) -> Unit,
    onTogglePause: () -> Unit,
    onOpenWorkout: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paused = clock.pausedAt != null
    val now = rememberNowMs(running = !paused, key = clock.sessionId)
    var position by remember { mutableStateOf(initial) }
    var menuOpen by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val sizePx = with(density) { BUTTON_SIZE.toPx() }
    val marginPx = with(density) { BUTTON_MARGIN.toPx() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val offset = floatingOffset(position, width, height, sizePx, marginPx)
        val time = timerText(clock, now)

        Box(
            Modifier
                .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                .size(BUTTON_SIZE)
                .pointerInput(width, height) {
                    detectDragGestures(
                        onDragEnd = { onPositionChanged(position) },
                        onDragCancel = { onPositionChanged(position) },
                    ) { change, drag ->
                        change.consume()
                        val current = floatingOffset(position, width, height, sizePx, marginPx)
                        position = floatingPositionAt(current.x + drag.x, current.y + drag.y, width, height, sizePx, marginPx)
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { menuOpen = true }) }
                .semantics {
                    contentDescription = (if (paused) "Cronómetro del entreno en pausa: " else "Cronómetro del entreno: ") +
                        time + ". Toca para ver las opciones."
                },
        ) {
            Surface(
                shape = CircleShape,
                color = if (paused) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                contentColor = if (paused) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier.size(BUTTON_SIZE),
            ) {
                Column(
                    Modifier.size(BUTTON_SIZE),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Con la letra grande el tiempo no cabe en el botón: se encoge lo justo.
                    val style = LocalTextStyle.current.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    val widest = rememberTextMeasurer().measure(time, style, softWrap = false).size.width
                    val available = with(density) { (BUTTON_SIZE - 8.dp).toPx() }
                    Text(
                        time, style = style.scaled(fitScale(widest.toFloat(), available)),
                        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                    )
                    if (paused) Text("pausa", fontSize = 10.sp, maxLines = 1)
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(timerActionLabel(paused)) },
                    onClick = { menuOpen = false; onTogglePause() },
                )
                DropdownMenuItem(
                    text = { Text("Volver al entreno") },
                    onClick = { menuOpen = false; onOpenWorkout() },
                )
                DropdownMenuItem(
                    text = { Text("Terminar") },
                    onClick = { menuOpen = false; onFinish() },
                )
            }
        }
    }
}

/** La hora, cada segundo mientras la pantalla se ve y el cronómetro corre. */
@Composable
private fun rememberNowMs(running: Boolean, key: Any): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running, key) {
        now = System.currentTimeMillis()
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    return now
}
