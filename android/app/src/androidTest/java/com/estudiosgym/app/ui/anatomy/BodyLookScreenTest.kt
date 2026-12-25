package com.estudiosgym.app.ui.anatomy

import android.graphics.Bitmap
import android.graphics.Rect
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseClips
import com.estudiosgym.app.ui.theme.EstudiosTheme
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Los aspectos «Animación» y «Anatomía» con toques de verdad. Deja el aspecto elegido como estaba.
 * Solo en el emulador (ver `AnatomyNavigationTest`).
 */
@RunWith(AndroidJUnit4::class)
class BodyLookScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val badSkin = File(instrumentation.targetContext.filesDir, AnatomyDebug.BAD_SKIN_FLAG)
    private var before = BodyLook.MUSCLES

    @Before
    fun rememberTheLook() {
        before = app.settings.current.bodyLook
        badSkin.delete()
    }

    @After
    fun restore() {
        badSkin.delete()
        choose(before)
    }

    private fun choose(look: BodyLook) = runBlocking { app.settings.update { it.copy(bodyLook = look) } }

    private fun show(content: @Composable () -> Unit, test: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { EstudiosTheme { Surface { content() } } } }
            test(scenario)
        }
    }

    private fun clipScreen(test: (ActivityScenario<MainActivity>) -> Unit) {
        val assets = instrumentation.targetContext.assets
        val model = parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() })
        val clip = parseClips(assets.open("exercise_clips.json").bufferedReader().use { it.readText() }, model.skeleton)
            .first { it.id == "sentadilla-barra" }
        show({ ClipPlayer(model, clip, Modifier.fillMaxWidth().height(520.dp)) }, test)
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        val found = ArrayList<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) {
            found.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        return found
    }

    private fun label(node: AccessibilityNodeInfo) = node.text?.toString() ?: node.contentDescription?.toString()

    private fun labels() = nodes().mapNotNull(::label)

    private fun node(text: String): AccessibilityNodeInfo? = nodes().firstOrNull { label(it) == text }

    private fun waitFor(what: String, check: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + 20_000
        while (!check() && SystemClock.uptimeMillis() < limit) Thread.sleep(100)
        assertTrue("no se vio: $what. En pantalla: ${labels()}", check())
    }

    private fun tap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        Thread.sleep(600)
    }

    private fun tap(text: String) {
        waitFor(text) { node(text) != null }
        val r = Rect().also { node(text)!!.getBoundsInScreen(it) }
        tap(r.exactCenterX(), r.exactCenterY())
    }

    private fun drag(fromX: Float, toX: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, fromX)
        for (k in 1..30) { send(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * k / 30f); Thread.sleep(8) }
        Thread.sleep(150)
        send(MotionEvent.ACTION_UP, toX)
        Thread.sleep(500)
    }

    private fun glViews(scenario: ActivityScenario<MainActivity>): List<View> {
        val found = ArrayList<View>()
        fun walk(v: View) {
            if (v is GLSurfaceView) found += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        scenario.onActivity { walk(it.window.decorView) }
        return found
    }

    private fun body(scenario: ActivityScenario<MainActivity>): Pair<View, Rect> {
        waitFor("el cuerpo") { glViews(scenario).singleOrNull()?.let { it.width > 0 && it.height > 0 } == true }
        Thread.sleep(2500) // que se suban los modelos y se dibuje
        val view = glViews(scenario).single()
        val at = IntArray(2)
        scenario.onActivity { view.getLocationOnScreen(at) }
        return view to Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
    }

    /** Los píxeles del cuerpo tal como se ven en la pantalla. */
    private fun pixels(r: Rect): IntArray {
        Thread.sleep(800)
        val screen = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        return IntArray(r.width() * r.height()).also { screen.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height()) }
    }

    /** Parte de los píxeles que cambian de color de forma apreciable. */
    private fun different(a: IntArray, b: IntArray): Float {
        var count = 0
        for (i in a.indices) {
            var d = 0
            for (shift in intArrayOf(0, 8, 16)) d += abs(((a[i] shr shift) and 0xFF) - ((b[i] shr shift) and 0xFF))
            if (d > 30) count++
        }
        return count.toFloat() / a.size
    }

    /** El naranja de la piel. */
    private fun orange(p: IntArray): Float = p.count {
        val r = (it shr 16) and 0xFF; val g = (it shr 8) and 0xFF; val b = it and 0xFF
        r > 150 && g in 50..150 && b < 80 && r - b > 135 // el coral de los músculos no llega a tanta distancia entre rojo y azul
    }.toFloat() / p.size

    private fun time() = labels().first { Regex("""\d+,\d s de \d+,\d s""").matches(it) }

    @Test
    fun changingTheLookKeepsTheMomentAndTheCamera() {
        choose(BodyLook.MUSCLES)
        clipScreen { scenario ->
            val (view, r) = body(scenario)
            tap("Pausar")
            // Fuera de la vista de partida, para que se note si la cámara vuelve a ella.
            drag(r.exactCenterX() - 200, r.exactCenterX() + 150, r.exactCenterY())
            val moment = time()
            val anatomy = pixels(r)
            assertTrue("con «Anatomía» ya se ve naranja: ${orange(anatomy)}", orange(anatomy) < 0.005f)

            tap("Animación")
            waitFor("la piel") { orange(pixels(r)) > 0.02f }
            assertEquals(moment, time())
            assertEquals(BodyLook.SKIN, app.settings.current.bodyLook)

            tap("Anatomía")
            val again = pixels(r)
            assertEquals(moment, time())
            assertSame("se rehízo la vista", view, glViews(scenario).single())
            val changed = different(anatomy, again)
            assertTrue("no quedó como estaba (momento o cámara): cambia el ${changed * 100} %", changed < 0.005f)
        }
    }

    @Test
    fun theSkinIsStillThereAfterGoingToTheBackground() {
        choose(BodyLook.SKIN)
        clipScreen { scenario ->
            val (_, r) = body(scenario)
            tap("Pausar")
            val first = pixels(r)
            assertTrue("no se ve la piel: ${orange(first)}", orange(first) > 0.02f)
            scenario.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(1500)
            scenario.moveToState(Lifecycle.State.RESUMED)
            val (_, after) = body(scenario)
            val second = pixels(after)
            assertTrue("al volver no se ve igual: cambia el ${different(first, second) * 100} %", different(first, second) < 0.005f)
        }
    }

    @Test
    fun tappingTheBodyInAnimationChoosesTheMuscleBelow() {
        choose(BodyLook.SKIN)
        val viewModel = AnatomyViewModel()
        show({ AnatomyScreen(viewModel, onOpenMuscle = {}, onExercises = {}) }) { scenario ->
            val (_, r) = body(scenario)
            waitFor("el botón") { node("Animación") != null }
            val skin = pixels(r)
            assertTrue("no se ve la piel: ${orange(skin)}", orange(skin) > 0.02f)
            // En el pecho, a un lado del centro.
            tap(r.exactCenterX() + r.width() * 0.06f, r.top + r.height() * 0.27f)
            waitFor("el músculo elegido") { viewModel.state.value.selectedMuscle != null }
            assertEquals(BodyLook.MUSCLES, app.settings.current.bodyLook)
            waitFor("su ficha") { node("Ver ficha") != null }
        }
    }

    /** La cabeza de dibujo animado se toca como el cráneo de siempre. */
    @Test
    fun tappingTheCartoonHeadSaysSkull() {
        choose(BodyLook.MUSCLES)
        val viewModel = AnatomyViewModel()
        show({ AnatomyScreen(viewModel, onOpenMuscle = {}, onExercises = {}) }) { scenario ->
            val (_, r) = body(scenario)
            tap(r.exactCenterX(), r.top + r.height() * 0.07f)
            waitFor("«Cráneo»") { node("Cráneo") != null }
        }
    }

    @Test
    fun withADamagedSkinThereIsNoButtonAndTheMusclesShow() {
        choose(BodyLook.SKIN)
        badSkin.createNewFile()
        clipScreen { scenario ->
            val (_, r) = body(scenario)
            waitFor("los mandos") { node("Pausar") != null }
            assertTrue("salió el botón: ${labels()}", node("Animación") == null && node("Anatomía") == null)
            val seen = pixels(r)
            assertNotNull(seen)
            assertTrue("se ve la piel: ${orange(seen)}", orange(seen) < 0.005f)
        }
        assertEquals("la preferencia no se pierde", BodyLook.SKIN, app.settings.current.bodyLook)
    }
}
