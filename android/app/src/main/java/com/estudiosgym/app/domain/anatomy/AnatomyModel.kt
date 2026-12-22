package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Vec3(val x: Float, val y: Float, val z: Float)

/** `BASE` es el cuerpo liso de relleno que va debajo de los músculos; no se puede elegir. */
enum class PieceKind { MUSCLE, BONE, BASE }

/** Lado del cuerpo; el modelo tiene +x hacia la izquierda del cuerpo (LEFT: x > 0, RIGHT: x < 0). */
enum class Side { LEFT, RIGHT, CENTER }

/**
 * Una pieza del modelo (un músculo de un lado, un hueso o un cuerpo base). Los desplazamientos son bytes dentro de
 * su zona: `vertexOffset` en `vertexData` e `indexOffset` en `indexData`.
 */
class Piece(
    val index: Int,
    val id: String,
    val nameEs: String,
    val kind: PieceKind,
    val muscle: Muscle?,
    val side: Side,
    val layer: Int,
    val generated: Boolean,
    val min: Vec3,
    val max: Vec3,
    val vertexCount: Int,
    val indexCount: Int,
    val vertexOffset: Int,
    val indexOffset: Int,
    /** Grupo muscular; `null` en huesos y cuerpo base. */
    val group: MuscleGroup? = null,
)

/** El archivo no es un `anatomy.bin` válido (magia, versión, cabecera o tamaños incorrectos). */
class AnatomyFormatException(message: String) : Exception(message)

/**
 * El cuerpo en 3D. `vertexData` e `indexData` son las zonas del archivo tal cual (little-endian,
 * solo lectura, memoria directa) para subirlas a la GPU sin tocarlas; `vertexStride` es el tamaño
 * en bytes de un vértice: `int16 x, y, z` cuantizados en la caja de la pieza, `int8 nx, ny, nz` y relleno.
 * Los índices son `u16` y cuentan desde el primer vértice de su pieza. Todas las lecturas son
 * absolutas, así que no dependen de la posición del búfer.
 */
class AnatomyModel(
    val pieces: List<Piece>,
    val min: Vec3,
    val max: Vec3,
    val vertexData: ByteBuffer,
    val indexData: ByteBuffer,
    val vertexStride: Int,
) {
    private val byMuscle: Map<Muscle, List<Piece>> = pieces.filter { it.muscle != null }.groupBy { it.muscle!! }
    private val byId: Map<String, Piece> = pieces.associateBy { it.id }

    fun piecesOf(muscle: Muscle): List<Piece> = byMuscle[muscle].orEmpty()

    fun byId(id: String): Piece? = byId[id]

    /** x, y, z de cada vértice, ya en milímetros. */
    fun positions(piece: Piece): FloatArray {
        val out = FloatArray(piece.vertexCount * 3)
        val sx = (piece.max.x - piece.min.x) / 65535f
        val sy = (piece.max.y - piece.min.y) / 65535f
        val sz = (piece.max.z - piece.min.z) / 65535f
        for (i in 0 until piece.vertexCount) {
            val at = piece.vertexOffset + i * vertexStride
            out[3 * i] = piece.min.x + (vertexData.getShort(at) + 32768) * sx
            out[3 * i + 1] = piece.min.y + (vertexData.getShort(at + 2) + 32768) * sy
            out[3 * i + 2] = piece.min.z + (vertexData.getShort(at + 4) + 32768) * sz
        }
        return out
    }

    /** nx, ny, nz de cada vértice (longitud ≈ 1). */
    fun normals(piece: Piece): FloatArray {
        val out = FloatArray(piece.vertexCount * 3)
        for (i in 0 until piece.vertexCount) {
            val at = piece.vertexOffset + i * vertexStride + 6
            for (k in 0..2) out[3 * i + k] = (vertexData.get(at + k) / 127f).coerceIn(-1f, 1f)
        }
        return out
    }

    /** Índices de los triángulos, relativos a los vértices de la pieza. */
    fun indices(piece: Piece): IntArray =
        IntArray(piece.indexCount) { indexData.getShort(piece.indexOffset + 2 * it).toInt() and 0xFFFF }
}

// --- Lectura del archivo ---

private const val SUPPORTED_VERSION = 2
private const val MAX_PIECE_VERTICES = 65_535

@Serializable
private class HeaderDto(
    val version: Int,
    val vertexStride: Int,
    val min: List<Float>,
    val max: List<Float>,
    val vertexBytes: Int,
    val indexBytes: Int,
    val pieces: List<PieceDto>,
)

@Serializable
private class PieceDto(
    val id: String,
    val nameEs: String,
    val kind: String,
    val group: String? = null,
    val muscle: String? = null,
    val side: String,
    val layer: Int,
    val generated: Boolean,
    val min: List<Float>,
    val max: List<Float>,
    val vertexOffset: Int,
    val vertexCount: Int,
    val indexOffset: Int,
    val indexCount: Int,
)

private val headerJson = Json { ignoreUnknownKeys = true }

private fun fail(message: String): Nothing = throw AnatomyFormatException(message)

private fun vec(values: List<Float>, what: String): Vec3 {
    if (values.size != 3 || values.any { !it.isFinite() }) fail("$what: se esperaban tres números")
    return Vec3(values[0], values[1], values[2])
}

/**
 * Lee un `anatomy.bin` entero. Comprueba la magia, la versión, la cabecera y que cada pieza y cada
 * índice caigan dentro de sus zonas; cualquier fallo es una [AnatomyFormatException].
 */
fun parseAnatomy(bytes: ByteArray): AnatomyModel {
    try {
        return parse(bytes)
    } catch (e: AnatomyFormatException) {
        throw e
    } catch (e: Exception) {
        // Por si algo se escapa de las comprobaciones: el que llama solo conoce un tipo de fallo.
        throw AnatomyFormatException("archivo dañado: ${e.message}")
    }
}

private fun parse(bytes: ByteArray): AnatomyModel {
    if (bytes.size < 8) fail("archivo demasiado corto")
    if (bytes[0] != 'A'.code.toByte() || bytes[1] != 'N'.code.toByte() ||
        bytes[2] != 'A'.code.toByte() || bytes[3] != 'T'.code.toByte()
    ) fail("no empieza por ANAT")
    val headerLength = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
    if (headerLength <= 0 || headerLength > bytes.size - 8) fail("cabecera fuera del archivo")

    val header = try {
        headerJson.decodeFromString<HeaderDto>(String(bytes, 8, headerLength, Charsets.UTF_8))
    } catch (e: Exception) {
        fail("cabecera ilegible: ${e.message}")
    }
    if (header.version == 1) fail("versión 1 ya no se admite")
    if (header.version != SUPPORTED_VERSION) fail("versión ${header.version} no soportada")
    if (header.vertexStride < 9) fail("tamaño de vértice ${header.vertexStride} no válido")
    if (header.vertexBytes < 0 || header.indexBytes < 0) fail("zonas con tamaño negativo")

    // Las zonas empiezan tras la cabecera, rellena de ceros hasta múltiplo de 4; los índices
    // quedan donde caigan (puede no ser múltiplo de 4), por eso solo se leen byte a byte.
    val vertexStart = 8L + headerLength + (-headerLength).mod(4)
    val indexStart = vertexStart + header.vertexBytes
    if (indexStart + header.indexBytes > bytes.size) fail("archivo truncado")

    val vertexData = zone(bytes, vertexStart.toInt(), header.vertexBytes)
    val indexData = zone(bytes, indexStart.toInt(), header.indexBytes)

    val pieces = header.pieces.mapIndexed { i, dto -> piece(i, dto, header, indexData) }
    return AnatomyModel(
        pieces, vec(header.min, "min"), vec(header.max, "max"), vertexData, indexData, header.vertexStride,
    )
}

/** Copia una zona a memoria directa little-endian de solo lectura (así la puede tomar OpenGL tal cual). */
private fun zone(bytes: ByteArray, start: Int, length: Int): ByteBuffer {
    val buffer = ByteBuffer.allocateDirect(length).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put(bytes, start, length).flip()
    return buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
}

private fun piece(index: Int, dto: PieceDto, header: HeaderDto, indexData: ByteBuffer): Piece {
    val id = dto.id
    val kind = when (dto.kind) {
        "muscle" -> PieceKind.MUSCLE
        "bone" -> PieceKind.BONE
        "base" -> PieceKind.BASE
        else -> fail("$id: tipo «${dto.kind}» desconocido")
    }
    val muscle = dto.muscle?.let { name ->
        Muscle.entries.firstOrNull { it.name == name } ?: fail("$id: músculo «$name» desconocido")
    }
    // Hay músculos del modelo que la app no usa (p. ej. pectoral menor): kind muscle y muscle null.
    if (kind != PieceKind.MUSCLE && muscle != null) fail("$id: solo un músculo puede tener músculo")
    val group = if (kind == PieceKind.MUSCLE) {
        val name = dto.group ?: fail("$id: músculo sin grupo")
        MuscleGroup.fromWire(name) ?: fail("$id: grupo «$name» desconocido")
    } else {
        null
    }
    val side = when (dto.side) {
        "L" -> Side.LEFT
        "R" -> Side.RIGHT
        "C" -> Side.CENTER
        else -> fail("$id: lado «${dto.side}» desconocido")
    }
    if (dto.layer !in 0..2) fail("$id: capa ${dto.layer} fuera de rango")

    if (dto.vertexCount !in 0..MAX_PIECE_VERTICES) fail("$id: ${dto.vertexCount} vértices")
    if (dto.indexCount < 0 || dto.indexCount % 3 != 0) fail("$id: ${dto.indexCount} índices")
    if (dto.vertexOffset < 0 || dto.indexOffset < 0) fail("$id: desplazamiento negativo")
    // Long para que ni los tamaños enormes desborden la suma.
    val vertexEnd = dto.vertexOffset.toLong() + dto.vertexCount.toLong() * header.vertexStride
    val indexEnd = dto.indexOffset.toLong() + dto.indexCount.toLong() * 2
    if (vertexEnd > header.vertexBytes) fail("$id: vértices fuera de su zona")
    if (indexEnd > header.indexBytes) fail("$id: índices fuera de su zona")
    for (i in 0 until dto.indexCount) {
        val v = indexData.getShort(dto.indexOffset + 2 * i).toInt() and 0xFFFF
        if (v >= dto.vertexCount) fail("$id: el índice $i apunta al vértice $v de ${dto.vertexCount}")
    }
    return Piece(
        index, id, dto.nameEs, kind, muscle, side, dto.layer, dto.generated,
        vec(dto.min, "$id min"), vec(dto.max, "$id max"),
        dto.vertexCount, dto.indexCount, dto.vertexOffset, dto.indexOffset, group,
    )
}
