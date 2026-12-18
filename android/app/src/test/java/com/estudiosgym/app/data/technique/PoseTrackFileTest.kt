package com.estudiosgym.app.data.technique

import com.estudiosgym.app.domain.technique.Point
import com.estudiosgym.app.domain.technique.PoseFrame
import com.estudiosgym.app.domain.technique.PoseTrack
import java.io.File
import java.io.IOException
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PoseTrackFileTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun person(seed: Float) = Array(33) { k ->
        Point(0.1234567f + k * 0.01f + seed, 0.5f, -0.25f, 0.9f)
    }

    @Test
    fun poseTrackFileRoundTrips() {
        val track = PoseTrack(
            720, 1280,
            listOf(
                PoseFrame(0, listOf(person(0f), person(0.2f))),
                PoseFrame(33, emptyList()),
                PoseFrame(66, listOf(person(0.1f))),
            ),
        )
        val file = tmp.newFile("pose.gz")
        PoseTrackFile.write(track, file)
        val back = PoseTrackFile.read(file)
        assertEquals(720, back.width)
        assertEquals(1280, back.height)
        assertEquals(3, back.frames.size)
        assertEquals(listOf(2, 0, 1), back.frames.map { it.people.size })
        assertEquals(66L, back.frames[2].timeMs)
        for ((a, b) in track.frames.zip(back.frames)) {
            for ((pa, pb) in a.people.zip(b.people)) {
                for ((x, y) in pa.zip(pb)) {
                    assertEquals(x.x, y.x, 0.00006f)
                    assertEquals(x.y, y.y, 0.00006f)
                    assertEquals(x.z, y.z, 0.00006f)
                    assertEquals(x.visibility, y.visibility, 0.00006f)
                }
            }
        }
    }

    @Test
    fun readRejectsAnotherFormat() {
        val notGzip = tmp.newFile("a.gz").apply { writeText("hola") }
        assertThrows(IOException::class.java) { PoseTrackFile.read(notGzip) }

        val otherVersion = tmp.newFile("b.gz")
        GZIPOutputStream(otherVersion.outputStream()).use {
            it.write("""{"v":2,"w":1,"h":1,"frames":[]}""".toByteArray())
        }
        assertThrows(IOException::class.java) { PoseTrackFile.read(otherVersion) }

        val notJson = tmp.newFile("c.gz")
        GZIPOutputStream(notJson.outputStream()).use { it.write("xyz".toByteArray()) }
        assertThrows(IOException::class.java) { PoseTrackFile.read(notJson) }
        assertTrue(File(otherVersion.path).exists())
    }
}
