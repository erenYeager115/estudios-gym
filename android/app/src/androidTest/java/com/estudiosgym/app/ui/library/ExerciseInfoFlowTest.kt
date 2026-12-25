package com.estudiosgym.app.ui.library

import android.accessibilityservice.AccessibilityService
import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.domain.anatomy.muscleExercises
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.alternatives
import com.estudiosgym.app.ui.anatomy.ANIMATION_UNAVAILABLE
import com.estudiosgym.app.ui.anatomy.MuscleScreen
import com.estudiosgym.app.ui.anatomy.MuscleTab
import com.estudiosgym.app.ui.routine.ExerciseScreen
import com.estudiosgym.app.ui.theme.EstudiosTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val BENCH = "press-banca-barra"

/**
 * La ficha de un ejercicio y lo que la enlaza. La única nota que toca la deja como estaba.
 * Solo en el emulador: `connectedDebugAndroidTest` desinstala la app y borraría los datos de un móvil real.
 */
@RunWith(AndroidJUnit4::class)
class ExerciseInfoFlowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val no3dFlag = File(instrumentation.targetContext.filesDir, "debug_anatomy_no3d")
    private val badModelFlag = File(instrumentation.targetContext.filesDir, "debug_anatomy_bad_model")
    private val noGlesFlag = File(instrumentation.targetContext.filesDir, "debug_anatomy_no_gles")

    @After
    fun removeFlag() {
        no3dFlag.delete()
        badModelFlag.delete()
        noGlesFlag.delete()
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        val found = ArrayList<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo) {
            found.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        return found
    }

    private fun label(node: AccessibilityNodeInfo) = node.text?.toString() ?: node.contentDescription?.toString()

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

    private fun scroll() = scrollForward(nodes())

    private fun find(text: String) = nodes().firstOrNull { !it.isEditable && label(it) == text }

    /** Baja por la página hasta que aparezca. */
    private fun reach(text: String): AccessibilityNodeInfo {
        val target = scrollUntil(::nodes) { find(text) }
        assertTrue("no hay «$text» en pantalla: ${texts()}", target != null)
        return target!!
    }

    private fun click(text: String) {
        var target: AccessibilityNodeInfo? = reach(text)
        while (target != null && !target.isClickable) target = target.parent
        assertTrue("«$text» no se puede tocar", target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun type(text: String) {
        waitFor("el buscador") { nodes().any { it.isEditable } }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        assertTrue("no se pudo escribir", nodes().first { it.isEditable }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
    }

    /** La ficha a la vista y la lista (la que tiene buscador) ya fuera. */
    private fun waitForThePage() = waitFor("la ficha, sin la lista") { RATING_CAPTION in it && nodes().none { n -> n.isEditable } }

    private fun show(content: @Composable () -> Unit, check: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { EstudiosTheme { content() } } }
            check()
        }
    }

    private fun page(id: String, onBack: () -> Unit = {}, check: () -> Unit) =
        show({ ExerciseInfoScreen(id, app, onBack = onBack, onMuscle = {}, onExercise = {}) }, check)

    @Test fun theSectionsComeInOrderAndSayNothingAboutWeights() = page(BENCH) {
        val marks = listOf(
            "Cámara lenta", RATING_CAPTION, "PARA QUÉ SIRVE", "CÓMO SE HACE", "CONSEJOS", "ERRORES COMUNES",
            "PRECAUCIONES", PAIN_NOTICE, "MÚSCULOS", "MATERIAL", "NIVEL", "ALTERNATIVAS",
        )
        waitFor("la animación") { "Cámara lenta" in it }
        val order = LinkedHashSet<String>()
        val everything = HashSet<String>()
        var same = 0
        var last = emptyList<String>()
        while (same < 2) {
            val seen = nodes().filter { it.isVisibleToUser && label(it) != null }
                .sortedBy { Rect().also(it::getBoundsInScreen).top }
                .map { label(it)!! }
            everything += seen
            order += seen.filter { it in marks }
            same = if (seen == last) same + 1 else 0
            last = seen
            scroll()
            Thread.sleep(400)
        }
        assertEquals(marks, order.toList())
        val forbidden = everything.filter { Regex("\\bkg\\b|historial|incremento", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        assertEquals(emptyList<String>(), forbidden)
    }

    @Test fun without3dThePageIsStillWhole() {
        assertTrue(no3dFlag.createNewFile() || no3dFlag.exists())
        page(BENCH) {
            waitFor("el aviso corto y la nota") { ANIMATION_UNAVAILABLE in it && RATING_CAPTION in it }
            reach(PAIN_NOTICE)
            reach("ALTERNATIVAS")
        }
    }

    @Test fun retryBringsTheAnimationBack() {
        assertTrue(no3dFlag.createNewFile() || no3dFlag.exists())
        page(BENCH) {
            waitFor("el aviso con su botón") { ANIMATION_UNAVAILABLE in it && "Reintentar" in it }
            assertTrue(no3dFlag.delete())
            click("Reintentar")
            waitFor("la animación") { "Cámara lenta" in it && ANIMATION_UNAVAILABLE !in it }
        }
    }

    /** Si falló la carga del modelo, «Reintentar» vuelve a cargarlo. */
    @Test fun retryLoadsTheModelAgain() {
        assertTrue(badModelFlag.createNewFile() || badModelFlag.exists())
        page(BENCH) {
            waitFor("el aviso con su botón") { ANIMATION_UNAVAILABLE in it && "Reintentar" in it }
            assertTrue(badModelFlag.delete())
            click("Reintentar")
            waitFor("la animación") { "Cámara lenta" in it && ANIMATION_UNAVAILABLE !in it }
        }
    }

    /** Sin OpenGL ES 3.0 reintentar no puede servir: no se ofrece. */
    @Test fun withoutOpenGlThereIsNothingToRetry() {
        assertTrue(noGlesFlag.createNewFile() || noGlesFlag.exists())
        page(BENCH) {
            waitFor("el aviso") { ANIMATION_UNAVAILABLE in it }
            Thread.sleep(500)
            waitFor("sin botón") { ANIMATION_UNAVAILABLE in it && "Reintentar" !in it }
        }
    }

    @Test fun anExerciseWithoutClipSaysSo() = page("contractora-pecho") {
        waitFor("la línea y la nota") { NO_CLIP_TEXT in it && RATING_CAPTION in it && "Cámara lenta" !in it }
    }

    @Test fun anUnknownExerciseSaysSoAndGoesBack() {
        var back = false
        page("no-existe", onBack = { back = true }) {
            waitFor("el aviso") { UNKNOWN_EXERCISE in it }
            click("Volver")
            waitFor("sigue el aviso") { UNKNOWN_EXERCISE in it }
            assertTrue(back)
        }
    }

    @Test fun theRatingIsSavedAndTappingItAgainRemovesIt() {
        val before = runBlocking { app.training.ratings.first()["curl-barra"] }
        runBlocking { app.training.setRating("curl-barra", null) }
        fun saved() = runBlocking { app.training.ratings.first()["curl-barra"] }
        fun selected() = find("4 de 5 estrellas")?.isChecked == true
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor("Entreno") { "Entreno" in it }
                click("Biblioteca de ejercicios")
                type("curl con barra")
                click("Curl con barra")
                waitForThePage()
                click("4 de 5 estrellas")
                waitFor("marcada") { selected() && saved() == 4 }
                click("Volver")
                waitFor("la lista con la nota") { "Mi nota: 4 de 5 estrellas" in it }
                click("Curl con barra")
                waitForThePage()
                waitFor("sigue marcada") { RATING_CAPTION in it && selected() }
                click("4 de 5 estrellas")
                waitFor("sin nota") { !selected() && saved() == null }
            }
        } finally {
            runBlocking { app.training.setRating("curl-barra", before) }
        }
    }

    @Test fun musclesAndAlternativesOpenTheirPages() {
        val bench = app.exercises.find(BENCH)!!
        val other = alternatives(bench, app.exercises, null).first()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Entreno") { "Entreno" in it }
            click("Biblioteca de ejercicios")
            type("press banca con barra")
            click(bench.name)
            waitForThePage()
            click("Ver en anatomía: ${bench.primary.first().label}")
            waitFor("la ficha del músculo") { MuscleTab.WORKS_WITH.label in it }
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            waitFor("de vuelta") { MuscleTab.WORKS_WITH.label !in it }
            click(other.name)
            // En la ficha nueva el título es la alternativa y su nota vuelve a estar arriba.
            waitFor("la ficha de la alternativa") { other.name in it && RATING_CAPTION in it && "ALTERNATIVAS" !in it }
        }
    }

    /** Sin desplazar después de volver ni de girar: lo que se veía abajo tiene que seguir ahí. */
    @Test fun thePlaceInThePageSurvivesGoingBackAndRotating() {
        val bench = app.exercises.find(BENCH)!!
        val last = alternatives(bench, app.exercises, null).take(6).last().name
        fun visible(text: String = last) = nodes().any { it.isVisibleToUser && label(it) == text }
        // La nota, arriba del todo, no se ve desde abajo.
        fun atTheBottom() = visible() && !visible(RATING_CAPTION)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitFor("Entreno") { "Entreno" in it }
                click("Biblioteca de ejercicios")
                type("press banca con barra")
                click(bench.name)
                waitForThePage()
                reach(last)
                // Hasta el final del todo.
                var moves = 0
                while (moves++ < 40 && scroll()) Thread.sleep(300)
                waitFor("la última alternativa") { visible() }
                click(last)
                waitFor("su ficha, desde arriba") { visible(RATING_CAPTION) }
                instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                waitFor("de vuelta") { bench.name in it }
                Thread.sleep(1_500) // que acabe la transición: la otra ficha no cuenta
                waitFor("sigue abajo al volver") { atTheBottom() }
                rotate(UiAutomation.ROTATION_FREEZE_90, landscape = true)
                waitFor("sigue abajo al girar") { atTheBottom() }
            }
        } finally {
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
    }

    private fun rotate(rotation: Int, landscape: Boolean) {
        instrumentation.uiAutomation.setRotation(rotation)
        fun turned(): Boolean {
            val bounds = Rect()
            (instrumentation.uiAutomation.rootInActiveWindow ?: return false).getBoundsInScreen(bounds)
            return (bounds.width() > bounds.height()) == landscape
        }
        val limit = System.currentTimeMillis() + 15_000
        while (!turned() && System.currentTimeMillis() < limit) Thread.sleep(100)
        assertTrue("la pantalla no ha girado", turned())
    }

    @Test fun theRoutinePageLinksToTheLibraryPage() {
        var opened = false
        show({ ExerciseScreen(BENCH, app.exercises, app.training, {}, {}, {}, onHowTo = { opened = true }) }) {
            // Antes de tocar: si no, `click` desplaza una página sin pintar y se pasa el enlace, que está arriba.
            waitFor("el enlace") { "Ver cómo se hace" in it }
            click("Ver cómo se hace")
            waitFor("sigue en pantalla") { "Ver cómo se hace" in it }
            assertTrue(opened)
        }
    }

    @Test fun theMuscleTabSearchesTheWholeCatalogue() {
        var opened: String? = null
        val own = muscleExercises(app.exercises, Muscle.BICEPS_BRACHII, "").own.first()
        val other = muscleExercises(app.exercises, Muscle.BICEPS_BRACHII, "sentadilla").rest.first()
        show({
            MuscleScreen(Muscle.BICEPS_BRACHII, app, render3d = false, onBack = {}, onMuscle = {}, onExercise = { opened = it })
        }) {
            waitFor("las pestañas") { MuscleTab.EXERCISES.label in it }
            click(MuscleTab.EXERCISES.label)
            waitFor("primero los del bíceps") { "DE ESTE MÚSCULO" in it && own.name in it }
            type("sentadilla")
            waitFor("la sentadilla") { other.name in it && own.name !in it }
            click(other.name)
            waitFor("sigue la búsqueda") { "sentadilla" in it }
            assertEquals(other.id, opened)
        }
    }
}
