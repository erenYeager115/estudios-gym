package com.estudiosgym.app.ui.library

import android.view.WindowManager.LayoutParams
import org.junit.Assert.assertEquals
import android.accessibilityservice.AccessibilityService
import android.app.UiAutomation
import android.graphics.Rect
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
        var target = scrollUntil(::nodes, ::find)
        assertTrue("no hay «$label» en pantalla: ${texts()}", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    /** Abre la hoja de filtros y espera a que sea la ventana activa: si no, se desplazaría la lista de detrás. */
    private fun openFilters() {
        click("Filtros")
        waitFor("la hoja de filtros") { "Grupo muscular: Pecho" in it && nodes().none { n -> n.isEditable } }
    }

    private fun type(text: String) {
        waitFor("el buscador") { nodes().any { it.isEditable } }
        val field = nodes().first { it.isEditable }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        assertTrue("no se pudo escribir", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
    }

    /** Espera a que la ventana haya girado de verdad: sin esto lo anterior sigue en pantalla y la prueba pasaría sola. */
    private fun rotate(rotation: Int, landscape: Boolean) {
        instrumentation.uiAutomation.setRotation(rotation)
        fun turned(): Boolean {
            val bounds = Rect()
            (root() ?: return false).getBoundsInScreen(bounds)
            return (bounds.width() > bounds.height()) == landscape
        }
        val limit = System.currentTimeMillis() + 15_000
        while (!turned() && System.currentTimeMillis() < limit) Thread.sleep(100)
        assertTrue("la pantalla no ha girado", turned())
    }

    /** Los nombres de ejercicio a la vista, de arriba abajo. */
    private fun visibleExercises(): List<String> {
        val names = app.exercises.all.map { it.name }.toSet()
        return nodes().filter { it.isVisibleToUser && it.text?.toString() in names }
            .sortedBy { node -> Rect().also(node::getBoundsInScreen).top }
            .map { it.text.toString() }
    }

    @Test fun thePlaceInTheListSurvivesOpeningAnExerciseAndRotating() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Entreno") { "Entreno" in it }
            click("Biblioteca de ejercicios")
            waitFor("la biblioteca entera") { count(LibraryFilter()) in it }

            val sorted = searchExercises(app.exercises.all, LibraryFilter(), emptyMap()).map { it.name }
            var seen = visibleExercises()
            var tries = 0
            while ((seen.size < 2 || sorted.indexOf(seen.first()) < 40) && tries++ < 40) {
                scrollForward(nodes())
                Thread.sleep(500)
                seen = visibleExercises()
            }
            assertTrue("no se ha bajado lo bastante: $seen", seen.size >= 2 && sorted.indexOf(seen.first()) >= 40)
            // La segunda fila: entera en vertical y también a la vista en horizontal.
            val row = seen[1]

            click(row)
            waitFor("la ficha") { RATING_CAPTION in it && row in it && "Filtros" !in it }
            click("Volver")
            waitFor("la misma fila al volver") { RATING_CAPTION !in it && "Filtros" in it && row in it }

            rotate(UiAutomation.ROTATION_FREEZE_90, landscape = true)
            waitFor("la misma fila en horizontal") { "Filtros" in it && row in it }
            rotate(UiAutomation.ROTATION_FREEZE_0, landscape = false)
            waitFor("la misma fila en vertical") { "Filtros" in it && row in it }
        }
    }

    /** Ordenada por nota, al cambiarla en la ficha la lista no se va detrás de la fila que se ha movido. */
    @Test fun changingARatingDoesNotDragTheListAlong() {
        val previous = runBlocking { app.training.ratings.first() }
        val rated = listOf("curl-barra" to 5, "peso-muerto" to 4, "press-banca-barra" to 3)
        val names = rated.map { (id, _) -> app.exercises.name(id) }
        runBlocking {
            previous.keys.forEach { app.training.setRating(it, null) }
            rated.forEach { (id, stars) -> app.training.setRating(id, stars) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor("Entreno") { "Entreno" in it }
                click("Biblioteca de ejercicios")
                openFilters()
                click("Ordenar por: Mi nota")
                instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                waitFor("ordenada por nota") { visibleExercises().take(3) == names }
                click(names[0])
                waitFor("la ficha") { RATING_CAPTION in it }
                // Más que los 5 s de `WhileSubscribed` ANTES de puntuar: así la lista ya ha dejado de escuchar, vuelve con
                // las notas viejas (con la fila puntuada arriba) y las nuevas le llegan con ella ya pintada. Puntuando antes,
                // las nuevas llegarían mientras aún escucha y al volver no se movería nada.
                Thread.sleep(6_000)
                click("1 de 5 estrellas")
                waitFor("guardada") { runBlocking { app.training.ratings.first()["curl-barra"] } == 1 }
                click("Volver")
                waitFor("arriba sigue lo que ahora es lo primero") {
                    RATING_CAPTION !in it && "Filtros" in it && visibleExercises().take(3) == listOf(names[1], names[2], names[0])
                }
            }
        } finally {
            runBlocking {
                rated.forEach { (id, _) -> app.training.setRating(id, null) }
                previous.forEach { (id, stars) -> app.training.setRating(id, stars) }
            }
        }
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
            openFilters()
            click("Grupo muscular: Pecho")
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            val filtered = LibraryFilter("press banca", groups = setOf(MuscleGroup.CHEST))
            fun kept(seen: List<String>) =
                RATING_CAPTION !in seen && "press banca" in seen && "Quitar filtro Pecho" in seen && count(filtered) in seen && "Press banca con barra" in seen
            waitFor("el filtro puesto", ::kept)

            click("Press banca con barra")
            waitFor("la ficha") { RATING_CAPTION in it && "press banca" !in it }
            click("Volver")
            waitFor("búsqueda y filtros conservados al volver", ::kept)

            rotate(UiAutomation.ROTATION_FREEZE_90, landscape = true)
            waitFor("búsqueda y filtros conservados al girar") { "press banca" in it && "Quitar filtro Pecho" in it && count(filtered) in it }
            rotate(UiAutomation.ROTATION_FREEZE_0, landscape = false)
            waitFor("de nuevo en vertical", ::kept)

            type("zzzz")
            waitFor("sin resultados") { "0 ejercicios" in it && "Ningún ejercicio coincide." in it }
            click("Quitar filtros")
            waitFor("todo otra vez") { count(LibraryFilter()) in it && "Quitar filtro Pecho" !in it && "zzzz" !in it }
        }
    }

    /** En Android 8 a 10 el alto del teclado solo llega con «ajustar tamaño»: sin él tapa los últimos resultados. */
    @Test fun theKeyboardResizesTheLibraryAndIsLeftAsItWas() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun adjust(): Int {
                var mode = 0
                scenario.onActivity { mode = it.window.attributes.softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST }
                return mode
            }
            waitFor("Entreno") { "Entreno" in it }
            click("Biblioteca de ejercicios")
            waitFor("la biblioteca") { count(LibraryFilter()) in it }
            instrumentation.waitForIdleSync()
            assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE, adjust())
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            waitFor("fuera de la biblioteca") { count(LibraryFilter()) !in it }
            Thread.sleep(600)
            assertTrue(adjust() != LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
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
