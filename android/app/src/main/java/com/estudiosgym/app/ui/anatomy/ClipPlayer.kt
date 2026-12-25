package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Velocidad de «Cámara lenta». */
internal const val SLOW_SPEED = 0.5f

/** Como mucho una postura nueva cada tanto (unos 30 cuadros por segundo), y nunca un salto mayor que este tras una pausa larga. */
private const val MIN_STEP_SECONDS = 0.033f
private const val MAX_STEP_SECONDS = 0.1f

/** Lo que lee TalkBack al llegar al 3D de un clip. */
internal fun clipDescription(clip: Clip, name: String = clip.nameEs) = motionDescription(name)

/** Lo que lee TalkBack al llegar al 3D de una animación. */
internal fun motionDescription(name: String) = "Animación en 3D: $name. Gira con un dedo, acerca con dos, doble toque para volver a la vista inicial."

/** El segundo del clip que toca después de `elapsed` segundos de reloj. */
internal fun advanceClip(seconds: Float, elapsed: Float, speed: Float, period: Float): Float =
    (seconds + elapsed.coerceIn(0f, MAX_STEP_SECONDS) * speed) % period

/** «0,8 s de 3,2 s». */
internal fun clipTimeLabel(seconds: Float, period: Float): String = "%.1f s de %.1f s".format(Locale.forLanguageTag("es"), seconds, period)

/** Ancho del botón «Animación / Anatomía» junto a los mandos. */
private val LOOK_BUTTONS_WIDTH = 220.dp

/** Ancho de los mandos cuando van al lado del cuerpo. */
private val CONTROLS_WIDTH = 280.dp

/** Los mandos van al lado del cuerpo solo si es más ancho que alto y al cuerpo le queda al menos tanto como a ellos; si no, debajo. */
internal fun controlsBeside(width: Dp, height: Dp) = width > height && width >= CONTROLS_WIDTH * 2

/**
 * Reproductor de un clip: el cuerpo y el material en 3D (se gira y se acerca con los dedos), pausa, cámara lenta y una barra de
 * tiempo que abarca la repetición entera (ida y vuelta), y el botón «Animación / Anatomía» ([BodyLookButtons]). Sirve en cualquier pantalla con **alto limitado** (`modifier`): en una lista que
 * se desplaza hay que darle un alto y `embedded = true`, para que los arrastres verticales muevan la página ([AnatomyView]). `styles`
 * permite resaltar músculos. `name` es como lo anuncia TalkBack: el del ejercicio, si el clip lo comparten varios. Los mandos van debajo del cuerpo o, si sobra ancho, al lado ([controlsBeside]).
 *
 * El momento, la pausa, la velocidad y la cámara se conservan al girar la pantalla (o quien llama los guarda, en `playback`). Con las animaciones del sistema desactivadas
 * empieza en pausa. Fuera de la vista (desplazado o en segundo plano) no calcula ni dibuja, y desplazado tampoco tiene vista de OpenGL:
 * una página con muchos solo gasta en los que se ven. Si no hay 3D, en su sitio sale un aviso.
 */
@Composable
fun ClipPlayer(
    model: AnatomyModel,
    clip: Clip,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    styles: Array<PieceStyle> = remember(model) { sceneStyles(model, null, null, 0) },
    onUnavailable: (String) -> Unit = {},
    name: String = clip.nameEs,
    playback: PlaybackState? = null,
) {
    key(clip.id) { // otro clip empieza de cero
        val source = remember(model, clip, name, styles) { ClipSource(model, clip, name, styles) }
        val context = LocalContext.current
        val state = playback ?: rememberSaveable(saver = PlaybackState.Saver) {
            PlaybackState(source.newCamera(), mutableFloatStateOf(0f), playing = !systemAnimationsOff(context))
        }
        MotionPlayer(source, state, modifier, embedded, onUnavailable)
    }
}

/** Mientras `running`, mueve el momento de `playback` dentro de la vuelta, unas 30 veces por segundo. */
@Composable
internal fun PlaybackClock(playback: PlaybackState, period: Float, running: Boolean, speed: Float) {
    LaunchedEffect(playback, period, running, speed) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            val elapsed = (now - last) / 1e9f
            if (elapsed >= MIN_STEP_SECONDS) {
                last = now
                playback.seconds.floatValue = advanceClip(playback.seconds.floatValue, elapsed, speed, period)
            }
        }
    }
}

/** El cuerpo de `source` con sus mandos (ver [ClipPlayer], que es esto para un clip). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MotionPlayer(
    source: MotionSource, playback: PlaybackState, modifier: Modifier, embedded: Boolean, onUnavailable: (String) -> Unit,
) {
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }
    // El momento cambia 30 veces por segundo: aquí no se lee, solo se pasa, para que no se rehaga el reproductor entero cada vez.
    val seconds = playback.seconds
    val playing = playback.playing
    var visible by remember { mutableStateOf(false) } // hasta que se sepa dónde ha quedado
    val skin = if (source.showLook) rememberSkin() else null
    val look = if (source.showLook) rememberBodyLook() else null

    val reason = unavailable
    if (reason != null) {
        ClipUnavailable(reason, modifier) { unavailable = null }
        return
    }

    PlaybackClock(playback, source.periodS, playing && visible, if (playback.slow) SLOW_SPEED else 1f)

    BoxWithConstraints(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        val controls = @Composable { area: Modifier ->
            Column(area) {
                TimeBar(seconds, source.periodS, playing) { playback.playing = false }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { playback.playing = !playback.playing }) { Text(if (playing) "Pausar" else "Reproducir") }
                    FilterChip(selected = playback.slow, onClick = { playback.slow = !playback.slow }, label = { Text("Cámara lenta") })
                }
                // En una línea si caben; en la columna estrecha del lado, o con letra grande, el botón baja.
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    TimeText(seconds, source.periodS, playing)
                    if (skin != null && look != null) {
                        BodyLookButtons(skin, look.first, look.second, Modifier.width(LOOK_BUTTONS_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)))
                    }
                }
            }
        }
        val body = @Composable { area: Modifier ->
            MotionBody(source, playback.camera, seconds, visible, embedded, look?.first, skin?.model, area) { unavailable = it; onUnavailable(it) }
        }
        if (controlsBeside(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                body(Modifier.weight(1f).fillMaxSize())
                // Con letra grande en una pantalla baja no caben a lo alto: se desplazan.
                controls(Modifier.width(CONTROLS_WIDTH).verticalScroll(rememberScrollState()))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                body(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth())
            }
        }
    }
}

/** La barra de tiempo. En marcha, TalkBack solo la nombra: si no, iría leyendo cada cambio. En pausa dice el momento y se puede mover. */
@Composable
private fun TimeBar(seconds: MutableFloatState, period: Float, playing: Boolean, onMoved: () -> Unit) {
    val name = "Momento de la animación"
    val spoken = if (playing) Modifier.clearAndSetSemantics { contentDescription = name }
    else Modifier.semantics { contentDescription = name; stateDescription = clipTimeLabel(seconds.floatValue, period) }
    Slider(
        value = seconds.floatValue.coerceIn(0f, period),
        // Mover la barra para la animación: si no, se escaparía del dedo.
        onValueChange = { onMoved(); seconds.floatValue = it },
        valueRange = 0f..period,
        modifier = spoken,
    )
}

@Composable
private fun TimeText(seconds: FloatState, period: Float, playing: Boolean) {
    Text(
        clipTimeLabel(seconds.floatValue, period), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (playing) Modifier.clearAndSetSemantics {} else Modifier,
    )
}

/** El cuerpo; con `visible` falso guarda el sitio y la cámara, pero no hay vista de OpenGL. */
@Composable
private fun MotionBody(
    source: MotionSource, camera: OrbitCamera, seconds: FloatState, visible: Boolean, embedded: Boolean,
    look: BodyLook?, skin: AnatomyModel?, modifier: Modifier,
    onUnavailable: (String) -> Unit,
) {
    // El recorrido entero tarda unos milisegundos: se mide en otro hilo.
    val frame by produceState<Framing?>(null, source.frameKey) {
        value = withContext(Dispatchers.Default) { Framing(source.framePoints()) }
    }
    Box(modifier, Alignment.Center) {
        val ready = frame
        when {
            ready == null -> CircularProgressIndicator()
            visible -> {
                val now = seconds.floatValue
                AnatomyView(
                    model = source.model,
                    scene = remember(source, now) { source.sceneAt(now) },
                    camera = camera,
                    modifier = Modifier.fillMaxSize(),
                    framePoints = ready.points,
                    description = motionDescription(source.name),
                    embedded = embedded,
                    look = look ?: BodyLook.MUSCLES,
                    skin = skin,
                    head = if (source.showHead) rememberHead() else null,
                    onUnavailable = onUnavailable,
                )
            }
        }
    }
}

/**
 * Vuelve a intentarlo cuando el 3D ha fallado. No sale si reintentar no puede servir: sin OpenGL ES 3.0 el fallo no se
 * arregla solo.
 */
@Composable
internal fun RetryButton(onRetry: () -> Unit) {
    val context = LocalContext.current
    val hopeless = remember(context) { Gles3Probe.check(context).reason != null || AnatomyDebug.forcedNoGles(context) != null }
    if (!hopeless) TextButton(onClick = onRetry) { Text("Reintentar") }
}

/** En lugar del reproductor cuando no se puede dibujar: lo demás de la pantalla sigue igual. */
@Composable
internal fun ClipUnavailable(reason: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Box(modifier) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ANIMATION_UNAVAILABLE, style = MaterialTheme.typography.titleSmall)
                Text(reason, style = MaterialTheme.typography.bodySmall)
                onRetry?.let { RetryButton(it) }
            }
        }
    }
}
