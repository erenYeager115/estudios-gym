package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Si la zona es donde el músculo sale (origen) o donde acaba (inserción). */
enum class ZoneKind { ORIGIN, INSERTION }

/**
 * Una zona de unión de un músculo con el hueso, en milímetros del modelo y para el lado derecho
 * (o el centro). `pieceId` es la pieza del hueso (`..._R` o `..._C`). Para el lado izquierdo se
 * refleja: x del centro con signo cambiado y `_R` por `_L` en el id (`_C` se queda igual).
 * Si el tendón no está modelado la zona puede quedar a más de `radius` del músculo; entonces solo
 * sirve para la lista, no para pintar.
 */
data class MuscleZone(val kind: ZoneKind, val pieceId: String, val center: Vec3, val radius: Float, val labelEs: String) {

    /** La misma zona en el lado izquierdo: `x` con signo cambiado y `_R` por `_L` (`_C` se queda). */
    fun mirrored(): MuscleZone = copy(
        center = Vec3(-center.x, center.y, center.z),
        pieceId = when {
            pieceId.endsWith("_R") -> pieceId.dropLast(2) + "_L"
            pieceId.endsWith("_L") -> pieceId.dropLast(2) + "_R"
            else -> pieceId
        },
    )
}

/** Cuántas zonas como mucho pinta el dibujador a la vez (tamaño de la matriz de uniformes). */
const val MAX_PAINTED_ZONES = 6

/**
 * Qué zonas pinta cada pieza: máscara de bits por índice de pieza, con el bit `i` puesto si la zona `i`
 * (de las primeras [MAX_PAINTED_ZONES]) es de esa pieza. Una zona solo tiñe el hueso al que pertenece
 * (`pieceId`), no los huesos vecinos que caigan dentro de su radio.
 */
fun zoneMasks(pieces: List<Piece>, zones: List<MuscleZone>): IntArray {
    val byId = HashMap<String, Int>(pieces.size * 2)
    for (piece in pieces) byId[piece.id] = piece.index
    val masks = IntArray(pieces.size)
    for (i in 0 until minOf(zones.size, MAX_PAINTED_ZONES)) {
        val index = byId[zones[i].pieceId] ?: continue
        masks[index] = masks[index] or (1 shl i)
    }
    return masks
}

@Serializable
private class ZoneDto(
    val kind: String,
    val pieceId: String,
    val center: List<Float>,
    val radius: Float,
    val labelEs: String,
)

private val zonesJson = Json { ignoreUnknownKeys = false }

private fun fail(message: String): Nothing = throw AnatomyFormatException(message)

/**
 * Lee `anatomy_zones.json` (clave = nombre de [Muscle]; lista de zonas con `kind` ORIGIN o
 * INSERTION, `pieceId`, `center` [x, y, z], `radius` > 0 y `labelEs`). Cualquier fallo (JSON roto,
 * músculo o tipo desconocido, radio no positivo, centro que no son tres números, textos vacíos)
 * es una [AnatomyFormatException].
 */
fun parseZones(json: String): Map<Muscle, List<MuscleZone>> {
    val raw = try {
        zonesJson.decodeFromString<Map<String, List<ZoneDto>>>(json)
    } catch (e: Exception) {
        fail("zonas ilegibles: ${e.message}")
    }
    val result = LinkedHashMap<Muscle, List<MuscleZone>>()
    for ((key, list) in raw) {
        val muscle = Muscle.entries.firstOrNull { it.name == key } ?: fail("zonas: «$key» no es un músculo")
        result[muscle] = list.map { dto ->
            val kind = ZoneKind.entries.firstOrNull { it.name == dto.kind } ?: fail("$key: tipo «${dto.kind}» desconocido")
            if (!(dto.radius > 0f) || !dto.radius.isFinite()) fail("$key: radio no positivo (${dto.radius})")
            if (dto.center.size != 3 || dto.center.any { !it.isFinite() }) fail("$key: el centro debe tener tres números")
            if (dto.pieceId.isBlank()) fail("$key: zona sin pieza")
            if (dto.labelEs.isBlank()) fail("$key: zona sin etiqueta")
            MuscleZone(kind, dto.pieceId, Vec3(dto.center[0], dto.center[1], dto.center[2]), dto.radius, dto.labelEs)
        }
    }
    return result
}
