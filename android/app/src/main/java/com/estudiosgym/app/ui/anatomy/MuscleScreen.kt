package com.estudiosgym.app.ui.anatomy

import android.content.res.Configuration
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.App
import com.estudiosgym.app.domain.anatomy.AnatomyFormatException
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.ZoneKind
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.components.BackTopBar
import java.util.WeakHashMap

/** Texto al pie de todas las fichas. */
const val EDUCATIONAL_NOTE = "Información educativa, no es consejo médico"

/** Lo que lee TalkBack al llegar al músculo en 3D. */
private const val MUSCLE_DESCRIPTION = "Músculo en 3D sobre los huesos. Gira con un dedo, acerca con dos, doble toque para volver a la vista inicial."

private val EMPTY_INFO = MuscleInfo("", emptyList(), emptyList(), emptyList(), null)

private fun FloatArray.toColor() = Color(this[0], this[1], this[2])

/**
 * Ficha de un músculo con cuatro pestañas (Músculo, Qué hace, Trabaja con, Ejercicios) y, encima de ellas,
 * el músculo en 3D sobre los huesos del lado derecho (girable; doble toque vuelve al encuadre). Los textos,
 * las zonas y el modelo se leen cada uno por su cuenta: si falla uno se avisa y los demás siguen
 * funcionando. Sin 3D (`render3d = false`, móvil sin OpenGL ES 3.0, fallo al dibujar o modelo dañado)
 * las pestañas funcionan igual y avisan. `onMuscle` abre la ficha de otro músculo (los chips de «Trabaja
 * con») y `onExercise` la ficha de un ejercicio.
 */
@Composable
fun MuscleScreen(
    muscle: Muscle,
    app: App,
    render3d: Boolean = true,
    onBack: () -> Unit,
    onMuscle: (Muscle) -> Unit,
    onExercise: (String) -> Unit,
) {
    val context = LocalContext.current
    val infoResult by produceState<Result<Map<Muscle, MuscleInfo>>?>(null, app) { value = app.anatomy.muscleInfo() }
    val zonesResult by produceState<Result<Map<Muscle, List<MuscleZone>>>?>(null, app) { value = app.anatomy.zones() }
    // El modelo (lo más pesado) solo se lee si hay que dibujarlo.
    var attempt by rememberSaveable { mutableIntStateOf(0) } // cambia con «Reintentar»
    val modelResult by produceState<Result<AnatomyModel>?>(null, app, render3d, attempt) {
        value = null
        value = if (render3d) app.anatomy.model() else null
    }
    var unavailable by rememberSaveable { mutableStateOf<String?>(null) }
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = MuscleTab.entries[tabIndex.coerceIn(0, MuscleTab.entries.size - 1)]

    // La cámara vive aquí (no en `Muscle3D`) para que girar el músculo se conserve al visitar «Qué hace», donde el 3D de arriba no está.
    val camera = rememberSaveable(muscle, saver = CameraSaver) { OrbitCamera() }

    // Aquí arriba para que lo escrito y la posición se conserven al cambiar de pestaña, girar o volver de una ficha.
    var exerciseQuery by rememberSaveable(muscle) { mutableStateOf("") }
    val exerciseList = rememberLazyListState()
    // Con el teclado abierto se quitan el 3D, la cabecera y el pie: si no, no se ven los resultados. La cámara se guarda aquí.
    val typing = tab == MuscleTab.EXERCISES && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val short = typing && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    ResizeForKeyboard()
    val info: MuscleInfo? = infoResult?.getOrNull()?.get(muscle)
    val zones: List<MuscleZone> = zonesResult?.getOrNull()?.get(muscle).orEmpty()

    // Estado del 3D: qué mostrar en su sitio.
    val forcedBadModel = remember(context, attempt) { AnatomyDebug.forcedBadModel(context) }
    val model = modelResult?.let {
        if (forcedBadModel) Result.failure(AnatomyFormatException("modelo dañado simulado (solo en depuración)")) else it
    }
    val no3d: String? = when {
        !render3d -> "El 3D está desactivado en esta pantalla."
        model?.isFailure == true -> "No se pudo cargar el modelo 3D: ${model.exceptionOrNull()?.message ?: "error desconocido"}."
        else -> unavailable
    }
    // Se espera a tener también zonas y textos: así el encuadre (que cuenta las zonas) no cambia con la vista ya creada.
    val loading3d = no3d == null && (model == null || infoResult == null || zonesResult == null)

    // Con el 3D desactivado en la pantalla no hay nada que reintentar.
    val retry: (() -> Unit)? = if (!render3d) null else ({
        unavailable = null
        if (model?.isFailure == true) attempt++ // con el modelo ya cargado solo hay que volver a dibujar
    })

    // «Qué hace» tiene un 3D por tarjeta: el de arriba se quita en esa pestaña (así no hay dos vistas de OpenGL a la vez).
    val doesState: DoesState = when {
        no3d != null -> DoesState.Unavailable(no3d, retry)
        loading3d -> DoesState.Loading
        else -> DoesState.Ready(model!!.getOrThrow(), zones)
    }
    val showTop3d = tab != MuscleTab.DOES

    // En horizontal y escribiendo tampoco caben la barra de arriba ni las pestañas.
    Scaffold(topBar = { if (!short) BackTopBar(muscle.label, onBack) }) { padding ->
        // Apaisado o no se decide con el alto sin teclado: si cambiara al abrirlo, el buscador perdería el foco.
        BoxWithConstraints(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            val header = @Composable { Header(muscle, info) }
            val view3d = @Composable { modifier: Modifier ->
                Box(modifier) {
                    when {
                        no3d != null -> Unavailable3D(no3d, retry)
                        loading3d -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        else -> Muscle3D(
                            model = model!!.getOrThrow(),
                            muscle = muscle,
                            camera = camera,
                            tab = tab,
                            info = info ?: EMPTY_INFO,
                            zones = zones,
                            approximate = info?.approximateNote != null,
                            onUnavailable = { unavailable = it },
                        )
                    }
                }
            }
            val tabs = @Composable {
                PaneTabs(tab) { tabIndex = it.ordinal }
            }
            val wide = maxWidth > maxHeight
            val content = @Composable { modifier: Modifier ->
                Column(modifier) {
                    if (tab == MuscleTab.DOES && info != null) {
                        DoesTab(muscle, info, doesState, wide, { unavailable = it }, Modifier.weight(1f).fillMaxWidth())
                    } else if (tab == MuscleTab.EXERCISES) {
                        MuscleExercisesTab(
                            muscle, app.exercises, exerciseQuery, { exerciseQuery = it }, exerciseList, onExercise,
                            Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else {
                        Column(Modifier.weight(1f).verticalScroll(key(tab) { rememberScrollState() }).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (tab) {
                                MuscleTab.MUSCLE -> MuscleTabContent(info, infoResult, zones, zonesResult)
                                MuscleTab.DOES -> InfoProblem(infoResult)
                                MuscleTab.WORKS_WITH -> WorksWithTabContent(info, infoResult, no3d == null, onMuscle)
                                MuscleTab.EXERCISES -> Unit
                            }
                        }
                    }
                    if (!typing) Text(
                        EDUCATIONAL_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (wide) {
                // Horizontal: el 3D a un lado y cabecera, pestañas y texto al otro.
                Row(Modifier.fillMaxSize().imePadding()) {
                    if (showTop3d && !typing) view3d(Modifier.weight(1f).fillMaxSize().padding(start = 12.dp, bottom = 8.dp))
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        if (showTop3d && !typing) header() // en «Qué hace» la pantalla horizontal es baja: sin cabecera caben más tarjetas
                        if (!typing) tabs()
                        content(Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().imePadding()) {
                    if (!typing) header()
                    // Sin 3D el aviso ocupa solo lo que mide y el texto gana el resto del alto.
                    if (showTop3d && !typing) view3d((if (no3d != null) Modifier else Modifier.weight(0.9f)).fillMaxWidth().padding(horizontal = 12.dp))
                    tabs()
                    content(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Uno por ventana; las claves débiles no retienen las ventanas ya cerradas. */
private val softInputHolds = WeakHashMap<Window, SoftInputHold>()

/**
 * Mientras la pantalla está a la vista (ficha de músculo o biblioteca), el teclado avisa de su alto en vez de desplazar la ventana (en Android 8 a 10 es la
 * única forma de saberlo). Al salir se deja como estaba.
 */
@Composable
internal fun ResizeForKeyboard() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        @Suppress("DEPRECATION")
        val hold = softInputHolds.getOrPut(window) { SoftInputHold(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        val target = object : SoftInputWindow {
            override var softInputMode: Int
                get() = window.attributes.softInputMode
                set(value) { window.attributes = window.attributes.apply { softInputMode = value } }
        }
        hold.enter(target)
        onDispose { hold.leave(target) }
    }
}

/** Grupo del músculo y, si ya se leyó, la frase que lo resume. */
@Composable
private fun Header(muscle: Muscle, info: MuscleInfo?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(muscle.group.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (info != null) Text(info.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaneTabs(selected: MuscleTab, onSelect: (MuscleTab) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selected.ordinal) {
        MuscleTab.entries.forEach { tab ->
            // Contenido propio en vez de `text`: sin el margen de 16 dp por lado «Trabaja con» cabe en una pantalla estrecha.
            Tab(selected = tab == selected, onClick = { onSelect(tab) }) {
                Text(
                    tab.label,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (tab == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                )
            }
        }
    }
}

/** El músculo en 3D: cámara propia (se conserva al girar la pantalla) encuadrada sobre el músculo. */
@Composable
private fun Muscle3D(
    model: AnatomyModel,
    muscle: Muscle,
    camera: OrbitCamera,
    tab: MuscleTab,
    info: MuscleInfo,
    zones: List<MuscleZone>,
    approximate: Boolean,
    onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    // Solo en depuración: una pose fija desde un archivo (ver `AnatomyDebug.pose`). En release es siempre `null`.
    val animation = remember(model, muscle) { AnatomyDebug.pose(context, muscle) }
    // Un dorsal o un glúteo se ven desde la espalda: la vista inicial (y el doble toque) miran hacia donde está el músculo.
    // (Hasta que se encuadra por primera vez; después la cámara conserva lo que hizo el usuario.)
    remember(camera, model, muscle) { camera.setHomeOrientation(facingYaw(model, muscle)) }
    val box = remember(model, muscle, zones, animation != null) {
        // Con pose el músculo se mueve fuera de su caja de reposo: se deja más aire alrededor.
        sheetFrameBox(model, muscle, zones)?.let { if (animation != null) widenBox(it, 0.6f) else it }
    }
    // Las zonas solo se ven en la pestaña «Músculo», donde está la leyenda. La lista es siempre la misma instancia.
    val shownZones = if (tab == MuscleTab.MUSCLE) zones else emptyList()
    val scene = remember(model, muscle, tab, info, shownZones, animation) {
        SceneState(muscleSheetStyles(model, muscle, tab, info), shownZones, animation)
    }
    Box(Modifier.fillMaxSize()) {
        AnatomyView(
            model = model,
            scene = scene,
            camera = camera,
            modifier = Modifier.fillMaxSize(),
            frameMin = box?.first ?: model.min,
            frameMax = box?.second ?: model.max,
            description = MUSCLE_DESCRIPTION,
            head = null, // el cráneo real: la cabeza de dibujo tapa dónde se agarran los músculos
            onUnavailable = onUnavailable,
        )
        if (approximate) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
            ) {
                Text("Forma aproximada", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

/** Sustituye al 3D cuando no se puede dibujar: avisa y recuerda que lo demás funciona. */
@Composable
private fun Unavailable3D(reason: String, onRetry: (() -> Unit)?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("No se puede mostrar el músculo en 3D", style = MaterialTheme.typography.titleSmall)
            Text(reason, style = MaterialTheme.typography.bodySmall)
            Text("Las pestañas siguen funcionando.", style = MaterialTheme.typography.bodySmall)
            onRetry?.let { RetryButton(it) }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(12.dp).background(color, CircleShape))
}

@Composable
private fun Subtitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

/** Aviso cuando los textos no se pudieron leer o están cargando. */
@Composable
private fun InfoProblem(infoResult: Result<Map<Muscle, MuscleInfo>>?) {
    if (infoResult == null) {
        CircularProgressIndicator()
    } else {
        Text(
            "No se pudieron cargar los textos de este músculo: ${infoResult.exceptionOrNull()?.message ?: "falta su ficha"}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

// --- Pestaña Músculo ---

@Composable
private fun MuscleTabContent(
    info: MuscleInfo?,
    infoResult: Result<Map<Muscle, MuscleInfo>>?,
    zones: List<MuscleZone>,
    zonesResult: Result<Map<Muscle, List<MuscleZone>>>?,
) {
    if (info == null) InfoProblem(infoResult)
    info?.approximateNote?.let { note ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
        }
    }
    Subtitle("Dónde se une al hueso")
    when {
        zonesResult == null -> CircularProgressIndicator()
        zonesResult.isFailure -> Text(
            "No se pudieron cargar las zonas de unión: ${zonesResult.exceptionOrNull()?.message ?: "error desconocido"}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        zones.isEmpty() -> Text("Este músculo no tiene zonas de unión en el catálogo.", style = MaterialTheme.typography.bodyMedium)
        else -> {
            for (kind in ZoneKind.entries) {
                val ofKind = zones.filter { it.kind == kind }
                if (ofKind.isEmpty()) continue
                val color = ZoneColors.of(kind).toColor()
                Subtitle(if (kind == ZoneKind.ORIGIN) "Origen" else "Inserción")
                ofKind.forEach { zone ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Dot(color)
                        Text(zone.labelEs, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

// --- Pestaña Trabaja con ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorksWithTabContent(info: MuscleInfo?, infoResult: Result<Map<Muscle, MuscleInfo>>?, has3d: Boolean, onMuscle: (Muscle) -> Unit) {
    if (info == null) {
        InfoProblem(infoResult)
        return
    }
    if (has3d) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(PieceColors.SELECTED.toColor())
            Text("Este músculo, en el cuerpo en 3D", style = MaterialTheme.typography.bodySmall)
        }
    }
    val groups = listOf(
        Triple("Sinergistas", "Le ayudan a hacer el movimiento.", info.synergists to PieceColors.SYNERGIST),
        Triple("Antagonistas", "Hacen el movimiento contrario.", info.antagonists to PieceColors.ANTAGONIST),
    )
    for ((title, text, pair) in groups) {
        val (list, color) = pair
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(color.toColor())
            Subtitle(title)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (list.isEmpty()) {
            Text("—", style = MaterialTheme.typography.bodyMedium)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEach { other ->
                    AssistChip(onClick = { onMuscle(other) }, label = { Text(other.label) })
                }
            }
        }
    }
}
