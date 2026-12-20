package com.estudiosgym.app.ui.train

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.training.deleteRoutine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Crear una rutina vacía, añadirle un ejercicio y empezarla. Lee el árbol de accesibilidad (sin librerías
 * de pruebas de Compose). Solo en el emulador: `connectedDebugAndroidTest` desinstala la app y borraría los
 * datos de un móvil real. Al acabar deja los datos como estaban (borra la rutina y el entreno que crea).
 */
@RunWith(AndroidJUnit4::class)
class RoutinesFlowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val routineName = "Rutina de prueba"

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
            // Los campos de texto no cuentan: el buscador contiene justo lo que se ha escrito.
            if (!node.isEditable && (node.text?.toString() == label || node.contentDescription?.toString() == label)) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
    }

    /** Toca el elemento con ese texto o descripción (o su primer ascendente tocable). */
    private fun click(label: String) {
        var target = findNode(label)
        assertTrue("no hay «$label» en pantalla", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    /** Escribe en el primer campo de texto de la ventana activa. */
    private fun type(text: String) {
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isEditable) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> walk(child)?.let { return it } }
            return null
        }
        val field = instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        assertTrue("no hay campo de texto", field != null)
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        assertTrue("no se pudo escribir", field!!.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
    }

    @Test fun createRoutineAddExerciseAndStart() {
        val app = ApplicationProvider.getApplicationContext<App>()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor("lista de rutinas") { "Mis rutinas".uppercase() in it || "Mis rutinas" in it }
                click("Añadir rutina")
                waitFor("menú con «Crear rutina vacía»") { "Crear rutina vacía" in it }
                click("Crear rutina vacía")
                waitFor("diálogo de nombre") { "Nombre" in it && "Crear" in it }
                type(routineName)
                click("Crear")
                waitFor("ficha de la rutina nueva") { routineName in it && "Añadir ejercicio" in it }
                click("Añadir ejercicio")
                waitFor("buscador de ejercicios") { "Buscar ejercicio" in it }
                type("Press banca con barra")
                waitFor("«Press banca con barra» en la lista") { "Press banca con barra" in it }
                click("Press banca con barra")
                waitFor("el ejercicio en la ficha, con sus series previstas") {
                    "Press banca con barra" in it && "Añadir serie" in it && "Empezar esta rutina" in it
                }
                click("Empezar esta rutina")
                waitFor("pantalla del entreno") { "Terminar" in it && "Anterior" in it }
            }
        } finally {
            // Deja los datos como estaban: sin el entreno en curso ni la rutina de prueba.
            runBlocking {
                app.training.activeHeader.first()?.let { app.training.discardSession(it.id) }
                val routine = app.training.routines.first()
                routine.days.filter { it.name == routineName }.forEach { day ->
                    app.training.editRoutine { it.deleteRoutine(day.id) }
                }
            }
        }
    }
}
