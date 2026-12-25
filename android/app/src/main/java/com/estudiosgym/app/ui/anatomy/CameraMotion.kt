package com.estudiosgym.app.ui.anatomy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.estudiosgym.app.domain.anatomy.CameraView
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lleva la cámara con suavidad de donde esté a otra vista; solo hay un movimiento a la vez. `scope` debe dar el reloj de
 * cuadros (el de la composición). Con `animationsOff` la coloca en el acto.
 */
class CameraMotion(
    private val scope: CoroutineScope,
    private val camera: OrbitCamera,
    private val animationsOff: () -> Boolean,
) {
    private var job: Job? = null
    private var target: CameraView? = null

    /** Cambia en cada paso: es el `redraw` de `AnatomyView`. */
    var frames by mutableIntStateOf(0)
        private set

    val moving: Boolean get() = job?.isActive == true

    /** Adónde va el movimiento en marcha; `null` si la cámara está quieta. */
    val destination: CameraView? get() = if (moving) target else null

    fun go(to: CameraView, millis: Int = 400) {
        stop()
        if (animationsOff()) {
            camera.moveTo(to)
            frames++
            return
        }
        val from = camera.view()
        target = to
        job = scope.launch {
            Animatable(0f).animateTo(1f, tween(millis, easing = FastOutSlowInEasing)) {
                camera.moveTo(lerp(from, to, value))
                frames++
            }
        }
    }

    /** Para el movimiento y deja la cámara en su destino (al pausar la pantalla, antes de que se guarde su estado). */
    fun finish() {
        val to = destination ?: return
        stop()
        camera.moveTo(to)
        frames++
    }

    /** Deja la cámara donde está; `true` si había algo en marcha. */
    fun stop(): Boolean {
        val was = moving
        job?.cancel()
        job = null
        return was
    }
}
