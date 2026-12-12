package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Mitad de la anchura de la zona de transición entre dos segmentos consecutivos de la cadena de un músculo,
 * como fracción de la longitud del eje origen→inserción (la zona entera mide el doble: 0,30 del eje).
 * Es también el margen que se deja en los extremos del eje: ninguna articulación intermedia se coloca a
 * menos de esta fracción del principio o del final, para que el primer y el último vértice sigan
 * exactamente al origen y a la inserción.
 */
const val CHAIN_HALF_WIDTH = 0.15f

/** Un segmento rígido del esqueleto. `joint` es la articulación que lo mueve respecto a su padre (la raíz no tiene). */
class Segment(val id: String, val parent: String?, val joint: String?)

/**
 * Una articulación del lado derecho, en milímetros del modelo en reposo. Los ejes (`flex`, `abd`, `rot` o `elev`,
 * `retr`) son unitarios y están fijos respecto al segmento padre, en coordenadas del reposo; un ángulo positivo
 * gira a la derecha (regla de la mano derecha) alrededor del eje.
 */
class Joint(val id: String, val center: Vec3, val axes: Map<String, Vec3>)

/** Datos de un músculo tal como vienen en el JSON: segmentos de origen e inserción y el eje origen→inserción. */
class MuscleDef(val originSegment: String, val insertionSegment: String, val axisFrom: Vec3, val axisTo: Vec3)

/**
 * Lo que hace falta para deformar un músculo. `chain` son los segmentos del camino por el árbol del esqueleto
 * desde `originSegment` hasta `insertionSegment`, ambos incluidos (puede subir y luego bajar). `jointParams[k]`
 * es el parámetro (0 a 1) del eje donde está la articulación entre `chain[k]` y `chain[k + 1]`: la proyección
 * del centro de la articulación sobre el eje, limitada a `CHAIN_HALF_WIDTH..1 − CHAIN_HALF_WIDTH` y sin bajar
 * nunca respecto a la anterior.
 */
class MuscleRig(
    val muscle: Muscle,
    val originSegment: String,
    val insertionSegment: String,
    val axisFrom: Vec3,
    val axisTo: Vec3,
    val chain: List<String>,
    val jointParams: FloatArray,
)

/**
 * El esqueleto articulado (lee `anatomy_rig.json`, ver [parseRig]): segmentos con su padre, articulaciones,
 * el segmento de cada hueso del lado derecho y del centro, y los datos de deformación de cada músculo.
 * Es inmutable. Un dato incoherente (padre que no existe, ciclo, dos raíces, eje nulo...) es una
 * [AnatomyFormatException].
 */
class Rig(
    segments: List<Segment>,
    joints: Map<String, Joint>,
    boneSegments: Map<String, String>,
    muscles: Map<Muscle, MuscleDef>,
) {
    private val segmentsById: Map<String, Segment>
    private val jointsById: Map<String, Joint> = joints.toMap()
    private val bones: Map<String, String> = boneSegments.toMap()
    private val muscleRigs: Map<Muscle, MuscleRig>

    /** Los segmentos, con cada padre antes que sus hijos (la raíz va la primera). */
    val segmentIds: List<String>

    val jointIds: Set<String> get() = jointsById.keys

    init {
        val byId = LinkedHashMap<String, Segment>()
        for (s in segments) if (byId.put(s.id, s) != null) fail("segmento ${s.id} repetido")
        segmentsById = byId
        val roots = segments.filter { it.parent == null }
        if (roots.size != 1) fail("debe haber una sola raíz y hay ${roots.size}")
        for (s in segments) {
            if (s.parent != null && s.parent !in byId) fail("${s.id}: el padre ${s.parent} no existe")
            if (s.parent != null) {
                val joint = s.joint ?: fail("${s.id}: falta la articulación")
                if (joint !in jointsById) fail("${s.id}: la articulación $joint no existe")
            }
        }
        // Orden de padres antes que hijos (recorrido en anchura desde la raíz); lo que no se alcance es un ciclo.
        val order = ArrayList<String>(segments.size)
        order.add(roots[0].id)
        var next = 0
        while (next < order.size) {
            val id = order[next++]
            for (s in segments) if (s.parent == id) order.add(s.id)
        }
        if (order.size != segments.size) fail("el esqueleto tiene un ciclo")
        segmentIds = order

        for ((id, joint) in jointsById) {
            if (joint.center.let { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) fail("$id: centro no válido")
            if (joint.axes.isEmpty()) fail("$id: sin ejes")
            for ((name, a) in joint.axes) {
                val len = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
                if (!len.isFinite() || len < 0.99f || len > 1.01f) fail("$id/$name: el eje no es unitario (longitud $len)")
            }
        }
        for ((bone, segment) in bones) if (segment !in byId) fail("hueso $bone: el segmento $segment no existe")

        muscleRigs = muscles.mapValues { (muscle, def) -> buildMuscleRig(muscle, def) }
    }

    fun segment(id: String): Segment = segmentsById[id] ?: throw NoSuchElementException("segmento «$id» desconocido")

    fun joint(id: String): Joint = jointsById[id] ?: throw NoSuchElementException("articulación «$id» desconocida")

    /** Segmento del hueso (id de pieza `..._R` o `..._C`), o `null` si no está en el esqueleto (por ejemplo el lado izquierdo). */
    fun segmentOfBone(pieceId: String): String? = bones[pieceId]

    /** Datos de deformación del músculo; `NoSuchElementException` si el esqueleto no lo trae. */
    fun muscleRig(m: Muscle): MuscleRig = muscleRigs[m] ?: throw NoSuchElementException("el esqueleto no trae el músculo $m")

    private fun buildMuscleRig(muscle: Muscle, def: MuscleDef): MuscleRig {
        if (def.originSegment !in segmentsById) fail("$muscle: el segmento de origen ${def.originSegment} no existe")
        if (def.insertionSegment !in segmentsById) fail("$muscle: el segmento de inserción ${def.insertionSegment} no existe")
        val chain = pathBetween(def.originSegment, def.insertionSegment)

        val dx = def.axisTo.x - def.axisFrom.x
        val dy = def.axisTo.y - def.axisFrom.y
        val dz = def.axisTo.z - def.axisFrom.z
        val len2 = dx * dx + dy * dy + dz * dz
        val params = FloatArray(chain.size - 1)
        var previous = CHAIN_HALF_WIDTH
        for (k in params.indices) {
            val a = segmentsById.getValue(chain[k])
            val b = segmentsById.getValue(chain[k + 1])
            // La articulación entre dos segmentos contiguos es la del que tiene al otro por padre.
            val jointId = if (b.parent == a.id) b.joint else a.joint
            val c = jointsById.getValue(jointId!!).center
            var t = if (len2 > MIN_AXIS_LENGTH_SQUARED) {
                ((c.x - def.axisFrom.x) * dx + (c.y - def.axisFrom.y) * dy + (c.z - def.axisFrom.z) * dz) / len2
            } else 0f
            if (!(t > CHAIN_HALF_WIDTH)) t = CHAIN_HALF_WIDTH // también cubre NaN
            if (t > 1f - CHAIN_HALF_WIDTH) t = 1f - CHAIN_HALF_WIDTH
            if (t < previous) t = previous // nunca baja
            params[k] = t
            previous = t
        }
        return MuscleRig(muscle, def.originSegment, def.insertionSegment, def.axisFrom, def.axisTo, chain, params)
    }

    /** Camino por el árbol de `from` a `to`: sube hasta el ancestro común y baja. */
    private fun pathBetween(from: String, to: String): List<String> {
        val up = ArrayList<String>()
        var cursor: String? = from
        while (cursor != null) { up.add(cursor); cursor = segmentsById.getValue(cursor).parent }
        val down = ArrayList<String>()
        cursor = to
        while (cursor != null && cursor !in up) { down.add(cursor); cursor = segmentsById.getValue(cursor).parent }
        val common = cursor ?: fail("no hay camino de $from a $to")
        val path = ArrayList<String>(up.subList(0, up.indexOf(common) + 1))
        for (i in down.indices.reversed()) path.add(down[i])
        return path
    }

    private fun fail(message: String): Nothing = throw AnatomyFormatException("esqueleto: $message")
}

/** Un eje de menos de este largo al cuadrado (mm²) se trata como nulo: no se divide entre él. */
internal const val MIN_AXIS_LENGTH_SQUARED = 1e-9f

// --- Lectura del archivo ---

@Serializable
private class SegmentDto(val id: String, val parent: String? = null, val joint: String? = null)

@Serializable
private class JointDto(val center: List<Float>, val axes: Map<String, List<Float>>)

@Serializable
private class MuscleDto(
    val originSegment: String,
    val insertionSegment: String,
    val axisFrom: List<Float>,
    val axisTo: List<Float>,
)

@Serializable
private class RigDto(
    val segments: List<SegmentDto>,
    val joints: Map<String, JointDto>,
    val boneSegments: Map<String, String>,
    val muscles: Map<String, MuscleDto>,
)

private val rigJson = Json { ignoreUnknownKeys = true }

private fun failRig(message: String): Nothing = throw AnatomyFormatException("esqueleto: $message")

private fun vec3(values: List<Float>, what: String): Vec3 {
    if (values.size != 3 || values.any { !it.isFinite() }) failRig("$what: se esperaban tres números")
    return Vec3(values[0], values[1], values[2])
}

/**
 * Lee `anatomy_rig.json`: `segments` (id, parent, joint), `joints` (center y axes con nombre), `boneSegments`
 * (id de pieza → segmento) y `muscles` (clave = nombre de [Muscle]). Los ejes se normalizan al leer.
 * Cualquier fallo es una [AnatomyFormatException].
 */
fun parseRig(json: String): Rig {
    val dto = try {
        rigJson.decodeFromString<RigDto>(json)
    } catch (e: Exception) {
        failRig("ilegible: ${e.message}")
    }
    val joints = dto.joints.mapValues { (id, j) ->
        val axes = j.axes.mapValues { (name, a) ->
            val raw = vec3(a, "$id/$name")
            val len = sqrt(raw.x * raw.x + raw.y * raw.y + raw.z * raw.z)
            if (!(len > 1e-6f)) failRig("$id/$name: eje nulo")
            Vec3(raw.x / len, raw.y / len, raw.z / len)
        }
        Joint(id, vec3(j.center, "$id centro"), axes)
    }
    val muscles = dto.muscles.entries.associate { (key, m) ->
        val muscle = Muscle.entries.firstOrNull { it.name == key } ?: failRig("«$key» no es un músculo")
        muscle to MuscleDef(m.originSegment, m.insertionSegment, vec3(m.axisFrom, "$key axisFrom"), vec3(m.axisTo, "$key axisTo"))
    }
    return Rig(dto.segments.map { Segment(it.id, it.parent, it.joint) }, joints, dto.boneSegments, muscles)
}
