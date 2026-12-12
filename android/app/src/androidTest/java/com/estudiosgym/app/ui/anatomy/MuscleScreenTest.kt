package com.estudiosgym.app.ui.anatomy

import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.exercisesForMuscle
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.theme.EstudiosTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Recorre los 27 músculos con `MuscleScreen(render3d = false)` y mira lo que se ve en pantalla a través del
 * árbol de accesibilidad (así no hace falta ninguna librería de pruebas de Compose). Solo en el emulador:
 * `connectedDebugAndroidTest` desinstala la app y borraría los datos de un móvil real.
 */
@RunWith(AndroidJUnit4::class)
class MuscleScreenTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Textos (y descripciones) de todos los nodos de la ventana activa. */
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
        val limit = System.currentTimeMillis() + 10_000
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

    private fun clickTab(label: String) {
        var target = findNode(label)
        assertTrue("no hay pestaña «$label»", target != null)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("la pestaña «$label» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    @Test fun everyMuscleShowsItsNameAndFourWorkingTabs() {
        val app = ApplicationProvider.getApplicationContext<App>()
        for (muscle in Muscle.entries) {
            // Una actividad nueva por músculo: el árbol de accesibilidad guarda un caché que a veces tarda en olvidar el título anterior.
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        EstudiosTheme { MuscleScreen(muscle, app, render3d = false, onBack = {}, onMuscle = {}, onExercise = {}) }
                    }
                }
                waitFor("${muscle.label} y sus cuatro pestañas") { texts ->
                    muscle.label in texts && MuscleTab.entries.all { it.label in texts }
                }
                waitFor("aviso de que no hay 3D (${muscle.label})") { texts -> texts.any { it.startsWith("No se puede mostrar el músculo en 3D") } }
                waitFor("pie educativo (${muscle.label})") { EDUCATIONAL_NOTE in it }

                // «Músculo»: la leyenda de zonas (origen e inserción) sale del JSON de zonas.
                waitFor("leyenda de ${muscle.label}") { texts -> "Origen" in texts && "Inserción" in texts }

                clickTab(MuscleTab.DOES.label)
                waitFor("aviso de animación sin 3D (${muscle.label})") { ANIMATION_UNAVAILABLE in it }

                clickTab(MuscleTab.WORKS_WITH.label)
                waitFor("sinergistas y antagonistas (${muscle.label})") { "Sinergistas" in it && "Antagonistas" in it }

                clickTab(MuscleTab.EXERCISES.label)
                val exercises = exercisesForMuscle(app.exercises, muscle)
                if (exercises.isEmpty()) {
                    waitFor("texto sin ejercicios (${muscle.label})") { texts -> texts.any { it.startsWith("Todavía no hay ejercicios") } }
                } else {
                    waitFor("ejercicio ${exercises.first().name} (${muscle.label})") { exercises.first().name in it }
                }
            }
        }
    }
}
