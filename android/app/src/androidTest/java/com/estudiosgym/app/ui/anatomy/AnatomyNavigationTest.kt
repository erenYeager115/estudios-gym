package com.estudiosgym.app.ui.anatomy

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Recorrido completo desde la pestaña Anatomía: «Lista» → «Bíceps braquial» → «Ver ficha» → ficha → atrás.
 * Lee el árbol de accesibilidad (sin librerías de pruebas de Compose). Solo en el emulador:
 * `connectedDebugAndroidTest` desinstala la app y borraría los datos de un móvil real.
 */
@RunWith(AndroidJUnit4::class)
class AnatomyNavigationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun visibleTexts(): List<String> {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return emptyList()
        val found = ArrayList<String>()
        fun walk(node: AccessibilityNodeInfo) {
            node.text?.toString()?.let(found::add)
            node.contentDescription?.toString()?.let(found::add)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        walk(root)
        return found
    }

    private fun waitFor(what: String, check: (List<String>) -> Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        var texts = visibleTexts()
        while (!check(texts) && System.currentTimeMillis() < limit) {
            Thread.sleep(100)
            texts = visibleTexts()
        }
        assertTrue("no se vio: $what. En pantalla: $texts", check(texts))
    }

    private fun findNode(label: String): AccessibilityNodeInfo? {
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.text?.toString() == label) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
    }

    /** Toca el elemento con ese texto (o su primer ascendente tocable). */
    private fun click(label: String) {
        var target = findNode(label)
        assertTrue("no hay «$label» en pantalla", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    /** Escribe en el campo de búsqueda de la lista (la lista es perezosa: «Bíceps braquial» no está a la vista sin filtrar). */
    private fun search(text: String) {
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isEditable) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        val field = instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        assertTrue("no hay campo de búsqueda", field != null)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        assertTrue("no se pudo escribir en la búsqueda", field!!.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
    }

    @Test fun listToBicepsFichaAndBack() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("pestaña Anatomía") { "Anatomía" in it }
            click("Anatomía")
            waitFor("botón Lista") { "Lista" in it }
            assertFalse("el interruptor «Esqueleto» ya no existe", visibleTexts().any { "Esqueleto" in it })
            click("Lista")
            waitFor("campo de búsqueda") { "Buscar músculo" in it }
            search("Bíceps")
            waitFor("«Bíceps braquial» en la lista") { "Bíceps braquial" in it }
            click("Bíceps braquial")
            waitFor("«Ver ficha» del músculo elegido") { "Ver ficha" in it }
            click("Ver ficha")
            waitFor("ficha de Bíceps braquial con sus pestañas") { texts ->
                "Bíceps braquial" in texts && MuscleTab.entries.all { tab -> tab.label in texts } && "Ver ficha" !in texts
            }
            assertTrue("el gesto atrás no se pudo enviar", instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            waitFor("vuelta a la pantalla de Anatomía") { "Lista" in it && "Ver ficha" in it }
        }
    }

    private val noLinesFlag = File(instrumentation.targetContext.filesDir, AnatomyDebug.NO_LINES_FLAG)

    @After fun removeFlag() {
        noLinesFlag.delete()
    }

    /** Dónde está el cuerpo en 3D en la pantalla. */
    private fun bodyBounds(): Rect? {
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.contentDescription?.toString() == BODY_DESCRIPTION) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)?.let { Rect().also(it::getBoundsInScreen) }
    }

    /** Píxeles de músculo (rojizos) y de tinta de las líneas (pardo oscuro casi gris) dentro del cuerpo en 3D. */
    private fun musclesAndInk(): Pair<Int, Int> {
        val bounds = bodyBounds() ?: return 0 to 0
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: return 0 to 0
        val copy = shot.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        if (!bounds.intersect(0, 0, copy.width, copy.height)) return 0 to 0
        val pixels = IntArray(bounds.width() * bounds.height())
        copy.getPixels(pixels, 0, bounds.width(), bounds.left, bounds.top, bounds.width(), bounds.height())
        var muscle = 0
        var ink = 0
        for (c in pixels) {
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            if (r > 130 && r - g > 55 && r - b > 55) muscle++
            if (r in 60..105 && g in 40..85 && r - g in 8..45 && g - b in -12..12) ink++
        }
        return muscle to ink
    }

    private fun waitForBody(what: String, lines: Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        var seen = musclesAndInk()
        fun good() = seen.first > 10_000 && (seen.second > seen.first / 50) == lines
        while (!good() && System.currentTimeMillis() < limit) {
            Thread.sleep(200)
            seen = musclesAndInk()
        }
        assertTrue("$what (líneas: $lines): músculo ${seen.first} px, tinta ${seen.second} px", good())
    }

    /** Un toque de verdad en el centro del cuerpo, algo a un lado: cae en el recto abdominal. */
    private fun tapBody() {
        val bounds = bodyBounds() ?: throw AssertionError("no está el cuerpo en 3D")
        val x = bounds.centerX() + bounds.height() * 0.03f
        val y = bounds.top + bounds.height() * 0.36f
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
    }

    private fun tapOpensItsSheet() {
        tapBody()
        // El nombre se mira en la ficha y no en la tarjeta: el caché del árbol de accesibilidad a veces sigue dando el
        // título anterior de la tarjeta («Toca un músculo») cuando «Ver ficha» ya está.
        waitFor("«Ver ficha» tras tocar el cuerpo") { "Ver ficha" in it }
        click("Ver ficha")
        val name = Muscle.RECTUS_ABDOMINIS.label
        waitFor("ficha de $name") { texts ->
            name in texts && MuscleTab.entries.all { tab -> tab.label in texts } && "Ver ficha" !in texts
        }
    }

    private fun openAnatomyRecreateAndTap(lines: Boolean) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("pestaña Anatomía") { "Anatomía" in it }
            click("Anatomía")
            waitForBody("primer dibujo", lines)
            scenario.recreate() // contexto de OpenGL nuevo: programas, texturas y FBO se rehacen
            waitForBody("tras recrear la actividad", lines)
            tapOpensItsSheet()
        }
    }

    @Test fun bodyIsDrawnAndPickableAfterRecreatingTheActivity() = openAnatomyRecreateAndTap(lines = true)

    /** Lo mismo cuando el móvil no admite el FBO de las líneas (forzado con el archivo de depuración). */
    @Test fun withoutTheLinesPassTheBodyStillWorks() {
        noLinesFlag.writeText("")
        openAnatomyRecreateAndTap(lines = false)
    }
}
