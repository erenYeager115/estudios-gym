package com.estudiosgym.app.ui.anatomy

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.MOVEMENT_CYCLE_SECONDS
import com.estudiosgym.app.domain.anatomy.Movement
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.loopT
import com.estudiosgym.app.domain.anatomy.poseAt
import com.estudiosgym.app.domain.anatomy.sceneAt
import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI

/** Algo que se mueve en bucle y que el reproductor sabe dibujar: el clip de un ejercicio o el movimiento de un músculo. */
interface MotionSource {
    /** El cuerpo que se dibuja. */
    val model: AnatomyModel

    val key: String

    /** Como lo anuncia TalkBack. */
    val name: String

    /** Lo que dura una vuelta, en segundos. */
    val periodS: Float

    /** Si tiene el botón «Animación / Anatomía». */
    val showLook: Boolean

    /** Si en el aspecto Anatomía lleva la cabeza de dibujo. */
    val showHead: Boolean

    /** Mientras esto sea igual, el encuadre ([framePoints]) sirve. */
    val frameKey: Any

    fun newCamera(): OrbitCamera

    /** Los puntos que tienen que caber en todo el recorrido (`null` = el cuerpo entero). Tarda: fuera del hilo principal. */
    fun framePoints(): FloatArray?

    fun sceneAt(seconds: Float): SceneState
}

/** El clip de un ejercicio, con su material. */
class ClipSource(override val model: AnatomyModel, private val clip: Clip, override val name: String, private val styles: Array<PieceStyle>) : MotionSource {
    private val gear = clip.scene()
    override val key get() = clip.id
    override val periodS get() = clip.periodS
    override val showLook = true
    override val showHead = true
    override val frameKey: Any = listOf(model, clip)

    override fun newCamera() = OrbitCamera(yaw = radians(clip.view.yawDeg), pitch = radians(clip.view.pitchDeg))

    // Con otro material: medir el recorrido también lo mueve.
    override fun framePoints(): FloatArray? = clip.framePoints(model.skeleton, clip.scene())

    override fun sceneAt(seconds: Float): SceneState = clip.sceneAt(seconds, model.skeleton, gear, styles)

    private fun radians(degrees: Float) = (degrees * PI / 180).toFloat()
}

/** Un movimiento de «Qué hace»: el músculo sobre los huesos, de la postura inicial a la final y vuelta. */
class MovementSource(
    override val model: AnatomyModel,
    private val muscle: Muscle,
    info: MuscleInfo,
    private val movement: Movement,
    title: String,
    private val zones: List<MuscleZone>,
) : MotionSource {
    private val styles = muscleSheetStyles(model, muscle, MuscleTab.DOES, info)
    override val key get() = movement.id
    override val name = title
    override val periodS = MOVEMENT_CYCLE_SECONDS
    override val showLook = false
    override val showHead = false // el cráneo real, como en la pestaña «Músculo»
    override val frameKey: Any = listOf(model, muscle, movement, zones)

    override fun newCamera() = movementCamera(model, muscle, movement)

    override fun framePoints(): FloatArray? = movementFramePoints(model, muscle, movement, zones)

    override fun sceneAt(seconds: Float) = SceneState(styles, emptyList(), poseAt(movement, loopT(seconds)))
}

/** Por dónde va una animación: cámara, momento, pausa y velocidad. Lo comparten la tarjeta y la pantalla completa. */
class PlaybackState(val camera: OrbitCamera, val seconds: MutableFloatState, playing: Boolean = true, slow: Boolean = false) {
    var playing by mutableStateOf(playing)
    var slow by mutableStateOf(slow)

    companion object {
        val Saver: Saver<PlaybackState, Any> = listSaver(
            save = { listOf(it.camera.snapshot(), it.seconds.floatValue, it.playing, it.slow) },
            restore = {
                PlaybackState(
                    OrbitCamera().apply { restore(it[0] as FloatArray) },
                    mutableFloatStateOf(it[1] as Float),
                    it[2] as Boolean,
                    it[3] as Boolean,
                )
            },
        )
    }
}
