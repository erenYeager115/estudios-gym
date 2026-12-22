package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Vec3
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
internal fun clipDescription(clip: Clip) = "Animación en 3D: ${clip.nameEs}. Gira con un dedo, acerca con dos, doble toque para volver a la vista inicial."

/** El segundo del clip que toca después de `elapsed` segundos de reloj. */
internal fun advanceClip(seconds: Float, elapsed: Float, speed: Float, period: Float): Float =
    (seconds + elapsed.coerceIn(0f, MAX_STEP_SECONDS) * speed) % period

/** «0,8 s de 3,2 s». */
internal fun clipTimeLabel(seconds: Float, period: Float): String = "%.1f s de %.1f s".format(Locale.forLanguageTag("es"), seconds, period)

/**
 * Reproductor de un clip: el cuerpo y el material en 3D (se gira y se acerca con los dedos), pausa, cámara lenta y una barra de
 * tiempo que abarca la repetición entera (ida y vuelta). Sirve en cualquier pantalla con **alto limitado** (`modifier`): en una lista que
 * se desplaza hay que darle un alto. `styles` permite resaltar músculos.
 *
 * El momento, la pausa, la velocidad y la cámara se conservan al girar la pantalla. Con las animaciones del sistema desactivadas
 * empieza en pausa. Fuera de la vista (desplazado o en segundo plano) no calcula ni dibuja. Si no hay 3D, en su sitio sale un aviso.
 */
@Composable
fun ClipPlayer(
    model: AnatomyModel,
    clip: Clip,
    modifier: Modifier = Modifier,
    styles: Array<PieceStyle> = remember(model) { sceneStyles(model, null, null, 0) },
) {
    key(clip.id) { Player(model, clip, modifier, styles) } // otro clip empieza de cero
}

@Composable
private fun Player(model: AnatomyModel, clip: Clip, modifier: Modifier, styles: Array<PieceStyle>) {
    val context = LocalContext.current
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }
    var playing by rememberSaveable { mutableStateOf(!systemAnimationsOff(context)) }
    var slow by rememberSaveable { mutableStateOf(false) }
    var seconds by rememberSaveable { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(true) }

    val reason = unavailable
    if (reason != null) {
        ClipUnavailable(reason, modifier)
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
                seconds = advanceClip(seconds, elapsed, speed, clip.periodS)
            }
        }
    }

    BoxWithConstraints(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        val controls = @Composable { area: Modifier ->
            Column(area) {
                val time = clipTimeLabel(seconds, clip.periodS)
                Slider(
                    value = seconds.coerceIn(0f, clip.periodS),
                    // Mover la barra para la animación: si no, se escaparía del dedo.
                    onValueChange = { playing = false; seconds = it },
                    valueRange = 0f..clip.periodS,
                    modifier = Modifier.semantics { contentDescription = "Momento de la animación"; stateDescription = time },
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { playing = !playing }) { Text(if (playing) "Pausar" else "Reproducir") }
                    FilterChip(selected = slow, onClick = { slow = !slow }, label = { Text("Cámara lenta") })
                }
                Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val body = @Composable { area: Modifier -> ClipBody(model, clip, seconds, styles, area) { unavailable = it } }
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                body(Modifier.weight(1f).fillMaxSize())
                controls(Modifier.width(280.dp))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                body(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ClipBody(
    model: AnatomyModel, clip: Clip, seconds: Float, styles: Array<PieceStyle>, modifier: Modifier, onUnavailable: (String) -> Unit,
) {
    val camera = rememberSaveable(saver = CameraSaver) { OrbitCamera(yaw = radians(clip.view.yawDeg), pitch = radians(clip.view.pitchDeg)) }
    // El recorrido entero tarda unos milisegundos: se mide en otro hilo y con otro material, porque medir también lo mueve.
    val frame by produceState<Pair<Vec3, Vec3>?>(null, model, clip) {
        value = withContext(Dispatchers.Default) { clip.bounds(model.skeleton, clip.scene()) }
    }
    val gear = remember(clip) { clip.scene() }
    val scene = remember(model, gear, styles, seconds) { clip.sceneAt(seconds, model.skeleton, gear, styles) }
    Box(modifier, Alignment.Center) {
        val box = frame
        if (box == null) CircularProgressIndicator()
        else AnatomyView(
            model = model,
            scene = scene,
            camera = camera,
            modifier = Modifier.fillMaxSize(),
            frameMin = box.first,
            frameMax = box.second,
            description = clipDescription(clip),
            onUnavailable = onUnavailable,
        )
    }
}

/** En lugar del reproductor cuando no se puede dibujar: lo demás de la pantalla sigue igual. */
@Composable
internal fun ClipUnavailable(reason: String, modifier: Modifier = Modifier) {
    Box(modifier) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ANIMATION_UNAVAILABLE, style = MaterialTheme.typography.titleSmall)
                Text(reason, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun radians(degrees: Float) = (degrees * PI / 180).toFloat()
