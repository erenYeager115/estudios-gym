package com.estudiosgym.app.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun version1DataSurvivesVersion2() {
        helper.createDatabase("migration.db", 1).use { db ->
            db.execSQL("INSERT INTO studies (id, json) VALUES ('a', '{}')")
            db.execSQL("INSERT INTO saved (id, savedAt) VALUES ('a', 1)")
            db.execSQL("INSERT INTO meta (`key`, value) VALUES ('version', '4')")
            db.execSQL("INSERT INTO downloads (uri, studyId) VALUES ('content://1', 'a')")
        }
        helper.runMigrationsAndValidate("migration.db", 2, true).use { db ->
            listOf("studies", "saved", "meta", "downloads").forEach { table ->
                db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(table, 1, cursor.getInt(0))
                }
            }
        }
    }

    private fun count(db: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun version2DataSurvivesVersion3() {
        helper.createDatabase("migration3.db", 2).use { db ->
            db.execSQL("INSERT INTO profile (id, json) VALUES (1, '{\"age\":30}')")
            db.execSQL("INSERT INTO routine (id, json) VALUES (1, '{\"days\":[]}')")
            db.execSQL("INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg) VALUES (1, 1000, 2000, 0, 'Día A', 75.5)")
            db.execSQL(
                "INSERT INTO session_exercises (id, sessionId, exerciseId, position, measure, repMin, repMax, plannedSets, restSeconds, effort, skipped) " +
                    "VALUES (1, 1, 'sentadilla-barra', 0, 'REPS', 5, 8, 3, 120, NULL, 0)",
            )
            db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (1, 1, 0, 100.0, 5, 0, 1500)")
            db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (2, 1, 1, 102.5, 5, 0, 1600)")
            db.execSQL("INSERT INTO body_weights (id, at, kg) VALUES (1, 1000, 75.5)")
            db.execSQL("INSERT INTO increments (exerciseId, kg) VALUES ('sentadilla-barra', 2.5)")
            db.execSQL("INSERT INTO studies (id, json) VALUES ('a', '{}')")
        }
        helper.runMigrationsAndValidate("migration3.db", 3, true).use { db ->
            assertEquals(1, count(db, "profile"))
            assertEquals(1, count(db, "routine"))
            assertEquals(1, count(db, "sessions"))
            assertEquals(1, count(db, "session_exercises"))
            assertEquals(2, count(db, "sets"))
            assertEquals(1, count(db, "body_weights"))
            assertEquals(1, count(db, "increments"))
            assertEquals(1, count(db, "studies"))
            db.query("SELECT json FROM profile WHERE id = 1").use { it.moveToFirst(); assertEquals("{\"age\":30}", it.getString(0)) }
            db.query("SELECT weightKg, reps FROM sets WHERE id = 2").use {
                it.moveToFirst(); assertEquals(102.5, it.getDouble(0), 0.0); assertEquals(5, it.getInt(1))
            }
            db.query("SELECT bodyWeightKg FROM sessions WHERE id = 1").use { it.moveToFirst(); assertEquals(75.5, it.getDouble(0), 0.0) }
            // Las tablas nuevas existen y están vacías.
            assertEquals(0, count(db, "technique_analysis"))
            assertEquals(0, count(db, "technique_marker"))
        }
    }

    private fun longs(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String): List<Long?> =
        db.query(sql).use { c -> buildList { while (c.moveToNext()) add(if (c.isNull(0)) null else c.getLong(0)) } }

    @Test
    fun version3DataSurvivesVersion4() {
        // Rutina de 4 días tal como se guardaba antes: sin ids.
        val day = { name: String, ex: String ->
            """{"name":"$name","exercises":[{"exerciseId":"$ex","sets":3,"repMin":6,"repMax":10,"restSeconds":120}]}"""
        }
        val routine = """{"days":[${day("A", "press-banca-barra")},${day("B", "sentadilla-barra")},${day("C", "peso-muerto")},${day("D", "remo-barra")}]}"""
        helper.createDatabase("migration4.db", 3).use { db ->
            db.execSQL("INSERT INTO profile (id, json) VALUES (1, '{\"age\":30}')")
            db.execSQL("INSERT INTO routine (id, json) VALUES (1, ?)", arrayOf<Any>(routine))
            // Cuatro entrenos terminados (dayIndex 0 a 3) y uno en curso (dayIndex 2).
            for (i in 0..3) {
                db.execSQL(
                    "INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg) " +
                        "VALUES (${i + 1}, ${1000 * (i + 1)}, ${1000 * (i + 1) + 500}, $i, 'Día $i', 75.5)",
                )
            }
            db.execSQL("INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg) VALUES (5, 9000, NULL, 2, 'Día C', 76.0)")
            db.execSQL(
                "INSERT INTO session_exercises (id, sessionId, exerciseId, position, measure, repMin, repMax, plannedSets, restSeconds, effort, skipped) " +
                    "VALUES (1, 5, 'peso-muerto', 0, 'REPS', 5, 8, 3, 120, NULL, 0)",
            )
            db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (1, 1, 0, 120.0, 5, 0, 9500)")
            db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (2, 1, 1, 120.0, 5, 0, NULL)")
            db.execSQL(
                "INSERT INTO technique_analysis (id, exerciseId, createdAt, durationMs, repCount, score, reliable, side, view, unseenFraction, rulesVersion, videoBytes, hasMedia) " +
                    "VALUES (1, 'sentadilla-barra', 5000, 12000, 5, 7, 1, 'RIGHT', 'SIDE', 0.0, 1, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO technique_marker (id, analysisId, code, verdict, severity, rep, frameIndex, timeMs, alsoInReps) " +
                    "VALUES (1, 1, 'SQ_DEPTH', 'FAULT', 2, 3, 40, 4500, '4,5')",
            )
        }
        helper.runMigrationsAndValidate("migration4.db", 4, true, MIGRATION_3_4).use { db ->
            // Rutina: los mismos 4 días, con ids 1 a 4.
            val stored = db.query("SELECT json FROM routine WHERE id = 1").use { it.moveToFirst(); it.getString(0) }
            val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .decodeFromString<com.estudiosgym.app.domain.training.Routine>(stored)
            assertEquals(listOf("A", "B", "C", "D"), decoded.days.map { it.name })
            assertEquals(listOf(1L, 2L, 3L, 4L), decoded.days.map { it.id })
            assertEquals(4L, decoded.lastId)
            assertEquals(listOf("press-banca-barra", "sentadilla-barra", "peso-muerto", "remo-barra"), decoded.days.map { it.exercises.single().exerciseId })
            // Entrenos enlazados a la rutina de su día.
            assertEquals(listOf(1L, 2L, 3L, 4L, 3L), longs(db, "SELECT routineId FROM sessions ORDER BY id"))
            assertEquals(listOf(0L, 0L, 0L, 0L, 0L), longs(db, "SELECT pausedMs FROM sessions ORDER BY id"))
            assertEquals(listOf<Long?>(null, null, null, null, null), longs(db, "SELECT pausedAt FROM sessions ORDER BY id"))
            // La sesión en curso sigue en curso y con sus series.
            assertEquals(listOf<Long?>(5L), longs(db, "SELECT id FROM sessions WHERE endedAt IS NULL"))
            assertEquals(listOf<Long?>(9000L), longs(db, "SELECT startedAt FROM sessions WHERE id = 5"))
            assertEquals(1, count(db, "session_exercises"))
            assertEquals(2, count(db, "sets"))
            db.query("SELECT weightKg, reps, doneAt FROM sets WHERE id = 1").use {
                it.moveToFirst(); assertEquals(120.0, it.getDouble(0), 0.0); assertEquals(5, it.getInt(1)); assertEquals(9500L, it.getLong(2))
            }
            db.query("SELECT bodyWeightKg, dayName FROM sessions WHERE id = 5").use {
                it.moveToFirst(); assertEquals(76.0, it.getDouble(0), 0.0); assertEquals("Día C", it.getString(1))
            }
            // Perfil y técnica intactos.
            db.query("SELECT json FROM profile WHERE id = 1").use { it.moveToFirst(); assertEquals("{\"age\":30}", it.getString(0)) }
            assertEquals(1, count(db, "technique_analysis"))
            assertEquals(1, count(db, "technique_marker"))
            db.query("SELECT score, alsoInReps FROM technique_marker, technique_analysis WHERE technique_marker.analysisId = technique_analysis.id").use {
                it.moveToFirst(); assertEquals(7, it.getInt(0)); assertEquals("4,5", it.getString(1))
            }
        }
    }

    /** Una rutina que no se puede leer se deja tal cual: la migración no falla ni pierde filas. */
    @Test
    fun version3WithUnreadableRoutineStillMigrates() {
        helper.createDatabase("migration4b.db", 3).use { db ->
            db.execSQL("INSERT INTO routine (id, json) VALUES (1, 'esto no es json')")
            db.execSQL("INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg) VALUES (1, 1000, 2000, 1, 'Día B', NULL)")
        }
        helper.runMigrationsAndValidate("migration4b.db", 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT json FROM routine WHERE id = 1").use { it.moveToFirst(); assertEquals("esto no es json", it.getString(0)) }
            assertEquals(listOf<Long?>(2L), longs(db, "SELECT routineId FROM sessions"))
        }
    }

    /** El móvil real tiene la app 1.0: base v1 con estudios y sin tablas de entreno. */
    @Test
    fun version1DataSurvivesVersion4() {
        helper.createDatabase("migration14.db", 1).use { db ->
            db.execSQL("INSERT INTO studies (id, json) VALUES ('a', '{\"t\":1}')")
            db.execSQL("INSERT INTO studies (id, json) VALUES ('b', '{}')")
            db.execSQL("INSERT INTO saved (id, savedAt) VALUES ('a', 1)")
            db.execSQL("INSERT INTO meta (`key`, value) VALUES ('version', '4')")
            db.execSQL("INSERT INTO downloads (uri, studyId) VALUES ('content://1', 'a')")
        }
        helper.runMigrationsAndValidate("migration14.db", 4, true, MIGRATION_3_4).use { db ->
            assertEquals(2, count(db, "studies"))
            assertEquals(1, count(db, "saved"))
            assertEquals(1, count(db, "meta"))
            assertEquals(1, count(db, "downloads"))
            db.query("SELECT json FROM studies WHERE id = 'a'").use { it.moveToFirst(); assertEquals("{\"t\":1}", it.getString(0)) }
            listOf("profile", "routine", "sessions", "session_exercises", "sets", "body_weights", "increments", "technique_analysis", "technique_marker")
                .forEach { assertEquals(it, 0, count(db, it)) }
        }
    }

    private fun strings(db: androidx.sqlite.db.SupportSQLiteDatabase, sql: String): List<String?> =
        db.query(sql).use { c -> buildList { while (c.moveToNext()) add(if (c.isNull(0)) null else c.getString(0)) } }

    /** La versión 4 tal como la tiene el móvil de hoy: entreno terminado, otro en curso, rutina con ids, técnica y ajustes de datos. */
    private fun fillVersion4(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        val routine = """{"days":[{"name":"A","exercises":[{"exerciseId":"press-banca-barra","sets":3,"repMin":6,"repMax":10,"restSeconds":120}],"id":1},""" +
            """{"name":"B","exercises":[{"exerciseId":"sentadilla-barra","sets":3,"repMin":6,"repMax":10,"restSeconds":120}],"id":2}],"lastId":2}"""
        db.execSQL("INSERT INTO profile (id, json) VALUES (1, '{\"age\":30}')")
        db.execSQL("INSERT INTO routine (id, json) VALUES (1, ?)", arrayOf<Any>(routine))
        db.execSQL("INSERT INTO studies (id, json) VALUES ('a', '{}')")
        db.execSQL("INSERT INTO saved (id, savedAt) VALUES ('a', 1)")
        db.execSQL("INSERT INTO body_weights (id, at, kg) VALUES (1, 1000, 75.5)")
        db.execSQL("INSERT INTO increments (exerciseId, kg) VALUES ('press-banca-barra', 5.0)")
        // Un entreno terminado con pausas, uno libre terminado y otro en curso en pausa.
        db.execSQL(
            "INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg, routineId, pausedAt, pausedMs) " +
                "VALUES (1, 1000, 4000000, 0, 'A', 75.5, 1, NULL, 300000)",
        )
        db.execSQL(
            "INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg, routineId, pausedAt, pausedMs) " +
                "VALUES (2, 5000, 6000, 0, 'Entreno libre', NULL, NULL, NULL, 0)",
        )
        db.execSQL(
            "INSERT INTO sessions (id, startedAt, endedAt, dayIndex, dayName, bodyWeightKg, routineId, pausedAt, pausedMs) " +
                "VALUES (3, 9000, NULL, 1, 'B', 76.0, 2, 9500, 1000)",
        )
        db.execSQL(
            "INSERT INTO session_exercises (id, sessionId, exerciseId, position, measure, repMin, repMax, plannedSets, restSeconds, effort, skipped) " +
                "VALUES (1, 1, 'press-banca-barra', 0, 'REPS', 6, 10, 3, 120, 'SOME', 0)",
        )
        db.execSQL(
            "INSERT INTO session_exercises (id, sessionId, exerciseId, position, measure, repMin, repMax, plannedSets, restSeconds, effort, skipped) " +
                "VALUES (2, 1, 'remo-barra', 1, 'REPS', 6, 10, 3, 120, NULL, 1)",
        )
        db.execSQL(
            "INSERT INTO session_exercises (id, sessionId, exerciseId, position, measure, repMin, repMax, plannedSets, restSeconds, effort, skipped) " +
                "VALUES (3, 3, 'sentadilla-barra', 0, 'REPS', 6, 10, 3, 120, NULL, 0)",
        )
        db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (1, 1, 0, 60.0, 8, 0, 2000)")
        db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (2, 1, 1, 62.5, 7, 0, 3000)")
        db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (3, 3, 0, 100.0, 5, 0, 9100)")
        db.execSQL("INSERT INTO sets (id, sessionExerciseId, position, weightKg, reps, warmup, doneAt) VALUES (4, 3, 1, 100.0, 5, 0, NULL)")
        db.execSQL(
            "INSERT INTO technique_analysis (id, exerciseId, createdAt, durationMs, repCount, score, reliable, side, view, unseenFraction, rulesVersion, videoBytes, hasMedia) " +
                "VALUES (1, 'sentadilla-barra', 5000, 12000, 5, 7, 1, 'RIGHT', 'SIDE', 0.0, 1, 0, 0)",
        )
        db.execSQL(
            "INSERT INTO technique_marker (id, analysisId, code, verdict, severity, rep, frameIndex, timeMs, alsoInReps) " +
                "VALUES (1, 1, 'SQ_DEPTH', 'FAULT', 2, 3, 40, 4500, '4,5')",
        )
    }

    private fun assertVersion4DataIntact(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        assertEquals(1, count(db, "profile"))
        assertEquals(1, count(db, "routine"))
        assertEquals(1, count(db, "studies"))
        assertEquals(1, count(db, "saved"))
        assertEquals(1, count(db, "body_weights"))
        assertEquals(1, count(db, "increments"))
        assertEquals(3, count(db, "sessions"))
        assertEquals(3, count(db, "session_exercises"))
        assertEquals(4, count(db, "sets"))
        assertEquals(1, count(db, "technique_analysis"))
        assertEquals(1, count(db, "technique_marker"))
        // Cada columna de las sesiones, tal cual estaba.
        assertEquals(listOf<Long?>(1000, 5000, 9000), longs(db, "SELECT startedAt FROM sessions ORDER BY id"))
        assertEquals(listOf<Long?>(4000000, 6000, null), longs(db, "SELECT endedAt FROM sessions ORDER BY id"))
        assertEquals(listOf<Long?>(1, null, 2), longs(db, "SELECT routineId FROM sessions ORDER BY id"))
        assertEquals(listOf<Long?>(null, null, 9500), longs(db, "SELECT pausedAt FROM sessions ORDER BY id"))
        assertEquals(listOf<Long?>(300000, 0, 1000), longs(db, "SELECT pausedMs FROM sessions ORDER BY id"))
        assertEquals(listOf<String?>("A", "Entreno libre", "B"), strings(db, "SELECT dayName FROM sessions ORDER BY id"))
        assertEquals(listOf<String?>("SOME", null, null), strings(db, "SELECT effort FROM session_exercises ORDER BY id"))
        assertEquals(listOf<Long?>(0, 1, 0), longs(db, "SELECT skipped FROM session_exercises ORDER BY id"))
        assertEquals(listOf<Long?>(2000, 3000, 9100, null), longs(db, "SELECT doneAt FROM sets ORDER BY id"))
        db.query("SELECT weightKg, reps FROM sets WHERE id = 2").use {
            it.moveToFirst(); assertEquals(62.5, it.getDouble(0), 0.0); assertEquals(7, it.getInt(1))
        }
        assertTrue(strings(db, "SELECT json FROM routine WHERE id = 1").single()!!.contains("\"lastId\":2"))
        db.query("SELECT alsoInReps FROM technique_marker WHERE id = 1").use { it.moveToFirst(); assertEquals("4,5", it.getString(0)) }
        // Las columnas nuevas existen y todas están sin nota.
        assertEquals(listOf<String?>(null, null, null), strings(db, "SELECT note FROM sessions ORDER BY id"))
        assertEquals(listOf<String?>(null, null, null), strings(db, "SELECT note FROM session_exercises ORDER BY id"))
    }

    @Test
    fun version4DataSurvivesVersion5() {
        helper.createDatabase("migration45.db", 4).use { fillVersion4(it) }
        helper.runMigrationsAndValidate("migration45.db", 5, true, MIGRATION_4_5).use { db ->
            assertVersion4DataIntact(db)
            // Las notas se pueden escribir, con saltos de línea y 500 caracteres, y no tocan lo demás.
            val long = "ñ".repeat(500)
            db.execSQL("UPDATE sessions SET note = ? WHERE id = 1", arrayOf<Any>("línea 1\nlínea 2"))
            db.execSQL("UPDATE session_exercises SET note = ? WHERE id = 1", arrayOf<Any>(long))
            assertEquals(listOf<String?>("línea 1\nlínea 2", null, null), strings(db, "SELECT note FROM sessions ORDER BY id"))
            assertEquals(long, strings(db, "SELECT note FROM session_exercises WHERE id = 1").single())
            assertEquals(4, count(db, "sets"))
        }
    }

    /** Con la base ya migrada, Room la abre de verdad (comprueba también las consultas generadas). */
    @Test
    fun migratedVersion5OpensWithRoomAndKeepsTheData() {
        helper.createDatabase("migration45room.db", 4).use { fillVersion4(it) }
        helper.runMigrationsAndValidate("migration45room.db", 5, true, MIGRATION_4_5).close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = androidx.room.Room.databaseBuilder(context, AppDatabase::class.java, "migration45room.db")
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5).build()
        try {
            kotlinx.coroutines.runBlocking {
                val sessions = room.training().allSessions()
                assertEquals(3, sessions.size)
                assertEquals(listOf<String?>(null, null, null), sessions.map { it.session.note })
                assertEquals(2, sessions.first { it.session.id == 1L }.exercises.size)
                room.training().setSessionNote(1, "nota")
                assertEquals("nota", room.training().sessionRow(1)!!.note)
            }
        } finally {
            room.close()
        }
    }

    /** El móvil real tiene la app 1.0: la cadena entera 1 → 5 con sus datos de estudios. */
    @Test
    fun version1DataSurvivesVersion5() {
        helper.createDatabase("migration15.db", 1).use { db ->
            db.execSQL("INSERT INTO studies (id, json) VALUES ('a', '{\"t\":1}')")
            db.execSQL("INSERT INTO studies (id, json) VALUES ('b', '{}')")
            db.execSQL("INSERT INTO saved (id, savedAt) VALUES ('a', 1)")
            db.execSQL("INSERT INTO meta (`key`, value) VALUES ('version', '4')")
            db.execSQL("INSERT INTO downloads (uri, studyId) VALUES ('content://1', 'a')")
        }
        helper.runMigrationsAndValidate("migration15.db", 5, true, MIGRATION_3_4, MIGRATION_4_5).use { db ->
            assertEquals(2, count(db, "studies"))
            assertEquals(1, count(db, "saved"))
            assertEquals(1, count(db, "meta"))
            assertEquals(1, count(db, "downloads"))
            db.query("SELECT json FROM studies WHERE id = 'a'").use { it.moveToFirst(); assertEquals("{\"t\":1}", it.getString(0)) }
            listOf("profile", "routine", "sessions", "session_exercises", "sets", "body_weights", "increments", "technique_analysis", "technique_marker")
                .forEach { assertEquals(it, 0, count(db, it)) }
            // Y las tablas con notas ya aceptan filas con y sin nota.
            db.execSQL("INSERT INTO sessions (startedAt, endedAt, dayIndex, dayName, bodyWeightKg, pausedMs, note) VALUES (1, 2, 0, 'x', NULL, 0, 'hola')")
            db.execSQL("INSERT INTO sessions (startedAt, endedAt, dayIndex, dayName, bodyWeightKg, pausedMs) VALUES (3, 4, 0, 'y', NULL, 0)")
            assertEquals(listOf<String?>("hola", null), strings(db, "SELECT note FROM sessions ORDER BY id"))
        }
    }

    /** La versión 5 con entrenos, rutinas y pesos pasa a la 6 sin perder nada; las notas nacen vacías. */
    @Test
    fun version5DataSurvivesVersion6() {
        helper.createDatabase("migration56.db", 4).use { fillVersion4(it) }
        helper.runMigrationsAndValidate("migration56.db", 5, true, MIGRATION_4_5).use { db ->
            db.execSQL("UPDATE sessions SET note = 'nota' WHERE id = 1")
        }
        helper.runMigrationsAndValidate("migration56.db", 6, true).use { db ->
            assertEquals(1, count(db, "profile"))
            assertEquals(1, count(db, "routine"))
            assertEquals(1, count(db, "studies"))
            assertEquals(1, count(db, "saved"))
            assertEquals(1, count(db, "body_weights"))
            assertEquals(1, count(db, "increments"))
            assertEquals(3, count(db, "sessions"))
            assertEquals(3, count(db, "session_exercises"))
            assertEquals(4, count(db, "sets"))
            assertEquals(1, count(db, "technique_analysis"))
            assertEquals(1, count(db, "technique_marker"))
            assertEquals(listOf<String?>("nota", null, null), strings(db, "SELECT note FROM sessions ORDER BY id"))
            assertEquals(listOf<Long?>(1000, 5000, 9000), longs(db, "SELECT startedAt FROM sessions ORDER BY id"))
            assertEquals(listOf<Long?>(2000, 3000, 9100, null), longs(db, "SELECT doneAt FROM sets ORDER BY id"))
            assertTrue(strings(db, "SELECT json FROM routine WHERE id = 1").single()!!.contains("\"lastId\":2"))
            db.query("SELECT kg FROM body_weights").use { it.moveToFirst(); assertEquals(75.5, it.getDouble(0), 0.0) }
            assertEquals(0, count(db, "exercise_rating"))
        }
        // Room abre de verdad la base migrada.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = androidx.room.Room.databaseBuilder(context, AppDatabase::class.java, "migration56.db")
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5).build()
        try {
            kotlinx.coroutines.runBlocking {
                assertEquals(3, room.training().allSessions().size)
                assertEquals(0, room.training().ratingList().size)
            }
        } finally {
            room.close()
        }
    }
}
