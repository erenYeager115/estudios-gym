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
        stretched(clip)

    /** De cada pieza de piel, solo el instante con más aristas fuera de margen. */
    private fun stretched(clip: Clip): List<String> = (0 until INSTANTS).flatMap { i ->
        val t = clip.durationS * i / (INSTANTS - 1)
        edgeStretch(model, clip.poseAt(t, skeleton, clip.scene())).violations.map { t to it }
    }.groupBy { (_, what) -> what.substringBefore(':') }.values.map { all ->
        val (t, what) = all.maxBy { (_, what) -> what.substringAfter(": ").substringBefore(' ').toInt() }
        "piel estirada: t=%.2f $what (el peor de ${all.size} instantes)".format(t)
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
