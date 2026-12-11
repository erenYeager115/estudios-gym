package com.estudiosgym.app.data.progress

import com.estudiosgym.app.domain.training.MuscleGroup
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Una parte del dibujo con sus rutas SVG. Sin [group] es silueta: ni se colorea ni se toca. */
data class BodyPart(val group: MuscleGroup?, val paths: List<String>)

data class BodyFigure(val front: List<BodyPart>, val back: List<BodyPart>)

/** El grupo que representa cada parte del dibujo (`slug`). */
fun groupOfSlug(slug: String): MuscleGroup? = when (slug) {
    "chest" -> MuscleGroup.CHEST
    "abs", "obliques" -> MuscleGroup.ABS
    "biceps" -> MuscleGroup.BICEPS
    "triceps" -> MuscleGroup.TRICEPS
    "deltoids" -> MuscleGroup.SHOULDERS
    "trapezius", "upper-back", "lower-back" -> MuscleGroup.BACK
    "forearm" -> MuscleGroup.FOREARMS
    "quadriceps", "adductors" -> MuscleGroup.QUADS
    "hamstring" -> MuscleGroup.HAMSTRINGS
    "gluteal" -> MuscleGroup.GLUTES
    "calves" -> MuscleGroup.CALVES
    else -> null
}

@Serializable
private data class FilePart(val slug: String, val paths: List<String>)

@Serializable
private data class FigureFile(val front: List<FilePart>, val back: List<FilePart>)

/** Lee `assets/body_male.json` o `body_female.json`, que genera `tools/cuerpo/convertir.py`. */
fun parseBodyFigure(json: String): BodyFigure {
    val file = Json.decodeFromString<FigureFile>(json)
    fun List<FilePart>.toParts() = map { BodyPart(groupOfSlug(it.slug), it.paths) }
    return BodyFigure(file.front.toParts(), file.back.toParts())
}
