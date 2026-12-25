package com.estudiosgym.app.ui.anatomy

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.MOVEMENTS
import com.estudiosgym.app.domain.anatomy.MOVEMENT_CYCLE_SECONDS
import com.estudiosgym.app.domain.anatomy.Movement
import com.estudiosgym.app.domain.anatomy.MovementView
import com.estudiosgym.app.domain.anatomy.MuscleFunction
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.loopT
import com.estudiosgym.app.domain.anatomy.poseAt
import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Aviso de la pestaña «Qué hace» cuando no se puede dibujar (con el motivo debajo): las tarjetas siguen con su texto. */
const val ANIMATION_UNAVAILABLE = "No se puede mostrar la animación."

/** Alto de la animación dentro de cada tarjeta (en horizontal la pantalla es baja: la animación va al lado del texto). */
private val ANIMATION_HEIGHT = 240.dp
private val ANIMATION_HEIGHT_WIDE = 180.dp

/** Como mucho una escena nueva (pose) cada tanto: la animación va a unos 30 cuadros por segundo, no a la frecuencia de la pantalla. */
private const val MIN_STEP_SECONDS = 0.033f

/** Tras volver de segundo plano el reloj no salta más que esto de golpe. */
private const val MAX_FRAME_SECONDS = 0.1f

/** Ángulo de cámara (radianes) de los movimientos vistos desde arriba. */
private const val ABOVE_PITCH = 0.9f

/**
 * `true` si el sistema tiene las animaciones desactivadas (Ajustes › Accesibilidad / opciones de desarrollador:
 * `ANIMATOR_DURATION_SCALE` = 0). Entonces la animación empieza en pausa mostrando la pose final.
 */
internal fun systemAnimationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Cámara de una tarjeta: de lado (derecha del cuerpo), hacia donde está el músculo, o desde arriba. */
internal fun movementCamera(model: AnatomyModel, muscle: Muscle, movement: Movement): OrbitCamera = when (movement.view) {
    MovementView.SIDE -> OrbitCamera(yaw = (-PI / 2).toFloat())
    MovementView.FACING -> OrbitCamera(yaw = facingYaw(model, muscle))
    MovementView.ABOVE -> OrbitCamera(yaw = facingYaw(model, muscle), pitch = ABOVE_PITCH)
}

/**
 * Qué falta para poder dibujar las animaciones: el modelo y las zonas (que cuentan para el encuadre) se leen cada uno por su
 * cuenta.
 */
internal sealed interface DoesState {
    /** Todavía se está leyendo algo. */
    data object Loading : DoesState

    /** No se puede dibujar (sin OpenGL ES 3.0, modelo dañado...): solo texto, con este motivo. */
    class Unavailable(val reason: String, val onRetry: (() -> Unit)? = null) : DoesState

    /** Todo listo. */
    class Ready(val model: AnatomyModel, val zones: List<MuscleZone>) : DoesState
}

/**
 * La pestaña «Qué hace»: una tarjeta por función del músculo con su título, la animación en 3D (esqueleto y músculo,
 * en bucle) y el texto. Solo las tarjetas que se ven tienen su `AnatomyView`; las demás no gastan memoria de GPU.
 */
@Composable
internal fun DoesTab(
    muscle: Muscle,
    info: MuscleInfo,
    state: DoesState,
    wide: Boolean,
    onUnavailable: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // Solo se recalcula cuando cambia el conjunto de tarjetas vivas, no en cada píxel de desplazamiento.
    val live by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val items = layout.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) }
            if (items.isEmpty()) setOf(0) else liveCardIndexes(items, layout.viewportStartOffset, layout.viewportEndOffset)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state is DoesState.Unavailable) {
            item(key = "unavailable") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ANIMATION_UNAVAILABLE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    state.onRetry?.let { TextButton(onClick = it) { Text(RETRY) } }
                }
            }
        }
        itemsIndexed(info.functions, key = { _, f -> f.movement }) { index, function ->
            MovementCard(muscle, info, function, state, wide, index in live, onUnavailable)
        }
    }
}

@Composable
private fun MovementCard(
    muscle: Muscle,
    info: MuscleInfo,
    function: MuscleFunction,
    state: DoesState,
    wide: Boolean,
    live: Boolean,
    onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    val movement = MOVEMENTS[function.movement]
    val animationsOff = remember { systemAnimationsOff(context) }
    var playing by rememberSaveable(muscle, function.movement) { mutableStateOf(!animationsOff) }
    val description = "Animación en 3D del músculo ${muscle.label}: ${function.title}"

    val hasAnimation = state !is DoesState.Unavailable && movement != null
    // Solo este bloque se fusiona en un nodo con la descripción «músculo: función»: el título (encabezado) y el botón siguen siendo nodos propios.
    val animationArea = @Composable { modifier: Modifier ->
        Box(modifier.semantics(mergeDescendants = true) { contentDescription = "${muscle.label}: ${function.title}" }) {
            when {
                state is DoesState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state is DoesState.Ready && movement != null && live -> AnimatedMovementView(
                    state, muscle, info, movement, playing, startAtEnd = animationsOff, description, onUnavailable,
                )
                else -> Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
                ) {}
            }
        }
    }
    val texts = @Composable {
        Text(function.text, style = MaterialTheme.typography.bodyMedium)
        if (state is DoesState.Ready && movement != null) {
            TextButton(onClick = { playing = !playing }) {
                Text(if (playing) "Pausar" else "Reproducir", modifier = Modifier.semantics {
                    contentDescription = (if (playing) "Pausar" else "Reproducir") + " la animación: ${function.title}"
                })
            }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        if (wide && hasAnimation) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                animationArea(Modifier.weight(1f).height(ANIMATION_HEIGHT_WIDE))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(function.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    texts()
                }
            }
        } else {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(function.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                if (hasAnimation) animationArea(Modifier.fillMaxWidth().height(ANIMATION_HEIGHT))
                texts()
            }
        }
    }
}

/** Los puntos que encuadra una tarjeta, ya calculados (`null` = el cuerpo entero). */
private class Framing(val points: FloatArray?)

/**
 * La animación de una tarjeta: un solo `AnatomyView` con su cámara y su encuadre, y un reloj que, mientras `playing`,
 * mueve `t` de 0 a 1 y de vuelta ([loopT], unos 30 cuadros por segundo). La postura solo cambia cuando cambia
 * `t`; la piel la mueve la tarjeta gráfica. Con `startAtEnd` (animaciones del sistema desactivadas) empieza en la pose final.
 */
@Composable
private fun AnimatedMovementView(
    state: DoesState.Ready,
    muscle: Muscle,
    info: MuscleInfo,
    movement: Movement,
    playing: Boolean,
    startAtEnd: Boolean,
    description: String,
    onUnavailable: (String) -> Unit,
) {
    val model = state.model
    val camera = rememberSaveable(muscle, movement.id, saver = CameraSaver) { movementCamera(model, muscle, movement) }
    // El encuadre tarda unos milisegundos: se calcula fuera del hilo principal y la vista 3D se crea cuando ya se sabe.
    val framing by produceState<Framing?>(null, model, muscle, movement, state.zones) {
        value = withContext(Dispatchers.Default) { Framing(movementFramePoints(model, muscle, movement, state.zones)) }
    }
    val styles = remember(model, muscle, info) { muscleSheetStyles(model, muscle, MuscleTab.DOES, info) }

    // Segundos dentro del ciclo (no es estado: lo lee solo el reloj) y el `t` que se dibuja (estado, a ≤ 30 Hz).
    val clock = remember { floatArrayOf(if (startAtEnd) MOVEMENT_CYCLE_SECONDS / 2 else 0f) }
    var t by remember { mutableFloatStateOf(loopT(clock[0])) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        var sinceUpdate = 0f
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1e9f).coerceIn(0f, MAX_FRAME_SECONDS)
                    clock[0] = (clock[0] + dt) % MOVEMENT_CYCLE_SECONDS
                    sinceUpdate += dt
                }
                last = now
                if (sinceUpdate >= MIN_STEP_SECONDS) {
                    sinceUpdate = 0f
                    t = loopT(clock[0])
                }
            }
        }
    }

    val scene = remember(styles, movement, t) { SceneState(styles, emptyList(), poseAt(movement, t)) }
    val ready = framing
    if (ready == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    AnatomyView(
        model = model,
        scene = scene,
        camera = camera,
        modifier = Modifier.fillMaxSize(),
        framePoints = ready.points,
        description = description,
        head = null, // el cráneo real, como en la pestaña «Músculo»
        interactive = false, // las tarjetas solo animan: el arrastre desplaza la lista
        onUnavailable = onUnavailable,
    )
}
