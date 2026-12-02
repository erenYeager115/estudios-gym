package com.estudiosgym.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Cada estudio se guarda como el JSON publicado: la app lo filtra en memoria. */
@Entity(tableName = "studies")
data class StudyEntity(@PrimaryKey val id: String, val json: String)

@Entity(tableName = "saved")
data class SavedEntity(@PrimaryKey val id: String, val savedAt: Long)

@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "downloads")
data class DownloadEntity(@PrimaryKey val uri: String, val studyId: String)
