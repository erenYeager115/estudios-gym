package com.estudiosgym.app.ui.anatomy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.App
import com.estudiosgym.app.domain.anatomy.AnatomyFormatException
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Guarda la cámara al girar la pantalla para que el cuerpo siga como el usuario lo dejó. */
internal val CameraSaver = Saver<OrbitCamera, FloatArray>(
    save = { it.snapshot() },
    restore = { OrbitCamera().also { camera -> camera.restore(it) } },
)

private val LAYER_LABELS = listOf("Superficial", "Intermedia", "Profunda")

/** Altura fija de la tarjeta de selección: así elegir o quitar un músculo no cambia el tamaño del 3D. */
private val CARD_HEIGHT = 76.dp

/**
 * Pantalla de Anatomía: el cuerpo en 3D con Frente/Espalda, Capas, Esqueleto y Lista. Si no hay 3D
 * (móvil sin OpenGL ES 3.0, fallo al dibujar o modelo dañado) avisa y deja solo la lista, que abre las fichas.
 */
@Composable
fun AnatomyScreen(viewModel: AnatomyViewModel, onOpenMuscle: (Muscle) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val loaded by produceState<Result<AnatomyModel>?>(null) { value = app.anatomy.model() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }

    val forcedBadModel = remember(context) { AnatomyDebug.forcedBadModel(context) }
    val result = loaded?.let {
        if (forcedBadModel) Result.failure(AnatomyFormatException("modelo dañado simulado (solo en depuración)")) else it
    }
    val failure = when {
        result == null -> null
        result.isFailure -> "No se pudo cargar el modelo 3D: ${result.exceptionOrNull()?.message ?: "error desconocido"}."
        else -> unavailable
    }

    when {
        result == null -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator()
        }
        failure != null -> NoBody(failure, onOpenMuscle)
        else -> Body(result.getOrThrow(), viewModel, state, onOpenMuscle, onUnavailable = { unavailable = it })
    }
}

/** Sin 3D: el aviso y la lista, que sigue abriendo las fichas. */
@Composable
private fun NoBody(reason: String, onOpenMuscle: (Muscle) -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No se puede mostrar el cuerpo en 3D", style = MaterialTheme.typography.titleMedium)
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                Text("La lista de músculos y sus fichas siguen funcionando.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        MuscleList(onSelect = onOpenMuscle, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Body(
    model: AnatomyModel,
    viewModel: AnatomyViewModel,
    state: AnatomyUiState,
    onOpenMuscle: (Muscle) -> Unit,
    onUnavailable: (String) -> Unit,
) {
    val camera = rememberSaveable(saver = CameraSaver) { OrbitCamera() }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var redraw by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val turning = remember { arrayOfNulls<Job>(1) }

    /** Gira la cámara hasta `yaw` por el lado corto, animado. */
    fun turnTo(yaw: Float) {
        turning[0]?.cancel()
        turning[0] = scope.launch {
            val twoPi = (2 * PI).toFloat()
            var delta = (yaw - camera.yaw) % twoPi
            if (delta > PI) delta -= twoPi
            if (delta < -PI) delta += twoPi
            var done = 0f
            Animatable(0f).animateTo(1f, tween(450, easing = FastOutSlowInEasing)) {
                camera.rotate(delta * value - done, 0f)
                done = delta * value
                redraw++
            }
        }
    }

    val selectedPiece = state.selectedPieceIndex?.let { model.pieces.getOrNull(it) }
    val scene = remember(model, state) {
        SceneState(sceneStyles(model, state.selectedMuscle, selectedPiece, state.visibleFromLayer, state.skeleton))
    }

    val controls = @Composable { landscape: Boolean ->
        Controls(
            skeletonChip = landscape,
            layer = state.visibleFromLayer,
            skeleton = state.skeleton,
            onFront = { turnTo(0f) },
            onBack = { turnTo(PI.toFloat()) },
            onList = { sheetOpen = true },
            onLayer = viewModel::setLayer,
            onSkeleton = viewModel::setSkeleton,
        )
    }
    val card = @Composable {
        SelectionCard(model, state, onOpenMuscle)
    }
    val body = @Composable { modifier: Modifier, chipOverBody: Boolean ->
        Box(modifier) {
            AnatomyView(
                model = model,
                scene = scene,
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                redraw = redraw,
                onPick = viewModel::pick,
                onUnavailable = onUnavailable,
            )
            // En vertical el interruptor va sobre el hueco que deja el cuerpo, para no robarle alto.
            if (chipOverBody) SkeletonChip(state.skeleton, viewModel::setSkeleton, Modifier.align(Alignment.TopStart))
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
        if (maxWidth > maxHeight) {
            // Horizontal: el cuerpo ocupa el alto entero (con la atribución debajo) y los controles van en una columna al lado.
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxSize().padding(start = 12.dp)) {
                    body(Modifier.weight(1f).fillMaxWidth(), false)
                    BodyCredits(Modifier.padding(vertical = 4.dp))
                }
                Column(
                    Modifier.width(360.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    controls(true)
                    card()
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(4.dp))
                controls(false)
                body(Modifier.weight(1f).fillMaxWidth(), true)
                card()
                BodyCredits(Modifier.padding(bottom = 8.dp))
            }
        }
    }

    if (sheetOpen) {
        MuscleListSheet(
            onDismiss = { sheetOpen = false },
            onSelect = { muscle ->
                viewModel.selectFromList(muscle, model)
                sheetOpen = false
                turnTo(facingYaw(model, muscle))
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(
    layer: Int,
    skeleton: Boolean,
    onFront: () -> Unit,
    onBack: () -> Unit,
    onList: () -> Unit,
    onLayer: (Int) -> Unit,
    onSkeleton: (Boolean) -> Unit,
    skeletonChip: Boolean,
) {
    val tight = PaddingValues(horizontal = 14.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onFront, contentPadding = tight) { Text("Frente") }
            OutlinedButton(onClick = onBack, contentPadding = tight) { Text("Espalda") }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = onList, contentPadding = tight) {
                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, Modifier.padding(end = 6.dp))
                Text("Lista")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Capas", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                LAYER_LABELS.forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = layer == i,
                        onClick = { onLayer(i) },
                        shape = SegmentedButtonDefaults.itemShape(i, LAYER_LABELS.size),
                        icon = {}, // sin la marca: en pantallas estrechas no cabe junto al texto
                        label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }
        if (skeletonChip) SkeletonChip(skeleton, onSkeleton)
    }
}

@Composable
private fun SkeletonChip(skeleton: Boolean, onSkeleton: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = skeleton,
        onClick = { onSkeleton(!skeleton) },
        label = { Text("Esqueleto") },
        leadingIcon = if (skeleton) {
            { Icon(Icons.Filled.Check, contentDescription = null) }
        } else null,
        modifier = modifier,
    )
}

/** Nombre del músculo o pieza elegida y «Ver ficha» si es de los 27; sin selección, una pista. */
@Composable
private fun SelectionCard(model: AnatomyModel, state: AnatomyUiState, onOpenMuscle: (Muscle) -> Unit) {
    val muscle = state.selectedMuscle
    val piece = state.selectedPieceIndex?.let { model.pieces.getOrNull(it) }
    val title: String
    val detail: String
    when {
        muscle != null -> {
            title = muscle.label
            detail = muscle.group.label + if (model.piecesOf(muscle).any { it.generated }) " · forma aproximada" else ""
        }
        piece != null -> {
            title = piece.nameEs
            detail = if (piece.kind == PieceKind.BONE) "Hueso · sin ficha" else "Músculo que la app no incluye · sin ficha"
        }
        else -> {
            title = "Toca un músculo"
            detail = "Gira con un dedo, acerca con dos. Doble toque: vista inicial."
        }
    }
    Card(Modifier.fillMaxWidth().heightIn(min = CARD_HEIGHT)) {
        // Ancho completo y alto mínimo, no fillMaxSize: en vertical la tarjeta se mide antes que el cuerpo (que lleva
        // weight) y con fillMaxSize se quedaría todo el alto libre. El mínimo va aquí porque la Card no lo pasa a su contenido.
        Row(
            Modifier.fillMaxWidth().heightIn(min = CARD_HEIGHT).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (muscle != null) {
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onOpenMuscle(muscle) }) { Text("Ver ficha") }
            }
        }
    }
}
