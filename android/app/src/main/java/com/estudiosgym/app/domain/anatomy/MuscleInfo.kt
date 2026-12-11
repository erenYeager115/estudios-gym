package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Una función de un músculo: qué movimiento hace (id de [MOVEMENT_IDS]), con título corto y explicación. */
data class MuscleFunction(val movement: String, val title: String, val text: String)

/** La ficha de un músculo, en español. `approximateNote`: aviso de «forma aproximada» (solo dorsal y recto abdominal). */
data class MuscleInfo(
    val summary: String,
    val functions: List<MuscleFunction>,
    val synergists: List<Muscle>,
    val antagonists: List<Muscle>,
    val approximateNote: String?,
)

@Serializable
private class FunctionDto(val movement: String, val title: String, val text: String)

@Serializable
private class InfoDto(
    val summary: String,
    val functions: List<FunctionDto>,
    val synergists: List<String> = emptyList(),
    val antagonists: List<String> = emptyList(),
    val approximateNote: String? = null,
)

private val infoJson = Json { ignoreUnknownKeys = false }

private fun fail(message: String): Nothing = throw AnatomyFormatException(message)

private fun muscleOf(name: String, where: String): Muscle =
    Muscle.entries.firstOrNull { it.name == name } ?: fail("$where: «$name» no es un músculo")

/**
 * Lee `anatomy_es.json` (clave = nombre de [Muscle]). Exige los 27 músculos, 1 a 3 funciones con
 * movimientos de [MOVEMENT_IDS], textos no vacíos y que ningún músculo se liste a sí mismo;
 * cualquier fallo es una [AnatomyFormatException].
 */
fun parseMuscleInfo(json: String): Map<Muscle, MuscleInfo> {
    val raw = try {
        infoJson.decodeFromString<Map<String, InfoDto>>(json)
    } catch (e: Exception) {
        fail("fichas ilegibles: ${e.message}")
    }
    val result = LinkedHashMap<Muscle, MuscleInfo>()
    for ((key, dto) in raw) {
        val muscle = muscleOf(key, "ficha")
        if (dto.summary.isBlank()) fail("$key: resumen vacío")
        if (dto.functions.size !in 1..3) fail("$key: debe tener entre 1 y 3 funciones")
        val functions = dto.functions.map { f ->
            if (f.movement !in MOVEMENT_IDS) fail("$key: movimiento «${f.movement}» desconocido")
            if (f.title.isBlank() || f.text.isBlank()) fail("$key: función sin título o sin texto")
            MuscleFunction(f.movement, f.title, f.text)
        }
        val synergists = dto.synergists.map { muscleOf(it, "$key sinergistas") }
        val antagonists = dto.antagonists.map { muscleOf(it, "$key antagonistas") }
        if (muscle in synergists || muscle in antagonists) fail("$key: se lista a sí mismo")
        if (dto.approximateNote != null && dto.approximateNote.isBlank()) fail("$key: nota vacía")
        result[muscle] = MuscleInfo(dto.summary, functions, synergists, antagonists, dto.approximateNote)
    }
    val missing = Muscle.entries - result.keys
    if (missing.isNotEmpty()) fail("faltan fichas: ${missing.joinToString { it.name }}")
    return result
}
