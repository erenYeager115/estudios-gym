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
}
