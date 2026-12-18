package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.estudiosgym.app.data.technique.SavedAnalysis
import com.estudiosgym.app.domain.technique.Marker
import com.estudiosgym.app.domain.technique.NO_SCORE
import com.estudiosgym.app.domain.technique.Verdict
import com.estudiosgym.app.domain.technique.TechniqueTexts
import com.estudiosgym.app.ui.components.BackTopBar
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.delay

private const val FOOTER = "Estimación educativa a partir del vídeo; no es consejo médico. Si notas dolor, para y consulta a un profesional."
private const val NO_VIDEO = "El vídeo de este análisis no está en este móvil."

/** «También en la repetición 4.» / «También en las repeticiones 2, 4 y 5.»; `null` si no hay otras. */
fun alsoInRepsText(reps: List<Int>): String? = when (reps.size) {
    0 -> null
    1 -> "También en la repetición ${reps[0]}."
    else -> "También en las repeticiones ${reps.dropLast(1).joinToString(", ")} y ${reps.last()}."
}

/** El fallo de mayor severidad (si empatan, el primero en el vídeo): lo que más conviene corregir. */
fun firstToFix(markers: List<Marker>): Marker? =
    markers.filter { it.verdict == Verdict.FAULT }.sortedBy { it.timeMs }.maxByOrNull { it.severity }

/** Lo mejor del análisis: el primer acierto marcado. */
fun bestThing(markers: List<Marker>): Marker? =
    markers.filter { it.verdict == Verdict.GOOD }.minByOrNull { it.timeMs }

/** Aviso de los tramos mal vistos, o `null` si se vio todo. */
fun unseenWarning(unseenFraction: Float): String? {
    if (unseenFraction <= 0f) return null
    val percent = ceil(unseenFraction * 100).toInt().coerceIn(1, 100)
    return "En un $percent % de las repeticiones el cuerpo no se vio bien; esos tramos no se puntúan."
}

/** Repaso del análisis: vídeo con esqueleto y marcas, comentario de la marca actual y resumen. */
@Composable
fun ReviewScreen(viewModel: ReviewViewModel, texts: TechniqueTexts, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val analysis = state.analysis
    val name = analysis?.let { texts.exercises[it.summary.exerciseId]?.name ?: it.summary.exerciseId } ?: "Repaso"
    Scaffold(
        topBar = {
            BackTopBar(name, onBack, actions = {
                if (analysis != null) {
                    val plain = analysis.summary.score != NO_SCORE && analysis.summary.reliable
                    Text(
                        scoreLabel(analysis.summary.score, analysis.summary.reliable).replaceFirstChar { it.uppercase() },
                        style = if (plain) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                }
            })
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Text(
                    FOOTER,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                analysis == null -> Text("Este análisis ya no existe.", Modifier.padding(16.dp))
                !state.hasVideo -> NoVideoReview(analysis, texts)
                else -> VideoReview(viewModel, state, analysis, texts)
            }
        }
    }
}

/** Sin copia del vídeo: solo el resumen y la lista de marcas. */
@Composable
private fun NoVideoReview(analysis: SavedAnalysis, texts: TechniqueTexts) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(NO_VIDEO, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Summary(analysis, texts)
        HorizontalDivider()
        if (analysis.markers.isEmpty()) {
            Text("No hay marcas en este análisis.", style = MaterialTheme.typography.bodyMedium)
        }
        analysis.markers.forEach { MarkerDetail(it, texts) }
    }
}

@Composable
private fun VideoReview(vm: ReviewViewModel, state: ReviewState, analysis: SavedAnalysis, texts: TechniqueTexts) {
    val videoFile = analysis.videoFile ?: return
    val player = rememberReviewPlayer(videoFile, state.positionMs, vm::savePosition)
    val track = state.track
    val times = track?.timesMs ?: LongArray(0)

    var positionMs by remember(player) { mutableLongStateOf(state.positionMs) }
    var isPlaying by remember(player) { mutableStateOf(false) }
    var failed by remember(player) { mutableStateOf(false) }
    var videoAspect by remember(player) { mutableFloatStateOf(0f) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                vm.onPlaying(playing)
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    val w = size.width * size.pixelWidthHeightRatio
                    videoAspect = if (size.unappliedRotationDegrees % 180 == 0) w / size.height else size.height / w
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Sigue la posición del reproductor en cada fotograma de pantalla.
    LaunchedEffect(player) {
        while (true) {
            val now = player.currentPosition
            if (now != positionMs) positionMs = now
            if (player.isPlaying) vm.onPosition(now)
            delay(16)
        }
    }

    // Órdenes de saltar (marca, línea de tiempo, fotograma): se pausa en el instante pedido.
    LaunchedEffect(state.seek) {
        val request = state.seek ?: return@LaunchedEffect
        player.pause()
        player.seekTo(request.timeMs + FRAME_SEEK_BIAS_MS)
        positionMs = request.timeMs + FRAME_SEEK_BIAS_MS
        vm.seekHandled(request.token)
    }

    val duration = analysis.summary.durationMs.takeIf { it > 0 } ?: player.duration.takeIf { it > 0 } ?: 1L
    val frameIdx = if (track != null) frameIndexAt(positionMs, times) else -1
    val points = if (track != null && frameIdx >= 0) track.points[frameIdx] else null
    val aspect = when {
        track != null && track.width > 0 && track.height > 0 -> track.width.toFloat() / track.height
        videoAspect > 0f -> videoAspect
        else -> 16f / 9f
    }

    fun step(forward: Boolean) {
        if (times.isEmpty()) {
            vm.seekTo((positionMs + if (forward) 33 else -33).coerceIn(0, duration))
            return
        }
        val i = frameIndexAt(positionMs, times)
        val target = if (forward) times[min(i + 1, times.size - 1)]
        else if (positionMs > times[i] + FRAME_SEEK_BIAS_MS) times[i] else times[maxOf(i - 1, 0)]
        vm.seekTo(target)
    }

    val video: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.background(Color.Black)) {
            VideoSurface(player, Modifier.fillMaxSize())
            if (state.skeletonVisible && track != null) {
                SkeletonOverlay(points, analysis.side, aspect, Modifier.fillMaxSize())
            }
            if (failed) {
                Text(
                    "No se puede reproducir este vídeo.",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
            }
        }
    }
    val controls: @Composable () -> Unit = {
        Controls(
            playing = isPlaying,
            skeletonVisible = state.skeletonVisible,
            hasSkeleton = track != null,
            onStart = { vm.seekTo(0) },
            onPreviousMarker = vm::previous,
            onPreviousFrame = { step(false) },
            onPlayPause = {
                if (isPlaying) player.pause() else {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    player.play()
                }
            },
            onNextFrame = { step(true) },
            onNextMarker = vm::next,
            onToggleSkeleton = vm::toggleSkeleton,
        )
    }
    val timeline: @Composable () -> Unit = {
        Timeline(
            markers = analysis.markers,
            durationMs = duration,
            positionMs = positionMs,
            selected = state.currentMarker,
            onSeek = vm::seekTo,
            onMarker = vm::select,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    val panel: @Composable (Modifier) -> Unit = { mod ->
        Column(mod.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val current = state.currentMarker?.let { analysis.markers.getOrNull(it) }
            if (current != null) MarkerDetail(current, texts)
            else Text(
                if (analysis.markers.isEmpty()) "No hay marcas en este análisis." else "Toca una marca de la línea de tiempo o usa las flechas para ver el comentario.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Summary(analysis, texts)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            // Horizontal: vídeo a la izquierda, panel a la derecha.
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1.3f).fillMaxHeight()) {
                    video(Modifier.weight(1f).fillMaxWidth())
                    controls()
                    timeline()
                }
                panel(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val videoHeight = min(maxWidth.value / aspect, maxHeight.value * 0.45f).dp
            Column(Modifier.fillMaxSize()) {
                video(Modifier.fillMaxWidth().height(videoHeight))
                controls()
                timeline()
                panel(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Controls(
    playing: Boolean,
    skeletonVisible: Boolean,
    hasSkeleton: Boolean,
    onStart: () -> Unit,
    onPreviousMarker: () -> Unit,
    onPreviousFrame: () -> Unit,
    onPlayPause: () -> Unit,
    onNextFrame: () -> Unit,
    onNextMarker: () -> Unit,
    onToggleSkeleton: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ControlButton(Icons.Filled.FirstPage, "Ir al principio", onStart)
        ControlButton(Icons.Filled.SkipPrevious, "Marca anterior", onPreviousMarker)
        ControlButton(Icons.Filled.NavigateBefore, "Fotograma anterior", onPreviousFrame)
        ControlButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pausar" else "Reproducir", onPlayPause)
        ControlButton(Icons.Filled.NavigateNext, "Fotograma siguiente", onNextFrame)
        ControlButton(Icons.Filled.SkipNext, "Marca siguiente", onNextMarker)
        if (hasSkeleton) {
            ControlButton(
                if (skeletonVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                if (skeletonVisible) "Ocultar el esqueleto" else "Mostrar el esqueleto",
                onToggleSkeleton,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.weight(1f)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(28.dp))
    }
}

/** El comentario de una marca: repetición, título, qué pasa, qué hacer y otras repeticiones. */
@Composable
private fun MarkerDetail(marker: Marker, texts: TechniqueTexts) {
    val text = texts.findings[marker.code]
    val good = marker.verdict == Verdict.GOOD
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Rep ${marker.rep}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            (if (good) "✓ " else "✗ ") + (text?.title ?: marker.code),
            style = MaterialTheme.typography.titleMedium,
            color = if (good) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
        )
        if (text != null) {
            Text(text.detail, style = MaterialTheme.typography.bodyMedium)
            Text("Qué hacer: ${text.fix}", style = MaterialTheme.typography.bodyMedium)
        }
        alsoInRepsText(marker.alsoInReps)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Nota, repeticiones, lo mejor, lo que más conviene corregir y el aviso de tramos mal vistos. */
@Composable
private fun Summary(analysis: SavedAnalysis, texts: TechniqueTexts) {
    val s = analysis.summary
    fun title(m: Marker) = texts.findings[m.code]?.title ?: m.code
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Resumen", style = MaterialTheme.typography.titleMedium)
        Text(
            if (s.score == NO_SCORE) "Sin nota: no se vio lo suficiente" else "Nota: ${s.score}/10" + if (s.reliable) "" else " (poco fiable)",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        if (s.score == NO_SCORE) {
            Text("En más de la mitad de las repeticiones no se vio bien el cuerpo, así que no se puntúa. Se muestran las marcas que sí se vieron.", style = MaterialTheme.typography.bodyMedium)
        } else if (!s.reliable) {
            Text("El ángulo o la visibilidad no eran buenos: toma la nota con cuidado.", style = MaterialTheme.typography.bodyMedium)
        }
        Text(if (s.repCount == 1) "1 repetición" else "${s.repCount} repeticiones", style = MaterialTheme.typography.bodyMedium)
        Text("Lo mejor: " + (bestThing(analysis.markers)?.let(::title) ?: "ningún acierto marcado"), style = MaterialTheme.typography.bodyMedium)
        Text("Lo que más conviene corregir: " + (firstToFix(analysis.markers)?.let(::title) ?: "ningún fallo claro"), style = MaterialTheme.typography.bodyMedium)
        unseenWarning(analysis.unseenFraction)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
