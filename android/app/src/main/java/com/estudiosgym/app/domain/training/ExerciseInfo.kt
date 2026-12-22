package com.estudiosgym.app.domain.training

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Los textos de la ficha de un ejercicio (`assets/exercise_info.json`). */
@Serializable
data class ExerciseInfo(
    val summary: String,
    val steps: List<String>,
    val tips: List<String>,
    val mistakes: List<String>,
    val cautions: List<String>,
)

/** Los textos de los ejercicios de [knownIds]; los de otros ids se dejan fuera. Lanza si el texto no se puede leer. */
fun parseExerciseInfo(json: String, knownIds: Set<String>): Map<String, ExerciseInfo> =
    Json.decodeFromString<Map<String, ExerciseInfo>>(json).filterKeys { it in knownIds }
