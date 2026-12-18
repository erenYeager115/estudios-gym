package com.estudiosgym.app.data.technique

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.estudiosgym.app.domain.technique.Point
import com.estudiosgym.app.domain.technique.PoseFrame
import com.estudiosgym.app.domain.technique.PoseTrack
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Nombre del modelo de postura (pesado) empaquetado en los assets de la app. */
const val POSE_MODEL_ASSET = "pose_landmarker_heavy.task"

/** El vídeo no se puede abrir o decodificar (no es un vídeo, está dañado o no tiene imagen). */
class UnreadableVideoException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Duración y tamaño del vídeo; `width`/`height` ya van girados según los metadatos de rotación. */
data class VideoInfo(val durationMs: Long, val width: Int, val height: Int, val rotation: Int)

/** Lee los metadatos del vídeo con `MediaMetadataRetriever`. Lanza [UnreadableVideoException] si no puede. */
fun readVideoInfo(video: File): VideoInfo {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(video.absolutePath)
        fun meta(key: Int) = retriever.extractMetadata(key)?.toIntOrNull()
        var w = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        var h = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        if (w == null || h == null) {
            // Respaldo: algunos contenedores (WebM) no dan el tamaño al retriever.
            val ex = MediaExtractor()
            try {
                ex.setDataSource(video.absolutePath)
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    if (f.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true &&
                        f.containsKey(MediaFormat.KEY_WIDTH) && f.containsKey(MediaFormat.KEY_HEIGHT)
                    ) {
                        w = f.getInteger(MediaFormat.KEY_WIDTH); h = f.getInteger(MediaFormat.KEY_HEIGHT)
                        break
                    }
                }
            } finally {
                runCatching { ex.release() }
            }
        }
        if (w == null || h == null || w <= 0 || h <= 0) throw UnreadableVideoException("Sin imagen de vídeo")
        val rotation = ((meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0) % 360 + 360) % 360
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val swap = rotation == 90 || rotation == 270
        return VideoInfo(duration, if (swap) h else w, if (swap) w else h, rotation)
    } catch (e: UnreadableVideoException) {
        throw e
    } catch (e: Exception) {
        throw UnreadableVideoException("No se puede leer el vídeo", e)
    } finally {
        runCatching { retriever.release() }
    }
}

/**
 * Pasa un vídeo por el modelo de postura de MediaPipe y devuelve los puntos de cada fotograma
 * (como mucho 30 por segundo), con las coordenadas ya en la orientación en que se ve el vídeo.
 *
 * Decodifica con `MediaExtractor` + `MediaCodec` (salida en memoria, sin superficie) y convierte
 * cada fotograma a un `Bitmap` reducido y girado; no guarda ninguno.
 */
open class PoseExtractor(context: Context) {
    private val appContext = context.applicationContext

    open suspend fun extract(video: File, onProgress: (Float) -> Unit): PoseTrack =
        withContext(Dispatchers.Default) {
            val info = readVideoInfo(video)
            try {
                decodeAndDetect(video, info, null, onProgress)
            } catch (first: UnreadableVideoException) {
                // Algún decodificador de hardware o del emulador falla con vídeos válidos:
                // se reintenta una vez con el decodificador por software de Android.
                val software = softwareDecoderName(video) ?: throw first
                try {
                    decodeAndDetect(video, info, software, onProgress)
                } catch (second: UnreadableVideoException) {
                    second.addSuppressed(first)
                    throw second
                }
            }
        }

    private fun softwareDecoderName(video: File): String? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(video.absolutePath)
            val mime = (0 until extractor.trackCount)
                .mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") } ?: return null
            return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { c ->
                !c.isEncoder && c.supportedTypes.any { it.equals(mime, true) } &&
                    (c.name.startsWith("c2.android.") || c.name.startsWith("OMX.google."))
            }?.name
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun createLandmarker(): PoseLandmarker = try {
        PoseLandmarker.createFromOptions(
            appContext,
            PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(POSE_MODEL_ASSET).build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumPoses(2)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build(),
        )
    } catch (e: Exception) {
        throw IllegalStateException("No se pudo cargar el modelo de postura", e)
    }

    private suspend fun decodeAndDetect(
        video: File,
        info: VideoInfo,
        decoderName: String?,
        onProgress: (Float) -> Unit,
    ): PoseTrack {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var landmarker: PoseLandmarker? = null
        try {
            try {
                extractor.setDataSource(video.absolutePath)
            } catch (e: Exception) {
                throw UnreadableVideoException("No se puede abrir el vídeo", e)
            }
            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw UnreadableVideoException("El archivo no tiene pista de vídeo")
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val durationUs = (if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L)
                .takeIf { it > 0 } ?: (info.durationMs * 1000)

            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val decoder = try {
                (if (decoderName != null) MediaCodec.createByCodecName(decoderName)
                else MediaCodec.createDecoderByType(mime)).also {
                    codec = it
                    it.configure(format, null, null, 0)
                    it.start()
                }
            } catch (e: Exception) {
                throw UnreadableVideoException("No se puede decodificar el vídeo", e)
            }

            val lm = createLandmarker().also { landmarker = it }
            val frames = ArrayList<PoseFrame>()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var firstPtsUs = -1L
            val sampler = FrameSampler()
            var lastTimeMs = -1L
            var idleRounds = 0

            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                try {
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = decoder.getInputBuffer(inIdx)!!
                            val n = extractor.readSampleData(buf, 0)
                            if (n < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000)
                    if (outIdx < 0) {
                        // Si el decodificador no produce nada durante mucho rato, el vídeo está dañado.
                        if (++idleRounds > 500) throw UnreadableVideoException("El decodificador no responde")
                        continue
                    }
                    idleRounds = 0
                    val ptsUs = bufferInfo.presentationTimeUs
                    val isEnd = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (bufferInfo.size > 0) {
                        if (firstPtsUs < 0) firstPtsUs = ptsUs
                        // Como mucho 30 fotogramas por segundo, sobre una rejilla fija (ver FrameSampler).
                        if (sampler.accept(ptsUs)) {
                            val image = decoder.getOutputImage(outIdx)
                            if (image != null) {
                                val bitmap = try {
                                    imageToBitmap(image, info.rotation)
                                } finally {
                                    image.close()
                                }
                                try {
                                    val timeMs = max((ptsUs - firstPtsUs) / 1000, lastTimeMs + 1)
                                    val result = lm.detectForVideo(BitmapImageBuilder(bitmap).build(), timeMs)
                                    val people = result.landmarks().mapNotNull { pose ->
                                        if (pose.size != 33) null
                                        else Array(33) { k ->
                                            val l = pose[k]
                                            Point(l.x(), l.y(), l.z(), l.visibility().orElse(0f))
                                        }
                                    }
                                    frames += PoseFrame(timeMs, people)
                                    lastTimeMs = timeMs
                                } finally {
                                    bitmap.recycle()
                                }
                                if (durationUs > 0) {
                                    onProgress(((ptsUs - firstPtsUs).toFloat() / durationUs).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if (isEnd) outputDone = true
                } catch (e: MediaCodec.CodecException) {
                    throw UnreadableVideoException("Error al decodificar el vídeo (${e.errorCode}, ${e.diagnosticInfo})", e)
                } catch (e: IllegalStateException) {
                    throw UnreadableVideoException("Error al decodificar el vídeo", e)
                }
            }
            if (frames.isEmpty()) throw UnreadableVideoException("El vídeo no tiene fotogramas")
            onProgress(1f)
            return PoseTrack(info.width, info.height, frames)
        } finally {
            landmarker?.let { runCatching { it.close() } }
            codec?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            runCatching { extractor.release() }
        }
    }

    /**
     * Convierte un fotograma YUV 4:2:0 a un `Bitmap` ARGB reducido (lado mayor ≤ [MAX_SIDE]) y girado
     * `rotation` grados en sentido horario, para que quede tal como se ve el vídeo.
     */
    private fun imageToBitmap(image: Image, rotation: Int): Bitmap {
        val crop = image.cropRect
        val sw = crop.width()
        val sh = crop.height()
        val scale = minOf(1f, MAX_SIDE.toFloat() / max(sw, sh))
        val dw = max(2, (sw * scale).roundToInt()) // ancho reducido, sin girar
        val dh = max(2, (sh * scale).roundToInt())
        val swap = rotation == 90 || rotation == 270
        val outW = if (swap) dh else dw
        val outH = if (swap) dw else dh

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val pixels = IntArray(outW * outH)
        for (ry in 0 until outH) {
            for (rx in 0 until outW) {
                // Posición en la imagen reducida sin girar que corresponde a este píxel girado.
                val dx: Int
                val dy: Int
                when (rotation) {
                    90 -> { dx = ry; dy = dh - 1 - rx }
                    180 -> { dx = dw - 1 - rx; dy = dh - 1 - ry }
                    270 -> { dx = dw - 1 - ry; dy = rx }
                    else -> { dx = rx; dy = ry }
                }
                val sx = crop.left + (dx.toLong() * sw / dw).toInt()
                val sy = crop.top + (dy.toLong() * sh / dh).toInt()
                val y = (yBuf.get(sy * yPlane.rowStride + sx * yPlane.pixelStride).toInt() and 0xFF) - 16
                val cx = sx shr 1
                val cy = sy shr 1
                val u = (uBuf.get(cy * uPlane.rowStride + cx * uPlane.pixelStride).toInt() and 0xFF) - 128
                val v = (vBuf.get(cy * vPlane.rowStride + cx * vPlane.pixelStride).toInt() and 0xFF) - 128
                // BT.601 de rango limitado; para detectar posturas la diferencia con BT.709 no importa.
                val y1 = 1192 * max(y, 0)
                val r = ((y1 + 1634 * v) shr 10).coerceIn(0, 255)
                val g = ((y1 - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                val b = ((y1 + 2066 * u) shr 10).coerceIn(0, 255)
                pixels[ry * outW + rx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        /** Lado mayor de la imagen que se da al modelo (él mismo la reduce a 256). */
        const val MAX_SIDE = 720
    }
}

/**
 * Decide qué fotogramas se analizan: unos 30 por segundo sobre una rejilla fija (`siguiente += 33 333 µs`),
 * con 2 ms de tolerancia. Así un vídeo con marcas de tiempo irregulares (o de 60 fps con fluctuación) no
 * pierde fotogramas por llegar un poco antes de tiempo ni se queda en ~20 fps, y la cuenta no se desvía.
 * Tras un hueco largo la rejilla se vuelve a anclar al fotograma que llega.
 */
internal class FrameSampler(
    private val intervalUs: Long = 33_333L,
    private val toleranceUs: Long = 2_000L,
) {
    private var nextDueUs = Long.MIN_VALUE

    /** `true` si el fotograma con marca de tiempo [ptsUs] (µs, no decreciente) debe analizarse. */
    fun accept(ptsUs: Long): Boolean {
        if (nextDueUs == Long.MIN_VALUE) {
            nextDueUs = ptsUs + intervalUs
            return true
        }
        if (ptsUs < nextDueUs - toleranceUs) return false
        nextDueUs += intervalUs
        if (nextDueUs - toleranceUs <= ptsUs) nextDueUs = ptsUs + intervalUs
        return true
    }
}
