package com.estudiosgym.app.data.technique

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import com.estudiosgym.app.domain.technique.AnalysisOutcome
import com.estudiosgym.app.domain.technique.CameraView
import com.estudiosgym.app.domain.technique.ExerciseAnalyzer
import com.estudiosgym.app.domain.technique.Marker
import com.estudiosgym.app.domain.technique.NO_SCORE
import com.estudiosgym.app.domain.technique.RULES_VERSION
import com.estudiosgym.app.domain.technique.Rejection
import com.estudiosgym.app.domain.technique.Side
import com.estudiosgym.app.domain.technique.Verdict
import com.estudiosgym.app.domain.technique.analyze
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Lo que se ve en la lista de análisis. [hasMedia] es false si el análisis viene de una importación. */
data class AnalysisSummary(
    val id: Long,
    val exerciseId: String,
    /** Epoch en milisegundos. */
    val createdAt: Long,
    val durationMs: Long,
    val repCount: Int,
    val score: Int,
    val reliable: Boolean,
    val rulesVersion: Int,
    val videoBytes: Long,
    val hasMedia: Boolean,
)

/** Un análisis con sus marcas; [videoFile] y [poseFile] solo si existen en el disco. */
data class SavedAnalysis(
    val summary: AnalysisSummary,
    val side: Side,
    val view: CameraView,
    val unseenFraction: Float,
    val markers: List<Marker>,
    val videoFile: File?,
    val poseFile: File?,
)

sealed interface CreateResult {
    data class Saved(val id: Long) : CreateResult
    data class Rejected(val reason: Rejection) : CreateResult
}

/** Duración del vídeo en ms, o `null` si no se puede leer. */
typealias DurationProbe = (Context, Uri) -> Long?

private const val MAX_DURATION_MS = 90_000L
private const val TMP_PREFIX = "tmp-"
private const val POSE_FILE = "pose.gz"
private const val VIDEO_PREFIX = "video."

/**
 * Guarda, lista y borra los análisis de técnica. Los archivos (copia del vídeo y puntos) van en
 * `noBackupFilesDir/technique/<id>/`, fuera de la copia automática de Android.
 */
class TechniqueRepository(
    context: Context,
    private val dao: TechniqueDao,
    private val extractor: PoseExtractor,
    private val analyzers: List<ExerciseAnalyzer>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Carpeta de los archivos; en las pruebas se cambia por otra. */
    val root: File = File(context.noBackupFilesDir, "technique"),
    private val probe: DurationProbe = ::probeDuration,
) {
    private val context = context.applicationContext

    fun analyses(): Flow<List<AnalysisSummary>> = dao.analyses().map { list -> list.map { it.toSummary() } }

    /** Lo que ocupan los vídeos guardados, en bytes. */
    fun totalBytes(): Flow<Long> = dao.totalBytes()

    fun count(): Flow<Int> = dao.count()

    suspend fun get(id: Long): SavedAnalysis? = withContext(io) {
        val row = dao.withMarkers(id) ?: return@withContext null
        val dir = File(root, id.toString())
        val video = dir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith(VIDEO_PREFIX) }
        val pose = File(dir, POSE_FILE).takeIf { it.isFile }
        SavedAnalysis(
            summary = row.analysis.toSummary(),
            side = enumOr(row.analysis.side, Side.RIGHT),
            view = enumOr(row.analysis.view, CameraView.SIDE),
            unseenFraction = row.analysis.unseenFraction,
            markers = row.markers.sortedBy { it.timeMs }.map { it.toMarker() },
            videoFile = video,
            poseFile = pose,
        )
    }

    /**
     * Copia el vídeo, lo analiza y, si sale bien, lo guarda. Antes de copiar comprueba la duración
     * (≤ 90 s) y que haya sitio (2 × el tamaño del vídeo). Si algo falla o se cancela no queda nada.
     */
    suspend fun create(exerciseId: String, source: Uri, onProgress: (Float) -> Unit): CreateResult =
        withContext(io) {
            val durationMs = probe(context, source) ?: return@withContext CreateResult.Rejected(Rejection.UNREADABLE)
            if (durationMs > MAX_DURATION_MS) return@withContext CreateResult.Rejected(Rejection.TOO_LONG)
            val size = sizeOf(source)
            root.mkdirs()
            if (size > 0 && root.usableSpace < 2 * size) return@withContext CreateResult.Rejected(Rejection.NO_SPACE)

            val tmp = File(root, TMP_PREFIX + UUID.randomUUID())
            var finished = false
            try {
                if (!tmp.mkdirs()) throw java.io.IOException("No se pudo crear la carpeta temporal")
                val video = File(tmp, VIDEO_PREFIX + extensionOf(source))
                val copied = copy(source, video)
                val track = try {
                    extractor.extract(video, onProgress)
                } catch (e: UnreadableVideoException) {
                    return@withContext CreateResult.Rejected(Rejection.UNREADABLE)
                }
                val outcome = when (val result = analyze(exerciseId, track, analyzers)) {
                    is AnalysisOutcome.Rejected -> return@withContext CreateResult.Rejected(result.reason)
                    is AnalysisOutcome.Ok -> result
                }

                // Los puntos se escriben con otro nombre y se renombran: un corte no deja un pose.gz a medias.
                val poseTmp = File(tmp, "$POSE_FILE.part")
                PoseTrackFile.write(track, poseTmp)
                check(poseTmp.renameTo(File(tmp, POSE_FILE))) { "No se pudieron guardar los puntos" }

                // Desde aquí no se cancela: o queda todo guardado o no queda nada.
                withContext(NonCancellable) {
                    val id = dao.insertWithMarkers(
                        AnalysisEntity(
                            exerciseId = exerciseId, createdAt = System.currentTimeMillis(), durationMs = durationMs,
                            repCount = outcome.reps.size, score = outcome.score.value ?: NO_SCORE, reliable = outcome.score.reliable,
                            side = outcome.side.name, view = outcome.view.name, unseenFraction = outcome.unseenFraction,
                            rulesVersion = RULES_VERSION, videoBytes = copied, hasMedia = true,
                        ),
                        outcome.markers.map { it.toEntity() },
                    )
                    if (tmp.renameTo(File(root, id.toString()))) {
                        finished = true
                        CreateResult.Saved(id)
                    } else {
                        dao.delete(id)
                        throw java.io.IOException("No se pudo guardar la carpeta del análisis")
                    }
                }
            } finally {
                if (!finished) withContext(NonCancellable) { tmp.deleteRecursively() }
            }
        }

    suspend fun delete(id: Long) = withContext(io) {
        dao.delete(id)
        File(root, id.toString()).deleteRecursively()
        Unit
    }

    /** Borra todos los análisis y sus archivos (menos los de un análisis en curso). */
    suspend fun deleteAll() = withContext(io) {
        dao.deleteAll()
        root.listFiles()?.filterNot { it.name.startsWith(TMP_PREFIX) }?.forEach { it.deleteRecursively() }
        Unit
    }

    /**
     * Al arrancar: borra las carpetas temporales de análisis cortados y las carpetas sin fila, y marca
     * «sin vídeo» los análisis cuyo vídeo ya no está (p. ej. tras restaurar la copia de Android en otro móvil,
     * que trae la base de datos pero no los archivos).
     */
    suspend fun cleanUpOrphans() = withContext(io) {
        val known = dao.ids().map { it.toString() }.toSet()
        root.listFiles()?.forEach { entry ->
            if (entry.name.startsWith(TMP_PREFIX) || entry.name !in known) entry.deleteRecursively()
        }
        for (id in dao.idsWithMedia()) {
            val video = File(root, id.toString()).listFiles()?.any { it.isFile && it.name.startsWith(VIDEO_PREFIX) } == true
            if (!video) dao.markWithoutMedia(id)
        }
        Unit
    }

    private fun sizeOf(uri: Uri): Long = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
    }.getOrNull()?.takeIf { it > 0 } ?: -1L

    private fun extensionOf(uri: Uri): String {
        val fromMime = context.contentResolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val fromName = uri.lastPathSegment?.substringAfterLast('.', "")
            ?.takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
        return (fromMime ?: fromName ?: "mp4").lowercase()
    }

    /** Copia el vídeo; devuelve los bytes copiados (el tamaño real, no el que dijera el origen). */
    private fun copy(source: Uri, target: File): Long {
        val input = context.contentResolver.openInputStream(source)
            ?: throw java.io.IOException("No se puede abrir el vídeo")
        return input.use { i -> target.outputStream().use { o -> i.copyTo(o) } }
    }

    private fun AnalysisEntity.toSummary() = AnalysisSummary(
        id, exerciseId, createdAt, durationMs, repCount, score, reliable, rulesVersion, videoBytes, hasMedia,
    )

    private fun MarkerEntity.toMarker() = Marker(
        code, enumOr(verdict, Verdict.FAULT), severity, rep, frameIndex, timeMs,
        alsoInReps.split(',').mapNotNull { it.trim().toIntOrNull() },
    )

    private fun Marker.toEntity() = MarkerEntity(
        analysisId = 0, code = code, verdict = verdict.name, severity = severity, rep = rep,
        frameIndex = frameIndex, timeMs = timeMs, alsoInReps = alsoInReps.joinToString(","),
    )
}

private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

private fun probeDuration(context: Context, uri: Uri): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    } catch (e: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
