package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.PlannedSet
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.domain.training.strongZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private fun session(weight: Double, reps: Int, dayIndex: Int = 0, startedAt: String = "2026-12-01T10:00:00Z") =
        BackupSession(
            startedAt, "2026-12-01T11:00:00Z", dayIndex, "Día A", 75.0,
            listOf(BackupExercise("press-banca-barra", Measure.REPS, 6, 10, 3, 150, null, false, listOf(BackupSet(weight, reps, false)))),
        )

    private fun backup(sessions: List<BackupSession> = listOf(session(60.0, 8)), kg: Double = 75.0) = Backup(
        exportedAt = "2026-12-02T10:00:00Z", profile = null, routine = null, sessions = sessions,
        bodyWeights = listOf(BackupWeight("2026-12-01T10:00:00Z", kg)), increments = mapOf("press-banca-barra" to 5.0),
        savedStudies = listOf("a"),
    )

    private fun assertRejected(text: String) = assertEquals(text.take(60), BackupResult.NotABackup, decodeBackup(text))

    @Test fun writtenBackupReadsBack() {
        assertEquals(BackupResult.Ok(backup()), decodeBackup(encodeBackup(backup())))
    }

    /** El perfil tal como se exportaba antes de poder elegir la tabla de comparación. */
    private fun backupWithOldProfile(pains: String = ""): Backup {
        val old = """{"sex":"UNSPECIFIED","age":30,"heightCm":175,"weightKg":75.0,"goal":"MUSCLE","targetWeightKg":75.0,""" +
            """"level":"INTERMEDIATE","daysPerWeek":3,"minutesPerSession":60,"gear":"FULL_GYM","pullupBar":false,""" +
            """"priorities":[],"pains":[$pains]}"""
        val text = encodeBackup(backup()).replace("\"profile\":null", "\"profile\":$old")
        return (decodeBackup(text) as BackupResult.Ok).backup
    }

    @Test fun backupWithoutCompareAsStillReads() {
        val read = backupWithOldProfile().profile!!
        assertEquals(Sex.UNSPECIFIED, read.sex)
        assertNull(read.compareAs)
        // Las copias anteriores no traen la fecha de la respuesta: queda sin fecha y se pone al importar.
        assertNull(read.ageAnsweredAt)
    }

    /** Las molestias marcadas antes de poder decir cuánto molestan cuentan como «bastante». */
    @Test fun oldProfileWithPainsReadsAsStrong() {
        val read = backupWithOldProfile("\"KNEE\"").profile!!
        assertEquals(emptySet<PainZone>(), read.mildPains)
        assertEquals(setOf(PainZone.KNEE), read.strongZones)
    }

    @Test fun mildPainsAndAdaptedForSurviveABackup() {
        val knee = setOf(PainZone.KNEE)
        val original = routineBackup(RoutineDay("A", listOf(ex(2).copy(adaptedFor = knee)), 1))
            .copy(profile = com.estudiosgym.app.domain.training.profile(pains = knee, mildPains = knee))
        val text = encodeBackup(original)
        assertTrue(text.contains("\"format\":5"))
        val read = (decodeBackup(text) as BackupResult.Ok).backup
        assertEquals(knee, read.profile!!.mildPains)
        assertEquals(knee, read.routine!!.days.single().exercises.single().adaptedFor)
    }

    @Test fun theDateTheAgeWasAnsweredSurvivesABackup() {
        val withDate = backup().copy(profile = com.estudiosgym.app.domain.training.profile().copy(ageAnsweredAt = 20_807L))
        val read = (decodeBackup(encodeBackup(withDate)) as BackupResult.Ok).backup.profile!!
        assertEquals(20_807L, read.ageAnsweredAt)
    }

    @Test fun randomJsonIsNotABackup() = listOf("{}", "[1,2]", "\"hola\"", "null", """{"app":"otra","format":1}""",
        """{"app":"estudios-gym","format":1}""").forEach(::assertRejected)

    @Test fun pdfBytesAreNotABackup() = assertRejected("%PDF-1.7\n%âãÏÓ\n1 0 obj << /Type /Catalog >>")

    @Test fun truncatedFileIsNotABackup() = encodeBackup(backup()).let { assertRejected(it.take(it.length / 2)) }

    @Test fun format6IsTooNew() {
        assertEquals(BackupResult.TooNew, decodeBackup("""{"app":"estudios-gym","format":6,"otra":true}"""))
    }

    @Test fun outOfRangeValuesAreRejected() {
        listOf(
            backup(listOf(session(9999.0, 8))),
            backup(listOf(session(60.0, -1))),
            backup(listOf(session(60.0, 101))),
            backup(listOf(session(60.0, 8, dayIndex = -3))),
            backup(listOf(session(60.0, 8, startedAt = "ayer"))),
            backup(kg = 5000.0),
        ).forEach { assertRejected(encodeBackup(it)) }
        assertTrue(decodeBackup(encodeBackup(backup(emptyList()))) is BackupResult.Ok)
    }

    private fun analysis(score: Int = 7, reps: Int = 5, code: String = "SQ_DEPTH") = BackupAnalysis(
        "sentadilla-barra", "2026-12-10T18:30:00Z", 12_000, reps, score, true,
        listOf(BackupMarker(code, "FAULT", 2, 3, 40, 4_500, listOf(4, 5))),
    )

    /** Una copia del formato 1 (sin análisis) sigue importándose. */
    @Test fun formatOneBackupsStillImport() {
        val text = encodeBackup(backup().copy(format = 1))
            .replace(Regex(",\"techniqueAnalyses\":\\[[^\\]]*\\]"), "")
        assertTrue(!text.contains("techniqueAnalyses"))
        val read = (decodeBackup(text) as BackupResult.Ok).backup
        assertEquals(1, read.format)
        assertEquals(emptyList<BackupAnalysis>(), read.techniqueAnalyses)
        assertEquals(1, read.sessions.size)
    }

    @Test fun formatTwoRoundTripsAnalysesWithoutMedia() {
        val original = backup().copy(techniqueAnalyses = listOf(analysis(), analysis(score = 10, reps = 1)))
        val text = encodeBackup(original)
        assertEquals(BackupResult.Ok(original), decodeBackup(text))
        assertTrue(!text.contains("video") && !text.contains("pose"))
    }

    @Test fun analysisWithoutScoreRoundTrips() {
        val original = backup().copy(techniqueAnalyses = listOf(analysis(score = 0)))
        assertEquals(BackupResult.Ok(original), decodeBackup(encodeBackup(original)))
    }

    @Test fun badAnalysisScoreIsRejected() {
        listOf(analysis(score = -1), analysis(score = 11), analysis(reps = 0), analysis(code = "X".repeat(65)))
            .forEach { assertRejected(encodeBackup(backup().copy(techniqueAnalyses = listOf(it)))) }
    }

    private fun routineBackup(vararg days: RoutineDay) = backup().copy(routine = Routine(days.toList()))
    private fun ex(sets: Int, planned: List<PlannedSet> = emptyList()) =
        RoutineExercise("press-banca-barra", sets, 5, 8, 90, planned)

    @Test fun invalidRoutinesAreRejected() {
        listOf(
            routineBackup(RoutineDay("A", emptyList(), 1), RoutineDay("B", emptyList(), 1)),
            routineBackup(RoutineDay("A", emptyList(), -2)),
            routineBackup(RoutineDay("A", listOf(ex(3, List(2) { PlannedSet(5) })), 1)),
            routineBackup(RoutineDay("A", listOf(ex(25, List(25) { PlannedSet(5) })), 1)),
            routineBackup(RoutineDay("A", listOf(ex(1, listOf(PlannedSet(5, 9999.0)))), 1)),
            routineBackup(RoutineDay("A", listOf(ex(1, listOf(PlannedSet(5, -1.0)))), 1)),
        ).forEach { assertRejected(encodeBackup(it)) }
        val ok = routineBackup(RoutineDay("A", listOf(ex(2, List(2) { PlannedSet(5, 60.0) })), 1), RoutineDay("B", listOf(ex(3)), 2))
        assertTrue(decodeBackup(encodeBackup(ok)) is BackupResult.Ok)
    }

    private fun oldRoutine() = Routine(listOf(RoutineDay("A", listOf(ex(3))), RoutineDay("B", listOf(ex(2)))))

    /** Las copias 1 y 2 traen la rutina sin ids y los entrenos solo con dayIndex. */
    @Test fun formatOneAndTwoConvertRoutinesAndLinkSessions() {
        listOf(1, 2).forEach { format ->
            val old = backup(listOf(session(60.0, 8, dayIndex = 0), session(70.0, 5, dayIndex = 1)))
                .copy(format = format, routine = oldRoutine())
            val text = encodeBackup(old).replace(Regex(",\"routineId\":[^,}]*"), "").replace(Regex(",\"pausedMs\":[^,}]*"), "")
            assertTrue(!text.contains("routineId"))
            val read = (decodeBackup(text) as BackupResult.Ok).backup
            assertEquals(listOf(1L, 2L), read.routine!!.days.map { it.id })
            assertEquals(2L, read.routine!!.lastId)
            assertEquals(listOf(1L, 2L), read.sessions.map { it.routineId })
            assertEquals(listOf(0L, 0L), read.sessions.map { it.pausedMs })
        }
    }

    @Test fun currentFormatRoundTrips() {
        val planned = RoutineExercise("press-banca-barra", 2, 5, 8, 90, listOf(PlannedSet(8, 60.0), PlannedSet(6, 62.5)))
        val original = backup(
            listOf(
                session(60.0, 8).copy(routineId = 7, pausedMs = 120_000),
                session(60.0, 8).copy(routineId = null, dayName = "Entreno libre"),
            ),
        ).copy(routine = Routine(listOf(RoutineDay("A", listOf(planned), 7), RoutineDay("B", emptyList(), 9)), lastId = 9))
        val text = encodeBackup(original)
        assertEquals(5, original.format)
        assertEquals(BackupResult.Ok(original), decodeBackup(text))
    }

    private fun withNotes(sessionNote: String?, exerciseNote: String?): BackupSession {
        val base = session(60.0, 8)
        return base.copy(note = sessionNote, exercises = base.exercises.map { it.copy(note = exerciseNote) })
    }

    @Test fun notesTravelInTheBackup() {
        val original = backup(listOf(withNotes("Me molestó el hombro\ny dormí poco", "agarre cerrado"), withNotes(null, null)))
        val read = (decodeBackup(encodeBackup(original)) as BackupResult.Ok).backup
        assertEquals(original, read)
        assertEquals("Me molestó el hombro\ny dormí poco", read.sessions[0].note)
        assertEquals("agarre cerrado", read.sessions[0].exercises.single().note)
        assertNull(read.sessions[1].note)
    }

    @Test fun notesAreCleanedOnImport() {
        val read = (decodeBackup(encodeBackup(backup(listOf(withNotes("  ${"x".repeat(900)}  ", "   "))))) as BackupResult.Ok).backup
        assertEquals(500, read.sessions[0].note!!.length)
        assertNull(read.sessions[0].exercises.single().note)
    }

    @Test fun trainingSettingsTravelInTheBackup() {
        val settings = TrainingSettings(
            defaultRestSeconds = 90, restFollowsGoal = false, autoStartRest = false, restVibrate = false, restSound = true,
            keepScreenOn = false, showSuggestions = false, smallestPlateKg = 2.5, staleHours = 6, weekStartsMonday = false,
        ).sanitized()
        val read = (decodeBackup(encodeBackup(backup().copy(trainingSettings = settings))) as BackupResult.Ok).backup
        assertEquals(settings, read.trainingSettings)
    }

    @Test fun strangeSettingsAreSanitizedOnImport() {
        val text = encodeBackup(backup().copy(trainingSettings = TrainingSettings()))
            .replace("\"defaultRestSeconds\":120", "\"defaultRestSeconds\":9999")
            .replace("\"smallestPlateKg\":1.25", "\"smallestPlateKg\":7.0")
            .replace("\"staleHours\":3", "\"staleHours\":99")
        assertTrue(text.contains("9999") && text.contains("7.0") && text.contains("99"))
        val settings = (decodeBackup(text) as BackupResult.Ok).backup.trainingSettings!!
        assertEquals(300, settings.defaultRestSeconds)
        assertEquals(1.25, settings.smallestPlateKg, 0.0)
        assertEquals(3, settings.staleHours)
    }

    @Test fun backupWithoutSettingsReadsThemAsAbsent() {
        val text = encodeBackup(backup()).replace(Regex(",\"trainingSettings\":null"), "")
        assertTrue(!text.contains("trainingSettings"))
        assertNull((decodeBackup(text) as BackupResult.Ok).backup.trainingSettings)
    }

    /** Una copia del formato 3 (sin notas ni ajustes) sigue importándose y no se le «arregla» nada. */
    @Test fun formatThreeBackupsStillImportUntouched() {
        val free = session(60.0, 8).copy(routineId = null, dayName = "Entreno libre", dayIndex = 0)
        val linked = session(70.0, 5, dayIndex = 1).copy(routineId = 7, pausedMs = 120_000)
        val routine = Routine(listOf(RoutineDay("A", listOf(ex(3)), 7), RoutineDay("B", emptyList(), 9)), lastId = 9)
        val original = backup(listOf(free, linked)).copy(format = 3, routine = routine)
        val text = encodeBackup(original)
            .replace(Regex(",\"note\":null"), "").replace(Regex(",\"trainingSettings\":null"), "")
        assertTrue(!text.contains("\"note\"") && !text.contains("trainingSettings"))
        val read = (decodeBackup(text) as BackupResult.Ok).backup
        assertEquals(3, read.format)
        // Ni el entreno libre recibe una rutina por su dayIndex ni la rutina cambia de ids.
        assertEquals(listOf<Long?>(null, 7L), read.sessions.map { it.routineId })
        assertEquals(listOf(7L, 9L), read.routine!!.days.map { it.id })
        assertEquals(9L, read.routine!!.lastId)
        assertEquals(listOf(0L, 120_000L), read.sessions.map { it.pausedMs })
        assertNull(read.sessions[0].note)
        assertNull(read.trainingSettings)
    }

    @Test fun badSessionLinksAreRejected() {
        listOf(
            session(60.0, 8).copy(routineId = 0),
            session(60.0, 8).copy(routineId = -4),
        ).forEach { assertRejected(encodeBackup(backup(listOf(it)))) }
    }

    /** Un cierre en la última serie puede dejar más pausa que duración: se recorta, no se rechaza. */
    @Test fun pausesLongerThanTheSessionAreClamped() {
        val read = (decodeBackup(encodeBackup(backup(listOf(session(60.0, 8).copy(pausedMs = 9_999_999), session(60.0, 8).copy(pausedMs = -5)))))
            as BackupResult.Ok).backup
        assertEquals(listOf(3_600_000L, 0L), read.sessions.map { it.pausedMs })
    }

    @Test fun ratingsTravelInTheBackup() {
        val original = backup().copy(exerciseRatings = mapOf("press-banca-barra" to 4, "sentadilla-barra" to 1, "peso-muerto" to 5))
        val text = encodeBackup(original)
        assertTrue(text.contains("\"format\":5"))
        assertEquals(BackupResult.Ok(original), decodeBackup(text))
    }

    @Test fun olderBackupsCarryNoRatings() {
        (1..4).forEach { format ->
            val text = encodeBackup(backup().copy(format = format)).replace(Regex(",\"exerciseRatings\":null"), "")
            assertTrue(!text.contains("exerciseRatings"))
            assertNull((decodeBackup(text) as BackupResult.Ok).backup.exerciseRatings)
        }
        // Un formato antiguo con notas añadidas a mano tampoco toca las actuales.
        val odd = backup().copy(format = 4, exerciseRatings = mapOf("press-banca-barra" to 4))
        assertNull((decodeBackup(encodeBackup(odd)) as BackupResult.Ok).backup.exerciseRatings)
    }

    @Test fun ratingsOutOfRangeAreIgnoredWithoutRejectingTheBackup() {
        val original = backup().copy(exerciseRatings = mapOf("a" to 9, "b" to 0, "c" to -2, "d" to 6, "press-banca-barra" to 3))
        val read = (decodeBackup(encodeBackup(original)) as BackupResult.Ok).backup
        assertEquals(mapOf("press-banca-barra" to 3), read.exerciseRatings)
        assertEquals(1, read.sessions.size)
    }

    /** Los ids que no están en el catálogo y las notas imposibles no se guardan al importar. */
    @Test fun onlyKnownExercisesWithValidStarsAreImported() {
        val saved = mapOf("press-banca-barra" to 4, "no-existe" to 5, "sentadilla-barra" to 9, "peso-muerto" to 0)
        val known = setOf("press-banca-barra", "sentadilla-barra", "peso-muerto")
        assertEquals(mapOf("press-banca-barra" to 4), importableRatings(saved) { it in known })
    }
}
