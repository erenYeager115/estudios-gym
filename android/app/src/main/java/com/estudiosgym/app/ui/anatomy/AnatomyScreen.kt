package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.ui.components.fitScale
import com.estudiosgym.app.ui.components.scaled
import com.estudiosgym.app.App
import com.estudiosgym.app.domain.anatomy.AnatomyFormatException
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.anatomy.CameraView
import com.estudiosgym.app.domain.anatomy.focusBox
import com.estudiosgym.app.domain.anatomy.focusYaw
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.lookAfterPick
import com.estudiosgym.app.domain.anatomy.shownLook
import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI

/** Guarda la cámara al girar la pantalla para que el cuerpo siga como el usuario lo dejó. */
internal val CameraSaver = Saver<OrbitCamera, FloatArray>(
    save = { it.snapshot() },
    restore = { OrbitCamera().also { camera -> camera.restore(it) } },
)

/** El ancho de la columna de controles en horizontal. */
private val LANDSCAPE_COLUMN = 360.dp

private val LAYER_LABELS = listOf("Superficial", "Intermedia", "Profunda")

/**
 * Pantalla de Anatomía: el cuerpo en 3D con Frente/Espalda, Capas, Lista y los aspectos «Animación» y «Anatomía». En el
 * aspecto Animación las capas se desactivan, y tocar el cuerpo o elegir en la lista pasa al aspecto Anatomía. Si no hay 3D
 * (móvil sin OpenGL ES 3.0, fallo al dibujar o modelo dañado) avisa y deja solo la lista, que abre las fichas.
 */
@Composable
fun AnatomyScreen(viewModel: AnatomyViewModel, onOpenMuscle: (Muscle) -> Unit, onExercises: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    var attempt by remember { mutableIntStateOf(0) } // cambia con «Reintentar»
    val loaded by produceState<Result<AnatomyModel>?>(null, attempt) {
        value = null
        value = app.anatomy.model()
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }

    val forcedBadModel = remember(context, attempt) { AnatomyDebug.forcedBadModel(context) }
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
        failure != null -> NoBody(failure, onOpenMuscle, onExercises, onRetry = {
            unavailable = null
            if (result?.isFailure == true) attempt++ // con el modelo ya cargado solo hay que volver a dibujar
        })
        else -> Body(result.getOrThrow(), viewModel, state, onOpenMuscle, onExercises, onUnavailable = { unavailable = it })
    }
}

/** Sin 3D: el aviso y la lista, que sigue abriendo las fichas. */
@Composable
private fun NoBody(reason: String, onOpenMuscle: (Muscle) -> Unit, onExercises: () -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No se puede mostrar el cuerpo en 3D", style = MaterialTheme.typography.titleMedium)
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                Text("La lista de músculos y sus fichas siguen funcionando.", style = MaterialTheme.typography.bodyMedium)
                RetryButton(onRetry)
            }
        }
        OutlinedButton(onClick = onExercises, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Ejercicios") }
        MuscleList(onSelect = onOpenMuscle, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Body(
    model: AnatomyModel,
    viewModel: AnatomyViewModel,
    state: AnatomyUiState,
    onOpenMuscle: (Muscle) -> Unit,
    onExercises: () -> Unit,
    onUnavailable: (String) -> Unit,
) {
    val camera = rememberSaveable(saver = CameraSaver) { OrbitCamera() }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val motion = remember(camera) { CameraMotion(scope, camera) { systemAnimationsOff(context) } }
    // Al girar el móvil a mitad de un movimiento la cámara se guarda ya en su destino.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { motion.finish() }
    // Qué se acercó con «Acercar» (ver `focusKey`); el doble toque lo borra.
    var focusedOn by rememberSaveable { mutableStateOf<String?>(null) }

    /** La vista a la que va la cámara: la de ahora, o el destino si está en movimiento. */
    fun heading() = motion.destination ?: camera.view()

    /** Gira la cámara hasta `yaw` por el lado corto, alrededor de lo que se esté mirando. */
    fun turnTo(yaw: Float) {
        val now = heading()
        motion.go(CameraView(yaw, now.pitch, now.distance, now.target))
    }

    val skin = rememberSkin()
    val (look, setLook) = rememberBodyLook()
    val shown = shownLook(look, skin.model)

    val selectedPiece = state.selectedPieceIndex?.let { model.pieces.getOrNull(it) }
    // Solo en depuración: una postura fija desde un archivo (ver `AnatomyDebug.pose`). En release es siempre `null`.
    val pose = remember(model) { AnatomyDebug.pose(context, null) }
    val scene = remember(model, state, pose) {
        SceneState(sceneStyles(model, state.selectedMuscle, selectedPiece, state.visibleFromLayer), animation = pose)
    }

    val controls = @Composable {
        Controls(
            layer = state.visibleFromLayer,
            onFront = { turnTo(0f) },
            onBack = { turnTo(PI.toFloat()) },
            onList = { sheetOpen = true },
            onExercises = onExercises,
            onLayer = viewModel::setLayer,
            layersEnabled = shown != BodyLook.SKIN,
            lookButtons = { BodyLookButtons(skin, look, setLook, Modifier.fillMaxWidth()) },
        )
    }
    val selectedKey = focusKey(model, state, selectedPiece)
    val focused = focusedOn != null && (selectedKey == null || selectedKey == focusedOn)

    /** Encuadra un músculo o una pieza suelta desde su lado visible y apunta qué quedó acercado (`key`). */
    fun focusOn(muscle: Muscle?, side: Side?, piece: Piece?, key: String?) {
        val (min, max) = focusBox(model, muscle, side, piece) ?: return
        val facing = muscle?.let { facingYaw(model, it) } ?: facingYaw(model, piece ?: return)
        motion.go(camera.viewOf(min, max, focusYaw(facing, heading().yaw), camera.homeView().pitch))
        focusedOn = key
    }

    fun zoomIn() = focusOn(state.selectedMuscle, state.selectedSide, selectedPiece, selectedKey)

    /** Vuelve a la distancia y al centro de la vista inicial sin deshacer el giro. */
    fun zoomOut() {
        val home = camera.homeView()
        val now = heading()
        motion.go(CameraView(now.yaw, now.pitch, home.distance, home.target))
        focusedOn = null
    }

    val zoom: Pair<String, () -> Unit>? = when {
        focused -> "Ver entero" to ::zoomOut
        selectedKey != null -> "Acercar" to ::zoomIn
        else -> null
    }
    val card = @Composable { size: CardSize ->
        SelectionCard(model, state, size, zoom, onOpenMuscle)
    }
    val body = @Composable { modifier: Modifier, embedded: Boolean ->
        Box(modifier) {
            AnatomyView(
                model = model,
                scene = scene,
                camera = camera,
                modifier = Modifier.fillMaxSize(),
                redraw = motion.frames,
                embedded = embedded,
                look = look,
                skin = skin.model,
                onPick = { piece, _ ->
                    viewModel.pick(piece)
                    val next = lookAfterPick(shown, piece)
                    if (next != shown) setLook(next)
                },
                onTouch = motion::stop,
                onReset = {
                    motion.stop()
                    focusedOn = null
                },
                onUnavailable = onUnavailable,
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
        val screenWidth = maxWidth
        if (maxWidth > maxHeight) {
            // Horizontal: el cuerpo ocupa el alto entero (con la atribución debajo) y los controles van en una columna al lado.
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxSize().padding(start = 12.dp)) {
                    body(Modifier.weight(1f).fillMaxWidth(), false)
                    BodyCredits(Modifier.padding(vertical = 4.dp))
                }
                Column(
                    Modifier.width(LANDSCAPE_COLUMN).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    controls()
                    card(cardSize(screenWidth, LANDSCAPE_COLUMN - 24.dp))
                }
            }
        } else {
            // Con letra muy grande o pantalla baja no cabe todo: la página entera se desplaza y el cuerpo tiene un alto fijo.
            var controlsHeight by remember { mutableIntStateOf(0) }
            var creditsHeight by remember { mutableIntStateOf(0) }
            // El alto de la tarjeta sale de su texto más largo, no de la selección: elegir un músculo no cambia de modo.
            val size = cardSize(screenWidth, screenWidth - 24.dp)
            val scrolls = with(LocalDensity.current) {
                pageMustScroll(maxHeight.value, controlsHeight.toDp().value, size.height.value, creditsHeight.toDp().value)
            }
            val page = rememberScrollState()
            Column(
                Modifier.fillMaxSize().then(if (scrolls) Modifier.verticalScroll(page) else Modifier).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.onSizeChanged { controlsHeight = it.height }) { controls() }
                val bodySize = if (scrolls) Modifier.height(SCROLLING_BODY_HEIGHT) else Modifier.weight(1f)
                // Hasta saber lo que ocupa el resto no se crea la vista 3D: así no se crea en un modo para rehacerla en el otro.
                if (controlsHeight > 0 && creditsHeight > 0) body(bodySize.fillMaxWidth(), scrolls) else Spacer(bodySize)
                card(size)
                // Sin desplazar la página, los créditos se limitan y se leen desplazando: si no, se comerían el cuerpo.
                val creditsBox = if (scrolls) Modifier else Modifier.heightIn(max = CREDITS_MAX_HEIGHT).verticalScroll(rememberScrollState())
                BodyCredits(Modifier.padding(bottom = 8.dp).then(creditsBox).onSizeChanged { creditsHeight = it.height })
            }
        }
    }

    if (sheetOpen) {
        MuscleListSheet(
            onDismiss = { sheetOpen = false },
            onSelect = { muscle ->
                viewModel.selectFromList(muscle, model)
                // Como al tocar: con la piel dañada o cargando ya se ven los músculos y la preferencia se queda como está.
                if (shown != BodyLook.MUSCLES) setLook(BodyLook.MUSCLES)
                sheetOpen = false
                // Estando acercado se va directo al nuevo; si no, solo se gira hacia él.
                val choice = listChoice(model, camera, muscle, heading(), focused = focusedOn != null)
                motion.go(choice.view)
                if (choice.focuses) focusedOn = focusKey(model, AnatomyUiState(selectedMuscle = muscle), null)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Controls(
    layer: Int,
    onFront: () -> Unit,
    onBack: () -> Unit,
    onList: () -> Unit,
    onExercises: () -> Unit,
    onLayer: (Int) -> Unit,
    layersEnabled: Boolean,
    lookButtons: @Composable () -> Unit,
) {
    val tight = PaddingValues(horizontal = 10.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // En una línea a letra normal; con letra grande los de la derecha bajan a otra, pegados a la derecha.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onFront, contentPadding = tight) { Text("Frente") }
                OutlinedButton(onClick = onBack, contentPadding = tight) { Text("Espalda") }
            }
            // El peso hace que ocupe lo que quede de su línea: así se alinea a la derecha también cuando baja.
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OutlinedButton(onClick = onExercises, contentPadding = tight) { Text("Ejercicios") }
                FilledTonalButton(onClick = onList, contentPadding = tight) { Text("Lista") }
            }
        }
        lookButtons()
        LayerSelector(layer, onLayer, layersEnabled)
    }
}

/**
 * «Capas» con sus tres botones en una línea. Si con la letra grande no caben los nombres enteros, «Capas» pasa a su propia
 * línea y, si aún así no caben, la letra de los botones encoge lo justo: nunca se cortan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayerSelector(layer: Int, onLayer: (Int) -> Unit, enabled: Boolean) {
    val style = MaterialTheme.typography.labelMedium
    val titleStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val padding = 4.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = LAYER_LABELS.maxOf { measurer.measure(it, style).size.width }
        val title = measurer.measure("Capas", titleStyle).size.width
        val spare = with(LocalDensity.current) { (padding * 2 + 2.dp).toPx() } // relleno y borde de cada botón
        val full = constraints.maxWidth.toFloat()
        val inline = widest <= (full - title - with(LocalDensity.current) { 8.dp.toPx() }) / LAYER_LABELS.size - spare
        val shrink = if (inline) 1f else fitScale(widest.toFloat(), full / LAYER_LABELS.size - spare)
        val buttons = @Composable { modifier: Modifier ->
            SingleChoiceSegmentedButtonRow(modifier) {
                LAYER_LABELS.forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = layer == i,
                        onClick = { onLayer(i) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(i, LAYER_LABELS.size),
                        icon = {}, // sin la marca: en pantallas estrechas no cabe junto al texto
                        contentPadding = PaddingValues(horizontal = padding),
                        label = { Text(label, maxLines = 1, softWrap = false, style = style.scaled(shrink)) },
                    )
                }
            }
        }
        if (inline) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Capas", style = titleStyle)
                buttons(Modifier.weight(1f))
            }
        } else {
            Column {
                Text("Capas", style = titleStyle)
                buttons(Modifier.fillMaxWidth())
            }
        }
    }
}

/** Cómo se dibuja la tarjeta de selección: su alto y si los botones van en línea propia. */
private class CardSize(val height: Dp, val buttonsBelow: Boolean)

/** El relleno a los lados de los botones de la tarjeta. */
private val CARD_BUTTON_PADDING = 10.dp

/** Lo que ocupa la tarjeta de un ancho dado, en una pantalla de `screenWidth`, con la letra de ahora. */
@Composable
private fun cardSize(screenWidth: Dp, width: Dp): CardSize {
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return with(density) {
        val below = cardButtonsBelow(screenWidth.value, density.fontScale)
        val buttons = if (below) {
            // Los dos botones más anchos que pueden salir juntos; si no caben en una línea, van en dos.
            val widths = listOf("Ver entero", "Ver ficha").sumOf {
                maxOf(58f, measurer.measure(it, type.labelLarge).size.width.toDp().value + 2 * CARD_BUTTON_PADDING.value).toDouble()
            }
            val rows = if (widths + 8 <= width.value - 32) 1 else 2
            rows * maxOf(48f, type.labelLarge.lineHeight.toDp().value + 16f)
        } else {
            0f
        }
        CardSize(selectionCardHeight(type.titleMedium.lineHeight.toDp().value, type.bodySmall.lineHeight.toDp().value, buttons).dp, below)
    }
}

/**
 * Nombre del músculo o pieza elegida, «Acercar» o «Ver entero» (`zoom`) y «Ver ficha» si es de los 27; sin selección, una
 * pista.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionCard(
    model: AnatomyModel,
    state: AnatomyUiState,
    size: CardSize,
    zoom: Pair<String, () -> Unit>?,
    onOpenMuscle: (Muscle) -> Unit,
) {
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
    val hasButtons = zoom != null || muscle != null
    val buttons = @Composable {
        val padding = PaddingValues(horizontal = CARD_BUTTON_PADDING)
        if (zoom != null) FilledTonalButton(onClick = zoom.second, contentPadding = padding) { Text(zoom.first) }
        if (muscle != null) Button(onClick = { onOpenMuscle(muscle) }, contentPadding = padding) { Text("Ver ficha") }
    }
    Card(Modifier.fillMaxWidth().heightIn(min = size.height)) {
        // Ancho completo y alto mínimo, no fillMaxSize: en vertical la tarjeta se mide antes que el cuerpo (que lleva
        // weight) y con fillMaxSize se quedaría todo el alto libre. El mínimo va aquí porque la Card no lo pasa a su contenido.
        Column(
            Modifier.fillMaxWidth().heightIn(min = size.height).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (hasButtons) 2 else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!size.buttonsBelow) buttons()
            }
            if (size.buttonsBelow && hasButtons) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { buttons() }
            }
        }
    }
}
