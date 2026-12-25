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
import com.estudiosgym.app.domain.anatomy.sceneAt
import java.util.Locale
import kotlin.math.PI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Velocidad de «Cámara lenta». */
internal const val SLOW_SPEED = 0.5f

/** Como mucho una postura nueva cada tanto (unos 30 cuadros por segundo), y nunca un salto mayor que este tras una pausa larga. */
private const val MIN_STEP_SECONDS = 0.033f
private const val MAX_STEP_SECONDS = 0.1f

/** Lo que lee TalkBack al llegar al 3D de un clip. */
internal fun clipDescription(clip: Clip, name: String = clip.nameEs) = "Animación en 3D: $name. Gira con un dedo, acerca con dos, doble toque para volver a la vista inicial."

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
 * El momento, la pausa, la velocidad y la cámara se conservan al girar la pantalla. Con las animaciones del sistema desactivadas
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
) {
    key(clip.id) { Player(model, clip, name, modifier, embedded, styles, onUnavailable) } // otro clip empieza de cero
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Player(
    model: AnatomyModel, clip: Clip, name: String, modifier: Modifier, embedded: Boolean, styles: Array<PieceStyle>, onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }
    var playing by rememberSaveable { mutableStateOf(!systemAnimationsOff(context)) }
    var slow by rememberSaveable { mutableStateOf(false) }
    // Cambia 30 veces por segundo: aquí no se lee, solo se pasa, para que no se rehaga el reproductor entero cada vez.
    val seconds = rememberSaveable { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) } // hasta que se sepa dónde ha quedado
    // Aquí y no en el cuerpo: al pasar los mandos de abajo al lado el cuerpo cambia de sitio en el árbol y perdería lo guardado.
    val camera = rememberSaveable(saver = CameraSaver) { OrbitCamera(yaw = radians(clip.view.yawDeg), pitch = radians(clip.view.pitchDeg)) }
    val skin = rememberSkin()
    val (look, setLook) = rememberBodyLook()

    val reason = unavailable
    if (reason != null) {
        ClipUnavailable(reason, modifier) { unavailable = null }
        return
    }

    LaunchedEffect(clip, playing && visible, slow) {
        if (!playing || !visible) return@LaunchedEffect
        val speed = if (slow) SLOW_SPEED else 1f
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            val elapsed = (now - last) / 1e9f
            if (elapsed >= MIN_STEP_SECONDS) {
                last = now
                seconds.floatValue = advanceClip(seconds.floatValue, elapsed, speed, clip.periodS)
            }
        }
    }

    BoxWithConstraints(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        val controls = @Composable { area: Modifier ->
            Column(area) {
                TimeBar(seconds, clip.periodS, playing) { playing = false }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { playing = !playing }) { Text(if (playing) "Pausar" else "Reproducir") }
                    FilterChip(selected = slow, onClick = { slow = !slow }, label = { Text("Cámara lenta") })
                }
                // En una línea si caben; en la columna estrecha del lado, o con letra grande, el botón baja.
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    TimeText(seconds, clip.periodS, playing)
                    BodyLookButtons(skin, look, setLook, Modifier.width(LOOK_BUTTONS_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)))
                }
            }
        }
        val body = @Composable { area: Modifier ->
            ClipBody(model, clip, name, camera, seconds, visible, embedded, styles, look, skin.model, area) { unavailable = it; onUnavailable(it) }
        }
        if (controlsBeside(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                body(Modifier.weight(1f).fillMaxSize())
                controls(Modifier.width(CONTROLS_WIDTH))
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
private fun ClipBody(
    model: AnatomyModel, clip: Clip, name: String, camera: OrbitCamera, seconds: FloatState, visible: Boolean, embedded: Boolean, styles: Array<PieceStyle>,
    look: BodyLook, skin: AnatomyModel?, modifier: Modifier,
    onUnavailable: (String) -> Unit,
) {
    // El recorrido entero tarda unos milisegundos: se mide en otro hilo y con otro material, porque medir también lo mueve.
    val frame by produceState<FloatArray?>(null, model, clip) {
        value = withContext(Dispatchers.Default) { clip.framePoints(model.skeleton, clip.scene()) }
    }
    val gear = remember(clip) { clip.scene() }
    Box(modifier, Alignment.Center) {
        val points = frame
        when {
            points == null -> CircularProgressIndicator()
            visible -> {
                val now = seconds.floatValue
                AnatomyView(
                    model = model,
                    scene = remember(model, gear, styles, now) { clip.sceneAt(now, model.skeleton, gear, styles) },
                    camera = camera,
                    modifier = Modifier.fillMaxSize(),
                    framePoints = points,
                    description = clipDescription(clip, name),
                    embedded = embedded,
                    look = look,
                    skin = skin,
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

private fun radians(degrees: Float) = (degrees * PI / 180).toFloat()
