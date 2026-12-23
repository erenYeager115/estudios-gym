package com.estudiosgym.app.domain.anatomy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todo lo que tiene que pasar un clip ([clipProblems]). Mira los de la app y, si la variable `CLIPS` da la ruta de un archivo con
 * el mismo formato (o una lista suelta de clips), los de ese archivo en su lugar.
 *
 *     CLIPS="C:/ruta/borrador.json" ./gradlew testDebugUnitTest --rerun --tests '*ClipAuthorTest*'
 */
class ClipAuthorTest {
    private val model = MeasuredSkeleton.model
    private val skeleton = model.skeleton

    @Test fun everyClipIsRight() {
        val file = System.getenv("CLIPS")?.takeIf { it.isNotBlank() } ?: "src/main/assets/exercise_clips.json"
        val clips = everyAnimation(File(file).readText(), skeleton)
        assertTrue("$file está vacío", clips.isNotEmpty())
        val bad = clips.flatMap { clip ->
            clipProblems(model, clip, ClipCatalogTest.STRETCH_ALLOWED[clip.id].orEmpty()).map { "${clip.id}: $it" }
        }
        println("$file: ${clips.size} clips, ${bad.size} fallos")
        assertTrue("$file:\n${bad.joinToString("\n")}", bad.isEmpty())
    }
}
