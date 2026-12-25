package com.estudiosgym.app.ui.anatomy

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseClips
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

    /** La ventana de ahora: sin vaciar el caché del árbol a veces sale la pantalla anterior. */
    private fun freshRoot(): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.rootInActiveWindow
    }

    private fun visibleTexts(): List<String> {
        val root = freshRoot() ?: return emptyList()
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
        return freshRoot()?.let(::walk)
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

    private val no3dFlag = File(instrumentation.targetContext.filesDir, "debug_anatomy_no3d")

    @After fun removeFlag() {
        no3dFlag.delete()
        noLinesFlag.delete()
    }

    /** Dónde está el cuerpo en 3D en la pantalla. Vacía antes el caché del árbol, que a veces sigue en la pantalla anterior. */
    private fun bodyBounds(description: String = BODY_DESCRIPTION): Rect? {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.contentDescription?.toString() == description) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)?.let { Rect().also(it::getBoundsInScreen) }
    }

    /** Píxeles de músculo (rojizos) y de tinta de las líneas (pardo oscuro casi gris) dentro del cuerpo en 3D. */
    private fun musclesAndInk(description: String = BODY_DESCRIPTION): Pair<Int, Int> {
        val bounds = bodyBounds(description) ?: return 0 to 0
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

    /** Los píxeles de la pantalla en una franja de ±[STRIP] columnas alrededor del centro del cuerpo, fila a fila. */
    private fun centralStrip(from: Float, to: Float): List<IntArray> {
        val bounds = bodyBounds() ?: return emptyList()
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: return emptyList()
        val copy = shot.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val top = bounds.top + (bounds.height() * from).toInt()
        val bottom = bounds.top + (bounds.height() * to).toInt()
        return (top until bottom).map { y ->
            IntArray(2 * STRIP + 1).also { copy.getPixels(it, 0, it.size, bounds.centerX() - STRIP, y, it.size, 1) }
        }
    }

    private fun light(c: Int) = (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10

    /**
     * Si la fila tiene una raya fina en el centro: más oscura que lo que hay a los dos lados. Se compara con los lados y
     * no con el color de la tinta porque las líneas finas son la tinta mezclada con el músculo.
     */
    private fun hasCentreLine(row: IntArray): Boolean {
        val centre = (STRIP - 3..STRIP + 3).minOf { light(row[it]) }
        val left = (0..2).sumOf { light(row[it]) } / 3
        val right = (row.size - 3 until row.size).sumOf { light(row[it]) } / 3
        return centre < minOf(left, right) - LINE_DROP
    }

    private fun assertNoCentreLine(what: String, from: Float, to: Float) {
        val rows = centralStrip(from, to)
        assertTrue("$what: no hay franja que mirar", rows.size > 40)
        val muscle = rows.count { row -> Color.red(row[0]) - Color.green(row[0]) > 40 && Color.red(row.last()) - Color.green(row.last()) > 40 }
        assertTrue("$what: solo $muscle de ${rows.size} filas son músculo", muscle > rows.size * 9 / 10)
        val lines = rows.count(::hasCentreLine)
        assertTrue("$what: raya en el centro en $lines de ${rows.size} filas", lines <= rows.size / 10)
    }

    /** Espera a que en el centro del pecho se vea el esternón (de frente) o músculo (de espaldas). */
    private fun waitForSide(front: Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        fun muscleRows() = centralStrip(0.24f, 0.28f).let { rows ->
            rows.isNotEmpty() && rows.count { Color.red(it[STRIP]) - Color.green(it[STRIP]) > 40 } > rows.size / 2
        }
        while (muscleRows() == front && System.currentTimeMillis() < limit) Thread.sleep(200)
        assertTrue("no se ve el cuerpo ${if (front) "de frente" else "de espaldas"}", muscleRows() != front)
        Thread.sleep(500) // que termine de girar
    }

    /** Las dos mitades del abdomen y de la espalda se ven como una sola pieza: sin raya en el centro. */
    @Test fun thereIsNoLineDownTheMiddleOfTheBody() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("pestaña Anatomía") { "Anatomía" in it }
            click("Anatomía")
            waitForBody("con las líneas", lines = true)
            click("Frente")
            waitForSide(front = true)
            assertNoCentreLine("abdomen", 0.34f, 0.46f)
            click("Espalda")
            waitForSide(front = false)
            // Entre las dos franjas está la punta del trapecio, que sí lleva línea (son dos grupos).
            assertNoCentreLine("trapecio", 0.22f, 0.32f)
            assertNoCentreLine("dorsal", 0.37f, 0.43f)
        }
    }

    /** Recorre la pantalla hasta que aparezca ese texto (Compose no publica lo que queda fuera). */
    private fun scrollTo(label: String) {
        fun scrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> scrollable(child)?.let { return it } }
            return null
        }
        // Hasta abajo y de vuelta.
        for (action in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) repeat(12) {
            if (findNode(label) != null) return
            instrumentation.uiAutomation.rootInActiveWindow?.let(::scrollable)?.performAction(action)
            Thread.sleep(700)
        }
        assertTrue("no aparece «$label» al bajar. En pantalla: ${visibleTexts()}", findNode(label) != null)
    }

    /** El clip de una ficha se dibuja de verdad, se pausa y sigue en pausa tras recrear la pantalla. */
    @Test fun anExerciseClipIsDrawnAndStaysPausedAfterRecreating() {
        val name = "Press banca con barra"
        val description = clipDescription(clipNamed("press-banca-barra"), name)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("pestaña Entreno") { "Entreno" in it }
            scrollTo("Biblioteca de ejercicios")
            click("Biblioteca de ejercicios")
            waitFor("el buscador") { findEditable() }
            search(name.lowercase())
            waitFor("el ejercicio") { name in it }
            click(name)
            waitForClip(name, description)
            waitFor("los mandos del reproductor") { "Pausar" in it || "Reproducir" in it }
            if ("Pausar" in visibleTexts()) click("Pausar") // con las animaciones del sistema apagadas ya empieza en pausa
            waitFor("el reproductor en pausa") { "Reproducir" in it }
            scenario.recreate()
            waitForClip(name, description)
            waitFor("sigue en pausa") { "Reproducir" in it }
            assertFalse("aviso de que no hay 3D", ANIMATION_UNAVAILABLE in visibleTexts())
        }
    }

    /** «Reintentar» vuelve a dibujar el cuerpo cuando el fallo del 3D ha pasado. */
    @Test fun retryBringsTheBodyBack() {
        assertTrue(no3dFlag.createNewFile() || no3dFlag.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("pestaña Anatomía") { "Anatomía" in it }
            click("Anatomía")
            waitFor("el aviso con su botón") { "No se puede mostrar el cuerpo en 3D" in it && "Reintentar" in it }
            assertTrue(no3dFlag.delete())
            click("Reintentar")
            waitForBody("tras reintentar", lines = true)
        }
    }

    private fun clipNamed(id: String): Clip {
        val assets = instrumentation.targetContext.assets
        val model = parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() })
        return parseClips(assets.open("exercise_clips.json").bufferedReader().use { it.readText() }, model.skeleton).first { it.id == id }
    }

    private fun findEditable(): Boolean {
        fun walk(node: AccessibilityNodeInfo): Boolean =
            node.isEditable || (0 until node.childCount).any { i -> node.getChild(i)?.let(::walk) == true }
        return freshRoot()?.let(::walk) == true
    }

    private fun waitForClip(name: String, description: String) {
        val limit = System.currentTimeMillis() + 15_000
        var seen = musclesAndInk(description)
        while (seen.first < CLIP_MUSCLE_PIXELS && System.currentTimeMillis() < limit) {
            Thread.sleep(200)
            seen = musclesAndInk(description)
        }
        assertTrue("$name: solo ${seen.first} px de músculo", seen.first >= CLIP_MUSCLE_PIXELS)
    }

    private companion object {
        const val STRIP = 9
        const val LINE_DROP = 12
        const val CLIP_MUSCLE_PIXELS = 400 // en una ficha solo van en rojo los músculos del ejercicio
    }

    private fun waitForBody(what: String, lines: Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        var seen = musclesAndInk()
        fun good() = seen.first > 10_000 && (seen.second > seen.first / 50) == lines
        while (!good() && System.currentTimeMillis() < limit) {
            Thread.sleep(200)
            seen = musclesAndInk()
        }
        assertTrue("$what (líneas: $lines): músculo ${seen.first} px, tinta ${seen.second} px, cuerpo en ${bodyBounds()}", good())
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
