package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Vec3(val x: Float, val y: Float, val z: Float)

/**
 * `BASE` es el cuerpo liso de relleno que va debajo de los músculos; no se puede elegir. `SKIN` es la piel de cuerpo entero de
 * `skin.bin` ([parseSkin]): va sola en su archivo, nunca junto a músculos y huesos.
 */
enum class PieceKind { MUSCLE, BONE, BASE, SKIN }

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
 * El vértice sigue con 4 índices de segmento (u8, desde [SEGMENT_INDEX_OFFSET]; son posiciones en
 * `skeleton.joints`) y 4 pesos (u8, desde [SEGMENT_WEIGHT_OFFSET]) que suman 255.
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
    val skeleton: Skeleton,
    /** Los colores de la piel; solo los trae `skin.bin`. */
    val paint: SkinPaint? = null,
) {
    private val byMuscle: Map<Muscle, List<Piece>> = pieces.filter { it.muscle != null }.groupBy { it.muscle!! }
    private val byId: Map<String, Piece> = pieces.associateBy { it.id }

    /** Cajas por segmento para saber dónde queda cada pieza al moverse el cuerpo; se calculan la primera vez que hacen falta. */
    val skinBoxes: SkinBoxes by lazy { SkinBoxes(this) }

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

    /** Posición (mm) de un solo vértice; la misma que da [positions]. */
    fun position(piece: Piece, vertex: Int): Vec3 {
        val at = vertexAt(piece, vertex)
        return Vec3(
            piece.min.x + (vertexData.getShort(at) + 32768) * ((piece.max.x - piece.min.x) / 65535f),
            piece.min.y + (vertexData.getShort(at + 2) + 32768) * ((piece.max.y - piece.min.y) / 65535f),
            piece.min.z + (vertexData.getShort(at + 4) + 32768) * ((piece.max.z - piece.min.z) / 65535f),
        )
    }

    /** Segmento (posición en `skeleton.joints`) de la influencia `k` (0 a 3) de un vértice. */
    fun segmentIndex(piece: Piece, vertex: Int, k: Int): Int = influence(piece, vertex, SEGMENT_INDEX_OFFSET, k)

    /** Peso (0 a 255) de la influencia `k` (0 a 3) de un vértice; los cuatro suman 255. */
    fun segmentWeight(piece: Piece, vertex: Int, k: Int): Int = influence(piece, vertex, SEGMENT_WEIGHT_OFFSET, k)

    /** Los cuatro [segmentIndex] de cada vértice, seguidos. */
    fun segmentIndices(piece: Piece): IntArray =
        IntArray(piece.vertexCount * INFLUENCES) { segmentIndex(piece, it / INFLUENCES, it % INFLUENCES) }

    /** Los cuatro [segmentWeight] de cada vértice, seguidos. */
    fun segmentWeights(piece: Piece): IntArray =
        IntArray(piece.vertexCount * INFLUENCES) { segmentWeight(piece, it / INFLUENCES, it % INFLUENCES) }

    private fun influence(piece: Piece, vertex: Int, offset: Int, k: Int): Int {
        require(k in 0 until INFLUENCES) { "influencia $k" }
        return vertexData.get(vertexAt(piece, vertex) + offset + k).toInt() and 0xFF
    }

    private fun vertexAt(piece: Piece, vertex: Int): Int {
        require(vertex in 0 until piece.vertexCount) { "${piece.id}: vértice $vertex de ${piece.vertexCount}" }
        return piece.vertexOffset + vertex * vertexStride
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

/**
 * Colores de la piel (RGB de 0 a 1), decididos por la posición EN REPOSO de cada punto, en mm y con |x|:
 * - ojo ([eye]): `y < eyeMaxY` y `((|x| − cx)/rx)² + ((z − cz)/rz)² < 1`, con [eyeCenterXZ] y [eyeRadiiXZ];
 * - pantalón ([shorts]): `(p − hemOrigin) · hemAxis < hemMm` y `z < waistZ + waistSlopeY · (y − waistY0)` (además, el
 *   dibujador deja fuera lo que no es tronco ni muslo);
 * - lo demás, [skin].
 */
class SkinPaint(
    val skin: FloatArray,
    val shorts: FloatArray,
    val eye: FloatArray,
    val eyeCenterXZ: FloatArray,
    val eyeRadiiXZ: FloatArray,
    val eyeMaxY: Float,
    val hemOrigin: FloatArray,
    val hemAxis: FloatArray,
    val hemMm: Float,
    val waistZ: Float,
    val waistSlopeY: Float,
    val waistY0: Float,
)

// --- Lectura del archivo ---

private const val SUPPORTED_VERSION = 2
private const val MAX_PIECE_VERTICES = 65_535

/** Segmentos a los que sigue como mucho un vértice. */
const val INFLUENCES = 4

/** Byte del vértice donde empiezan los índices de segmento. */
const val SEGMENT_INDEX_OFFSET = 10

/** Byte del vértice donde empiezan los pesos. */
const val SEGMENT_WEIGHT_OFFSET = SEGMENT_INDEX_OFFSET + INFLUENCES

@Serializable
private class HeaderDto(
    val version: Int,
    val vertexStride: Int,
    val min: List<Float>,
    val max: List<Float>,
    val vertexBytes: Int,
    val indexBytes: Int,
    val pieces: List<PieceDto>,
    val skeleton: SkeletonDto? = null,
    val paint: PaintDto? = null,
)

@Serializable
private class PaintDto(
    val skin: List<Float>,
    val shorts: List<Float>,
    val eye: List<Float>,
    val eyeCenterXZ: List<Float>,
    val eyeRadiiXZ: List<Float>,
    val eyeMaxY: Float,
    val hemOrigin: List<Float>,
    val hemAxis: List<Float>,
    val hemMm: Float,
    val waistZ: Float,
    val waistSlopeY: Float,
    val waistY0: Float,
)

@Serializable
private class SkeletonDto(val joints: List<SkeletonJointDto>, val segments: List<SkeletonSegmentDto>)

@Serializable
private class SkeletonJointDto(
    val id: String,
    val parent: String?,
    val center: List<Float>,
    val axes: Map<String, List<Float>>,
    val limits: Map<String, List<Float>>,
)

@Serializable
private class SkeletonSegmentDto(val id: String, val joint: String)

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

/**
 * Lee `skin.bin`: el mismo envase que `anatomy.bin` con una sola pieza de piel. Se mueve con las posturas del cuerpo de
 * `skeleton`, así que las articulaciones tienen que ser las mismas y en el mismo orden; si no, [AnatomyFormatException].
 */
fun parseSkin(bytes: ByteArray, skeleton: Skeleton): AnatomyModel {
    val skin = parseAnatomy(bytes)
    if (skin.pieces.singleOrNull()?.kind != PieceKind.SKIN) fail("la piel no es una sola pieza de tipo piel")
    if (skin.skeleton.joints != skeleton.joints) fail("el esqueleto de la piel no es el del cuerpo")
    if (skin.paint == null) fail("la piel no trae sus colores (paint)")
    return skin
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
    if (header.vertexStride < SEGMENT_WEIGHT_OFFSET + INFLUENCES) fail("tamaño de vértice ${header.vertexStride} no válido")
    if (header.vertexBytes < 0 || header.indexBytes < 0) fail("zonas con tamaño negativo")

    // Las zonas empiezan tras la cabecera, rellena de ceros hasta múltiplo de 4; los índices
    // quedan donde caigan (puede no ser múltiplo de 4), por eso solo se leen byte a byte.
    val vertexStart = 8L + headerLength + (-headerLength).mod(4)
    val indexStart = vertexStart + header.vertexBytes
    if (indexStart + header.indexBytes > bytes.size) fail("archivo truncado")

    val vertexData = zone(bytes, vertexStart.toInt(), header.vertexBytes)
    val indexData = zone(bytes, indexStart.toInt(), header.indexBytes)

    val pieces = header.pieces.mapIndexed { i, dto -> piece(i, dto, header, indexData) }
    val skeleton = skeleton(header.skeleton ?: failSkeleton("el archivo no lo trae"))
    for (piece in pieces) checkWeights(piece, vertexData, header.vertexStride, skeleton.joints.size)
    return AnatomyModel(
        pieces, vec(header.min, "min"), vec(header.max, "max"), vertexData, indexData, header.vertexStride, skeleton,
        header.paint?.let(::paint),
    )
}

private fun paint(dto: PaintDto): SkinPaint {
    fun numbers(values: List<Float>, size: Int, what: String): FloatArray {
        if (values.size != size || values.any { !it.isFinite() }) fail("paint.$what: se esperaban $size números")
        return values.toFloatArray()
    }
    fun color(values: List<Float>, what: String) = numbers(values, 3, what).also { c ->
        if (c.any { it !in 0f..1f }) fail("paint.$what: color fuera de 0 a 1")
    }
    val radii = numbers(dto.eyeRadiiXZ, 2, "eyeRadiiXZ")
    if (radii.any { it <= 0f }) fail("paint.eyeRadiiXZ: los radios tienen que ser mayores que 0")
    val scalars = numbers(listOf(dto.eyeMaxY, dto.hemMm, dto.waistZ, dto.waistSlopeY, dto.waistY0), 5, "medidas")
    return SkinPaint(
        color(dto.skin, "skin"), color(dto.shorts, "shorts"), color(dto.eye, "eye"), numbers(dto.eyeCenterXZ, 2, "eyeCenterXZ"), radii,
        scalars[0], numbers(dto.hemOrigin, 3, "hemOrigin"), numbers(dto.hemAxis, 3, "hemAxis"), scalars[1], scalars[2], scalars[3], scalars[4],
    )
}

private fun skeleton(dto: SkeletonDto): Skeleton {
    // Un segmento por articulación, con su id y en su orden: así el índice de los vértices vale para los dos.
    if (dto.segments.size != dto.joints.size) failSkeleton("${dto.segments.size} segmentos y ${dto.joints.size} articulaciones")
    dto.segments.forEachIndexed { i, s ->
        if (s.joint != dto.joints[i].id || s.id != s.joint) failSkeleton("el segmento $i (${s.id}) no es el de la articulación ${dto.joints[i].id}")
    }
    return Skeleton(
        dto.joints.map { j ->
            // La herramienta encadena los giros en el orden de la cabecera y la app en el de AXIS_ORDER: tienen que ser el mismo.
            if (j.axes.keys.toList() != AXIS_ORDER.filter { it in j.axes }) failSkeleton("${j.id}: ejes ${j.axes.keys} desconocidos o en otro orden")
            Joint2(
                j.id, j.parent, vec(j.center, "${j.id} centro"),
                j.axes.mapValues { (name, a) -> vec(a, "${j.id}.$name") },
                j.limits.mapValues { (name, l) ->
                    if (l.size != 2) failSkeleton("${j.id}.$name: se esperaban dos límites")
                    l[0]..l[1]
                },
            )
        },
    )
}

/** Los pesos de cada vértice suman 255 y sus cuatro índices existen (también con peso 0: la tarjeta gráfica los lee igual). */
private fun checkWeights(piece: Piece, vertexData: ByteBuffer, stride: Int, segments: Int) {
    for (v in 0 until piece.vertexCount) {
        val at = piece.vertexOffset + v * stride
        var sum = 0
        for (k in 0 until INFLUENCES) {
            val segment = vertexData.get(at + SEGMENT_INDEX_OFFSET + k).toInt() and 0xFF
            if (segment >= segments) fail("${piece.id}: el vértice $v sigue al segmento $segment de $segments")
            sum += vertexData.get(at + SEGMENT_WEIGHT_OFFSET + k).toInt() and 0xFF
        }
        if (sum != 255) fail("${piece.id}: los pesos del vértice $v suman $sum")
    }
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
        "skin" -> PieceKind.SKIN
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
