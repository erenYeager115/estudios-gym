package com.estudiosgym.app.ui.anatomy

import android.accessibilityservice.AccessibilityService
import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.parseMuscleInfo
import com.estudiosgym.app.domain.training.Muscle
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * «Qué hace» a pantalla completa, desde la ficha del dorsal. Solo en el emulador: `connectedDebugAndroidTest` desinstala la
 * app y borraría los datos de un móvil real.
 */
@RunWith(AndroidJUnit4::class)
class MovementFullScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val no3dFlag = File(instrumentation.targetContext.filesDir, "debug_anatomy_no3d")
    private var rotated = false

    private val function by lazy {
        val json = instrumentation.targetContext.assets.open("anatomy_es.json").bufferedReader().use { it.readText() }
        parseMuscleInfo(json).getValue(Muscle.LATS).functions.first()
    }
    private val openButton get() = "Abrir a pantalla completa: ${function.title}"

    @After fun cleanUp() {
        no3dFlag.delete()
        if (rotated) {
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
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

    private fun texts() = nodes().flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }

    private fun waitFor(what: String, check: (List<String>) -> Boolean) {
        val limit = SystemClock.uptimeMillis() + 30_000
        var seen = texts()
        while (!check(seen) && SystemClock.uptimeMillis() < limit) {
            Thread.sleep(150)
            seen = texts()
        }
        assertTrue("no se vio: $what. En pantalla: $seen", check(seen))
    }

    private fun node(label: String) = nodes().firstOrNull { it.text?.toString() == label || it.contentDescription?.toString() == label }

    private fun click(label: String) {
        var target = node(label)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun back() = assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))

    private fun openDoesTab() {
        waitFor("pestaña Anatomía") { "Anatomía" in it }
        click("Anatomía")
        // Sin 3D la pantalla de Anatomía es directamente la lista.
        waitFor("botón Lista o la lista") { "Lista" in it || "Buscar músculo" in it }
        if ("Buscar músculo" !in texts()) click("Lista")
        waitFor("el buscador") { "Buscar músculo" in it }
        val text = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Dorsal") }
        assertTrue(nodes().first { it.isEditable }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text))
        waitFor("el dorsal en la lista") { Muscle.LATS.label in it }
        click(Muscle.LATS.label)
        waitFor("«Ver ficha» o la ficha") { "Ver ficha" in it || MuscleTab.DOES.label in it }
        if ("Ver ficha" in texts()) click("Ver ficha")
        waitFor("la ficha") { MuscleTab.DOES.label in it && "Ver ficha" !in it }
        click(MuscleTab.DOES.label)
        waitFor("la primera tarjeta") { function.title in it }
    }

    private fun open() {
        waitFor("el botón de la tarjeta") { openButton in it }
        click(openButton)
        waitFor("a pantalla completa") { "Cámara lenta" in it && "Volver" in it }
    }

    private fun closed() = waitFor("de vuelta en «Qué hace»") { openButton in it && "Cámara lenta" !in it }

    private fun time() = texts().firstOrNull { Regex("\\d+,\\d s de 2,4 s").matches(it) }

    @Test fun itStaysPausedAtTheSameMomentAfterRotatingAndBackGoesOneStepAtATime() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openDoesTab()
            open()
            Thread.sleep(700)
            waitFor("el botón Pausar") { "Pausar" in it || "Reproducir" in it }
            if (node("Pausar") != null) click("Pausar")
            waitFor("en pausa") { "Reproducir" in it && time() != null }
            val moment = time()!!
            rotated = true
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
            waitFor("apaisada y en pausa") { "Cámara lenta" in it && "Reproducir" in it && time() != null && screen().let { (w, h) -> w > h } }
            assertEquals(moment, time())
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            waitFor("de pie") { "Reproducir" in it && time() == moment && screen().let { (w, h) -> h > w } }
            back()
            closed()
            // La pausa se conserva en la tarjeta.
            waitFor("la tarjeta en pausa") { "Reproducir la animación: ${function.title}" in it }
            back()
            waitFor("fuera de la ficha") { "Ver ficha" in it }
        }
    }

    /** Arrastrar gira el cuerpo y el doble toque vuelve a la vista inicial del movimiento. */
    @Test fun aDragTurnsTheBodyAndADoubleTapBringsBackTheFirstView() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openDoesTab()
            open()
            waitFor("el botón Pausar") { "Pausar" in it || "Reproducir" in it }
            if (node("Pausar") != null) click("Pausar")
            waitFor("el cuerpo") { seen -> "Reproducir" in seen && seen.any { it.startsWith("Animación en 3D") } }
            Thread.sleep(1500)
            val bounds = Rect().also { r -> nodes().first { it.contentDescription?.toString()?.startsWith("Animación en 3D") == true }.getBoundsInScreen(r) }
            val first = shot(bounds)
            val x = bounds.exactCenterX()
            val y = bounds.exactCenterY()
            touch(scenario, x, y, MotionEvent.ACTION_DOWN)
            for (i in 1..6) touch(scenario, x + i * bounds.width() / 16f, y, MotionEvent.ACTION_MOVE)
            touch(scenario, x + 6 * bounds.width() / 16f, y, MotionEvent.ACTION_UP)
            Thread.sleep(1000)
            val turned = difference(first, shot(bounds))
            assertTrue("arrastrar no giró: $turned", turned > 0.03f)
            Thread.sleep(500)
            repeat(2) {
                touch(scenario, x, y, MotionEvent.ACTION_DOWN)
                touch(scenario, x, y, MotionEvent.ACTION_UP)
                Thread.sleep(80)
            }
            Thread.sleep(1000)
            val again = difference(first, shot(bounds))
            assertTrue("el doble toque no volvió: $again (girado $turned)", again < 0.005f)
        }
    }

    @Test fun withoutThe3dItDoesNotOpenAndSaysSo() {
        assertTrue(no3dFlag.createNewFile() || no3dFlag.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            openDoesTab()
            waitFor("el aviso") { ANIMATION_UNAVAILABLE in it }
            assertTrue("hay botón de pantalla completa", texts().none { it.startsWith("Abrir a pantalla completa") })
        }
    }

    @Test fun openingAndClosingTenTimesDoesNotPileUpNativeMemory() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openDoesTab()
            waitFor("el botón de la tarjeta") { openButton in it }
            Thread.sleep(3000)
            val before = memory()
            repeat(10) {
                open()
                Thread.sleep(1200)
                back()
                closed()
            }
            Thread.sleep(3000)
            val after = memory()
            Log.i("MovementFullScreenTest", "memoria antes $before, después $after (KB: nativa, gráficos, total)")
            println("memoria antes $before, después $after")
            assertTrue("memoria nativa: antes $before KB, después $after KB", after[0] - before[0] < 10 * 1024)
        }
    }

    /** PSS en KB según `dumpsys meminfo`: nativa, gráficos y total. */
    private fun memory(): List<Int> {
        val output = instrumentation.uiAutomation.executeShellCommand("dumpsys meminfo ${instrumentation.targetContext.packageName}")
        val report = ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
        fun first(label: String) = Regex("$label\\s+(\\d+)").find(report)?.groupValues?.get(1)?.toInt()
        return listOf(first("Native Heap")!!, first("Graphics:") ?: 0, first("TOTAL PSS:") ?: first("TOTAL") ?: 0)
    }

    private fun screen(): Pair<Int, Int> {
        val root = Rect()
        instrumentation.uiAutomation.rootInActiveWindow?.getBoundsInScreen(root)
        return root.width() to root.height()
    }

    /** Entregado a la ventana de la actividad: `injectInputEvent` espera demasiado entre toques (ver `AnatomyZoomTest`). */
    private fun touch(scenario: ActivityScenario<MainActivity>, x: Float, y: Float, action: Int) {
        scenario.onActivity { activity ->
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) downTime = now
            val event = MotionEvent.obtain(downTime, now, action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            activity.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private var downTime = 0L

    private fun shot(bounds: Rect): IntArray {
        val copy = instrumentation.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        val area = Rect(bounds).apply { intersect(0, 0, copy.width, copy.height) }
        return IntArray(area.width() * area.height()).also { copy.getPixels(it, 0, area.width(), area.left, area.top, area.width(), area.height()) }
    }

    /** Parte de los píxeles que cambian claramente. */
    private fun difference(a: IntArray, b: IntArray): Float =
        a.indices.count { abs((a[it] shr 8 and 0xFF) - (b[it] shr 8 and 0xFF)) > 24 }.toFloat() / a.size
}
