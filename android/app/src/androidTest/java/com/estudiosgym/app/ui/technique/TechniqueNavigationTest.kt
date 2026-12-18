package com.estudiosgym.app.ui.technique

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.technique.TECHNIQUE_EXERCISES
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pestaña Técnica → «Analizar un vídeo» → los ejercicios → «Sentadilla con barra» → su guía de grabación.
 * Lee el árbol de accesibilidad (sin librerías de pruebas de Compose). Solo en el emulador:
 * `connectedDebugAndroidTest` desinstala la app y borraría los datos de un móvil real.
 */
@RunWith(AndroidJUnit4::class)
class TechniqueNavigationTest {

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

    @Test fun tabListsExercisesAndShowsTheRecordingGuide() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("pestaña Técnica") { "Técnica" in it }
            click("Técnica")
            waitFor("botón «Analizar un vídeo»") { "Analizar un vídeo" in it }
            click("Analizar un vídeo")
            // Esperar al título de la pantalla de elección: si ya hay análisis guardados, la lista de la pestaña
            // también muestra «Sentadilla con barra» y se tocaría una fila de esa lista (la revisión), no el ejercicio.
            waitFor("los ejercicios") { "¿Qué ejercicio has grabado?" in it && "Curl con barra" in it }
            val names = visibleTexts()
            // La lista de ejercicios entera (la pantalla es corta: los que no caben pueden no estar a la vista).
            assertTrue("faltan ejercicios en la lista: $names", "Sentadilla con barra" in names && "Peso muerto" in names)
            assertTrue("hay ${TECHNIQUE_EXERCISES.size} ejercicios", TECHNIQUE_EXERCISES.size == 10)
            click("Sentadilla con barra")
            waitFor("guía de grabación de la sentadilla") { texts ->
                "Cómo grabar" in texts && "Elegir vídeo" in texts &&
                    texts.any { it.contains("ponte de lado a la cámara") }
            }
            assertTrue("el gesto atrás no se pudo enviar", instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            waitFor("vuelta a la lista de ejercicios") { "¿Qué ejercicio has grabado?" in it }
        }
    }
}
