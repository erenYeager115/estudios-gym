package com.estudiosgym.app.data.training

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.db.SavedEntity
import com.estudiosgym.app.data.db.SessionEntity
import com.estudiosgym.app.data.db.SessionExerciseEntity
import com.estudiosgym.app.data.db.SetEntity
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Gear
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.PlannedSet
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.setPlanned
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val settings = InMemorySettingsStore()

    private val bench = RoutineExercise("press-banca-barra", 3, 6, 10, 150)
    private val squat = RoutineExercise("sentadilla-barra", 3, 6, 10, 150)
    private val routine = Routine(listOf(RoutineDay("Día A", listOf(bench), 1), RoutineDay("Día B", listOf(squat), 2)), lastId = 2)
    private val profile = UserProfile(
        Sex.MALE, 30, 175, 75.0, Goal.MUSCLE, 75.0, Level.INTERMEDIATE, 2, 60, Gear.FULL_GYM, false, emptySet(), emptySet(),
    )

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = TrainingRepository(db, catalog, clock, zone = ZoneOffset.UTC, settings = settings)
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
    fun appendingRoutinesKeepsTheExistingOnesAndTheComparisonTable() = runBlocking {
        repo.setCompareAs(Sex.FEMALE)
        val generated = listOf(RoutineDay("Día A", listOf(squat)), RoutineDay("Nueva", listOf(bench)), RoutineDay("Vacía", emptyList()))
        repo.saveProfileAndAppendRoutines(profile.copy(weightKg = 80.0, compareAs = null), generated)
        val days = repo.routines.first().days
        // Las dos de antes siguen igual; se añaden las que tienen ejercicios, con ids nuevos y sin repetir nombres.
        assertEquals(listOf("Día A", "Día B", "Día A (2)", "Nueva"), days.map { it.name })
        assertEquals(routine.days, days.take(2))
        assertEquals(listOf(1L, 2L, 3L, 4L), days.map { it.id })
        assertEquals(Sex.FEMALE, repo.profile.first()!!.compareAs)
        assertEquals(80.0, repo.bodyWeights.first().first().kg, 0.0)
    }

    @Test
    fun savingOnlyTheAnswersLeavesTheRoutinesAlone() = runBlocking {
        repo.saveProfileOnly(profile.copy(weightKg = 77.0))
        assertEquals(routine, repo.routines.first())
        assertEquals(77.0, repo.profile.first()!!.weightKg, 0.0)
        assertEquals(77.0, repo.bodyWeights.first().first().kg, 0.0)
    }

    @Test
    fun appendingWorksWithoutAnyRoutineYet() = runBlocking {
        db.training().deleteRoutine()
        repo.saveProfileAndAppendRoutines(profile, listOf(RoutineDay("Torso", listOf(bench))))
        assertEquals(listOf("Torso"), repo.routines.first().days.map { it.name })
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
        assertEquals(profile, repo.profile.first()!!.copy(ageAnsweredAt = null))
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
        assertEquals(profile, log.profile!!.copy(ageAnsweredAt = null))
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
        assertEquals(unsaid.copy(compareAs = Sex.FEMALE), repo.profile.first()!!.copy(ageAnsweredAt = null))
        // Al contestar se guarda el día para que la edad avance sola.
        assertNotNull(repo.profile.first()!!.ageAnsweredAt)
        repo.saveProfileAndRoutine(unsaid.copy(age = 31), routine)
        assertEquals(unsaid.copy(age = 31, compareAs = Sex.FEMALE), repo.profile.first()!!.copy(ageAnsweredAt = null))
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

    // ── Notas de los ejercicios (estrellas) ──────────────────────────────────

    @Test
    fun ratingsAreSetChangedAndRemoved() = runBlocking {
        assertTrue(repo.ratings.first().isEmpty())
        repo.setRating("press-banca-barra", 4)
        repo.setRating("sentadilla-barra", 2)
        repo.setRating("sentadilla-barra", 5)
        assertEquals(mapOf("press-banca-barra" to 4, "sentadilla-barra" to 5), repo.ratings.first())
        repo.setRating("press-banca-barra", null)
        assertEquals(mapOf("sentadilla-barra" to 5), repo.ratings.first())
        listOf(0, 6).forEach { stars ->
            try {
                repo.setRating("sentadilla-barra", stars)
                fail("$stars")
            } catch (expected: IllegalArgumentException) {
            }
        }
        assertEquals(mapOf("sentadilla-barra" to 5), repo.ratings.first())
    }

    @Test
    fun clearTrainingAlsoRemovesTheRatings() = runBlocking {
        repo.setRating("press-banca-barra", 4)
        repo.clearTraining()
        assertTrue(repo.ratings.first().isEmpty())
    }

    @Test
    fun olderBackupsKeepTheChosenBodyLook() = runBlocking {
        val backup = (decodeBackup(repo.export()) as BackupResult.Ok).backup
        settings.update { it.copy(bodyLook = BodyLook.SKIN) }
        repo.import(backup.copy(format = 4, trainingSettings = backup.trainingSettings?.copy(bodyLook = BodyLook.MUSCLES)))
        assertEquals(BodyLook.SKIN, settings.current.bodyLook)
        repo.import(backup.copy(trainingSettings = backup.trainingSettings?.copy(bodyLook = BodyLook.MUSCLES)))
        assertEquals(BodyLook.MUSCLES, settings.current.bodyLook)
    }

    @Test
    fun ratingsTravelInTheBackupAndOlderOnesKeepTheCurrentOnes() = runBlocking {
        repo.setRating("press-banca-barra", 4)
        val text = repo.export()
        repo.setRating("press-banca-barra", 1)
        repo.setRating("sentadilla-barra", 2)
        val backup = (decodeBackup(text) as BackupResult.Ok).backup
        repo.import(backup.copy(format = 4, exerciseRatings = null))
        assertEquals(mapOf("press-banca-barra" to 1, "sentadilla-barra" to 2), repo.ratings.first())
        repo.import(backup)
        assertEquals(mapOf("press-banca-barra" to 4), repo.ratings.first())
        repo.import(backup.copy(exerciseRatings = mapOf("no-existe" to 3, "sentadilla-barra" to 9, "peso-muerto" to 5)))
        assertEquals(mapOf("peso-muerto" to 5), repo.ratings.first())
    }

    @Test
    fun aFailedImportLeavesTheRatingsUntouched() = runBlocking {
        repo.setRating("press-banca-barra", 4)
        val backup = (decodeBackup(repo.export()) as BackupResult.Ok).backup
        // Una fecha imposible en el último paso antes de las notas: toda la importación se deshace.
        val broken = backup.copy(
            exerciseRatings = mapOf("sentadilla-barra" to 1),
            techniqueAnalyses = listOf(BackupAnalysis("sentadilla-barra", "ayer", 1000, 1, 5, true, emptyList())),
        )
        try {
            repo.import(broken)
            fail("tenía que fallar")
        } catch (expected: java.time.format.DateTimeParseException) {
        }
        assertEquals(mapOf("press-banca-barra" to 4), repo.ratings.first())
    }

    @Test
    fun aBackupWithNoRatingsAtAllClearsTheCurrentOnes() = runBlocking {
        val backup = (decodeBackup(repo.export()) as BackupResult.Ok).backup
        assertEquals(emptyMap<String, Int>(), backup.exerciseRatings)
        repo.setRating("press-banca-barra", 4)
        repo.import(backup)
        assertTrue(repo.ratings.first().isEmpty())
    }

    // ── Rutinas por id, entreno libre, pausas ────────────────────────────────

    @Test
    fun startFromRoutineUsesPlannedWeightElseSuggestion() = runBlocking {
        train(1L, 50.0, 8)
        repo.editRoutine { it.setPlanned(1, 0, listOf(PlannedSet(8, 60.0), PlannedSet(6, null), PlannedSet(5, 55.0))) }
        val id = repo.startSession(1L)
        val exercise = active().exercises.single()
        val suggested = exercise.suggestion!!.weightKg
        assertNotNull(suggested)
        assertEquals(listOf(60.0, suggested, 55.0), exercise.sets.map { it.weightKg })
        assertEquals(listOf(8, 6, 5), exercise.sets.map { it.reps })
        // El entreno queda enlazado a la rutina y recuerda su posición actual.
        val header = repo.session(id)!!.header
        assertEquals(1L, header.routineId)
        assertEquals(0, header.dayIndex)
        assertEquals("Día A", header.dayName)
    }

    @Test
    fun sessionKeepsItsRoutineIdAndName() = runBlocking {
        val id = repo.startSession(2L)
        assertEquals(2L, repo.session(id)!!.header.routineId)
        assertEquals("Día B", repo.session(id)!!.header.dayName)
    }

    @Test
    fun freeSessionStartsEmptyAndAcceptsExercises() = runBlocking {
        val id = repo.startFreeSession()
        assertEquals(id, repo.startFreeSession())
        assertEquals(id, repo.startSession(1L))
        val empty = active()
        assertEquals(emptyList<SessionExercise>(), empty.exercises)
        assertNull(empty.header.routineId)
        assertEquals("Entreno libre", empty.header.dayName)

        val bench = repo.addExerciseToSession(id, "press-banca-barra")
        repo.addExerciseToSession(id, "sentadilla-barra")
        assertEquals(listOf("press-banca-barra", "sentadilla-barra"), active().exercises.map { it.exerciseId })
        assertEquals(3, active().exercises[0].sets.size)
        repo.removeExerciseFromSession(bench)
        assertEquals(listOf("sentadilla-barra"), active().exercises.map { it.exerciseId })
        // Una posición nueva no pisa a la que queda.
        repo.addExerciseToSession(id, "press-banca-barra")
        assertEquals(listOf("sentadilla-barra", "press-banca-barra"), active().exercises.map { it.exerciseId })

        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 40.0, 8, false, true) }
        clock.pass(Duration.ofMinutes(30))
        assertEquals(id, repo.finishSession(id)!!.sessionId)
        assertEquals(1, repo.history.first().size)
    }

    @Test
    fun pauseResumeAccumulates() = runBlocking {
        val id = repo.startSession(1L)
        val start = clock.instant().toEpochMilli()
        clock.pass(Duration.ofMinutes(10))
        repo.pause(id)
        clock.pass(Duration.ofMinutes(5))
        repo.pause(id) // pausar en pausa no cambia nada
        val paused = repo.activeClock.first()!!
        assertEquals(start + 10 * 60_000, paused.pausedAt)
        assertEquals(0L, paused.pausedMs)
        assertEquals(id, paused.sessionId)
        assertEquals("Día A", paused.title)
        assertEquals(start, paused.startedAt)

        clock.pass(Duration.ofMinutes(5))
        repo.resume(id)
        repo.resume(id) // reanudar sin pausa no cambia nada
        val resumed = repo.activeClock.first()!!
        assertNull(resumed.pausedAt)
        assertEquals(10 * 60_000L, resumed.pausedMs)

        // Al terminar con una pausa abierta, se suma: 34 min de reloj - 10 - 4 de pausas = 20.
        clock.pass(Duration.ofMinutes(10))
        repo.pause(id)
        clock.pass(Duration.ofMinutes(4))
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 50.0, 8, false, true) }
        val summary = repo.finishSession(id)!!
        assertEquals(20, summary.minutes)
        val header = repo.session(id)!!.header
        assertNull(header.pausedAt)
        assertEquals(14 * 60_000L, header.pausedMs)
        // Terminado: pausar o reanudar ya no hace nada.
        repo.pause(id)
        assertNull(repo.session(id)!!.header.pausedAt)
        assertNull(repo.activeClock.first())
    }

    @Test
    fun staleSessionAfterThreeHours() = runBlocking {
        assertNull(repo.staleSession(clock.instant().toEpochMilli()))
        val id = repo.startSession(1L)
        val now = clock.instant().toEpochMilli()
        val hour = 3_600_000L
        assertNull(repo.staleSession(now + 2 * hour + 59 * 60_000))
        assertNull(repo.staleSession(now + 3 * hour))
        val stale = repo.staleSession(now + 5 * hour)!!
        assertEquals(id, stale.sessionId)
        assertEquals("Día A", stale.title)
        assertEquals(5 * hour, stale.openMs)
        assertEquals(5 * hour, stale.idleMs)
        assertNull(stale.lastSetAt)
        // Preguntar no cierra nada.
        assertNotNull(repo.activeSession.first())
        assertNull(repo.staleSession(now + 5 * hour, thresholdMs = 6 * hour))

        // Un entreno largo pero activo no pregunta: cuenta desde la última serie.
        clock.pass(Duration.ofHours(4))
        repo.updateSet(active().exercises.single().sets[0].id, 60.0, 8, false, true)
        val lastSet = clock.instant().toEpochMilli()
        assertNull(repo.staleSession(lastSet + 2 * hour))
        val idle = repo.staleSession(lastSet + 3 * hour + 1)!!
        assertEquals(lastSet, idle.lastSetAt)
        assertEquals(3 * hour + 1, idle.idleMs)
        assertEquals(lastSet + 3 * hour + 1 - now, idle.openMs)
    }

    @Test
    fun pauseAfterTheLastSetStillExportsAndImports() = runBlocking {
        val id = repo.startSession(1L)
        val sets = active().exercises.single().sets
        clock.pass(Duration.ofMinutes(10))
        repo.updateSet(sets[0].id, 60.0, 8, false, true)
        clock.pass(Duration.ofMinutes(5))
        repo.pause(id)
        clock.pass(Duration.ofMinutes(40))
        repo.resume(id)
        clock.pass(Duration.ofHours(5))
        val summary = repo.closeAtLastSet(id)!!
        // Las pausas posteriores a la última serie no se pueden separar de las anteriores: se recorta a la duración.
        assertEquals(0, summary.minutes)
        val header = repo.session(id)!!.header
        assertEquals(10 * 60_000L, header.pausedMs)
        val text = repo.export()
        repo.clearTraining()
        val result = decodeBackup(text)
        assertTrue(result is BackupResult.Ok)
        repo.import((result as BackupResult.Ok).backup)
        assertEquals(1, repo.history.first().size)
    }

    @Test
    fun olderOpenSessionsAreClosedAtTheirLastSet() = runBlocking {
        val dao = db.training()
        fun open(startedAt: Long) = runBlocking {
            dao.insertSession(SessionEntity(startedAt = startedAt, endedAt = null, dayIndex = 0, dayName = "Viejo", bodyWeightKg = null))
        }
        val withSet = open(1_000)
        val row = dao.insertExercise(SessionExerciseEntity(0, withSet, "press-banca-barra", 0, "REPS", 6, 10, 1, 90, null, false))
        dao.insertSet(SetEntity(0, row, 0, 60.0, 8, false, 5_000))
        val withoutSets = open(2_000)
        val newest = open(clock.instant().toEpochMilli())
        val stale = repo.staleSession(clock.instant().toEpochMilli() + 4 * 3_600_000L)!!
        assertEquals(newest, stale.sessionId)
        // El que tenía una serie queda terminado en ella; el vacío desaparece; el más reciente sigue abierto.
        val closed = repo.session(withSet)!!.header
        assertEquals(Instant.ofEpochMilli(5_000), closed.endedAt)
        assertNull(repo.session(withoutSets))
        assertEquals(newest, repo.activeHeader.first()!!.id)
    }

    @Test
    fun closeAtLastSetUsesLastDoneSet() = runBlocking {
        val id = repo.startSession(1L)
        val start = clock.instant()
        val sets = active().exercises.single().sets
        clock.pass(Duration.ofMinutes(10))
        repo.updateSet(sets[0].id, 60.0, 8, false, true)
        clock.pass(Duration.ofMinutes(10))
        repo.updateSet(sets[1].id, 60.0, 8, false, true)
        clock.pass(Duration.ofHours(5))
        val summary = repo.closeAtLastSet(id)!!
        assertEquals(20, summary.minutes)
        val detail = repo.session(id)!!
        assertEquals(start.plus(Duration.ofMinutes(20)), detail.header.endedAt)
        assertEquals(2, detail.exercises.single().sets.size)
        assertNull(repo.activeSession.first())

        // Sin ninguna serie hecha no se guarda nada.
        val empty = repo.startSession(2L)
        assertNull(repo.closeAtLastSet(empty))
        assertNull(repo.session(empty))
    }

    @Test
    fun saveWeightsToRoutineCopiesDoneSets() = runBlocking {
        val id = repo.startSession(1L)
        val sets = active().exercises.single().sets
        repo.updateSet(sets[0].id, 62.5, 8, false, true)
        repo.updateSet(sets[1].id, 65.0, 6, false, true)
        // La tercera serie queda sin hacer y no se copia.
        assertTrue(repo.saveWeightsToRoutine(id))
        val saved = repo.routines.first()
        val entry = saved.find(1)!!.exercises.single()
        assertEquals(listOf(PlannedSet(8, 62.5), PlannedSet(6, 65.0)), entry.planned)
        assertEquals(2, entry.sets)
        assertEquals(routine.days[1].exercises, saved.find(2)!!.exercises)
        // La próxima vez salen los pesos de hoy.
        repo.finishSession(id)
        repo.startSession(1L)
        assertEquals(listOf(62.5, 65.0), active().exercises.single().sets.map { it.weightKg })
        // Un entreno libre no tiene rutina a la que copiar.
        repo.finishSession(repo.activeHeader.first()!!.id)
        assertFalse(repo.saveWeightsToRoutine(repo.startFreeSession()))
    }

    @Test
    fun exportImportKeepsRoutineLinkAndPauses() = runBlocking {
        val id = repo.startSession(2L)
        clock.pass(Duration.ofMinutes(10))
        repo.pause(id)
        clock.pass(Duration.ofMinutes(5))
        repo.resume(id)
        clock.pass(Duration.ofMinutes(20))
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 80.0, 6, false, true) }
        repo.finishSession(id)
        val free = repo.startFreeSession()
        repo.addExerciseToSession(free, "press-banca-barra")
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 40.0, 8, false, true) }
        repo.finishSession(free)

        val text = repo.export()
        repo.clearTraining()
        repo.import((decodeBackup(text) as BackupResult.Ok).backup)
        val headers = repo.history.first().sortedBy { it.startedAt }
        assertEquals(listOf<Long?>(2L, null), headers.map { it.routineId })
        assertEquals(5 * 60_000L, headers.first().pausedMs)
        assertEquals("Entreno libre", headers.last().dayName)
        assertEquals(listOf(1L, 2L), repo.routines.first().days.map { it.id })
    }

    // ── Ajustes de entreno ────────────────────────────────────────────────

    @Test
    fun barbellSuggestionsRoundToTheSmallestPlate() = runBlocking {
        settings.update { it.copy(smallestPlateKg = 2.5) }
        train(1L, 60.0, 10)
        repo.startSession(1L)
        // 60 + 2,5 no se puede cargar con discos de 2,5 (de 5 en 5): 65.
        assertEquals(65.0, active().exercises.single().suggestion!!.weightKg!!, 0.0)
    }

    @Test
    fun anIncrementChosenByTheUserIsNotRounded() = runBlocking {
        settings.update { it.copy(smallestPlateKg = 2.5) }
        repo.setIncrement("press-banca-barra", 2.5)
        train(1L, 60.0, 10)
        repo.startSession(1L)
        assertEquals(62.5, active().exercises.single().suggestion!!.weightKg!!, 0.0)
    }

    @Test
    fun changingThePlateMidWorkoutRecalculatesWithoutTouchingTheSets() = runBlocking {
        train(1L, 60.0, 10)
        repo.startSession(1L)
        val before = active().exercises.single()
        assertEquals(62.5, before.suggestion!!.weightKg!!, 0.0)
        settings.update { it.copy(smallestPlateKg = 2.5) }
        val after = active().exercises.single()
        assertEquals(65.0, after.suggestion!!.weightKg!!, 0.0)
        assertEquals(before.sets, after.sets)
    }

    @Test
    fun turningSuggestionsOffMidWorkoutOnlyHidesThemAndNewSetsComeEmpty() = runBlocking {
        train(1L, 60.0, 10)
        repo.startSession(1L)
        assertNotNull(active().exercises.single().suggestion)
        settings.update { it.copy(showSuggestions = false) }
        val hidden = active().exercises.single()
        assertNull(hidden.suggestion)
        // Lo que ya estaba en las series se queda y el incremento sigue disponible para los botones.
        assertEquals(62.5, hidden.sets.first().weightKg!!, 0.0)
        assertEquals(2.5, hidden.increment, 0.0)
        // Un ejercicio añadido ahora sale sin peso (no hay rutina que lo prevea).
        val sessionId = active().header.id
        repo.addExerciseToSession(sessionId, "remo-barra")
        assertNull(active().exercises.last().sets.first().weightKg)
    }

    @Test
    fun exercisesAddedToAWorkoutUseTheDefaultRest() = runBlocking {
        settings.update { it.copy(restFollowsGoal = false, defaultRestSeconds = 90) }
        val id = repo.startFreeSession()
        repo.addExerciseToSession(id, "press-banca-barra")
        assertEquals(90, active().exercises.single().restSeconds)
    }

    // ── Notas ─────────────────────────────────────────────────────────────

    @Test
    fun notesAreSavedTrimmedAndSurviveFinishing() = runBlocking {
        val id = repo.startSession(1L)
        val row = active().exercises.single()
        repo.setSessionNote(id, "  Dormí poco\n\nme molestó el hombro \n")
        repo.setExerciseNote(row.id, "agarre cerrado")
        assertEquals("Dormí poco\n\nme molestó el hombro", active().header.note)
        assertEquals("agarre cerrado", active().exercises.single().note)
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 60.0, 8, false, true) }
        repo.finishSession(id)
        val saved = repo.session(id)!!
        assertEquals("Dormí poco\n\nme molestó el hombro", saved.header.note)
        assertEquals("agarre cerrado", saved.exercises.single().note)
        // Vacía la quita; una muy larga se recorta.
        repo.setSessionNote(id, "   ")
        repo.setExerciseNote(saved.exercises.single().id, "x".repeat(900))
        assertNull(repo.session(id)!!.header.note)
        assertEquals(500, repo.session(id)!!.exercises.single().note!!.length)
    }

    @Test
    fun theNoteOfAnExerciseWithoutDoneSetsMovesToTheWorkoutNoteAtFinish() = runBlocking {
        val id = repo.startFreeSession()
        repo.addExerciseToSession(id, "press-banca-barra")
        repo.addExerciseToSession(id, "remo-barra")
        repo.setSessionNote(id, "Dormí poco")
        val (done, skipped) = active().exercises
        repo.setExerciseNote(skipped.id, "me duele el hombro")
        repo.updateSet(done.sets.first().id, 60.0, 8, false, true)
        repo.finishSession(id)
        val saved = repo.session(id)!!
        assertEquals(1, saved.exercises.size)
        assertEquals("Dormí poco\nRemo con barra: me duele el hombro", saved.header.note)
    }

    @Test
    fun swappingBeforeDoingAnySetKeepsTheExerciseNote() = runBlocking {
        repo.startSession(1L)
        repo.setExerciseNote(active().exercises.single().id, "me duele la muñeca")
        repo.swapExercise(active().exercises.single().id, "press-inclinado-mancuernas")
        assertEquals("me duele la muñeca", active().exercises.single().note)
    }

    @Test
    fun notesTravelThroughExportAndImportAndNeverNeedSettings() = runBlocking {
        val id = repo.startSession(1L)
        repo.setSessionNote(id, "Buen día\ncon dos líneas")
        repo.setExerciseNote(active().exercises.single().id, "codos pegados")
        active().exercises.flatMap { it.sets }.forEach { repo.updateSet(it.id, 60.0, 8, false, true) }
        repo.finishSession(id)
        val text = repo.export()
        repo.clearTraining()
        repo.import((decodeBackup(text) as BackupResult.Ok).backup)
        val restored = repo.session(repo.history.first().single().id)!!
        assertEquals("Buen día\ncon dos líneas", restored.header.note)
        assertEquals("codos pegados", restored.exercises.single().note)
    }

    @Test
    fun exportCarriesTheSettingsAndImportRestoresThemOnlyWhenPresent() = runBlocking {
        settings.update { it.copy(smallestPlateKg = 2.5, staleHours = 6, restSound = true, weekStartsMonday = false) }
        val text = repo.export()
        // Se cambian a mano y la copia los devuelve.
        settings.update { TrainingSettings() }
        repo.import((decodeBackup(text) as BackupResult.Ok).backup)
        assertEquals(2.5, settings.current.smallestPlateKg, 0.0)
        assertEquals(6, settings.current.staleHours)
        assertTrue(settings.current.restSound)
        assertFalse(settings.current.weekStartsMonday)
        // Una copia anterior (sin ajustes) no toca los actuales.
        settings.update { it.copy(staleHours = 2) }
        val old = (decodeBackup(text) as BackupResult.Ok).backup.copy(trainingSettings = null)
        repo.import(old)
        assertEquals(2, settings.current.staleHours)
    }

    @Test
    fun settingsPersistAcrossARestartIncludingRestFollowsGoal() {
        val name = "training_settings_test"
        context.deleteSharedPreferences(name)
        try {
            val first = SharedPrefsSettingsStore(context, name)
            assertEquals(BodyLook.MUSCLES, first.current.bodyLook)
            runBlocking { first.update { it.copy(restFollowsGoal = false, defaultRestSeconds = 90, showSuggestions = false, bodyLook = BodyLook.SKIN) } }
            val second = SharedPrefsSettingsStore(context, name)
            assertFalse(second.current.restFollowsGoal)
            assertEquals(90, second.current.defaultRestSeconds)
            assertFalse(second.current.showSuggestions)
            assertEquals(BodyLook.SKIN, second.current.bodyLook)
            // Un valor que no se entiende no rompe nada: vuelve al aspecto Anatomía.
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().putString("bodyLook", "HOLOGRAMA").commit()
            assertEquals(BodyLook.MUSCLES, SharedPrefsSettingsStore(context, name).current.bodyLook)
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    // ── Ejercicios adaptados ─────────────────────────────────────────────────

    private val shoulder = setOf(PainZone.SHOULDER)
    private val gentle = RoutineExercise("press-suelo-mancuernas", 2, 12, 15, 90, adaptedFor = shoulder)

    private suspend fun addGentleRoutine(): Long {
        repo.saveProfileAndAppendRoutines(
            profile.copy(pains = shoulder, mildPains = shoulder), listOf(RoutineDay("Suave", listOf(gentle))),
        )
        return repo.routines.first().days.last().id
    }

    @Test
    fun adaptedExerciseIsMarkedInTheActiveWorkout() = runBlocking {
        val routineId = addGentleRoutine()
        val id = repo.startSession(routineId)
        val exercise = active().exercises.single()
        assertEquals(shoulder, exercise.adaptedFor)
        assertEquals(
            "Elige un peso con el que llegues a 15 repeticiones sin que moleste y pudiendo hacer 3 o 4 más.",
            exercise.suggestion!!.reason,
        )
        exercise.sets.forEach { repo.updateSet(it.id, 10.0, 15, false, true) }
        repo.finishSession(id)
        assertEquals(emptySet<PainZone>(), repo.session(id)!!.exercises.single().adaptedFor)

        clock.pass(Duration.ofDays(3))
        repo.startSession(routineId)
        val next = active().exercises.single()
        assertEquals(10.0, next.suggestion!!.weightKg!!, 0.0)
        assertEquals(listOf(15, 15), next.sets.map { it.reps })
        assertEquals(
            "Completaste todas las series. Súbelo solo si no te ha molestado, tampoco al día siguiente.",
            next.suggestion!!.reason,
        )
    }

    @Test
    fun deletingTheRoutineKeepsTheAdaptedWorkout() = runBlocking {
        val routineId = addGentleRoutine()
        repo.startSession(routineId)
        repo.editRoutine { stored -> stored.copy(days = stored.days.filter { it.id != routineId }) }
        repo.updateSet(active().exercises.single().sets.first().id, 10.0, 15, false, true)
        val exercise = active().exercises.single()
        assertEquals(2, exercise.sets.size)
        assertTrue(exercise.sets.first().done)
        assertEquals(emptySet<PainZone>(), exercise.adaptedFor)
    }

    @Test
    fun swappingToAnotherGentleExerciseNeverRaisesItsWeight() = runBlocking {
        val laterals = RoutineExercise("elevaciones-laterales", 2, 15, 20, 90, adaptedFor = shoulder)
        val cable = laterals.copy(exerciseId = "elevaciones-laterales-polea")
        repo.saveProfileAndAppendRoutines(
            profile.copy(pains = shoulder, mildPains = shoulder),
            listOf(RoutineDay("Suave 1", listOf(laterals)), RoutineDay("Suave 2", listOf(cable))),
        )
        val (first, second) = repo.routines.first().days.takeLast(2).map { it.id }
        train(second, 10.0, 20)

        repo.startSession(first)
        val before = active().exercises.single()
        repo.updateSet(before.sets[0].id, 6.0, 20, false, true)
        repo.swapExercise(before.id, "elevaciones-laterales-polea")

        val after = active().exercises.last()
        assertEquals("elevaciones-laterales-polea", after.exerciseId)
        assertEquals(shoulder, after.adaptedFor)
        assertEquals(15 to 20, after.repMin to after.repMax)
        assertEquals(10.0, after.suggestion!!.weightKg!!, 0.0)
        assertEquals(listOf<Double?>(10.0), after.sets.map { it.weightKg })
    }

    @Test
    fun swappingAGentleExerciseForANormalOneDropsTheGentleRange() = runBlocking {
        repo.startSession(addGentleRoutine())
        repo.swapExercise(active().exercises.single().id, "press-banca-mancuernas")
        val after = active().exercises.single()
        assertEquals(Triple(6, 10, 150), Triple(after.repMin, after.repMax, after.restSeconds))
        assertEquals(emptySet<PainZone>(), after.adaptedFor)
    }

    @Test
    fun undoingASwapBringsBackTheGentleVersion() = runBlocking {
        // El historial normal, de antes de la molestia, no debe rellenar las series suaves.
        repo.editRoutine { it.copy(days = it.days + RoutineDay("Normal", listOf(gentle.copy(sets = 3, repMin = 6, repMax = 10, adaptedFor = emptySet())), 9)) }
        train(9L, 30.0, 10)
        repo.startSession(addGentleRoutine())
        repo.swapExercise(active().exercises.single().id, "press-banca-mancuernas")
        repo.swapExercise(active().exercises.single().id, gentle.exerciseId)
        val after = active().exercises.single()
        assertEquals(shoulder, after.adaptedFor)
        assertEquals(Triple(12, 15, 90), Triple(after.repMin, after.repMax, after.restSeconds))
        assertEquals(listOf<Double?>(null, null), after.sets.map { it.weightKg })
    }

    @Test
    fun deletingTheRoutineUnmarksTheWorkoutAtOnce() = runBlocking {
        val routineId = addGentleRoutine()
        repo.startSession(routineId)
        val seen = Channel<SessionDetail?>(Channel.UNLIMITED)
        val watcher = launch { repo.activeSession.collect { seen.send(it) } }
        withTimeout(5_000) {
            assertEquals(shoulder, seen.receive()!!.exercises.single().adaptedFor)
            repo.editRoutine { stored -> stored.copy(days = stored.days.filter { it.id != routineId }) }
            while (seen.receive()!!.exercises.single().adaptedFor.isNotEmpty()) Unit
        }
        watcher.cancel()
    }

    @Test
    fun savedRoutinesAreUntouchedWhenAnAdaptedOneIsAdded() = runBlocking {
        addGentleRoutine()
        assertEquals(routine.days, repo.routines.first().days.take(2))
    }
}
