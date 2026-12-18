package com.estudiosgym.app.data.technique

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Herramienta de depuración (no es una prueba de verdad): extrae los puntos de los vídeos que haya
 * en `cache/fixture-videos/` de la app y escribe `<nombre>.pose.gz` en `files/fixtures/`, saltándose
 * el límite de 90 s. Sin carpeta de vídeos, no hace nada. Se lanza solo esta clase y solo en el
 * emulador (ver el informe de la tarea 12).
 */
class ExtractFixturesDebugTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun extractAllPushedVideos() = runBlocking {
        val inDir = File(context.cacheDir, "fixture-videos")
        assumeTrue(inDir.isDirectory)
        val outDir = File(context.filesDir, "fixtures").apply { mkdirs() }
        for (video in inDir.listFiles().orEmpty().sortedBy { it.name }) {
            val t0 = System.currentTimeMillis()
            val track = PoseExtractor(context).extract(video) {}
            PoseTrackFile.write(track, File(outDir, video.nameWithoutExtension + ".pose.gz"))
            Log.i("ExtractFixtures", "${video.name}: ${track.frames.size} fotogramas, " +
                "${track.frames.count { it.people.isNotEmpty() }} con persona, ${System.currentTimeMillis() - t0} ms")
        }
    }
}
