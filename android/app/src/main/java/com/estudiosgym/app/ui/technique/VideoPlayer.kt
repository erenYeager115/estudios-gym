package com.estudiosgym.app.ui.technique

import android.net.Uri
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.io.File

/**
 * Al saltar a un fotograma se pide 1 ms de más: los instantes de los puntos están redondeados hacia
 * abajo, y buscar justo ahí podría mostrar el fotograma anterior.
 */
const val FRAME_SEEK_BIAS_MS = 1L

/**
 * Los decodificadores del emulador («goldfish») fallan con algunos vídeos VP9; se dejan los últimos
 * para que se use antes el de software de Android. En un móvil real no hay ninguno y no cambia nada.
 */
@OptIn(UnstableApi::class)
private val EMULATOR_LAST = MediaCodecSelector { mime, secure, tunneling ->
    MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
        .sortedBy { it.name.contains("goldfish") }
}

/**
 * Un reproductor de [file] que se libera al salir de la composición y se pausa en ON_PAUSE.
 * Empieza en [startMs], en pausa. [onSave] recibe la posición justo antes de liberarlo.
 */
@OptIn(UnstableApi::class)
@Composable
fun rememberReviewPlayer(file: File, startMs: Long, onSave: (Long) -> Unit): ExoPlayer {
    val context = LocalContext.current
    val player = remember(file) {
        // Con el respaldo de decodificadores, si el del dispositivo falla con un vídeo se prueba otro (p. ej. el de software).
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true).setMediaCodecSelector(EMULATOR_LAST)).build().apply {
            setSeekParameters(SeekParameters.EXACT)
            repeatMode = Player.REPEAT_MODE_OFF
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            if (startMs > 0) seekTo(startMs)
            playWhenReady = false
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            onSave(player.currentPosition)
            player.release()
        }
    }
    return player
}

/** La vista del vídeo, sin los controles de Media3 (los pone la pantalla) y con todo el vídeo visible. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setKeepContentOnPlayerReset(true)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                this.player = player
            }
        },
        update = { if (it.player !== player) it.player = player },
        onRelease = { it.player = null },
    )
}
