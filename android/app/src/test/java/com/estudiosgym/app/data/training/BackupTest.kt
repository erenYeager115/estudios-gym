package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Sex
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
    @Test fun backupWithoutCompareAsStillReads() {
        val old = """{"sex":"UNSPECIFIED","age":30,"heightCm":175,"weightKg":75.0,"goal":"MUSCLE","targetWeightKg":75.0,""" +
            """"level":"INTERMEDIATE","daysPerWeek":3,"minutesPerSession":60,"gear":"FULL_GYM","pullupBar":false,""" +
            """"priorities":[],"pains":[]}"""
        val text = encodeBackup(backup()).replace("\"profile\":null", "\"profile\":$old")
        val read = (decodeBackup(text) as BackupResult.Ok).backup.profile!!
        assertEquals(Sex.UNSPECIFIED, read.sex)
        assertNull(read.compareAs)
    }

    @Test fun randomJsonIsNotABackup() = listOf("{}", "[1,2]", "\"hola\"", "null", """{"app":"otra","format":1}""",
        """{"app":"estudios-gym","format":1}""").forEach(::assertRejected)

    @Test fun pdfBytesAreNotABackup() = assertRejected("%PDF-1.7\n%âãÏÓ\n1 0 obj << /Type /Catalog >>")

    @Test fun truncatedFileIsNotABackup() = encodeBackup(backup()).let { assertRejected(it.take(it.length / 2)) }

    @Test fun format2IsTooNew() {
        assertEquals(BackupResult.TooNew, decodeBackup("""{"app":"estudios-gym","format":2,"otra":true}"""))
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
}
