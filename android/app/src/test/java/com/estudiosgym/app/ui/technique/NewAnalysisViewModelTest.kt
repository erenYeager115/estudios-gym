package com.estudiosgym.app.ui.technique

import com.estudiosgym.app.data.technique.CreateResult
import com.estudiosgym.app.domain.technique.Rejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewAnalysisViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    // En las pruebas locales `Uri` no funciona: el origen del vídeo es un texto cualquiera.
    private val source = "video"

    @Test
    fun pickingAVideoStartsAnalyzingAndEndsDone() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val vm = NewAnalysisViewModel<String> { exercise, _, onProgress ->
            assertEquals("sentadilla-barra", exercise)
            onProgress(0.5f)
            gate.await()
            CreateResult.Saved(42)
        }
        assertEquals(NewAnalysisState.ChooseExercise, vm.state.value)
        vm.chooseExercise("sentadilla-barra")
        assertEquals(NewAnalysisState.Guide("sentadilla-barra"), vm.state.value)

        vm.videoPicked(source)
        assertEquals(NewAnalysisState.Analyzing(0f), vm.state.value)
        advanceUntilIdle()
        assertEquals(NewAnalysisState.Analyzing(0.5f), vm.state.value)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(NewAnalysisState.Done(42), vm.state.value)
    }

    @Test
    fun rejectionShowsFailedWithItsReason() = runTest(dispatcher) {
        val vm = NewAnalysisViewModel<String> { _, _, _ -> CreateResult.Rejected(Rejection.FRONTAL_VIEW) }
        vm.chooseExercise("peso-muerto")
        vm.videoPicked(source)
        advanceUntilIdle()
        assertEquals(NewAnalysisState.Failed(Rejection.FRONTAL_VIEW), vm.state.value)

        // Desde el fallo se puede volver a la guía y elegir otro vídeo.
        vm.backToGuide()
        assertEquals(NewAnalysisState.Guide("peso-muerto"), vm.state.value)
    }

    @Test
    fun cancelReturnsToGuideAndCallsRepositoryCancel() = runTest(dispatcher) {
        var cancelled = false
        val vm = NewAnalysisViewModel<String> { _, _, _ ->
            try {
                kotlinx.coroutines.awaitCancellation()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
        }
        vm.chooseExercise("curl-barra")
        vm.videoPicked(source)
        advanceUntilIdle()
        assertFalse(cancelled)

        vm.cancel()
        advanceUntilIdle()
        assertTrue("el repositorio debe recibir la cancelación", cancelled)
        assertEquals(NewAnalysisState.Guide("curl-barra"), vm.state.value)
    }

    @Test
    fun anUnexpectedErrorShowsUnreadableInsteadOfCrashing() = runTest(dispatcher) {
        val vm = NewAnalysisViewModel<String> { _, _, _ -> throw java.io.IOException("disco") }
        vm.chooseExercise("remo-barra")
        vm.videoPicked(source)
        advanceUntilIdle()
        assertEquals(NewAnalysisState.Failed(Rejection.UNREADABLE), vm.state.value)
    }

    @Test
    fun lateProgressAfterCancelDoesNotChangeTheState() = runTest(dispatcher) {
        var report: (Float) -> Unit = {}
        val vm = NewAnalysisViewModel<String> { _, _, onProgress ->
            report = onProgress
            kotlinx.coroutines.awaitCancellation()
        }
        vm.chooseExercise("curl-barra")
        vm.videoPicked(source)
        advanceUntilIdle()
        vm.cancel()
        report(0.9f)
        assertEquals(NewAnalysisState.Guide("curl-barra"), vm.state.value)
    }
}
