package com.estudiosgym.app.data.training

import android.content.Context
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.ExerciseInfo
import com.estudiosgym.app.domain.training.parseExerciseInfo
import kotlinx.serialization.json.Json

const val RETIRED_NAME = "Ejercicio retirado"

/** El catálogo de ejercicios que va dentro de la app (`assets/exercises.json`). */
class ExerciseCatalog(val all: List<Exercise>, private val infoText: () -> String = { "{}" }) {
    private val byId = all.associateBy { it.id }

    // Se leen al pedir el primero. Si fallan, el catálogo sigue funcionando y la ficha avisa.
    private val infos by lazy { runCatching { parseExerciseInfo(infoText(), byId.keys) }.getOrDefault(emptyMap()) }

    fun find(id: String): Exercise? = byId[id]

    fun name(id: String): String = byId[id]?.name ?: RETIRED_NAME

    /** Los textos de la ficha; null si el ejercicio no existe o no se han podido leer. */
    fun info(id: String): ExerciseInfo? = infos[id]

    companion object {
        fun parse(json: String, infoText: () -> String = { "{}" }): ExerciseCatalog =
            ExerciseCatalog(Json.decodeFromString<List<Exercise>>(json), infoText)

        fun fromAssets(context: Context): ExerciseCatalog {
            val assets = context.applicationContext.assets
            fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
            return parse(read("exercises.json")) { read("exercise_info.json") }
        }
    }
}
