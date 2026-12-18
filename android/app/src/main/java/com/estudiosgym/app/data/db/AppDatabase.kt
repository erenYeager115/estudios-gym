package com.estudiosgym.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.estudiosgym.app.data.technique.AnalysisEntity
import com.estudiosgym.app.data.technique.MarkerEntity
import com.estudiosgym.app.data.technique.TechniqueDao

@Database(
    entities = [
        StudyEntity::class, SavedEntity::class, MetaEntity::class, DownloadEntity::class,
        ProfileEntity::class, RoutineEntity::class, SessionEntity::class, SessionExerciseEntity::class,
        SetEntity::class, BodyWeightEntity::class, IncrementEntity::class,
        AnalysisEntity::class, MarkerEntity::class,
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): CatalogDao
    abstract fun training(): TrainingDao
    abstract fun technique(): TechniqueDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "estudios.db").build()
    }
}
