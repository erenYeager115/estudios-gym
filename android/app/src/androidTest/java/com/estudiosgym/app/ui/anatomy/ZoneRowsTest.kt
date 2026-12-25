package com.estudiosgym.app.ui.anatomy

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.theme.EstudiosTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Las filas de origen e inserción de la ficha del bíceps, leyendo el árbol de accesibilidad. Solo en el emulador
 * (ver `MuscleScreenTest`).
 */
@RunWith(AndroidJUnit4::class)
class ZoneRowsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Las primeras filas de origen e inserción del bíceps (la parte del hueso). */
    private val origin = "Apófisis coracoides y tubérculo supraglenoideo"
    private val insertion = "Tuberosidad bicipital"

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

    private fun waitUntil(what: String, check: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + 20_000
        var ok = check()
        while (!ok && SystemClock.uptimeMillis() < limit) {
            Thread.sleep(100)
            ok = check()
        }
        assertTrue("no pasó: $what. En pantalla: ${nodes().mapNotNull { it.text?.toString() }}", ok)
    }

    private fun node(label: String) = nodes().firstOrNull { it.text?.toString() == label }

    /** Lo que se puede tocar en `label` o por encima de él; `null` si nada. */
    private fun clickable(label: String): AccessibilityNodeInfo? {
        var target = node(label)
        while (target != null && !target.isClickable) target = target.parent
        return target
    }

    private fun click(label: String) {
        assertTrue("«$label» no se puede tocar", clickable(label)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    /** Si la fila está marcada para el lector de pantalla. */
    private fun chosen(label: String) = clickable(label)?.let { it.isChecked || it.isSelected } == true

    private fun sheet(render3d: Boolean, test: () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<App>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    EstudiosTheme { MuscleScreen(Muscle.BICEPS_BRACHII, app, render3d = render3d, onBack = {}, onMuscle = {}, onExercise = {}) }
                }
            }
            test()
        }
    }

    @Test fun aRowIsChosenByTouchingItAndDroppedByTouchingItAgainOrChangingTab() {
        sheet(render3d = true) {
            waitUntil("la fila se puede tocar") { clickable(origin) != null }
            assertFalse(chosen(origin))
            click(origin)
            waitUntil("marcada") { chosen(origin) }
            assertFalse(chosen(insertion))
            click(insertion)
            waitUntil("pasa a la otra") { chosen(insertion) && !chosen(origin) }
            click(insertion)
            waitUntil("soltada") { !chosen(insertion) }
            click(origin)
            waitUntil("marcada otra vez") { chosen(origin) }
            click(MuscleTab.WORKS_WITH.label)
            waitUntil("otra pestaña") { node("Sinergistas") != null }
            click(MuscleTab.MUSCLE.label)
            waitUntil("de vuelta sin marca") { clickable(origin) != null && !chosen(origin) }
        }
    }

    /** Tocar sobre el hueso la zona verde (el origen) marca su fila. */
    @Test fun touchingTheColouredBoneMarksItsRow() {
        sheet(render3d = true) {
            waitUntil("la fila se puede tocar") { clickable(origin) != null }
            var spot: Pair<Int, Int>? = null
            waitUntil("la zona verde en el 3D") { spot = greenSpot(); spot != null }
            val (x, y) = spot!!
            val down = SystemClock.uptimeMillis()
            for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue("no se pudo tocar", instrumentation.uiAutomation.injectInputEvent(event, true))
                event.recycle()
            }
            waitUntil("la fila del origen marcada") { chosen(origin) }
            assertFalse(chosen(insertion))
        }
    }

    @Test fun withoutThe3dNoRowCanBeTouched() {
        sheet(render3d = false) {
            waitUntil("las filas") { node(origin) != null }
            assertTrue("la fila del origen se puede tocar", clickable(origin) == null)
            assertTrue("no hay fila de inserción", node(insertion) != null)
            assertTrue("la fila de la inserción se puede tocar", clickable(insertion) == null)
        }
    }

    /** Un punto de la pantalla pintado del verde del origen dentro del 3D: el más cercano al centro de todos ellos. */
    private fun greenSpot(): Pair<Int, Int>? {
        val view = nodes().firstOrNull { it.contentDescription?.toString()?.startsWith("Músculo en 3D") == true } ?: return null
        val bounds = Rect().also { view.getBoundsInScreen(it) }
        val shot = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        if (!bounds.intersect(0, 0, shot.width, shot.height)) return null
        val green = ArrayList<Pair<Int, Int>>()
        for (y in bounds.top until bounds.bottom step 2) for (x in bounds.left until bounds.right step 2) {
            val c = shot.getPixel(x, y)
            if (Color.green(c) > 2 * Color.red(c) && Color.green(c) > 1.5f * Color.blue(c)) green += x to y
        }
        if (green.size < 8) return null
        val cx = green.map { it.first }.average()
        val cy = green.map { it.second }.average()
        return green.minBy { (it.first - cx) * (it.first - cx) + (it.second - cy) * (it.second - cy) }
    }
}
