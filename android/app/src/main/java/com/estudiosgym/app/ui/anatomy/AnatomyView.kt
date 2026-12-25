package com.estudiosgym.app.ui.anatomy

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.estudiosgym.app.BuildConfig
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.anatomy.BodyPose
import com.estudiosgym.app.domain.anatomy.JointAngle
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.Ray
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.bothSides
import com.estudiosgym.app.domain.training.Muscle
import java.io.File

/** Lo que lee TalkBack al llegar al cuerpo en 3D. */
const val BODY_DESCRIPTION = "Cuerpo humano en 3D. Gira con un dedo, acerca con dos. La lista de músculos es otra vía para elegir uno."

/** Radianes de giro por píxel arrastrado. */
private const val RADIANS_PER_PIXEL = 0.005f

/**
 * El cuerpo en 3D: un `GLSurfaceView` (ES 3.0, solo dibuja cuando algo cambia) con arrastre para girar,
 * pellizco para acercar, doble toque para volver a la vista inicial y un toque para elegir una pieza
 * (`onPick` recibe la pieza, `null` si se toca el fondo, y el rayo del toque; con `onPick = null` los toques sueltos no hacen nada, como en la ficha de
 * un músculo). Si el móvil no admite OpenGL ES 3.0 o falla, avisa con
 * `onUnavailable(motivo)` y no dibuja nada.
 *
 * `scene` y `camera` pueden cambiar entre recomposiciones; el modelo es el mismo mientras viva la vista.
 * `redraw` es un contador: al cambiar (p. ej. durante una animación de la cámara hecha desde fuera) se pide un cuadro nuevo.
 * Se encuadra la caja `frameMin`..`frameMax` (por omisión el cuerpo entero) con la proporción real de la
 * vista, también al girar la pantalla; el doble toque vuelve a ese encuadre. Con `framePoints` (x, y, z seguidos, siempre el
 * mismo arreglo) se ajusta a esos puntos en vez de a la caja.
 * `interactive = false` (las tarjetas de «Qué hace», dentro de una lista que se desplaza) no instala ningún gesto: los
 * toques y arrastres pasan a la lista en vez de girar o acercar el cuerpo. `embedded = true`: está dentro de una página que se
 * desplaza y los arrastres verticales de un dedo son de la página (ver [GestureClaim]); si no, todos los gestos son del cuerpo.
 *
 * `look = SKIN` (el aspecto «Animación») dibuja la piel `skin` en lugar de los músculos; sin ella se ven los músculos. Cambiar
 * de aspecto no rehace la vista: ni la cámara ni la postura se mueven. El toque elige siempre sobre los músculos.
 * `onTouch` se llama al apoyar el dedo; si devuelve `true`, ese toque solo ha parado un movimiento y no elige ni reinicia.
 * `onReset` avisa del doble toque. Con dos dedos se acerca hacia donde están y se arrastra la vista.
 * `head` es la cabeza de dibujo animado, que en el aspecto Anatomía sustituye al cráneo y la mandíbula (`null` = los de siempre, como en las fichas de músculo y «Qué hace»).
 */
@Composable
fun AnatomyView(
    model: AnatomyModel,
    scene: SceneState,
    camera: OrbitCamera,
    modifier: Modifier = Modifier,
    redraw: Int = 0,
    frameMin: Vec3 = model.min,
    frameMax: Vec3 = model.max,
    framePoints: FloatArray? = null,
    description: String = BODY_DESCRIPTION,
    interactive: Boolean = true,
    embedded: Boolean = false,
    look: BodyLook = BodyLook.MUSCLES,
    skin: AnatomyModel? = null,
    head: AnatomyModel? = rememberHead(),
    onPick: ((Piece?, Ray) -> Unit)? = null,
    onTouch: () -> Boolean = { false },
    onReset: () -> Unit = {},
    onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    val probe = remember { Gles3Probe.check(context) }
    val currentOnPick by rememberUpdatedState(onPick)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)
    val currentOnTouch by rememberUpdatedState(onTouch)
    val currentOnReset by rememberUpdatedState(onReset)
    val unavailableReason = remember(probe) { probe.reason ?: AnatomyDebug.forcedNoGles(context) ?: AnatomyDebug.forcedUnavailable(context) }
    if (unavailableReason != null) {
        LaunchedEffect(unavailableReason) { currentOnUnavailable(unavailableReason) }
        return
    }

    val surface = MaterialTheme.colorScheme.surface
    val pickable = onPick != null
    val glView = remember(model, camera, frameMin, frameMax, framePoints, pickable, description, interactive, embedded) {
        // El centro no sale del cuerpo ni el ojo entra en él; con `framePoints`, contando todo lo que recorre el movimiento.
        val (low, high) = boundsWith(model, framePoints)
        camera.setBounds(low, high)
        // Encuadra una sola vez: al girar la pantalla la cámara guardada conserva la vista del usuario.
        if (!camera.isFramed) if (framePoints != null) camera.frame(framePoints) else camera.frame(frameMin, frameMax)
        val pick: ((Piece?, Ray) -> Unit)? = if (pickable) { piece, ray -> currentOnPick?.invoke(piece, ray) } else null
        createGlView(
            context, model, camera, frameMin, frameMax, framePoints, description, probe.depthBits, interactive, embedded, pick,
            { currentOnTouch() }, { currentOnReset() }, { currentOnUnavailable(it) },
        )
    }

    // Al pasar a segundo plano el contexto de OpenGL se pierde; al volver el dibujador lo rehace desde el modelo.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.view.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.view.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            glView.view.onPause()
        }
    }

    // Con `key` con las mismas claves que el `remember`: si cambia alguna, `AndroidView` vuelve a llamar a `factory`
    // y se pega la vista nueva (si no, quedaría la vieja pausada y el 3D congelado).
    key(model, camera, frameMin, frameMax, framePoints, pickable, description, interactive, embedded) {
        AndroidView(
            factory = { glView.view },
            modifier = modifier,
            update = {
                @Suppress("UNUSED_EXPRESSION") redraw
                glView.renderer.scene = scene
                glView.renderer.look = look
                glView.renderer.skin = skin
                glView.renderer.head = head
                glView.renderer.background = surface.toRgb()
                glView.view.requestRender()
            },
        )
    }
}

/** La caja del modelo ampliada con los puntos (x, y, z seguidos) que se vayan a encuadrar. */
private fun boundsWith(model: AnatomyModel, points: FloatArray?): Pair<Vec3, Vec3> {
    if (points == null) return model.min to model.max
    val low = floatArrayOf(model.min.x, model.min.y, model.min.z)
    val high = floatArrayOf(model.max.x, model.max.y, model.max.z)
    for (i in points.indices) {
        low[i % 3] = minOf(low[i % 3], points[i])
        high[i % 3] = maxOf(high[i % 3], points[i])
    }
    return Vec3(low[0], low[1], low[2]) to Vec3(high[0], high[1], high[2])
}

private fun Color.toRgb() = floatArrayOf(red, green, blue)

private class GlView(val view: GLSurfaceView, val renderer: AnatomyRenderer)

@SuppressLint("ClickableViewAccessibility")
private fun createGlView(
    context: Context,
    model: AnatomyModel,
    camera: OrbitCamera,
    frameMin: Vec3,
    frameMax: Vec3,
    framePoints: FloatArray?,
    description: String,
    depthBits: Int,
    interactive: Boolean,
    embedded: Boolean,
    onPick: ((Piece?, Ray) -> Unit)?,
    onTouch: () -> Boolean,
    onReset: () -> Unit,
    onUnavailable: (String) -> Unit,
): GlView {
    val view = GLSurfaceView(context)
    // TalkBack no puede girar el cuerpo con gestos: la descripción manda a la lista de músculos.
    // (Va en la vista, no en la semántica de Compose, porque así sí la ve el servicio de accesibilidad.)
    view.contentDescription = description
    var reported = false
    // Llega desde el hilo de OpenGL; el aviso se da una sola vez y en el hilo principal.
    val report = { reason: String ->
        view.post {
            if (!reported) {
                reported = true
                onUnavailable("No se pudo dibujar el cuerpo en 3D: $reason")
            }
        }
        Unit
    }
    val renderer = AnatomyRenderer(
        model, camera, context.resources.displayMetrics.density, linesEnabled = !AnatomyDebug.forcedNoLines(context),
    ) { reason -> report(reason) }
    // Encuadra con la proporción real en cuanto se conoce el tamaño y cada vez que cambia.
    var framedAspect = 0f
    view.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
        val w = right - left
        val h = bottom - top
        if (w > 0 && h > 0) {
            val aspect = w.toFloat() / h
            if (aspect != framedAspect) {
                framedAspect = aspect
                if (framePoints != null) camera.refit(framePoints, aspect) else camera.refit(frameMin, frameMax, aspect)
                (v as GLSurfaceView).requestRender()
            }
        }
    }
    // `SurfaceView` crea su superficie justo antes del siguiente dibujado de la ventana. Si la vista llega tarde a una pantalla
    // quieta (animaciones del sistema desactivadas), ese dibujado no llega nunca y se quedaría en blanco: se pide uno.
    view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { v.post { v.rootView.invalidate() } }
        override fun onViewDetachedFromWindow(v: View) = Unit
    })
    view.setEGLContextClientVersion(3)
    // Selector propio que nunca lanza (el de serie cierra la app si no hay una config de ventana con alfa 0).
    view.setEGLConfigChooser(SafeConfigChooser(depthBits) { report("no hay una configuración gráfica adecuada.") })
    // El dibujador borra sus recursos de OpenGL justo antes de que se destruya cada contexto (al pausar y al salir la vista).
    view.setEGLContextFactory(CleanupContextFactory(renderer::onContextLost))
    view.setRenderer(renderer)
    view.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY

    if (!interactive) return GlView(view, renderer) // sin listener, la vista no se queda con los toques

    val claim = GestureClaim(embedded, ViewConfiguration.get(context).scaledTouchSlop)
    // Si el toque de ahora, o el anterior, solo paró un movimiento de la cámara: no elige ni cuenta para el doble toque.
    var stopped = false
    var stoppedBefore = false
    val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!claim.isBody) return false
            if (e2.pointerCount > 1) {
                // Dos dedos arrastran la vista (y con la escala, abajo, acercan); en NDC la y va hacia arriba.
                camera.pan(-2f * distanceX / view.width, 2f * distanceY / view.height)
            } else {
                // Arrastrar a la derecha lleva la cámara a la izquierda; arrastrar hacia abajo la sube.
                camera.rotate(distanceX * RADIANS_PER_PIXEL, -distanceY * RADIANS_PER_PIXEL)
            }
            view.requestRender()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (stopped || stoppedBefore) return true
            camera.reset()
            onReset()
            view.requestRender()
            return true
        }

        // Se espera a que no llegue un segundo toque: así el doble toque (reiniciar la vista) no cambia la selección.
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            // Sin pulsación larga (abajo), un dedo que se queda quieto mucho rato llega aquí al levantarse: no es un toque.
            if (onPick == null || stopped || e.eventTime - e.downTime > ViewConfiguration.getLongPressTimeout()) return true
            val x = e.x.toInt()
            val y = e.y.toInt()
            // El rayo por el centro de ese píxel, con la cámara de ahora (la que se está viendo).
            val ray = camera.ray(2f * (x + 0.5f) / view.width - 1f, 1f - 2f * (y + 0.5f) / view.height)
            // El pase de identificadores corre en el hilo de OpenGL; el resultado vuelve al principal.
            view.queueEvent {
                val piece = renderer.pick(x, y)
                view.post { onPick(piece, ray) }
            }
            return true
        }
    })
    // Si no, dejar el dedo quieto un momento antes de arrastrar (o ir la pantalla lenta) cuenta como pulsación larga y ya no gira.
    gestures.setIsLongpressEnabled(false)
    val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            camera.zoomAt(detector.scaleFactor, 2f * detector.focusX / view.width - 1f, 1f - 2f * detector.focusY / view.height)
            view.requestRender()
            return true
        }
    })
    scale.isQuickScaleEnabled = false // el doble toque es de reiniciar la vista
    view.setOnTouchListener { v, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            claim.down(event.x, event.y)
            stoppedBefore = stopped
            stopped = onTouch()
        } else {
            claim.move(event.x, event.y, event.pointerCount)
        }
        // Sin esto, lo que contiene la vista se queda el gesto en cuanto le parece un desplazamiento. Dura hasta levantar los dedos.
        if (claim.isBody) v.parent?.requestDisallowInterceptTouchEvent(true)
        scale.onTouchEvent(event)
        gestures.onTouchEvent(event)
        true
    }
    return GlView(view, renderer)
}

/**
 * Solo en compilaciones de depuración: un archivo vacío en la carpeta privada de la app fuerza el fallo
 * para ver la pantalla sin 3D en el emulador. Con `adb -s emulator-5554 shell run-as com.estudiosgym.app
 * touch files/debug_anatomy_no3d` (o `debug_anatomy_bad_model`) se activa y con `rm` se quita.
 * En la versión de release no hace nada.
 */
internal object AnatomyDebug {
    private fun flag(context: Context, name: String) =
        BuildConfig.DEBUG && File(context.filesDir, name).exists()

    /** Motivo de «no hay 3D» forzado, o `null`. */
    fun forcedUnavailable(context: Context): String? =
        if (flag(context, "debug_anatomy_no3d")) "Fallo de OpenGL simulado (solo en depuración)." else null

    /** Como [forcedUnavailable], pero haciendo de móvil sin OpenGL ES 3.0: el fallo que no se arregla reintentando. */
    fun forcedNoGles(context: Context): String? =
        if (flag(context, "debug_anatomy_no_gles")) "Falta de OpenGL ES 3.0 simulada (solo en depuración)." else null

    /** `true` si hay que tratar el modelo como dañado. */
    fun forcedBadModel(context: Context): Boolean = flag(context, "debug_anatomy_bad_model")

    /** `true` si hay que dibujar sin la pasada de líneas, como cuando el móvil no admite su FBO (`debug_anatomy_no_lines`). */
    fun forcedNoLines(context: Context): Boolean = flag(context, NO_LINES_FLAG)

    const val NO_LINES_FLAG = "debug_anatomy_no_lines"

    /** `true` si hay que tratar `skin.bin` como dañado (`debug_anatomy_bad_skin`): sin botón ni cabeza de dibujo. */
    fun forcedBadSkin(context: Context): Boolean = flag(context, BAD_SKIN_FLAG)

    const val BAD_SKIN_FLAG = "debug_anatomy_bad_skin"

    /**
     * Postura fija para ver la piel sin la interfaz de animaciones. Un archivo de texto `debug_anatomy_pose` en la carpeta
     * privada con dónde se aplica (el nombre de un `Muscle`, para su ficha, o `CUERPO`, para la pantalla de Anatomía) y,
     * detrás, ternas `articulación eje grados` (cualquier espacio o salto de línea las separa; el decimal puede ser punto o
     * coma). Una articulación sin lado se mueve a los dos: `CUERPO knee flex 90 hip_R flex 60`. Con
     * `adb -s emulator-5554 shell run-as com.estudiosgym.app sh -c "echo 'BICEPS_BRACHII elbow flex 90' > files/debug_anatomy_pose"`
     * se activa y con `rm files/debug_anatomy_pose` se quita. En la versión de release no existe: `BuildConfig.DEBUG`
     * es falso y ni se mira el archivo.
     */
    fun pose(context: Context, muscle: Muscle?): BodyPose? {
        if (!BuildConfig.DEBUG) return null
        val file = File(context.filesDir, "debug_anatomy_pose")
        if (!file.exists()) return null
        val (target, angles) = parsePose(file.readText()) ?: return null
        return if (target == muscle) bothSides(angles) else null
    }

    /**
     * Lee el texto de `debug_anatomy_pose` (con `null` por músculo si es para el cuerpo entero); `null` si no tiene el formato
     * (músculo conocido o `CUERPO` y ternas completas con grados numéricos).
     */
    fun parsePose(text: String): Pair<Muscle?, List<JointAngle>>? {
        val words = text.trim().split(Regex("\\s+"))
        val muscle = Muscle.entries.firstOrNull { it.name == words.firstOrNull() }
        if (muscle == null && words.firstOrNull() != WHOLE_BODY) return null
        val rest = words.drop(1)
        if (rest.isEmpty() || rest.size % 3 != 0) return null
        val angles = rest.chunked(3).map { (joint, axis, deg) ->
            JointAngle(joint, axis, deg.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() } ?: return null)
        }
        return muscle to angles
    }

    private const val WHOLE_BODY = "CUERPO"
}
