package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** La inclinación de la cámara con la que [zoneSight] mira una zona (y con la que se acerca a ella). */
const val ZONE_SIGHT_PITCH = 0.1f

/** La parte de una zona que tiene que verse para dar un giro por bueno. */
const val MIN_ZONE_SIGHT = 0.45f

/** Giros que prueba [zoneSight], repartidos por toda la vuelta. */
private const val SIGHT_TURNS = 16

/** Cuántos vértices de una zona mira [zoneSight], como mucho. */
private const val SIGHT_SAMPLES = 12

/** Lo que se aparta un rayo de su vértice antes de contar un choque: así no lo tapan sus propios triángulos. */
private const val SIGHT_SKIN_MM = 0.75f

/** Un vértice visto más de canto que esto (coseno entre su normal y la dirección a la cámara) no cuenta como visto. */
private const val SIGHT_FACING = 0.25f

/** Una cara del hueso que mira al lado contrario del músculo más que esto (coseno) no es la cara donde se une. */
private const val SIGHT_AWAY = -0.25f

/** Holgura con la que un punto tocado cae dentro de una zona, además de su radio. */
private const val TOUCH_SLACK_MM = 5f

/** Milímetros desde el origen del rayo hasta el primer triángulo de `piece` (en reposo, por cualquiera de sus caras); `null` si no lo toca. */
fun hit(model: AnatomyModel, piece: Piece, ray: Ray): Float? {
    if (!crossesBox(piece, ray.origin, ray.direction)) return null
    val t = Triangles(model, piece).nearest(ray.origin, ray.direction, minT = 0.001f, anyWillDo = false)
    return if (t == Float.MAX_VALUE) null else t
}

/**
 * La zona de `piece` que se ha tocado con `ray` (su índice en `zones`): la que tiene el centro a `radius + 5` mm o menos del
 * punto tocado y, si hay varias, la más cercana en proporción a su radio. `null` si no se tocó ninguna.
 */
fun zoneAt(model: AnatomyModel, zones: List<MuscleZone>, piece: Piece, ray: Ray): Int? {
    if (zones.none { it.pieceId == piece.id }) return null
    val t = hit(model, piece, ray) ?: return null
    val x = ray.origin.x + t * ray.direction.x
    val y = ray.origin.y + t * ray.direction.y
    val z = ray.origin.z + t * ray.direction.z
    var best: Int? = null
    var least = Float.MAX_VALUE
    for ((i, zone) in zones.withIndex()) {
        if (zone.pieceId != piece.id) continue
        val d = distance(zone.center, x, y, z)
        if (d <= zone.radius + TOUCH_SLACK_MM && d / zone.radius < least) {
            least = d / zone.radius
            best = i
        }
    }
    return best
}

/** Desde qué giro mirar una zona y qué parte de ella (de 0 a 1) se ve desde él. */
class ZoneSight(val yaw: Float, val visible: Float)

/**
 * De [SIGHT_TURNS] giros (con [ZONE_SIGHT_PITCH]), aquel desde el que más se ve la zona con las piezas que dejan a la vista
 * `styles`: se cuentan unos [SIGHT_SAMPLES] vértices de la zona que miran hacia la cámara y a los que nada tapa. Con `muscle`,
 * los vértices son de la cara donde se une (no la de detrás del hueso, que se ve entre las costillas). Con `maxTurn`, solo
 * cuentan los giros que se apartan de `prefer` como mucho eso. A igualdad (±10 %, sin bajar de [MIN_ZONE_SIGHT] si algún
 * giro llega), el más cercano a `prefer`. Tarda unos milisegundos: no se llama desde el hilo principal.
 */
fun zoneSight(
    model: AnatomyModel,
    styles: Array<PieceStyle>,
    zone: MuscleZone,
    prefer: Float,
    muscle: Muscle? = null,
    maxTurn: Float = PI.toFloat(),
): ZoneSight {
    val samples = zoneSamples(model, zone, muscle)
    val drawn = model.pieces.filter { it.indexCount != 0 && styles.getOrNull(it.index) != PieceStyle.HIDDEN }
    val triangles = HashMap<Int, Triangles>() // solo de las piezas cuya caja cruza algún rayo
    val yaws = (0 until SIGHT_TURNS).map { wrapAngle((it * 2 * PI / SIGHT_TURNS).toFloat()) }
        .filter { abs(wrapAngle(it - prefer)) <= maxTurn + 0.001f }
    val seen = FloatArray(yaws.size) { turn ->
        // Hacia la cámara. Rayos paralelos: el ojo queda siempre fuera del cuerpo, así que todo lo que cruzan está delante.
        val toEye = Vec3(sin(yaws[turn]) * cos(ZONE_SIGHT_PITCH), -cos(yaws[turn]) * cos(ZONE_SIGHT_PITCH), sin(ZONE_SIGHT_PITCH))
        val count = samples.count { (from, normal) ->
            dot(normal, toEye) > SIGHT_FACING && drawn.none { piece ->
                crossesBox(piece, from, toEye) &&
                    triangles.getOrPut(piece.index) { Triangles(model, piece) }.nearest(from, toEye, SIGHT_SKIN_MM, anyWillDo = true) != Float.MAX_VALUE
            }
        }
        if (samples.isEmpty()) 0f else count.toFloat() / samples.size
    }
    val best = seen.max()
    val floor = max(best * 0.9f, min(best, MIN_ZONE_SIGHT))
    val turn = seen.indices.filter { seen[it] >= floor }.minBy { abs(wrapAngle(yaws[it] - prefer)) }
    return ZoneSight(yaws[turn], seen[turn])
}

/** Un vértice de una zona y hacia dónde mira la superficie en él. */
private data class Sample(val at: Vec3, val normal: Vec3)

/**
 * Unos cuantos vértices de la parte teñida del todo (tres cuartos del radio) o, si no hay, de la zona entera. Con `muscle`,
 * solo los de la cara que da a él, si la hay: en un hueso fino la zona tiñe también la de detrás.
 */
private fun zoneSamples(model: AnatomyModel, zone: MuscleZone, muscle: Muscle?): List<Sample> {
    val piece = model.byId(zone.pieceId) ?: return emptyList()
    val p = model.positions(piece)
    val n = model.normals(piece)
    fun within(reach: Float) = (0 until piece.vertexCount)
        .filter { distance(zone.center, p[3 * it], p[3 * it + 1], p[3 * it + 2]) < reach }
        .map { Sample(Vec3(p[3 * it], p[3 * it + 1], p[3 * it + 2]), Vec3(n[3 * it], n[3 * it + 1], n[3 * it + 2])) }
    var inside = within(zone.radius * 0.75f).ifEmpty { within(zone.radius) }
    if (muscle != null) {
        val flesh = model.piecesOf(muscle).filter { it.side != Side.LEFT }.map { model.positions(it) }
        inside = inside.filter { faces(it, flesh) }.ifEmpty { inside }
    }
    val count = min(inside.size, SIGHT_SAMPLES)
    return List(count) { inside[it * inside.size / count] }
}

/** Si la superficie de `sample` mira hacia el vértice del músculo que tiene más cerca (o al menos no le da la espalda). */
private fun faces(sample: Sample, flesh: List<FloatArray>): Boolean {
    var nearest = Float.MAX_VALUE
    var toward = Vec3(0f, 0f, 0f)
    for (p in flesh) {
        for (i in p.indices step 3) {
            val d = distance(sample.at, p[i], p[i + 1], p[i + 2])
            if (d < nearest) {
                nearest = d
                toward = Vec3(p[i] - sample.at.x, p[i + 1] - sample.at.y, p[i + 2] - sample.at.z)
            }
        }
    }
    return dot(sample.normal, toward) >= SIGHT_AWAY * nearest
}

private fun dot(a: Vec3, b: Vec3) = a.x * b.x + a.y * b.y + a.z * b.z

private fun distance(from: Vec3, x: Float, y: Float, z: Float): Float {
    val dx = x - from.x
    val dy = y - from.y
    val dz = z - from.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}

/** Si el rayo (hacia delante) pasa por la caja de la pieza: descarta piezas sin mirar sus triángulos. */
private fun crossesBox(piece: Piece, origin: Vec3, direction: Vec3): Boolean {
    var enter = 0f
    var exit = Float.MAX_VALUE
    for (axis in 0..2) {
        val from = if (axis == 0) origin.x else if (axis == 1) origin.y else origin.z
        val step = if (axis == 0) direction.x else if (axis == 1) direction.y else direction.z
        val low = if (axis == 0) piece.min.x else if (axis == 1) piece.min.y else piece.min.z
        val high = if (axis == 0) piece.max.x else if (axis == 1) piece.max.y else piece.max.z
        if (step == 0f) {
            if (from < low || from > high) return false
            continue
        }
        val a = (low - from) / step
        val b = (high - from) / step
        enter = max(enter, min(a, b))
        exit = min(exit, max(a, b))
    }
    return enter <= exit
}

private class Triangles(model: AnatomyModel, piece: Piece) {
    private val p = model.positions(piece)
    private val indices = model.indices(piece)

    /**
     * La distancia al triángulo más cercano que cruza el rayo más allá de `minT` (Möller-Trumbore, sin mirar la cara);
     * `Float.MAX_VALUE` si ninguno. Con `anyWillDo` se para en el primero que encuentra.
     */
    fun nearest(origin: Vec3, direction: Vec3, minT: Float, anyWillDo: Boolean): Float {
        val dx = direction.x; val dy = direction.y; val dz = direction.z
        var best = Float.MAX_VALUE
        for (i in indices.indices step 3) {
            val a = 3 * indices[i]; val b = 3 * indices[i + 1]; val c = 3 * indices[i + 2]
            val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
            val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
            val px = dy * vz - dz * vy; val py = dz * vx - dx * vz; val pz = dx * vy - dy * vx
            val det = ux * px + uy * py + uz * pz
            if (abs(det) < 1e-8f) continue
            val tx = origin.x - p[a]; val ty = origin.y - p[a + 1]; val tz = origin.z - p[a + 2]
            val u = (tx * px + ty * py + tz * pz) / det
            if (u < -EDGE || u > 1f + EDGE) continue
            val qx = ty * uz - tz * uy; val qy = tz * ux - tx * uz; val qz = tx * uy - ty * ux
            val v = (dx * qx + dy * qy + dz * qz) / det
            if (v < -EDGE || u + v > 1f + EDGE) continue
            val t = (vx * qx + vy * qy + vz * qz) / det
            if (t > minT && t < best) {
                best = t
                if (anyWillDo) break
            }
        }
        return best
    }

    private companion object {
        /** Holgura en los bordes: un rayo por la arista entre dos triángulos no se cuela. */
        const val EDGE = 1e-5f
    }
}
