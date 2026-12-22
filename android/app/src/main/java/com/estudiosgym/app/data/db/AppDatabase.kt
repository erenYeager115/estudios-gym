package com.estudiosgym.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.estudiosgym.app.data.technique.AnalysisEntity
import com.estudiosgym.app.data.technique.MarkerEntity
import com.estudiosgym.app.data.technique.TechniqueDao
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.withIds
import kotlinx.serialization.json.Json

@Database(
    entities = [
        StudyEntity::class, SavedEntity::class, MetaEntity::class, DownloadEntity::class,
        ProfileEntity::class, RoutineEntity::class, SessionEntity::class, SessionExerciseEntity::class,
        SetEntity::class, BodyWeightEntity::class, IncrementEntity::class,
        AnalysisEntity::class, MarkerEntity::class, ExerciseRatingEntity::class,
    ],
    version = 6,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 5, to = 6)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): CatalogDao
    abstract fun training(): TrainingDao
    abstract fun technique(): TechniqueDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "estudios.db").addMigrations(MIGRATION_3_4, MIGRATION_4_5).build()
    }
}

/** El mismo `Json` que usa el repositorio para guardar la rutina. */
private val storedJson = Json { ignoreUnknownKeys = true }

/**
 * Da ids a las rutinas guardadas (1..n por posición, que es `dayIndex + 1` de los entrenos antiguos).
 * Si el texto no se puede leer, se devuelve tal cual: la migración nunca falla ni pierde filas.
 */
internal fun withRoutineIds(text: String): String = try {
    storedJson.encodeToString(storedJson.decodeFromString<Routine>(text).withIds())
} catch (e: Exception) {
    text
}

/**
 * 3 → 4: los entrenos se enlazan a su rutina por id y guardan las pausas del cronómetro.
 * Solo añade columnas y reescribe el JSON de la rutina; no borra nada.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `sessions` ADD COLUMN `routineId` INTEGER")
        db.execSQL("ALTER TABLE `sessions` ADD COLUMN `pausedAt` INTEGER")
        db.execSQL("ALTER TABLE `sessions` ADD COLUMN `pausedMs` INTEGER NOT NULL DEFAULT 0")
        // Exacto en este momento: la rutina se convierte justo debajo con ids = posición + 1.
        db.execSQL("UPDATE `sessions` SET `routineId` = `dayIndex` + 1")
        val rows = db.query("SELECT `id`, `json` FROM `routine`").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getInt(0) to cursor.getString(1)) }
        }
        rows.forEach { (id, text) ->
            val converted = withRoutineIds(text)
            if (converted != text) db.execSQL("UPDATE `routine` SET `json` = ? WHERE `id` = ?", arrayOf<Any>(converted, id))
        }
    }
}

/**
 * 4 → 5: una nota de texto por entreno y por ejercicio del entreno. Solo añade dos columnas nulas:
 * no toca ni borra ninguna fila.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `sessions` ADD COLUMN `note` TEXT")
        db.execSQL("ALTER TABLE `session_exercises` ADD COLUMN `note` TEXT")
    }
}
