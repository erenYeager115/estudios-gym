package com.estudiosgym.app.ui.anatomy

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * «Acercar» y «Ver entero» en la pantalla de Anatomía, con toques de verdad y leyendo el árbol de accesibilidad.
 * Solo en el emulador (ver `AnatomyNavigationTest`).
 */
@RunWith(AndroidJUnit4::class)
class AnatomyZoomTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var rotated = false

    @After fun putTheScreenBack() {
        if (!rotated) return
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        val found = ArrayList<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) {
            found += node
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        return found
    }

    private fun texts(): List<String> = nodes().flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }

    private fun waitFor(what: String, check: (List<String>) -> Boolean) {
        val limit = SystemClock.uptimeMillis() + 15_000
        var seen = texts()
        while (!check(seen) && SystemClock.uptimeMillis() < limit) {
            Thread.sleep(100)
            seen = texts()
        }
        assertTrue("no se vio: $what. En pantalla: $seen", check(seen))
    }

    private fun click(label: String) {
        var target = nodes().firstOrNull { it.text?.toString() == label }
        assertTrue("no hay «$label» en pantalla", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun body(): Rect {
        val node = nodes().firstOrNull { it.contentDescription?.toString() == BODY_DESCRIPTION }
        assertTrue("no está el cuerpo en 3D", node != null)
        return Rect().also { node!!.getBoundsInScreen(it) }
    }

    /** Espera a que la ventana esté en horizontal (más ancha que alta) o en vertical. */
    private fun waitForWindow(landscape: Boolean) {
        fun window() = Rect().also { instrumentation.uiAutomation.rootInActiveWindow?.getBoundsInScreen(it) }
        val limit = SystemClock.uptimeMillis() + 15_000
        var seen = window()
        while ((seen.isEmpty || (seen.width() > seen.height()) != landscape) && SystemClock.uptimeMillis() < limit) {
            Thread.sleep(100)
            seen = window()
        }
        assertTrue("la ventana no giró (horizontal: $landscape): $seen", !seen.isEmpty && (seen.width() > seen.height()) == landscape)
    }

    /** Los píxeles de la pantalla donde está el cuerpo en 3D. */
    private fun bodyPixels(): IntArray {
        val bounds = body()
        val shot = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        assertTrue("el cuerpo no está en pantalla: $bounds", bounds.intersect(0, 0, shot.width, shot.height))
        return IntArray(bounds.width() * bounds.height()).also {
            shot.getPixels(it, 0, bounds.width(), bounds.left, bounds.top, bounds.width(), bounds.height())
        }
    }

    private fun chooseBiceps() {
        waitFor("pestaña Anatomía") { "Anatomía" in it }
        click("Anatomía")
        waitFor("botón Lista") { "Lista" in it }
        chooseFromList("Bíceps", "Bíceps braquial")
        waitFor("la tarjeta con «Acercar»") { "Acercar" in it && "Ver ficha" in it }
    }

    private fun chooseFromList(search: String, muscle: String) {
        click("Lista")
        waitFor("campo de búsqueda") { "Buscar músculo" in it }
        val field = nodes().first { it.isEditable }
        val text = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, search) }
        assertTrue("no se pudo escribir en la búsqueda", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text))
        waitFor("«$muscle» en la lista") { muscle in it }
        click(muscle)
    }

    private fun tap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
    }

    /**
     * Dos toques seguidos, entregados a la ventana de la actividad con sus propios tiempos. Con `injectInputEvent` no vale: antes
     * de cada ACTION_DOWN y después de cada ACTION_UP espera a que se sincronicen las ventanas (unos 170 ms cada vez en un
     * emulador lento), así que el segundo toque llega más de 300 ms después del primero y ya no es un doble toque.
     */
    private fun doubleTap(scenario: ActivityScenario<MainActivity>, x: Float, y: Float) {
        fun once() = scenario.onActivity { activity ->
            val down = SystemClock.uptimeMillis()
            for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue("no se pudo tocar", activity.dispatchTouchEvent(event))
                event.recycle()
            }
        }
        once()
        Thread.sleep(80) // entre 40 y 300 ms desde el primero
        once()
    }

    /** Dos dedos que se separan en vertical alrededor de (`x`, `y`). */
    private fun pinchOut(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        val properties = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, count: Int, gap: Float) {
            val at = Array(count) { i ->
                MotionEvent.PointerCoords().apply { this.x = x; this.y = y + if (i == 0) -gap else gap; pressure = 1f; size = 1f }
            }
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 1, 60f)
        send(MotionEvent.ACTION_POINTER_DOWN or second, 2, 60f)
        for (k in 1..30) {
            send(MotionEvent.ACTION_MOVE, 2, 60f + 10f * k)
            Thread.sleep(8)
        }
        send(MotionEvent.ACTION_POINTER_UP or second, 2, 360f)
        send(MotionEvent.ACTION_UP, 1, 360f)
    }

    @Test fun focusAndSeeItAllAgainAlsoAfterTurningThePhone() {
        ActivityScenario.launch(MainActivity::class.java).use {
            chooseBiceps()
            click("Acercar")
            waitFor("«Ver entero»") { "Ver entero" in it && "Acercar" !in it }
            rotated = true
            assertTrue(instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90))
            waitForWindow(landscape = true)
            waitFor("en horizontal sigue «Ver entero»") { "Ver entero" in it && "Bíceps braquial" in it }
            assertTrue(instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0))
            waitForWindow(landscape = false)
            waitFor("de vuelta en vertical") { "Ver entero" in it && "Capas" in it }
            click("Ver entero")
            waitFor("otra vez «Acercar»") { "Acercar" in it && "Ver entero" !in it }
        }
    }

    @Test fun aPinchNeitherClosesNorChangesTheSelection() {
        ActivityScenario.launch(MainActivity::class.java).use {
            chooseBiceps()
            Thread.sleep(1500) // que termine el giro
            val bounds = body()
            val before = bodyPixels()
            pinchOut(bounds.exactCenterX(), bounds.exactCenterY())
            Thread.sleep(1000) // más que la espera de un toque suelto
            val after = bodyPixels()
            val changed = before.indices.count { before[it] != after[it] }
            assertTrue("el pellizco no movió la cámara: $changed de ${before.size} píxeles", changed > before.size / 20)
            waitFor("la misma selección") { "Bíceps braquial" in it && "Ver ficha" in it && "Acercar" in it }
        }
    }

    @Test fun choosingAnotherMuscleWhileZoomedGoesStraightToIt() {
        ActivityScenario.launch(MainActivity::class.java).use {
            chooseBiceps()
            click("Acercar")
            waitFor("«Ver entero»") { "Ver entero" in it }
            chooseFromList("Rombo", "Romboides") // lo escrito no debe ser igual al nombre
            waitFor("el romboides ya acercado") { "Romboides" in it && "Ver entero" in it && "Acercar" !in it }
        }
    }

    @Test fun withNothingSelectedTheCardStillOffersSeeingItAllAndADoubleTapForgetsIt() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            chooseBiceps()
            click("Acercar")
            waitFor("«Ver entero»") { "Ver entero" in it }
            Thread.sleep(1000)
            val bounds = body()
            tap(bounds.left + 20f, bounds.top + 20f) // el fondo
            waitFor("sin selección pero acercado") { "Toca un músculo" in it && "Ver entero" in it && "Ver ficha" !in it }
            Thread.sleep(600)
            doubleTap(scenario, bounds.left + 20f, bounds.top + 20f)
            waitFor("el doble toque lo olvida") { "Ver entero" !in it && "Acercar" !in it }
        }
    }
}
