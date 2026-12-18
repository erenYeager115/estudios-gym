package com.estudiosgym.app.ui.anatomy

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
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
}
