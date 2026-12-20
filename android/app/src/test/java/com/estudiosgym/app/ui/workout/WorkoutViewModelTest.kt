package com.estudiosgym.app.ui.workout

import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.data.training.InMemorySettingsStore
import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.data.training.SessionDetail
import com.estudiosgym.app.data.training.SessionExercise
import com.estudiosgym.app.data.training.SessionHeader
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.data.training.SessionSummary
import com.estudiosgym.app.data.training.StaleSession
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.data.training.WorkoutStore
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.Suggestion
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import java.time.Instant
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

/** Un almacén en memoria con un reloj que se mueve a mano. */
class FakeWorkoutStore(
    session: SessionDetail? = null,
    var stale: StaleSession? = null,
    routine: Routine = Routine(emptyList()),
) : WorkoutStore {
    val sessionFlow = MutableStateFlow(session)
    val routinesFlow = MutableStateFlow(routine)
    var nowMs = 0L
    var nextRow = 100L
    val calls = mutableListOf<String>()

    override val activeSession: Flow<SessionDetail?> get() = sessionFlow
    override val activeHeader: Flow<SessionHeader?> get() = sessionFlow.map { it?.header }
    override val activeClock: Flow<ActiveClock?> get() = sessionFlow.map { s ->
        s?.header?.let { ActiveClock(it.id, it.startedAt.toEpochMilli(), it.pausedAt, it.pausedMs, it.dayName) }
    }
    override val profile: Flow<UserProfile?> = MutableStateFlow(null)
    override val routines: Flow<Routine> get() = routinesFlow
    var log = TrainingLog(emptyList(), emptyList(), null)
    override val trainingLog: Flow<TrainingLog> get() = flow { emit(log) }

    override suspend fun performances(exerciseId: String, limit: Int): List<Performance> = emptyList()
    override suspend fun increment(exerciseId: String) = 2.5
    var failUpdate = false
    override suspend fun updateSet(setId: Long, weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean) {
        if (failUpdate) throw IllegalStateException("no se pudo guardar")
        edit { e -> e.copy(sets = e.sets.map { if (it.id == setId) SessionSet(setId, weightKg, reps, warmup, done) else it }) }
    }
    override suspend fun addSet(sessionExerciseId: Long) {}
    override suspend fun removeSet(setId: Long) {}
    override suspend fun setSkipped(sessionExerciseId: Long, skipped: Boolean) {}
    override suspend fun setEffort(sessionExerciseId: Long, effort: Effort) {}
    override suspend fun swapExercise(sessionExerciseId: Long, exerciseId: String) {}
    var failNote = false
    override suspend fun setSessionNote(sessionId: Long, note: String?) {
        calls += "sessionNote:$note"
        if (failNote) throw IllegalStateException("no se pudo guardar")
        val s = sessionFlow.value ?: return
        sessionFlow.value = s.copy(header = s.header.copy(note = com.estudiosgym.app.domain.training.cleanNote(note)))
    }
    override suspend fun setExerciseNote(sessionExerciseId: Long, note: String?) {
        calls += "exerciseNote:$sessionExerciseId:$note"
        if (failNote) throw IllegalStateException("no se pudo guardar")
        edit { e -> if (e.id == sessionExerciseId) e.copy(note = com.estudiosgym.app.domain.training.cleanNote(note)) else e }
    }

    override suspend fun addExerciseToSession(sessionId: Long, exerciseId: String): Long {
        val id = nextRow++
        val current = sessionFlow.value!!
        sessionFlow.value = current.copy(exercises = current.exercises + exercise(id, exerciseId))
        return id
    }

    override suspend fun removeExerciseFromSession(sessionExerciseId: Long) {
        val current = sessionFlow.value!!
        sessionFlow.value = current.copy(exercises = current.exercises.filter { it.id != sessionExerciseId })
    }

    override suspend fun pause(sessionId: Long) {
        calls += "pause"
        val s = sessionFlow.value!!
        if (s.header.pausedAt == null) sessionFlow.value = s.copy(header = s.header.copy(pausedAt = nowMs))
    }

    override suspend fun resume(sessionId: Long) {
        calls += "resume"
        val s = sessionFlow.value!!
        val at = s.header.pausedAt ?: return
        sessionFlow.value = s.copy(header = s.header.copy(pausedAt = null, pausedMs = s.header.pausedMs + (nowMs - at)))
    }

    var summary: SessionSummary? = SessionSummary(10, 3, 100.0, emptyList(), 5)
    var failFinish = false
    /** Lo que tarda en guardar (tiempo virtual): da margen para cancelar a mitad. */
    var finishDelayMs = 0L
    override suspend fun finishSession(id: Long): SessionSummary? {
        calls += "finish"
        if (failFinish) throw IllegalStateException("no se pudo guardar")
        if (finishDelayMs > 0) delay(finishDelayMs)
        sessionFlow.value = null
        return summary
    }
    var failSaveWeights = false
    override suspend fun saveWeightsToRoutine(sessionId: Long): Boolean {
        calls += "saveWeights"
        if (failSaveWeights) throw IllegalStateException("no se pudo guardar")
        return true
    }
    var failDiscard = false
    override suspend fun discardSession(id: Long) {
        calls += "discard:$id"
        if (failDiscard) throw IllegalStateException("no se pudo borrar")
        sessionFlow.value = null
    }
    /** Entrenos ya guardados, para el resumen. */
    val saved = mutableMapOf<Long, SessionDetail>()
    val previous = mutableMapOf<Long, Long>()
    var failLoading = false
    override suspend fun session(id: Long): SessionDetail? {
        if (failLoading) throw IllegalStateException("no se puede leer")
        return saved[id]
    }
    override suspend fun previousSessionOf(routineId: Long, before: Long): Long? { calls += "previous:$routineId"; return previous[routineId] }

    var lastThresholdMs: Long? = null
    override suspend fun staleSession(now: Long, thresholdMs: Long): StaleSession? { calls += "stale"; lastThresholdMs = thresholdMs; return stale }
    override suspend fun closeAtLastSet(sessionId: Long): SessionSummary? { calls += "close:$sessionId"; return summary }

    private fun edit(change: (SessionExercise) -> SessionExercise) {
        val s = sessionFlow.value ?: return
        sessionFlow.value = s.copy(exercises = s.exercises.map(change))
    }
}

fun header(id: Long = 1, routineId: Long? = 1, startedAt: Long = 0, pausedAt: Long? = null, pausedMs: Long = 0) =
    SessionHeader(id, Instant.ofEpochMilli(startedAt), null, 0, "Torso A", null, routineId, pausedAt, pausedMs)

fun exercise(
    id: Long, exerciseId: String, sets: List<SessionSet> = listOf(SessionSet(id * 10, 60.0, 8, false, false)),
    suggestion: Suggestion? = null,
) = SessionExercise(id, exerciseId, Measure.REPS, 8, 12, sets.size, 90, null, false, suggestion, sets)

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutViewModelTest {

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(store: FakeWorkoutStore) =
        WorkoutViewModel(store, vibrate = {}).also { vm ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        }

    @Test fun freeWorkoutOpensEmptyWithoutCrashing() = runTest {
        val vm = viewModel(FakeWorkoutStore(SessionDetail(header(routineId = null), emptyList())))
        val state = vm.state.value
        assertTrue(state.loaded)
        assertNull(state.exercise)
        assertEquals(0, state.index)
        // Las acciones sin ejercicio no fallan.
        vm.goTo(3)
        assertNull(vm.state.value.exercise)
    }

    @Test fun freeWorkoutAddsAndRemovesExercises() = runTest {
        val store = FakeWorkoutStore(SessionDetail(header(routineId = null), emptyList()))
        val vm = viewModel(store)
        vm.addExercise("press-banca-barra")
        assertEquals(listOf("press-banca-barra"), vm.state.value.session!!.exercises.map { it.exerciseId })
        assertEquals("press-banca-barra", vm.state.value.exercise!!.exerciseId)
        vm.addExercise("remo-barra")
        // Salta al recién añadido.
        assertEquals(1, vm.state.value.index)
        assertEquals("remo-barra", vm.state.value.exercise!!.exerciseId)

        vm.removeExercise(vm.state.value.exercise!!)
        assertEquals(listOf("press-banca-barra"), vm.state.value.session!!.exercises.map { it.exerciseId })
        assertEquals(0, vm.state.value.index)
        vm.removeExercise(vm.state.value.exercise!!)
        assertNull(vm.state.value.exercise)
        assertEquals(0, vm.state.value.index)
    }

    @Test fun theWorkoutNoteAndTheExerciseNoteAreSavedAndShown() = runTest {
        val store = FakeWorkoutStore(SessionDetail(header(), listOf(exercise(1, "a"), exercise(2, "b"))))
        val vm = viewModel(store)
        vm.setSessionNote("  Dormí poco\nme molestó el hombro ")
        vm.setExerciseNote(2, "agarre cerrado")
        assertEquals("Dormí poco\nme molestó el hombro", vm.state.value.session!!.header.note)
        assertEquals(listOf(null, "agarre cerrado"), vm.state.value.session!!.exercises.map { it.note })
        // Vaciarla la quita.
        vm.setSessionNote("   ")
        assertNull(vm.state.value.session!!.header.note)
    }

    @Test fun aFailedNoteSaveShowsTheErrorInsteadOfCrashing() = runTest {
        val store = FakeWorkoutStore(SessionDetail(header(), listOf(exercise(1, "a")))).also { it.failNote = true }
        val vm = viewModel(store)
        vm.setSessionNote("algo")
        assertEquals(SAVE_FAILED_TEXT, vm.error.value)
        vm.clearError()
        vm.setExerciseNote(1, "algo")
        assertEquals(SAVE_FAILED_TEXT, vm.error.value)
    }

    @Test fun removingAMiddleExerciseKeepsThePositionOnTheNextOne() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "a"), exercise(2, "b"), exercise(3, "c"))),
        )
        val vm = viewModel(store)
        vm.goTo(1)
        vm.removeExercise(vm.state.value.exercise!!)
        assertEquals("c", vm.state.value.exercise!!.exerciseId)
    }

    @Test fun pauseStopsTheClockAndResumeContinues() = runTest {
        val store = FakeWorkoutStore(SessionDetail(header(startedAt = 1_000), emptyList()))
        val vm = viewModel(store)
        val minute = 60_000L
        store.nowMs = 1_000 + 10 * minute
        vm.togglePause()
        assertEquals(listOf("pause"), store.calls)
        val paused = store.sessionFlow.value!!.header
        val clock = ActiveClock(1, 1_000, paused.pausedAt, paused.pausedMs, "x")
        // En pausa el tiempo no avanza.
        assertEquals(10 * minute, vm.elapsedMs(clock, 1_000 + 10 * minute))
        assertEquals(10 * minute, vm.elapsedMs(clock, 1_000 + 25 * minute))

        store.nowMs = 1_000 + 25 * minute
        vm.togglePause()
        assertEquals(listOf("pause", "resume"), store.calls)
        val running = store.sessionFlow.value!!.header
        val after = ActiveClock(1, 1_000, running.pausedAt, running.pausedMs, "x")
        assertNull(after.pausedAt)
        // La pausa de 15 min no cuenta.
        assertEquals(15 * minute, vm.elapsedMs(after, 1_000 + 30 * minute))
    }

    @Test fun finishCanSaveTheWeightsInTheRoutineAfterClosingTheWorkout() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(10, 60.0, 8, false, true))))),
        )
        val vm = viewModel(store)
        vm.finish(saveWeights = true)
        assertEquals(listOf("finish", "saveWeights"), store.calls)
        assertEquals(5L, vm.finished.value!!.summary!!.sessionId)
    }

    @Test fun finishStillShowsTheSummaryWhenSavingTheWeightsFails() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(10, 60.0, 8, false, true))))),
        )
        store.failSaveWeights = true
        val vm = viewModel(store)
        vm.finish(saveWeights = true)
        val finished = vm.finished.value!!
        assertEquals(5L, finished.summary!!.sessionId)
        assertTrue(finished.weightsNotSaved)
    }

    @Test fun finishReportsNothingWhenTheWeightsAreSaved() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(10, 60.0, 8, false, true))))),
        )
        val vm = viewModel(store)
        vm.finish(saveWeights = true)
        assertFalse(vm.finished.value!!.weightsNotSaved)
    }

    @Test fun leavingWhileTheWorkoutIsBeingSavedDoesNotLeaveItHalfDone() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(10, 60.0, 8, false, true))))),
        )
        store.finishDelayMs = 1_000
        val vm = viewModel(store)
        vm.finish(saveWeights = true)
        // Pulsar «atrás» destruye el ViewModel y cancela su ámbito mientras se guarda.
        vm.viewModelScope.cancel()
        advanceUntilIdle()
        assertNull("el entreno ha quedado guardado", store.sessionFlow.value)
        assertEquals(listOf("finish", "saveWeights"), store.calls)
    }

    @Test fun finishWithoutTheOptionLeavesTheRoutineAlone() = runTest {
        val store = FakeWorkoutStore(
            SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(10, 60.0, 8, false, true))))),
        )
        val vm = viewModel(store)
        vm.finish()
        assertEquals(listOf("finish"), store.calls)
    }

    @Test fun noWeightsAreSavedWhenNothingWasDone() = runTest {
        val store = FakeWorkoutStore(SessionDetail(header(), listOf(exercise(1, "press-banca-barra"))))
        store.summary = null
        val vm = viewModel(store)
        vm.finish(saveWeights = true)
        assertEquals(listOf("finish"), store.calls)
    }

    // ── Entrenos olvidados ────────────────────────────────────────────────

    private fun stale(lastSetAt: Long? = 5_000L) = StaleSession(9, "Torso A", 0, lastSetAt, 5 * HOUR, 4 * HOUR)

    @Test fun staleDialogActions() = runTest {
        val store = FakeWorkoutStore(stale = stale())
        val vm = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        // Hasta que no se mira (al abrir o al volver a primer plano) no hay aviso.
        assertNull(vm.stale.value)
        vm.check()
        assertEquals(stale(), vm.stale.value)

        // Seguir: se cierra el aviso y no se toca el entreno.
        vm.keepGoing()
        assertNull(vm.stale.value)
        assertEquals(listOf("stale"), store.calls)

        val again = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        again.check()
        again.finishIt()
        assertNull(again.stale.value)
        assertTrue("close:9" in store.calls)

        val third = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        third.check()
        third.discard()
        assertNull(third.stale.value)
        assertTrue("discard:9" in store.calls)
    }

    @Test fun noDialogWhenNothingIsStale() = runTest {
        val vm = StaleWorkoutViewModel(FakeWorkoutStore(stale = null), now = { 0 })
        vm.check()
        assertNull(vm.stale.value)
    }

    @Test fun backInTheForegroundAsksAgainWhenTheWorkoutWentStaleMeanwhile() = runTest {
        val store = FakeWorkoutStore(stale = null)
        val vm = StaleWorkoutViewModel(store, now = { 20 * HOUR })
        vm.check()
        assertNull(vm.stale.value)
        // La app seguía viva (servicio en marcha) y mientras tanto el entreno quedó olvidado.
        store.stale = stale()
        vm.check()
        assertEquals(stale(), vm.stale.value)
    }

    @Test fun doesNotAskAgainWhileTheDialogIsOpen() = runTest {
        val store = FakeWorkoutStore(stale = stale())
        val vm = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        vm.check()
        vm.check()
        vm.check()
        assertEquals(listOf("stale"), store.calls)
    }

    @Test fun keepGoingSilencesTheQuestionUntilAnotherThresholdPasses() = runTest {
        var now = 5 * HOUR
        val store = FakeWorkoutStore(stale = stale())
        val vm = StaleWorkoutViewModel(store, now = { now }, snoozeMs = 3 * HOUR)
        vm.check()
        vm.keepGoing()
        // Vuelve a primer plano varias veces: no insiste con el mismo entreno.
        now += HOUR
        vm.check()
        assertNull(vm.stale.value)
        now += 2 * HOUR - 1
        vm.check()
        assertNull(vm.stale.value)
        // Pasado otro umbral entero sin tocarlo, vuelve a preguntar.
        now += 2
        vm.check()
        assertEquals(stale(), vm.stale.value)
    }

    @Test fun keepGoingDoesNotSilenceAnotherWorkout() = runTest {
        val store = FakeWorkoutStore(stale = stale())
        val vm = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        vm.check()
        vm.keepGoing()
        val other = stale().copy(sessionId = 12)
        store.stale = other
        vm.check()
        assertEquals(other, vm.stale.value)
    }

    @Test fun staleFailuresDoNotCrashAndSayWhatHappened() = runTest {
        val store = FakeWorkoutStore(stale = stale())
        store.failDiscard = true
        val vm = StaleWorkoutViewModel(store, now = { 5 * HOUR })
        vm.check()
        vm.discard()
        assertEquals(SAVE_FAILED_TEXT, vm.error.value)
        vm.clearError()
        assertNull(vm.error.value)
    }

    @Test fun failingToFinishKeepsTheWorkoutOpenAndAllowsRetry() = runTest {
        val store = FakeWorkoutStore(session = SessionDetail(header(), listOf(exercise(1, "press-banca-barra"))))
        val vm = viewModel(store)
        store.failFinish = true
        vm.finish()
        assertNotNull(vm.error.value)
        assertNull(vm.finished.value)
        // El botón sigue funcionando: se puede volver a intentar.
        store.failFinish = false
        vm.clearError()
        vm.finish()
        assertNotNull(vm.finished.value)
    }

    @Test fun failingToSaveASetDoesNotCrash() = runTest {
        val store = FakeWorkoutStore(session = SessionDetail(header(), listOf(exercise(1, "press-banca-barra"))))
        store.failUpdate = true
        val vm = viewModel(store)
        val e = store.sessionFlow.value!!.exercises.first()
        vm.save(e, e.sets.first(), 60.0, 8, warmup = false, done = false)
        assertEquals(SAVE_FAILED_TEXT, vm.error.value)
    }

    // ── Lógica pura ──────────────────────────────────────────────────────

    @Test fun staleTextUsesIdleTimeWithSpanishPlurals() {
        assertEquals("1 hora", idleText(HOUR + 10))
        assertEquals("3 horas", idleText(3 * HOUR + 59 * 60_000))
        assertEquals("menos de una hora", idleText(20 * 60_000L))
        assertEquals("1 día", idleText(24 * HOUR + 5))
        assertEquals("2 días", idleText(50 * HOUR))
    }

    private fun day(planned: Int) = RoutineDay(
        "Torso A",
        listOf(RoutineExercise("press-banca-barra", planned, 8, 12, 90), RoutineExercise("remo-barra", 3, 8, 12, 90)),
        1,
    )

    @Test fun savingWeightsWarnsWhenTheRoutineWouldGetShorter() {
        val session = SessionDetail(
            header(),
            listOf(
                exercise(1, "press-banca-barra", listOf(
                    SessionSet(1, 60.0, 8, false, true), SessionSet(2, 60.0, 8, false, true), SessionSet(3, 60.0, 8, false, false),
                )),
                // Sin ninguna serie hecha no se toca.
                exercise(2, "remo-barra"),
            ),
        )
        val shortened = routineShortenings(session, day(3))
        assertEquals(listOf(Shortening("press-banca-barra", 3, 2)), shortened)
    }

    @Test fun savingWeightsDoesNotWarnWhenAllPlannedSetsAreDone() {
        val sets = List(3) { SessionSet(it.toLong(), 60.0, 8, false, true) } + SessionSet(9, 20.0, 8, true, true)
        val session = SessionDetail(header(), listOf(exercise(1, "press-banca-barra", sets)))
        assertTrue(routineShortenings(session, day(3)).isEmpty())
    }

    @Test fun canSaveWeightsOnlyFromARoutineWithDoneSets() {
        val done = SessionDetail(header(), listOf(exercise(1, "press-banca-barra", listOf(SessionSet(1, 60.0, 8, false, true)))))
        assertTrue(canSaveWeights(done, day(3)))
        assertFalse(canSaveWeights(done, null))
        assertFalse(canSaveWeights(done.copy(header = header(routineId = null)), day(3)))
        assertFalse(canSaveWeights(SessionDetail(header(), listOf(exercise(1, "press-banca-barra"))), day(3)))
    }

    @Test fun suggestionHintOnlyWhenPlannedValuesDiffer() {
        val suggestion = Suggestion(62.5, listOf(8, 8), "porque sí")
        val same = exercise(1, "a", listOf(SessionSet(1, 62.5, 8, false, false), SessionSet(2, 62.5, 8, false, false)), suggestion)
        val planned = exercise(1, "a", listOf(SessionSet(1, 60.0, 8, false, false), SessionSet(2, 60.0, 8, false, false)), suggestion)
        val none = exercise(1, "a", listOf(SessionSet(1, 60.0, 8, false, false)), null)
        assertFalse(suggestionDiffers(same))
        assertTrue(suggestionDiffers(planned))
        assertFalse(suggestionDiffers(none))
        // Con series ya hechas y el resto como sugiere la app, no hay pista.
        val partial = exercise(
            1, "a",
            listOf(
                SessionSet(1, 62.5, 8, false, true), SessionSet(2, 62.5, 8, false, true),
                SessionSet(3, 62.5, 7, false, false), SessionSet(4, 62.5, 7, false, false),
            ),
            Suggestion(62.5, listOf(8, 8, 7, 7), "x"),
        )
        assertFalse(suggestionDiffers(partial))
        // Un calentamiento delante no desplaza la comparación.
        val withWarmup = partial.copy(sets = listOf(SessionSet(0, 20.0, 5, true, true)) + partial.sets)
        assertFalse(suggestionDiffers(withWarmup))
    }

    private companion object {
        const val HOUR = 3_600_000L
    }

    // ── Ajustes de entreno ────────────────────────────────────────────────

    private fun TestScope.settingsViewModel(
        store: FakeWorkoutStore,
        settings: InMemorySettingsStore,
        vibrations: MutableList<String> = mutableListOf(),
    ) = WorkoutViewModel(store, vibrate = { vibrations += "vibra" }, settings = settings, playSound = { vibrations += "suena" }).also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    }

    private fun oneSetWorkout() = FakeWorkoutStore(session = SessionDetail(header(), listOf(exercise(1, "press-banca-barra"))))

    @Test fun restStartsByDefaultWhenASetIsMarked() = runTest {
        val store = oneSetWorkout()
        val vm = settingsViewModel(store, InMemorySettingsStore())
        val e = store.sessionFlow.value!!.exercises.first()
        vm.save(e, e.sets.first(), 60.0, 8, warmup = false, done = true)
        assertNotNull(vm.rest.value)
    }

    @Test fun noAutomaticRestWhenTheSettingIsOff() = runTest {
        val store = oneSetWorkout()
        val vm = settingsViewModel(store, InMemorySettingsStore(TrainingSettings(autoStartRest = false)))
        val e = store.sessionFlow.value!!.exercises.first()
        vm.save(e, e.sets.first(), 60.0, 8, warmup = false, done = true)
        assertNull(vm.rest.value)
        // La serie sí se guarda.
        assertTrue(store.sessionFlow.value!!.exercises.first().sets.first().done)
    }

    @Test fun restEndAlertsFollowTheSettingsAtTheEnd() = runTest {
        val store = oneSetWorkout()
        val settings = InMemorySettingsStore(TrainingSettings(restVibrate = true, restSound = false))
        val alerts = mutableListOf<String>()
        val vm = settingsViewModel(store, settings, alerts)
        val e = store.sessionFlow.value!!.exercises.first()
        vm.save(e, e.sets.first(), 60.0, 8, warmup = false, done = true)
        // Se cambia a mitad del descanso: vale lo de ahora.
        settings.update { it.copy(restVibrate = false, restSound = true) }
        advanceUntilIdle()
        assertEquals(listOf("suena"), alerts)
        assertNull(vm.rest.value)
    }

    @Test fun manualRestStartsWithTheExerciseRestEvenWithAutoStartOff() = runTest {
        val store = oneSetWorkout()
        val vm = settingsViewModel(store, InMemorySettingsStore(TrainingSettings(autoStartRest = false)))
        val e = store.sessionFlow.value!!.exercises.first()
        vm.startRestFor(e)
        val timer = vm.rest.value
        assertNotNull(timer)
        // El reloj es real: unos milisegundos de margen.
        assertTrue(timer!!.remainingSeconds(java.time.Instant.now()) in (e.restSeconds - 1L)..(e.restSeconds + 1L))
        vm.skipRest()
        assertNull(vm.rest.value)
    }

    @Test fun vibrateAndSoundCanBothBeOff() = runTest {
        val store = oneSetWorkout()
        val alerts = mutableListOf<String>()
        val vm = settingsViewModel(store, InMemorySettingsStore(TrainingSettings(restVibrate = false, restSound = false)), alerts)
        val e = store.sessionFlow.value!!.exercises.first()
        vm.save(e, e.sets.first(), 60.0, 8, warmup = false, done = true)
        advanceUntilIdle()
        assertTrue(alerts.isEmpty())
        assertNull(vm.rest.value)
    }

    @Test fun staleCheckUsesTheConfiguredThreshold() = runTest {
        val store = FakeWorkoutStore(stale = null)
        val settings = InMemorySettingsStore(TrainingSettings(staleHours = 6))
        val vm = StaleWorkoutViewModel(store, now = { 0 }, settings = settings)
        vm.check()
        assertEquals(6 * HOUR, store.lastThresholdMs)
        settings.update { it.copy(staleHours = 2) }
        vm.check()
        assertEquals(2 * HOUR, store.lastThresholdMs)
    }

    @Test fun keepGoingSnoozesForTheConfiguredThreshold() = runTest {
        val store = FakeWorkoutStore(stale = stale())
        var now = 5 * HOUR
        val vm = StaleWorkoutViewModel(store, now = { now }, settings = InMemorySettingsStore(TrainingSettings(staleHours = 2)))
        vm.check()
        vm.keepGoing()
        now += 2 * HOUR - 1
        vm.check()
        assertNull(vm.stale.value)
        now += 2
        vm.check()
        assertNotNull(vm.stale.value)
    }
}
