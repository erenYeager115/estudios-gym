package com.estudiosgym.app.data.training

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.db.SavedEntity
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Gear
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class MutableClock(var now: Instant) : Clock() {
    override fun instant() = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    fun pass(duration: Duration) { now = now.plus(duration) }
}

@RunWith(AndroidJUnit4::class)
class TrainingRepositoryTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val catalog = ExerciseCatalog.fromAssets(context)
    private val clock = MutableClock(Instant.parse("2026-12-01T10:00:00Z"))
    private lateinit var db: AppDatabase
    private lateinit var repo: TrainingRepository

    private val bench = RoutineExercise("press-banca-barra", 3, 6, 10, 150)
    private val squat = RoutineExercise("sentadilla-barra", 3, 6, 10, 150)
    private val routine = Routine(listOf(RoutineDay("Día A", listOf(bench)), RoutineDay("Día B", listOf(squat))))
    private val profile = UserProfile(
        Sex.MALE, 30, 175, 75.0, Goal.MUSCLE, 75.0, Level.INTERMEDIATE, 2, 60, Gear.FULL_GYM, false, emptySet(), emptySet(),
    )

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = TrainingRepository(db, catalog, clock, zone = ZoneOffset.UTC)
        repo.saveProfileAndRoutine(profile, routine)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun active() = repo.activeSession.first()!!

    /** Hace todas las series de la sesión activa y la termina. */
    private suspend fun train(routineId: Long, weight: Double, reps: Int): SessionSummary? {
        val id = repo.startSession(routineId)
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, weight, reps, false, true) }
        clock.pass(Duration.ofMinutes(45))
        val summary = repo.finishSession(id)
        clock.pass(Duration.ofDays(3))
        return summary
    }

    @Test
    fun onlyOneActiveSession() = runBlocking {
        val first = repo.startSession(1L)
        assertEquals(first, repo.startSession(2L))
        assertEquals("Día A", active().header.dayName)
    }

    @Test
    fun startPrefillsPlannedSets() = runBlocking {
        repo.startSession(1L)
        val exercise = active().exercises.single()
        assertEquals(3, exercise.sets.size)
        assertNull(exercise.sets[0].weightKg)
        assertEquals(6, exercise.sets[0].reps)
        assertEquals(75.0, active().header.bodyWeightKg!!, 0.0)
        assertNotNull(exercise.suggestion)
    }

    @Test
    fun finishingWithoutDoneSetsDeletesSession() = runBlocking {
        val id = repo.startSession(1L)
        assertNull(repo.finishSession(id))
        assertTrue(repo.history.first().isEmpty())
        assertNull(repo.activeSession.first())
    }

    @Test
    fun activeSessionKnowsTheBestWeightLiftedBefore() = runBlocking {
        train(1L, 60.0, 10)
        repo.startSession(1L)
        assertEquals(60.0, active().exercises.single().previousBestKg!!, 0.0)
    }

    @Test
    fun loggingASetDoesNotRecalculateTheSuggestion() = runBlocking {
        train(1L, 60.0, 10)
        repo.startSession(1L)
        val before = active().exercises.single()
        repo.updateSet(before.sets[0].id, 62.5, 6, false, true)
        assertSame(before.suggestion, active().exercises.single().suggestion)
    }

    @Test
    fun correctingAPastWorkoutChangesTheSuggestion() = runBlocking {
        train(1L, 60.0, 10)
        val past = repo.history.first().single().id
        repo.startSession(1L)
        assertEquals(62.5, active().exercises.single().suggestion!!.weightKg!!, 0.0)
        repo.session(past)!!.exercises.single().sets.forEach { repo.updateSet(it.id, 40.0, 10, false, true) }
        assertEquals(42.5, active().exercises.single().suggestion!!.weightKg!!, 0.0)
    }

    @Test
    fun secondSessionGetsSuggestion() = runBlocking {
        train(1L, 60.0, 10)
        repo.startSession(1L)
        val exercise = active().exercises.single()
        assertEquals(62.5, exercise.suggestion!!.weightKg!!, 0.0)
        assertEquals(62.5, exercise.sets[0].weightKg!!, 0.0)
    }

    @Test
    fun doneSetNeedsValidWeight() = runBlocking {
        repo.startSession(1L)
        val set = active().exercises.single().sets[0]
        listOf<Pair<Double?, Int>>(null to 8, -1.0 to 8, 501.0 to 8, 60.0 to 101).forEach { (weight, reps) ->
            try {
                repo.updateSet(set.id, weight, reps, false, true)
                fail("$weight $reps")
            } catch (expected: IllegalArgumentException) {
            }
        }
        assertEquals(false, active().exercises.single().sets[0].done)
    }

    @Test
    fun unknownExerciseDoesNotBreakSession() = runBlocking {
        repo.saveRoutine(Routine(listOf(RoutineDay("X", listOf(RoutineExercise("no-existe", 2, 8, 12, 60))))))
        repo.startSession(1L)
        val exercise = active().exercises.single()
        assertNull(exercise.suggestion)
        repo.updateSet(exercise.sets[0].id, 10.0, 8, false, true)
        assertNotNull(repo.finishSession(active().header.id))
    }

    @Test
    fun emptyRoutineIsRejected() = runBlocking {
        try {
            repo.saveProfileAndRoutine(profile, Routine(listOf(RoutineDay("A", emptyList()))))
            fail("debía fallar")
        } catch (expected: IllegalArgumentException) {
        }
        assertEquals(routine, repo.routine.first())
    }

    @Test
    fun nextDayRotatesAndSkipsEmptyDays() = runBlocking {
        assertEquals(0, repo.nextDayIndex())
        train(1L, 60.0, 8)
        assertEquals(1, repo.nextDayIndex())
        train(2L, 60.0, 8)
        assertEquals(0, repo.nextDayIndex())
        train(1L, 60.0, 8)
        repo.saveRoutine(Routine(listOf(routine.days[0], RoutineDay("Vacío", emptyList()))))
        assertEquals(0, repo.nextDayIndex())
    }

    @Test
    fun summaryCountsVolumeAndRecords() = runBlocking {
        assertEquals(emptyList<String>(), train(1L, 60.0, 8)!!.recordExerciseIds)
        val summary = train(1L, 62.5, 8)!!
        assertEquals(45, summary.minutes)
        assertEquals(3, summary.sets)
        assertEquals(1500.0, summary.volumeKg, 0.0)
        assertEquals(listOf("press-banca-barra"), summary.recordExerciseIds)
    }

    @Test
    fun swapKeepsDoneSetsAndRoutine() = runBlocking {
        repo.startSession(1L)
        val before = active().exercises.single()
        repo.updateSet(before.sets[0].id, 60.0, 8, false, true)
        repo.swapExercise(before.id, "press-banca-mancuernas")
        val after = active().exercises
        assertEquals(listOf("press-banca-barra", "press-banca-mancuernas"), after.map { it.exerciseId })
        assertEquals(1, after[0].sets.size)
        assertEquals(2, after[1].sets.size)
        assertEquals(routine, repo.routine.first())
    }

    @Test
    fun swapWithoutDoneSetsReplacesInPlace() = runBlocking {
        repo.startSession(1L)
        repo.swapExercise(active().exercises.single().id, "press-banca-mancuernas")
        assertEquals(listOf("press-banca-mancuernas"), active().exercises.map { it.exerciseId })
        assertEquals(3, active().exercises.single().sets.size)
    }

    @Test
    fun deletingSessionDeletesItsSets() = runBlocking {
        train(1L, 60.0, 10)
        repo.deleteSession(repo.history.first().single().id)
        assertTrue(repo.performances("press-banca-barra").isEmpty())
    }

    @Test
    fun effortAndSkipAreStored() = runBlocking {
        repo.startSession(1L)
        val id = active().exercises.single().id
        repo.setEffort(id, Effort.PLENTY)
        repo.setSkipped(id, true)
        assertEquals(Effort.PLENTY, active().exercises.single().effort)
        assertEquals(true, active().exercises.single().skipped)
    }

    @Test
    fun editingAFinishedSessionChangesSuggestion() = runBlocking {
        train(1L, 60.0, 10)
        val session = repo.session(repo.history.first().single().id)!!
        repo.updateSet(session.exercises.single().sets[2].id, 60.0, 8, false, true)
        repo.startSession(1L)
        assertEquals(60.0, active().exercises.single().suggestion!!.weightKg!!, 0.0)
    }

    @Test
    fun bodyWeightsAreNewestFirstAndSessionKeepsItsOwn() = runBlocking {
        train(1L, 60.0, 8)
        repo.addBodyWeight(77.5)
        assertEquals(listOf(77.5, 75.0), repo.bodyWeights.first().map { it.kg })
        assertEquals(75.0, repo.history.first().single().bodyWeightKg!!, 0.0)
    }

    @Test
    fun incrementCanBeChanged() = runBlocking {
        assertEquals(2.5, repo.increment("press-banca-barra"), 0.0)
        repo.setIncrement("press-banca-barra", 5.0)
        train(1L, 60.0, 10)
        repo.startSession(1L)
        assertEquals(65.0, active().exercises.single().suggestion!!.weightKg!!, 0.0)
    }

    @Test
    fun removingEverySetOfAFinishedSessionDeletesIt() = runBlocking {
        train(1L, 60.0, 8)
        val id = repo.history.first().single().id
        assertEquals(3, repo.historyEntries.first().single().sets)
        repo.session(id)!!.exercises.single().sets.forEach { repo.removeSet(it.id) }
        assertTrue(repo.history.first().isEmpty())
    }

    @Test
    fun removingEverySetOfTheActiveSessionKeepsIt() = runBlocking {
        repo.startSession(1L)
        active().exercises.single().sets.forEach { repo.removeSet(it.id) }
        assertEquals(1, active().exercises.size)
    }

    @Test
    fun exportClearImportRestoresEverything() = runBlocking {
        db.dao().insertSaved(SavedEntity("estudio-1", 1))
        repo.setIncrement("press-banca-barra", 5.0)
        train(1L, 60.0, 10)
        repo.addBodyWeight(76.5)
        val text = repo.export()
        val before = repo.history.first()
        val sets = repo.performances("press-banca-barra")

        repo.clearTraining()
        assertTrue(repo.history.first().isEmpty())
        assertNull(repo.routine.first())
        db.dao().deleteSaved("estudio-1")

        repo.import((decodeBackup(text) as BackupResult.Ok).backup)
        assertEquals(profile, repo.profile.first())
        assertEquals(routine, repo.routine.first())
        assertEquals(before.map { it.copy(id = 0) }, repo.history.first().map { it.copy(id = 0) })
        assertEquals(sets, repo.performances("press-banca-barra"))
        assertEquals(listOf(76.5, 75.0), repo.bodyWeights.first().map { it.kg })
        assertEquals(5.0, repo.increment("press-banca-barra"), 0.0)
        assertEquals(listOf("estudio-1"), db.dao().savedIdList())
    }

    @Test
    fun importKeepsUnknownExerciseIds() = runBlocking {
        repo.saveRoutine(Routine(listOf(RoutineDay("X", listOf(RoutineExercise("no-existe", 2, 8, 12, 60))))))
        train(1L, 10.0, 8)
        repo.import((decodeBackup(repo.export()) as BackupResult.Ok).backup)
        val id = repo.history.first().single().id
        assertEquals("no-existe", repo.session(id)!!.exercises.single().exerciseId)
    }

    @Test
    fun activeSessionIsNotExported() = runBlocking {
        repo.startSession(1L)
        val backup = (decodeBackup(repo.export()) as BackupResult.Ok).backup
        assertTrue(backup.sessions.isEmpty())
    }

    @Test
    fun trainingLogOnlyHasDoneSetsOfFinishedSessions() = runBlocking {
        train(1L, 60.0, 8)
        val first = repo.history.first().single().id
        // Una serie desmarcada después, un calentamiento y un entreno sin terminar.
        val sets = repo.session(first)!!.exercises.single().sets
        repo.updateSet(sets[0].id, 20.0, 10, true, true)
        repo.updateSet(sets[2].id, 60.0, 8, false, false)
        repo.startSession(2L)
        repo.updateSet(active().exercises.single().sets[0].id, 100.0, 5, false, true)

        val log = repo.trainingLog.first()
        val entry = log.exercises.single()
        assertEquals(first, entry.sessionId)
        assertEquals(LocalDate.of(2026, 12, 1), entry.date)
        assertEquals("press-banca-barra", entry.exerciseId)
        assertEquals(Measure.REPS, entry.measure)
        assertEquals(75.0, entry.bodyWeightKg, 0.0)
        assertEquals(listOf(SetLog(20.0, 10, true), SetLog(60.0, 8, false)), entry.sets)
        assertEquals(listOf(75.0), log.bodyWeights.map { it.kg })
        assertEquals(profile, log.profile)
    }

    @Test
    fun trainingLogGoesByDateAndFillsInTheBodyWeight() = runBlocking {
        fun session(day: String, bodyKg: Double?) = BackupSession(
            "${day}T10:00:00Z", "${day}T11:00:00Z", 0, "Día A", bodyKg,
            listOf(
                BackupExercise("press-banca-barra", Measure.REPS, 6, 10, 1, 150, null, false, listOf(BackupSet(60.0, 8, false))),
                BackupExercise("no-existe", Measure.REPS, 6, 10, 1, 150, null, false, listOf(BackupSet(10.0, 8, false))),
            ),
        )
        val backup = Backup(
            exportedAt = "2026-12-01T10:00:00Z", profile = profile, routine = routine,
            sessions = listOf(session("2026-11-18", null), session("2026-11-03", null), session("2026-11-25", 90.0)),
            bodyWeights = listOf(BackupWeight("2026-11-01T08:00:00Z", 80.0), BackupWeight("2026-11-20T08:00:00Z", 82.0)),
            increments = emptyMap(), savedStudies = emptyList(),
        )

        repo.import(backup)
        val log = repo.trainingLog.first().exercises
        assertEquals(listOf(3, 3, 18, 18, 25, 25), log.map { it.date.dayOfMonth })
        assertEquals(listOf("press-banca-barra", "no-existe"), log.take(2).map { it.exerciseId })
        assertEquals(listOf(80.0, 80.0, 82.0, 82.0, 90.0, 90.0), log.map { it.bodyWeightKg })

        repo.import(backup.copy(bodyWeights = emptyList()))
        assertEquals(75.0, repo.trainingLog.first().exercises.first().bodyWeightKg, 0.0)
        repo.import(backup.copy(bodyWeights = emptyList(), profile = null))
        assertEquals(70.0, repo.trainingLog.first().exercises.first().bodyWeightKg, 0.0)
    }

    @Test
    fun compareAsSurvivesAnsweringAgain() = runBlocking {
        val unsaid = profile.copy(sex = Sex.UNSPECIFIED)
        repo.saveProfileAndRoutine(unsaid, routine)
        repo.setCompareAs(Sex.FEMALE)
        assertEquals(unsaid.copy(compareAs = Sex.FEMALE), repo.profile.first())
        repo.saveProfileAndRoutine(unsaid.copy(age = 31), routine)
        assertEquals(unsaid.copy(age = 31, compareAs = Sex.FEMALE), repo.profile.first())
        repo.saveProfileAndRoutine(unsaid.copy(compareAs = Sex.MALE), routine)
        assertEquals(Sex.MALE, repo.profile.first()!!.compareAs)

        try {
            repo.setCompareAs(Sex.UNSPECIFIED)
            fail("debía fallar")
        } catch (expected: IllegalArgumentException) {
        }
        assertEquals(Sex.MALE, repo.profile.first()!!.compareAs)

        repo.clearTraining()
        repo.setCompareAs(Sex.FEMALE)
        assertNull(repo.profile.first())
    }

    @Test
    fun compareAsTravelsInTheBackup() = runBlocking {
        repo.setCompareAs(Sex.FEMALE)
        val text = repo.export()
        repo.clearTraining()
        repo.import((decodeBackup(text) as BackupResult.Ok).backup)
        assertEquals(Sex.FEMALE, repo.profile.first()!!.compareAs)
    }

    @Test
    fun clearTrainingKeepsSavedStudies() = runBlocking {
        db.dao().insertSaved(SavedEntity("estudio-1", 1))
        train(1L, 60.0, 8)
        repo.clearTraining()
        assertEquals(listOf("estudio-1"), db.dao().savedIdList())
        assertTrue(repo.bodyWeights.first().isEmpty())
        assertNull(repo.profile.first())
    }
}
