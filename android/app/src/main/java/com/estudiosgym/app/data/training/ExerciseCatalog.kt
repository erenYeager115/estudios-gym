package com.estudiosgym.app.data.training

import android.content.Context
import com.estudiosgym.app.domain.training.Exercise
import kotlinx.serialization.json.Json

const val RETIRED_NAME = "Ejercicio retirado"

/** El catálogo de ejercicios que va dentro de la app (`assets/exercises.json`). */
class ExerciseCatalog(val all: List<Exercise>) {
    private val byId = all.associateBy { it.id }

    fun find(id: String): Exercise? = byId[id]

    fun name(id: String): String = byId[id]?.name ?: RETIRED_NAME

    companion object {
        fun parse(json: String): ExerciseCatalog = ExerciseCatalog(Json.decodeFromString<List<Exercise>>(json))

        fun fromAssets(context: Context): ExerciseCatalog =
            parse(context.assets.open("exercises.json").bufferedReader().use { it.readText() })
    }
}
