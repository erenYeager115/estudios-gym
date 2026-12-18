package com.estudiosgym.app.data.technique

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Pruebas de la extracción de postura; los vídeos se generan aquí, sin persona. */
class PoseExtractorTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(context.cacheDir, "pose-extractor-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun extractReturnsOneFramePerSampledFrameAndNoPeople() = runBlocking {
        val video = File(dir, "normal.mp4")
        generateVideo(video, 320, 240, 30, 2, 0)
        val progress = mutableListOf<Float>()
        val track = PoseExtractor(context).extract(video) { progress += it }
        assertEquals(320, track.width)
        assertEquals(240, track.height)
        assertTrue("fotogramas: ${track.frames.size}", track.frames.size in 55..61)
        assertEquals(0L, track.frames.first().timeMs)
        assertTrue(track.frames.zipWithNext().all { (a, b) -> b.timeMs > a.timeMs })
        assertTrue(track.frames.all { it.people.isEmpty() })
        assertEquals(1f, progress.last(), 0f)
        assertTrue(progress.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun fasterVideoIsSampledAtMost30Fps() = runBlocking {
        val video = File(dir, "fast.mp4")
        generateVideo(video, 320, 240, 60, 2, 0)
        val track = PoseExtractor(context).extract(video) {}
        assertTrue("fotogramas: ${track.frames.size}", track.frames.size in 55..62)
    }

    @Test
    fun rotatedVideoReportsRotatedSize() = runBlocking {
        val video = File(dir, "rotated.mp4")
        generateVideo(video, 320, 240, 30, 2, 90)
        val info = readVideoInfo(video)
        assertEquals(90, info.rotation)
        assertEquals(240, info.width)
        assertEquals(320, info.height)
        val track = PoseExtractor(context).extract(video) {}
        assertEquals(240, track.width)
        assertEquals(320, track.height)
        assertTrue(track.frames.isNotEmpty())
    }

    @Test
    fun cancellingStopsExtraction() = runBlocking {
        val video = File(dir, "cancel.mp4")
        generateVideo(video, 320, 240, 30, 2, 0)
        val calls = AtomicInteger()
        // En otro hilo: este bloque espera con sleep y no debe bloquear la corrutina.
        val job = async(Dispatchers.Default) {
            PoseExtractor(context).extract(video) { calls.incrementAndGet() }
        }
        // Se cancela en cuanto se informa del primer avance.
        while (calls.get() == 0 && !job.isCompleted) Thread.sleep(5)
        job.cancel()
        try {
            job.await()
            fail("Debía cancelarse")
        } catch (_: CancellationException) {
        }
        assertTrue("avances: ${calls.get()}", calls.get() < 55)
    }

    @Test(expected = UnreadableVideoException::class)
    fun garbageFileThrowsUnreadable() {
        val file = File(dir, "garbage.mp4")
        file.writeBytes(ByteArray(4096) { (it * 31).toByte() })
        runBlocking { PoseExtractor(context).extract(file) {} }
    }

    /**
     * Comprobación con una persona real (solo si el archivo está en el emulador):
     * `adb -s emulator-5554 push video.webm /data/local/tmp/pose-check.webm`.
     */
    @Test
    fun realVideoDetectsAPerson() = runBlocking {
        val original = File("/data/local/tmp/pose-check.webm")
        assumeTrue("sin vídeo de prueba en el emulador", original.canRead())
        val src = File(dir, "pose-check.webm").also { original.copyTo(it, overwrite = true) }
        val start = System.nanoTime()
        val track = PoseExtractor(context).extract(src) {}
        val seconds = (System.nanoTime() - start) / 1e9
        val withPerson = track.frames.count { it.people.isNotEmpty() }
        val msg = "REALVIDEO ${track.width}x${track.height} frames=${track.frames.size} " +
            "conPersona=$withPerson tiempo=${"%.1f".format(seconds)}s " +
            "fps=${"%.2f".format(track.frames.size / seconds)}"
        Log.i("PoseExtractorTest", msg)
        println(msg)
        assertTrue(msg, withPerson > 0)
    }

    // --- Generador de vídeos sintéticos (H.264 en MP4) ---

    private fun generateVideo(out: File, w: Int, h: Int, fps: Int, seconds: Int, rotation: Int) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var track = -1
        try {
            muxer.setOrientationHint(rotation)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            val total = fps * seconds
            var fed = 0
            var done = false
            while (!done) {
                if (fed <= total) {
                    val idx = encoder.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val ptsUs = fed * 1_000_000L / fps
                        if (fed == total) {
                            encoder.queueInputBuffer(idx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            val image = encoder.getInputImage(idx)!!
                            fillFrame(image, w, h, fed)
                            encoder.queueInputBuffer(idx, 0, w * h * 3 / 2, ptsUs, 0)
                        }
                        fed++
                    }
                }
                val out2 = encoder.dequeueOutputBuffer(info, 10_000)
                when {
                    out2 == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    out2 >= 0 -> {
                        val buf = encoder.getOutputBuffer(out2)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        encoder.releaseOutputBuffer(out2, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    /** Un degradado que se desplaza, sin nada que se parezca a una persona. */
    private fun fillFrame(image: Image, w: Int, h: Int, n: Int) {
        val planes = image.planes
        for (row in 0 until h) {
            for (col in 0 until w) {
                planes[0].buffer.put(row * planes[0].rowStride + col * planes[0].pixelStride,
                    (((col + row + n * 3) % 256)).toByte())
            }
        }
        for (row in 0 until h / 2) {
            for (col in 0 until w / 2) {
                planes[1].buffer.put(row * planes[1].rowStride + col * planes[1].pixelStride, (96 + col % 32).toByte())
                planes[2].buffer.put(row * planes[2].rowStride + col * planes[2].pixelStride, (160 - row % 32).toByte())
            }
        }
    }
}
