package com.estudiosgym.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        StudyEntity::class, SavedEntity::class, MetaEntity::class, DownloadEntity::class,
        ProfileEntity::class, RoutineEntity::class, SessionEntity::class, SessionExerciseEntity::class,
        SetEntity::class, BodyWeightEntity::class, IncrementEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): CatalogDao
    abstract fun training(): TrainingDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "estudios.db").build()
    }
}
