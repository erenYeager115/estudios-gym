package com.estudiosgym.app.data.technique

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.training.BackupAnalysis
import com.estudiosgym.app.data.training.BackupMarker
import com.estudiosgym.app.data.training.BackupResult
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.data.training.decodeBackup
import com.estudiosgym.app.domain.technique.Landmark
import com.estudiosgym.app.domain.technique.Point
import com.estudiosgym.app.domain.technique.PoseFrame
import com.estudiosgym.app.domain.technique.PoseTrack
import com.estudiosgym.app.domain.technique.Rejection
import com.estudiosgym.app.domain.technique.analyzers.SquatAnalyzer
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Extractor falso: devuelve lo que diga [behavior] en vez de pasar el vídeo por el modelo.
 * Al ser una subclase, no carga MediaPipe.
 */
private class FakeExtractor(
    context: android.content.Context,
    var behavior: suspend (File) -> PoseTrack,
) : PoseExtractor(context) {
    val calls = AtomicInteger()
    override suspend fun extract(video: File, onProgress: (Float) -> Unit): PoseTrack {
        calls.incrementAndGet()
        return behavior(video).also { onProgress(1f) }
    }
}

@RunWith(AndroidJUnit4::class)
class TechniqueRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var source: File
    private lateinit var extractor: FakeExtractor
    private var durationMs = 5_000L
    private lateinit var repo: TechniqueRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        root = File(context.cacheDir, "technique-test-${UUID.randomUUID()}")
        source = File(context.cacheDir, "fake-video-${UUID.randomUUID()}.mp4").apply { writeBytes(ByteArray(4_096) { it.toByte() }) }
        extractor = FakeExtractor(context) { squat() }
        repo = TechniqueRepository(
            context, db.technique(), extractor, listOf(SquatAnalyzer), root = root, probe = { _, _ -> durationMs },
        )
    }

    @After
    fun tearDown() {
        db.close()
        root.deleteRecursively()
        source.delete()
    }

    private fun create(onProgress: (Float) -> Unit = {}) =
        runBlocking { repo.create("sentadilla-barra", Uri.fromFile(source), onProgress) }

    private fun saved(): Long = (create() as CreateResult.Saved).id

    @Test
    fun defaultFolderIsOutsideAndroidBackup() {
        val default = TechniqueRepository(context, db.technique(), extractor, listOf(SquatAnalyzer))
        assertEquals(File(context.noBackupFilesDir, "technique"), default.root)
    }

    @Test
    fun createSavesRowsVideoAndPose() {
        var progress = 0f
        val id = (create { progress = it } as CreateResult.Saved).id
        assertEquals(1f, progress, 0f)
        val a = runBlocking { repo.get(id) }!!
        assertEquals(id, a.summary.id)
        assertEquals("sentadilla-barra", a.summary.exerciseId)
        assertEquals(5, a.summary.repCount)
        assertEquals(durationMs, a.summary.durationMs)
        assertTrue(a.summary.score in 1..10)
        assertTrue(a.summary.hasMedia)
        assertEquals(4_096L, a.summary.videoBytes)
        assertEquals(File(root, id.toString()), a.videoFile!!.parentFile)
        assertTrue(a.videoFile!!.name.startsWith("video."))
        assertEquals(4_096L, a.videoFile!!.length())
        assertEquals(File(File(root, id.toString()), "pose.gz"), a.poseFile)
        assertEquals(extractorTrack.frames.size, PoseTrackFile.read(a.poseFile!!).frames.size)
        assertEquals(listOf(id.toString()), root.list()!!.toList())
        assertEquals(listOf(a.summary), runBlocking { repo.analyses().first() })
        assertEquals(4_096L, runBlocking { repo.totalBytes().first() })
    }

    @Test
    fun rejectedAnalysisLeavesNoFiles() {
        extractor.behavior = { PoseTrack(1000, 1000, List(60) { PoseFrame(it * 33L, emptyList()) }) }
        assertEquals(CreateResult.Rejected(Rejection.NO_PERSON), create())
        assertEquals(emptyList<String>(), root.list()!!.toList())
        assertEquals(0, runBlocking { repo.analyses().first() }.size)

        extractor.behavior = { throw UnreadableVideoException("dañado") }
        assertEquals(CreateResult.Rejected(Rejection.UNREADABLE), create())
        assertEquals(emptyList<String>(), root.list()!!.toList())
    }

    @Test
    fun cancelledAnalysisLeavesNoFiles() = runBlocking {
        val started = CompletableDeferred<Unit>()
        extractor.behavior = { started.complete(Unit); awaitCancellation() }
        val job = async(Dispatchers.Default) { repo.create("sentadilla-barra", Uri.fromFile(source)) {} }
        withTimeout(10_000) { started.await() }
        assertTrue("la copia debe estar en una carpeta temporal", root.list()!!.single().startsWith("tmp-"))
        job.cancelAndJoin()
        assertEquals(emptyList<String>(), root.list()!!.toList())
        assertEquals(0, repo.analyses().first().size)
    }

    @Test
    fun tooLongVideoIsRejectedBeforeCopying() {
        durationMs = 90_001
        assertEquals(CreateResult.Rejected(Rejection.TOO_LONG), create())
        assertEquals(0, extractor.calls.get())
        assertTrue(root.list().orEmpty().isEmpty())
        durationMs = 90_000
        assertTrue(create() is CreateResult.Saved)
    }

    @Test
    fun deleteRemovesRowsAndFolder() {
        val first = saved()
        val second = saved()
        runBlocking { repo.delete(first) }
        assertNull(runBlocking { repo.get(first) })
        assertFalse(File(root, first.toString()).exists())
        assertTrue(File(root, second.toString()).exists())
        assertEquals(1, runBlocking { repo.analyses().first() }.size)
        runBlocking { repo.deleteAll() }
        assertEquals(0, runBlocking { repo.analyses().first() }.size)
        assertEquals(emptyList<String>(), root.list()!!.toList())
        assertEquals(0L, runBlocking { repo.totalBytes().first() })
    }

    @Test
    fun cleanUpRemovesTmpAndOrphanFolders() {
        val id = saved()
        File(root, "tmp-abc").apply { mkdirs(); File(this, "video.mp4").writeText("x") }
        File(root, "12345").apply { mkdirs(); File(this, "pose.gz").writeText("x") }
        File(root, "suelto.txt").writeText("x")
        runBlocking { repo.cleanUpOrphans() }
        assertEquals(listOf(id.toString()), root.list()!!.toList())
        assertNotNull(runBlocking { repo.get(id) }!!.videoFile)
    }

    @Test
    fun cleanUpMarksAnalysesWhoseVideoIsGoneAsWithoutVideo() = runBlocking {
        val kept = saved()
        val lost = saved()
        File(root, lost.toString()).deleteRecursively() // como tras restaurar la copia de Android en otro móvil
        assertTrue(repo.analyses().first().first { it.id == lost }.hasMedia)
        repo.cleanUpOrphans()
        val list = repo.analyses().first()
        assertFalse(list.first { it.id == lost }.hasMedia)
        assertEquals(0L, list.first { it.id == lost }.videoBytes)
        assertTrue(list.first { it.id == kept }.hasMedia)
        assertEquals(list.first { it.id == kept }.videoBytes, repo.totalBytes().first())
        assertNull(repo.get(lost)!!.videoFile)
    }

    @Test
    fun importAddsSummariesWithoutTouchingExistingVideos() = runBlocking {
        val id = saved()
        val existing = repo.get(id)!!
        val training = TrainingRepository(db, ExerciseCatalog.fromAssets(context))
        val marker = BackupMarker("SQ_DEPTH", "FAULT", 2, 3, 40, 4_500, listOf(4))
        fun item(createdAt: Long) = BackupAnalysis(
            "sentadilla-barra", Instant.ofEpochMilli(createdAt).toString(), 12_000, 6, 8, true, listOf(marker),
        )
        val export = training.export().let { (decodeBackup(it) as BackupResult.Ok).backup }
        assertEquals(1, export.techniqueAnalyses.size)
        assertEquals(existing.summary.score, export.techniqueAnalyses.single().score)

        val backup = export.copy(
            techniqueAnalyses = export.techniqueAnalyses + item(existing.summary.createdAt + 1_000) +
                item(existing.summary.createdAt),
        )
        training.import(backup)
        training.import(backup) // repetir la importación no duplica nada

        val all = repo.analyses().first()
        assertEquals(2, all.size)
        val added = all.single { it.id != id }
        assertFalse(added.hasMedia)
        assertEquals(0L, added.videoBytes)
        assertEquals(6, added.repCount)
        val addedFull = repo.get(added.id)!!
        assertNull(addedFull.videoFile)
        assertNull(addedFull.poseFile)
        assertEquals(listOf("SQ_DEPTH"), addedFull.markers.map { it.code })
        assertEquals(listOf(4), addedFull.markers.single().alsoInReps)
        // El análisis que ya estaba conserva su vídeo y sus puntos.
        val kept = repo.get(id)!!
        assertTrue(kept.summary.hasMedia)
        assertTrue(kept.videoFile!!.exists())
        assertTrue(kept.poseFile!!.exists())
        // «Borrar datos de entreno» no toca los análisis.
        training.clearTraining()
        assertEquals(2, repo.analyses().first().size)
        assertTrue(kept.videoFile!!.exists())
    }

    @Test
    fun missingVideoFileGivesNullVideo() {
        val id = saved()
        val before = runBlocking { repo.get(id) }!!
        assertTrue(before.videoFile!!.delete())
        val after = runBlocking { repo.get(id) }!!
        assertNull(after.videoFile)
        assertNotNull(after.poseFile)
        assertEquals(before.markers, after.markers)
    }

    // ── Pista sintética: sentadilla de lado, 5 repeticiones, a 30 fotogramas por segundo ──────────

    private val extractorTrack: PoseTrack by lazy { squat() }

    private fun squat(): PoseTrack {
        fun dir(deg: Float) = Pair(sin(Math.toRadians(deg.toDouble())).toFloat(), cos(Math.toRadians(deg.toDouble())).toFloat())
        val frames = ArrayList<PoseFrame>()
        val repMs = 2_500
        val holdMs = 300
        val restMs = 1_500
        val total = restMs + 5 * (repMs + holdMs + 400) + 600
        var t = 0
        while (t < total) {
            // d = 0 de pie, 1 en el fondo; una sentadilla cada repMs más una pausa abajo y 400 ms de descanso arriba.
            val local = t - restMs
            var d = 0f
            if (local >= 0) {
                val tau = (local % (repMs + holdMs + 400)).toFloat()
                if (tau < (repMs + holdMs).toFloat()) {
                    val half = repMs / 2f
                    val p = when {
                        tau < half -> tau / repMs.toFloat()
                        tau < half + holdMs -> 0.5f
                        else -> (tau - holdMs) / repMs.toFloat()
                    }
                    d = (0.5 - 0.5 * cos(2 * PI * p)).toFloat()
                }
            }
            val kneeAngle = 178f + (65f - 25f - 178f) * d
            val ankleLean = 25f * d
            val torsoLean = 40f * d
            // Plano del cuerpo: fwd hacia delante, up sobre el suelo.
            val ankle = Pair(0f, 0.03f)
            val (kf, ku) = dir(ankleLean).let { Pair(ankle.first + it.first * 0.22f, ankle.second + it.second * 0.22f) }
            val (hf, hu) = dir(ankleLean + kneeAngle + 180f).let { Pair(kf + it.first * 0.22f, ku + it.second * 0.22f) }
            val (sf, su) = dir(torsoLean).let { Pair(hf + it.first * 0.28f, hu + it.second * 0.28f) }
            val (ef, eu) = Pair(sf, su - 0.14f)
            val (wf, wu) = Pair(ef, eu - 0.12f)
            val (earF, earU) = dir(torsoLean).let { Pair(sf + it.first * 0.10f, su + it.second * 0.10f) }
            val joints = mapOf(
                "SHOULDER" to Pair(sf, su), "ELBOW" to Pair(ef, eu), "WRIST" to Pair(wf, wu), "HIP" to Pair(hf, hu),
                "KNEE" to Pair(kf, ku), "ANKLE" to ankle, "HEEL" to Pair(-0.03f, 0f), "FOOT_INDEX" to Pair(0.07f, 0f),
                "EAR" to Pair(earF, earU),
            )
            val pts = Array(33) { Point(0f, 0f, 0f, 0f) }
            for ((name, v) in joints) {
                val x = 0.5f + v.first
                val y = 0.93f - v.second
                pts[Landmark.valueOf("LEFT_$name").index] = Point(x, y, 0f, 0.95f)
                pts[Landmark.valueOf("RIGHT_$name").index] = Point(x, y, 0f, 0.7f)
            }
            frames += PoseFrame(t.toLong(), listOf(pts))
            t += 33
        }
        return PoseTrack(1000, 1000, frames)
    }
}
