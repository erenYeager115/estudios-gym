package com.estudiosgym.app.ui.anatomy

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.SceneState

/** Radianes de giro por píxel arrastrado. */
private const val RADIANS_PER_PIXEL = 0.005f

/**
 * El cuerpo en 3D: un `GLSurfaceView` (ES 3.0, solo dibuja cuando algo cambia) con arrastre para girar,
 * pellizco para acercar, doble toque para volver a la vista inicial y un toque para elegir una pieza
 * (`onPick(null)` si se toca el fondo). Si el móvil no admite OpenGL ES 3.0 o falla, avisa con
 * `onUnavailable(motivo)` y no dibuja nada.
 *
 * `scene` y `camera` pueden cambiar entre recomposiciones; el modelo es el mismo mientras viva la vista.
 */
@Composable
fun AnatomyView(
    model: AnatomyModel,
    scene: SceneState,
    camera: OrbitCamera,
    modifier: Modifier = Modifier,
    onPick: (Piece?) -> Unit,
    onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    val probe = remember { Gles3Probe.check(context) }
    val currentOnPick by rememberUpdatedState(onPick)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)
    if (probe.reason != null) {
        LaunchedEffect(probe.reason) { currentOnUnavailable(probe.reason) }
        return
    }

    val surface = MaterialTheme.colorScheme.surface
    val glView = remember(model, camera) {
        // Encuadra una sola vez: al girar la pantalla la cámara guardada conserva la vista del usuario.
        if (!camera.isFramed) camera.frame(model.min, model.max)
        createGlView(context, model, camera, probe.depthBits, { currentOnPick(it) }, { currentOnUnavailable(it) })
    }

    // Al pasar a segundo plano el contexto de OpenGL se pierde; al volver el dibujador lo rehace desde el modelo.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.view.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.pauseSafely()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            glView.pauseSafely()
        }
    }

    AndroidView(
        factory = { glView.view },
        modifier = modifier,
        update = {
            glView.renderer.scene = scene
            glView.renderer.background = surface.toRgb()
            glView.view.requestRender()
        },
    )
}

private fun Color.toRgb() = floatArrayOf(red, green, blue)

private class GlView(val view: GLSurfaceView, val renderer: AnatomyRenderer) {
    /** Avisa al dibujador antes de pausar: los eventos en cola se ejecutan antes de que el hilo suelte el contexto. */
    fun pauseSafely() {
        view.queueEvent { renderer.onContextLost() }
        view.onPause()
    }
}

@SuppressLint("ClickableViewAccessibility")
private fun createGlView(
    context: Context,
    model: AnatomyModel,
    camera: OrbitCamera,
    depthBits: Int,
    onPick: (Piece?) -> Unit,
    onUnavailable: (String) -> Unit,
): GlView {
    val view = GLSurfaceView(context)
    var reported = false
    val renderer = AnatomyRenderer(model, camera) { reason ->
        // Llega desde el hilo de OpenGL; el aviso se da una sola vez y en el hilo principal.
        view.post {
            if (!reported) {
                reported = true
                onUnavailable("No se pudo dibujar el cuerpo en 3D: $reason")
            }
        }
    }
    view.setEGLContextClientVersion(3)
    view.setEGLConfigChooser(8, 8, 8, 0, depthBits, 0)
    view.setRenderer(renderer)
    view.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY

    val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (e2.pointerCount > 1) return false // dos dedos es pellizco, no giro
            // Arrastrar a la derecha lleva la cámara a la izquierda; arrastrar hacia abajo la sube.
            camera.rotate(distanceX * RADIANS_PER_PIXEL, -distanceY * RADIANS_PER_PIXEL)
            view.requestRender()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            camera.reset()
            view.requestRender()
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val x = e.x.toInt()
            val y = e.y.toInt()
            // El pase de identificadores corre en el hilo de OpenGL; el resultado vuelve al principal.
            view.queueEvent {
                val piece = renderer.pick(x, y)
                view.post { onPick(piece) }
            }
            return true
        }
    })
    val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            camera.zoom(detector.scaleFactor)
            view.requestRender()
            return true
        }
    })
    scale.isQuickScaleEnabled = false // el doble toque es de reiniciar la vista
    view.setOnTouchListener { _, event ->
        scale.onTouchEvent(event)
        gestures.onTouchEvent(event)
        true
    }
    return GlView(view, renderer)
}
