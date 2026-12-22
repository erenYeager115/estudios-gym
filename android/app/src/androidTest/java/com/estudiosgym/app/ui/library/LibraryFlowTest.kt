package com.estudiosgym.app.ui.library

import android.accessibilityservice.AccessibilityService
import android.app.UiAutomation
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.searchExercises
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La biblioteca: entrar desde Entreno y desde Anatomía, buscar, filtrar, abrir, volver y girar.
 * No cambia ningún dato. Solo en el emulador: `connectedDebugAndroidTest` desinstala la app.
 */
@RunWith(AndroidJUnit4::class)
class LibraryFlowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<App>()

    @After
    fun unfreezeRotation() {
        instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
    }

    private fun root(): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.rootInActiveWindow
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val found = ArrayList<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) {
            found.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        root()?.let(::walk)
        return found
    }

    private fun texts(): List<String> =
        nodes().flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }

    private fun waitFor(what: String, check: (List<String>) -> Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        var seen = texts()
        while (!check(seen) && System.currentTimeMillis() < limit) {
            Thread.sleep(100)
            seen = texts()
        }
        assertTrue("no se vio: $what. En pantalla: $seen", check(seen))
    }

    /** Toca el elemento con ese texto o descripción; si no está a la vista, baja por la lista. */
    private fun click(label: String) {
        fun find() = nodes().firstOrNull {
            !it.isEditable && (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }
        val limit = System.currentTimeMillis() + 15_000
        var target = find()
        while (target == null && System.currentTimeMillis() < limit) {
            nodes().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            Thread.sleep(300)
            target = find()
        }
        assertTrue("no hay «$label» en pantalla: ${texts()}", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun type(text: String) {
        waitFor("el buscador") { nodes().any { it.isEditable } }
        val field = nodes().first { it.isEditable }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        assertTrue("no se pudo escribir", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
    }

    private fun count(filter: LibraryFilter): String {
        val size = searchExercises(app.exercises.all, filter, emptyMap()).size
        return if (size == 1) "1 ejercicio" else "$size ejercicios"
    }

    @Test fun searchFilterOpenGoBackAndRotate() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Entreno") { "Entreno" in it }
            click("Biblioteca de ejercicios")
            waitFor("la biblioteca entera") { count(LibraryFilter()) in it }

            type("press banca")
            waitFor("los resultados") { count(LibraryFilter("press banca")) in it && "Press banca con barra" in it }
            click("Filtros")
            click("Grupo muscular: Pecho")
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            val filtered = LibraryFilter("press banca", groups = setOf(MuscleGroup.CHEST))
            fun kept(seen: List<String>) =
                "press banca" in seen && "Quitar filtro Pecho" in seen && count(filtered) in seen && "Press banca con barra" in seen
            waitFor("el filtro puesto", ::kept)

            click("Press banca con barra")
            waitFor("la ficha") { "Volver" in it && "press banca" !in it }
            click("Volver")
            waitFor("búsqueda y filtros conservados al volver", ::kept)

            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
            waitFor("búsqueda y filtros conservados al girar") { "press banca" in it && "Quitar filtro Pecho" in it && count(filtered) in it }
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            waitFor("de nuevo en vertical", ::kept)

            type("zzzz")
            waitFor("sin resultados") { "0 ejercicios" in it && "Ningún ejercicio coincide." in it }
            click("Quitar filtros")
            waitFor("todo otra vez") { count(LibraryFilter()) in it && "Quitar filtro Pecho" !in it && "zzzz" !in it }
        }
    }

    @Test fun anatomyAlsoOpensTheLibrary() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Entreno") { "Entreno" in it }
            click("Anatomía")
            click("Ejercicios")
            waitFor("la biblioteca") { count(LibraryFilter()) in it }
        }
    }
}
