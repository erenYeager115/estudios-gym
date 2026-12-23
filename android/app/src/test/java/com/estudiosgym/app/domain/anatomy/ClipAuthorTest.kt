package com.estudiosgym.app.domain.anatomy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todo lo que tiene que pasar un clip: [Clip.check], la piel fuera del material ([skinInGear]) y sin estirarse ([edgeStretch]). Mira los de
 * la app y, si la variable `CLIPS` da la ruta de un archivo con el mismo formato, los de ese archivo en su lugar.
 *
 *     CLIPS="C:/ruta/borrador.json" ./gradlew testDebugUnitTest --rerun --tests '*ClipAuthorTest*'
 */
class ClipAuthorTest {
    private val model = MeasuredSkeleton.model
    private val skeleton = model.skeleton

    private fun problems(clip: Clip): List<String> = clip.check(skeleton) +
        skinInGear(model, clip).filter { !it.ok }.map { "piel en el material: $it" } +
        (0 until INSTANTS).flatMap { i ->
            val t = clip.durationS * i / (INSTANTS - 1)
            edgeStretch(model, clip.poseAt(t, skeleton, clip.scene())).violations.map { "piel estirada: t=%.2f $it".format(t) }
        }

    @Test fun everyClipIsRight() {
        val file = System.getenv("CLIPS")?.takeIf { it.isNotBlank() } ?: "src/main/assets/exercise_clips.json"
        val clips = parseClips(File(file).readText(), skeleton)
        assertTrue("$file está vacío", clips.isNotEmpty())
        val bad = clips.flatMap { clip -> problems(clip).map { "${clip.id}: $it" } }
        println("$file: ${clips.size} clips, ${bad.size} fallos")
        assertTrue("$file:\n${bad.joinToString("\n")}", bad.isEmpty())
    }

    private companion object { const val INSTANTS = 31 }
}
