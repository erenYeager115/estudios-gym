package com.estudiosgym.app.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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
}
