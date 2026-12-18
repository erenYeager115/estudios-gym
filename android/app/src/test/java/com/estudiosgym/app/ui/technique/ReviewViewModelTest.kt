package com.estudiosgym.app.ui.technique

import com.estudiosgym.app.data.technique.AnalysisSummary
import com.estudiosgym.app.data.technique.SavedAnalysis
import com.estudiosgym.app.domain.technique.CameraView
import com.estudiosgym.app.domain.technique.Marker
import com.estudiosgym.app.domain.technique.PersonTrack
import com.estudiosgym.app.domain.technique.Side
import com.estudiosgym.app.domain.technique.Verdict
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun marker(timeMs: Long, verdict: Verdict = Verdict.FAULT) =
        Marker("X", verdict, if (verdict == Verdict.FAULT) 2 else 0, 1, 0, timeMs, emptyList())

    private fun analysis(markers: List<Marker>, video: File? = File("video.mp4"), pose: File? = File("pose.gz")) = SavedAnalysis(
        summary = AnalysisSummary(1, "sentadilla-barra", 0L, 10_000L, 3, 7, true, 1, 0L, video != null),
        side = Side.RIGHT, view = CameraView.SIDE, unseenFraction = 0f,
        markers = markers, videoFile = video, poseFile = pose,
    )

    private val track = PersonTrack(100, 200, longArrayOf(0, 33), listOf(null, null))

    private fun vm(a: SavedAnalysis?) = ReviewViewModel(1, { a }, { track }, dispatcher)

    @Test
    fun nextAndPreviousWalkMarkersInTimeOrder() = runTest(dispatcher) {
        val vm = vm(analysis(listOf(marker(1000), marker(3000), marker(6000))))
        advanceUntilIdle()
        assertNull(vm.state.value.currentMarker)

        // Sin marca actual, «siguiente» toma la primera tras la posición del vídeo.
        vm.savePosition(2000)
        vm.next()
        assertEquals(1, vm.state.value.currentMarker)
        assertEquals(3000L, vm.state.value.seek?.timeMs)
        vm.next()
        assertEquals(2, vm.state.value.currentMarker)
        vm.previous()
        vm.previous()
        assertEquals(0, vm.state.value.currentMarker)
        assertEquals(1000L, vm.state.value.positionMs)
    }

    @Test
    fun nextOnTheLastMarkerStays() = runTest(dispatcher) {
        val vm = vm(analysis(listOf(marker(1000), marker(3000))))
        advanceUntilIdle()
        vm.select(1)
        val before = vm.state.value
        vm.next()
        assertEquals(1, vm.state.value.currentMarker)
        assertEquals(before.seek, vm.state.value.seek)
        // Y «anterior» en la primera tampoco se mueve.
        vm.select(0)
        vm.previous()
        assertEquals(0, vm.state.value.currentMarker)
    }

    @Test
    fun analysisWithoutVideoShowsSummaryOnly() = runTest(dispatcher) {
        var readTrackCalled = false
        val vm = ReviewViewModel(1, { analysis(listOf(marker(1000)), video = null, pose = null) }, { readTrackCalled = true; track }, dispatcher)
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()
        val s = vm.state.value
        assertFalse(s.loading)
        assertNotNull(s.analysis)
        assertFalse(s.hasVideo)
        assertNull(s.track)
        assertFalse(readTrackCalled)
    }

    @Test
    fun missingAnalysisAndUnreadablePointsAreHandled() = runTest(dispatcher) {
        val missing = vm(null)
        advanceUntilIdle()
        assertFalse(missing.state.value.loading)
        assertNull(missing.state.value.analysis)

        // Si los puntos no se pueden leer, se ve el vídeo sin esqueleto.
        val broken = ReviewViewModel(1, { analysis(listOf(marker(1000))) }, { throw java.io.IOException("roto") }, dispatcher)
        advanceUntilIdle()
        assertTrue(broken.state.value.hasVideo)
        assertNull(broken.state.value.track)
    }

    @Test
    fun skeletonToggleAndMarkerFollowThePosition() = runTest(dispatcher) {
        val vm = vm(analysis(listOf(marker(1000))))
        advanceUntilIdle()
        assertTrue(vm.state.value.skeletonVisible)
        vm.toggleSkeleton()
        assertFalse(vm.state.value.skeletonVisible)

        vm.select(0)
        vm.onPosition(5000) // no está reproduciendo: se ignora
        assertEquals(0, vm.state.value.currentMarker)
        vm.onPlaying(true)
        vm.onPosition(1200)
        assertEquals(0, vm.state.value.currentMarker)
        vm.onPosition(2500) // se alejó de la marca
        assertNull(vm.state.value.currentMarker)
    }
}
