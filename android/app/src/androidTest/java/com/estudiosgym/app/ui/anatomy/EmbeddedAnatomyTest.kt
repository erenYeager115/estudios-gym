package com.estudiosgym.app.ui.anatomy

import android.graphics.Rect
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.Ray
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseClips
import com.estudiosgym.app.ui.theme.EstudiosTheme
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * El 3D dentro de una página que se desplaza (la ficha de un ejercicio): qué gestos son del cuerpo y cuáles de la página, y qué pasa
 * al salir de la vista. Con toques de verdad. Solo en el emulador (ver `AnatomyNavigationTest`).
 */
@RunWith(AndroidJUnit4::class)
class EmbeddedAnatomyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = instrumentation.targetContext.assets
    private val model = parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() })
    private val scroll = ScrollState(0)

    private fun page(content: @Composable () -> Unit, test: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    EstudiosTheme {
                        Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                            Spacer(Modifier.height(200.dp))
                            content()
                            Spacer(Modifier.height(2000.dp))
                        }
                    }
                }
            }
            test(scenario)
        }
    }

    private fun gl(scenario: ActivityScenario<MainActivity>): List<Rect> {
        val found = ArrayList<Rect>()
        fun walk(v: View) {
            if (v is GLSurfaceView) found += Rect().also { r -> val at = IntArray(2); v.getLocationOnScreen(at); r.set(at[0], at[1], at[0] + v.width, at[1] + v.height) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        scenario.onActivity { walk(it.window.decorView) }
        return found
    }

    private fun waitForGl(scenario: ActivityScenario<MainActivity>, count: Int): List<Rect> {
        val limit = SystemClock.uptimeMillis() + 15_000
        var seen = gl(scenario)
        while ((seen.size != count || seen.any { it.isEmpty }) && SystemClock.uptimeMillis() < limit) {
            Thread.sleep(100)
            seen = gl(scenario)
        }
        assertEquals("vistas de OpenGL", count, seen.size)
        Thread.sleep(500) // que se asiente
        return gl(scenario)
    }

    /** Arrastre de uno o más dedos, cada uno de su principio a su final, en pasos pequeños como los de verdad. */
    private fun drag(vararg fingers: Pair<Pair<Float, Float>, Pair<Float, Float>>, hold: Long = 0) {
        val down = SystemClock.uptimeMillis()
        val properties = Array(fingers.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, count: Int, t: Float) {
            val at = Array(count) { i ->
                MotionEvent.PointerCoords().apply {
                    val (a, b) = fingers[i]
                    x = a.first + (b.first - a.first) * t; y = a.second + (b.second - a.second) * t; pressure = 1f; size = 1f
                }
            }
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 1, 0f)
        Thread.sleep(hold)
        for (k in 1 until fingers.size) send(MotionEvent.ACTION_POINTER_DOWN or (k shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), k + 1, 0f)
        for (k in 1..40) { send(MotionEvent.ACTION_MOVE, fingers.size, k / 40f); Thread.sleep(8) }
        Thread.sleep(150) // sin inercia
        for (k in fingers.size - 1 downTo 1) send(MotionEvent.ACTION_POINTER_UP or (k shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), k + 1, 1f)
        send(MotionEvent.ACTION_UP, 1, 1f)
        Thread.sleep(400)
    }

    private fun press(x: Float, y: Float, ms: Long) {
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) Thread.sleep(ms)
        }
    }

    private fun body(embedded: Boolean, onPick: ((Piece?, Ray) -> Unit)? = null, test: (Rect, OrbitCamera) -> Unit) {
        val camera = OrbitCamera()
        page({
            val scene = remember { SceneState(sceneStyles(model, null, null, 0), emptyList(), null) }
            AnatomyView(model, scene, camera, Modifier.fillMaxWidth().height(300.dp), embedded = embedded, onPick = onPick, onUnavailable = {})
        }) { scenario -> test(waitForGl(scenario, 1).single(), camera) }
    }

    @Test fun embeddedVerticalDragsScrollThePage() = body(embedded = true) { r, camera ->
        val yaw = camera.yaw; val pitch = camera.pitch
        val x = r.exactCenterX(); val y = r.exactCenterY()
        drag((x to y + 250) to (x + 40 to y - 250))
        assertTrue("la página no se movió", scroll.value > 200)
        assertEquals(yaw, camera.yaw, 0.02f); assertEquals(pitch, camera.pitch, 0.02f)
    }

    /** Una vez que el giro es del cuerpo lo es hasta levantar el dedo, aunque después baje. */
    @Test fun embeddedHorizontalDragsTurnTheBody() = body(embedded = true) { r, camera ->
        val yaw = camera.yaw
        val x = r.exactCenterX(); val y = r.exactCenterY()
        drag((x - 250 to y + 100) to (x + 250 to y - 150))
        assertEquals("la página se movió", 0, scroll.value)
        assertTrue("el cuerpo no giró", abs(camera.yaw - yaw) > 1f)
    }

    @Test fun embeddedPinchesZoomTheBody() = body(embedded = true) { r, camera ->
        val distance = camera.distance
        val x = r.exactCenterX(); val y = r.exactCenterY()
        drag((x to y - 60) to (x to y - 330), (x to y + 60) to (x to y + 330))
        assertEquals("la página se movió", 0, scroll.value)
        // Android no cuenta el pellizco hasta que los dedos están separados unos 27 mm: del recorrido solo vale el último tercio.
        assertTrue("no se acercó: $distance → ${camera.distance}", camera.distance < distance * 0.8f)
    }

    @Test fun aBodyThatIsNotEmbeddedKeepsEveryGesture() = body(embedded = false) { r, camera ->
        val pitch = camera.pitch
        val x = r.exactCenterX(); val y = r.exactCenterY()
        drag((x to y + 250) to (x to y - 250))
        assertEquals("la página se movió", 0, scroll.value)
        assertTrue("la cámara no subió ni bajó: $pitch → ${camera.pitch}, giro ${camera.yaw}, vista $r", abs(camera.pitch - pitch) > 0.5f)
    }

    /** El dedo quieto más de lo que dura una pulsación larga y después arrastrando: tiene que girar igual. */
    @Test fun holdingStillBeforeDraggingStillTurnsTheBody() = body(embedded = false) { r, camera ->
        val yaw = camera.yaw
        val x = r.exactCenterX(); val y = r.exactCenterY()
        drag((x - 250 to y) to (x + 250 to y), hold = 700)
        assertTrue("el cuerpo no giró", abs(camera.yaw - yaw) > 1f)
    }

    /** Un toque elige un músculo; el dedo quieto más de lo que dura una pulsación larga, no. */
    @Test fun aLongStillPressDoesNotSelect() {
        val picks = AtomicInteger()
        body(embedded = false, onPick = { _, _ -> picks.incrementAndGet() }) { r, _ ->
            press(r.exactCenterX(), r.exactCenterY(), 1200)
            Thread.sleep(2500)
            assertEquals("la pulsación larga eligió", 0, picks.get())
            press(r.exactCenterX(), r.exactCenterY(), 40)
            val limit = SystemClock.uptimeMillis() + 10_000
            while (picks.get() == 0 && SystemClock.uptimeMillis() < limit) Thread.sleep(100)
            assertEquals("el toque no eligió", 1, picks.get())
        }
    }

    /** En una tarjeta de 328 × 300 dp el cuerpo ocupa todo el ancho, y fuera de la vista no queda ninguna vista de OpenGL. */
    @Test fun aClipInACardUsesTheWidthAndLetsGoOffScreen() {
        val clip = parseClips(assets.open("exercise_clips.json").bufferedReader().use { it.readText() }, model.skeleton).first()
        page({ ClipPlayer(model, clip, Modifier.size(328.dp, 300.dp), embedded = true) }) { scenario ->
            val density = instrumentation.targetContext.resources.displayMetrics.density
            val r = waitForGl(scenario, 1).single()
            assertTrue("el cuerpo mide ${r.width() / density} × ${r.height() / density} dp", r.width() > 320 * density && r.height() > 140 * density)
            scenario.onActivity { scroll.dispatchRawDelta(1400 * density) }
            waitForGl(scenario, 0)
            scenario.onActivity { scroll.dispatchRawDelta(-1400 * density) }
            waitForGl(scenario, 1)
        }
    }
}
