package com.estudiosgym.app.domain.technique

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ejercicios que se pueden analizar, en este orden (las dos extensiones comparten analizador). */
val TECHNIQUE_EXERCISES: List<String> = listOf(
    "sentadilla-barra",
    "peso-muerto",
    "peso-muerto-rumano",
    "press-banca-barra",
    "jalon-pecho",
    "extension-polea-cuerda",
    "extension-polea-barra",
    "press-militar-barra",
    "remo-barra",
    "curl-barra",
)

/** Nombre del ejercicio y guía de grabación: primero las líneas comunes y la última es propia del ejercicio. */
data class ExerciseText(val name: String, val guide: List<String>)

/** Texto de un fallo o acierto: título, qué pasa y por qué importa, qué hacer. */
data class FindingText(val title: String, val detail: String, val fix: String)

data class TechniqueTexts(
    val exercises: Map<String, ExerciseText>,
    val findings: Map<String, FindingText>,
    val rejections: Map<Rejection, String>,
)

class TechniqueFormatException(message: String) : Exception(message)

@Serializable
private class ExerciseDto(val name: String, val guide: List<String>)

@Serializable
private class FindingDto(val title: String, val detail: String, val fix: String)

@Serializable
private class TextsDto(
    val exercises: Map<String, ExerciseDto> = emptyMap(),
    val findings: Map<String, FindingDto> = emptyMap(),
    val rejections: Map<String, String> = emptyMap(),
)

private val textsJson = Json { ignoreUnknownKeys = false }

private fun fail(message: String): Nothing = throw TechniqueFormatException(message)

/**
 * Lee `technique_es.json`. Los textos de fallos pueden estar vacíos (los añaden los analizadores);
 * nombres, guías, títulos y rechazos presentes no pueden estar en blanco y cada rechazo tiene que
 * ser un valor de [Rejection]. Cualquier fallo es una [TechniqueFormatException].
 */
fun parseTechniqueTexts(json: String): TechniqueTexts {
    val dto = try {
        textsJson.decodeFromString<TextsDto>(json)
    } catch (e: Exception) {
        fail("textos de técnica ilegibles: ${e.message}")
    }
    val exercises = LinkedHashMap<String, ExerciseText>()
    for ((id, e) in dto.exercises) {
        if (e.name.isBlank()) fail("$id: nombre vacío")
        if (e.guide.isEmpty() || e.guide.any { it.isBlank() }) fail("$id: guía vacía o con líneas en blanco")
        exercises[id] = ExerciseText(e.name, e.guide)
    }
    val findings = LinkedHashMap<String, FindingText>()
    for ((code, f) in dto.findings) {
        if (f.title.isBlank() || f.detail.isBlank() || f.fix.isBlank()) fail("$code: texto vacío")
        findings[code] = FindingText(f.title, f.detail, f.fix)
    }
    val rejections = LinkedHashMap<Rejection, String>()
    for ((name, text) in dto.rejections) {
        val r = Rejection.entries.firstOrNull { it.name == name } ?: fail("«$name» no es un rechazo")
        if (text.isBlank()) fail("$name: texto vacío")
        rejections[r] = text
    }
    return TechniqueTexts(exercises, findings, rejections)
}
