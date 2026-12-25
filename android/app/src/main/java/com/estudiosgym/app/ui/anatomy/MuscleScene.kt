package com.estudiosgym.app.ui.anatomy

import kotlin.math.PI
import com.estudiosgym.app.domain.anatomy.ZoneSight
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.BodyPose
import com.estudiosgym.app.domain.anatomy.INFLUENCES
import com.estudiosgym.app.domain.anatomy.MIN_ZONE_SIGHT
import com.estudiosgym.app.domain.anatomy.Movement
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.PieceVertex
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.poseAt
import com.estudiosgym.app.domain.anatomy.skinVertex
import com.estudiosgym.app.domain.anatomy.solve
import com.estudiosgym.app.domain.anatomy.zoneSight
import com.estudiosgym.app.domain.training.Muscle

/** Las cuatro pestañas de la ficha de un músculo. */
enum class MuscleTab(val label: String) {
    MUSCLE("Músculo"),
    DOES("Qué hace"),
    WORKS_WITH("Trabaja con"),
    EXERCISES("Ejercicios"),
}

/**
 * Estilo de cada pieza (en el orden de `model.pieces`) para la ficha de [muscle]. Solo se ve el lado
 * derecho y el centro: el músculo (`SELECTED`) sobre los huesos de ese lado y los centrales (`DIMMED`);
 * en «Trabaja con» los sinergistas van `SYNERGIST` y los antagonistas `ANTAGONIST`. El resto de músculos
 * (también los que la app no lista), el cuerpo base y todo el lado izquierdo son `HIDDEN`. Si un músculo sale en las
 * dos listas manda sinergista; el propio músculo nunca cambia de estilo.
 */
fun muscleSheetStyles(model: AnatomyModel, muscle: Muscle, tab: MuscleTab, info: MuscleInfo): Array<PieceStyle> {
    val relatives = tab == MuscleTab.WORKS_WITH
    return Array(model.pieces.size) { i ->
        val piece = model.pieces[i]
        when {
            piece.side == Side.LEFT || piece.kind == PieceKind.BASE -> PieceStyle.HIDDEN
            piece.kind == PieceKind.BONE -> PieceStyle.DIMMED
            piece.muscle == muscle -> PieceStyle.SELECTED
            relatives && piece.muscle != null && piece.muscle in info.synergists -> PieceStyle.SYNERGIST
            relatives && piece.muscle != null && piece.muscle in info.antagonists -> PieceStyle.ANTAGONIST
            else -> PieceStyle.HIDDEN
        }
    }
}

/**
 * Caja (mínimo, máximo) que encuadra la ficha: las piezas del lado derecho y del centro del músculo,
 * ampliada para que quepan también las esferas de sus zonas (el tendón de Aquiles, por ejemplo, acaba
 * en el talón, lejos del músculo). `null` si el músculo no tiene piezas en ese lado.
 */
fun sheetFrameBox(model: AnatomyModel, muscle: Muscle, zones: List<MuscleZone>): Pair<Vec3, Vec3>? {
    val own = model.piecesOf(muscle).filter { it.side != Side.LEFT }
    if (own.isEmpty()) return null
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
    for (piece in own) {
        minX = minOf(minX, piece.min.x); minY = minOf(minY, piece.min.y); minZ = minOf(minZ, piece.min.z)
        maxX = maxOf(maxX, piece.max.x); maxY = maxOf(maxY, piece.max.y); maxZ = maxOf(maxZ, piece.max.z)
    }
    for (zone in zones) {
        val c = zone.center
        val r = zone.radius
        minX = minOf(minX, c.x - r); minY = minOf(minY, c.y - r); minZ = minOf(minZ, c.z - r)
        maxX = maxOf(maxX, c.x + r); maxY = maxOf(maxY, c.y + r); maxZ = maxOf(maxZ, c.z + r)
    }
    return Vec3(minX, minY, minZ) to Vec3(maxX, maxY, maxZ)
}

/** La ficha sin su músculo: para ver una zona que él mismo tapa desde todos los lados. */
fun withoutMuscle(model: AnatomyModel, muscle: Muscle, styles: Array<PieceStyle>): Array<PieceStyle> =
    Array(styles.size) { if (model.pieces[it].muscle == muscle) PieceStyle.HIDDEN else styles[it] }

/** Lado mínimo del cubo que se encuadra alrededor de una zona, en mm: más cerca no se sabe qué hueso es. */
private const val MIN_ZONE_CUBE_MM = 160f

/** Cómo mirar una zona elegida: desde qué giro, con qué cubo encuadrado, si hay que ocultar el músculo y cuánto se verá. */
class ZoneAim(val yaw: Float, val hideMuscle: Boolean, val visible: Float, val min: Vec3, val max: Vec3)

/** Lo que se puede apartar un giro del lado del músculo sin dejar de mirar la zona desde él. */
private const val NEAR_SIDE_TURN = (PI / 2).toFloat()

/** Con esto basta para quedarse mirándola desde el lado del músculo, ya sin él, antes que verla entre las costillas. */
private const val NEAR_SIDE_SIGHT = 0.25f

/** Y además hay que ver al menos esta parte de lo que se vería desde el otro lado: si no, gana la vista que enseña más. */
private const val NEAR_SIDE_SHARE = 0.6f

/**
 * Para acercarse a `zone` de [muscle]: el cubo alrededor de ella (lado `max(4 · radius, 160 mm)`) y el giro. Se prefiere
 * mirarla desde el lado del músculo ([facingYaw]), aunque haya que ocultarlo: primero con él y sin apartarse más de 90°,
 * luego sin él; vale lo primero que deje ver [MIN_ZONE_SIGHT]. Si no, se mira desde cualquier giro, con y sin él; aun así,
 * sin él y desde su lado basta con [NEAR_SIDE_SIGHT] si además es [NEAR_SIDE_SHARE] de lo que se vería desde ese otro giro.
 * Si nada llega, la mejor vista sin el músculo desde su lado. Tarda unos milisegundos: no se llama desde el hilo principal.
 */
fun aimAtZone(model: AnatomyModel, muscle: Muscle, zone: MuscleZone): ZoneAim {
    val styles = muscleSheetStyles(model, muscle, MuscleTab.MUSCLE, MuscleInfo("", emptyList(), emptyList(), emptyList(), null))
    val bare = withoutMuscle(model, muscle, styles)
    val prefer = facingYaw(model, muscle)
    fun look(hide: Boolean, maxTurn: Float) =
        zoneSight(model, if (hide) bare else styles, zone, prefer, muscle, maxTurn) to hide
    fun Pair<ZoneSight, Boolean>.enough() = takeIf { first.visible >= MIN_ZONE_SIGHT }
    val (sight, hide) = look(false, NEAR_SIDE_TURN).enough() ?: look(true, NEAR_SIDE_TURN).let { nearBare ->
        nearBare.enough() ?: run {
            val far = look(false, PI.toFloat()).enough() ?: look(true, PI.toFloat()).enough() ?: return@run nearBare
            val visible = nearBare.first.visible
            if (visible >= NEAR_SIDE_SIGHT && visible >= NEAR_SIDE_SHARE * far.first.visible) nearBare else far
        }
    }
    val half = maxOf(4f * zone.radius, MIN_ZONE_CUBE_MM) / 2
    val c = zone.center
    return ZoneAim(sight.yaw, hide, sight.visible, Vec3(c.x - half, c.y - half, c.z - half), Vec3(c.x + half, c.y + half, c.z + half))
}

/** Lo que hace tocar la fila de una zona. */
enum class RowTouch { CHOOSE, APPROACH, DROP }

/**
 * Tocar la fila `index` con `chosen` marcada. `aimed` es la zona con la que ya se decidió qué hacer con la cámara (si no es
 * la marcada, el acercamiento está en camino) y `flownTo`, a la que fue. Una fila marcada sin que la cámara fuera a ella
 * (desde el 3D, o un toque anuló el acercamiento) la acerca; si no, se suelta.
 */
fun rowTouch(index: Int, chosen: Int?, aimed: Int?, flownTo: Int?): RowTouch = when {
    index != chosen -> RowTouch.CHOOSE
    aimed == index && flownTo != index -> RowTouch.APPROACH
    else -> RowTouch.DROP
}

/** La caja ampliada por cada lado una fracción `margin` de su tamaño (para que quepa el músculo en movimiento). */
fun widenBox(box: Pair<Vec3, Vec3>, margin: Float): Pair<Vec3, Vec3> {
    val (min, max) = box
    val dx = (max.x - min.x) * margin
    val dy = (max.y - min.y) * margin
    val dz = (max.z - min.z) * margin
    return Vec3(min.x - dx, min.y - dy, min.z - dz) to Vec3(max.x + dx, max.y + dy, max.z + dz)
}

/** Instantes de la animación que se miran para encuadrarla, además del primero (el recorrido es un arco: los extremos no bastan). */
private const val FRAME_STEPS = 8

/** Para el encuadre basta con uno de cada tantos vértices del músculo. */
private const val FRAME_VERTEX_STEP = 16

/** Qué parte del hueso que se mueve tiene que caber: se entiende igual y el músculo sale más grande que con el hueso entero. */
private const val FRAME_LIMB_PART = 0.6f

/**
 * Los puntos (x, y, z seguidos) que tienen que caber en la animación de `movement`, a lo largo de todo el recorrido: el músculo
 * (lado derecho y centro), el centro de sus zonas de unión, que siguen a su hueso, y un buen trozo del hueso que acaba en cada
 * articulación derecha de `movement.reach`. `null` si el músculo no tiene piezas en ese lado.
 *
 * Una articulación de `reach` que el esqueleto no tiene se ignora; si no la tiene la postura, se encuadra el reposo, que es lo
 * que dibuja entonces la vista. Tarda unos milisegundos: no se llama desde el hilo principal.
 */
fun movementFramePoints(model: AnatomyModel, muscle: Muscle, movement: Movement, zones: List<MuscleZone>): FloatArray? {
    val own = model.piecesOf(muscle).filter { it.side != Side.LEFT }
    if (own.isEmpty()) return null
    val skeleton = model.skeleton
    val attached = zones.mapNotNull { zone -> model.byId(zone.pieceId)?.let { nearestSegment(model, it, zone.center) to zone.center } }
    val out = ArrayList<Vec3>()
    for (step in 0..FRAME_STEPS) {
        val moved = try {
            skeleton.solve(poseAt(movement, step / FRAME_STEPS.toFloat()))
        } catch (e: IllegalArgumentException) {
            skeleton.solve(BodyPose())
        }
        for (piece in own) for (v in 0 until piece.vertexCount step FRAME_VERTEX_STEP) out += skinVertex(model, PieceVertex(piece, v), moved)
        for ((segment, center) in attached) out += moved[segment].apply(center)
        for (id in movement.reach) {
            val joint = skeleton.joints.getOrNull(skeleton.indexOf("${id}_R")) ?: continue
            // El hueso que acaba en una articulación es el segmento del que ella cuelga.
            val bone = skeleton.indexOf(joint.parent ?: continue)
            val from = skeleton.joints[bone].center
            fun part(a: Float, b: Float) = a + (b - a) * FRAME_LIMB_PART
            out += moved[bone].apply(Vec3(part(from.x, joint.center.x), part(from.y, joint.center.y), part(from.z, joint.center.z)))
        }
    }
    return FloatArray(3 * out.size) { i -> val p = out[i / 3]; if (i % 3 == 0) p.x else if (i % 3 == 1) p.y else p.z }
}

/** El segmento que mueve la parte de `piece` más cercana a un punto del reposo (los huesos del pie van en dos segmentos). */
private fun nearestSegment(model: AnatomyModel, piece: Piece, at: Vec3): Int {
    var best = 0
    var least = Float.MAX_VALUE
    val p = model.positions(piece)
    for (v in 0 until piece.vertexCount) {
        val x = p[3 * v] - at.x; val y = p[3 * v + 1] - at.y; val z = p[3 * v + 2] - at.z
        val d = x * x + y * y + z * z
        if (d < least) { least = d; best = v }
    }
    val top = (0 until INFLUENCES).maxByOrNull { model.segmentWeight(piece, best, it) } ?: 0
    return model.segmentIndex(piece, best, top)
}

/**
 * Qué tarjetas de «Qué hace» tienen que tener 3D vivo: las que se ven al menos en [MIN_VISIBLE_FRACTION] de su alto
 * dentro de la zona visible (`viewportStart`..`viewportEnd`, en píxeles de la lista), como mucho [MAX_LIVE_CARDS] (las que
 * más se ven); si ninguna llega, la que más se ve. `items` son (índice, desplazamiento, alto) de las tarjetas compuestas.
 */
fun liveCardIndexes(items: List<Triple<Int, Int, Int>>, viewportStart: Int, viewportEnd: Int): Set<Int> {
    val visible = items.mapNotNull { (index, offset, size) ->
        if (size <= 0) return@mapNotNull null
        val shown = minOf(offset + size, viewportEnd) - maxOf(offset, viewportStart)
        if (shown <= 0) null else index to shown.toFloat() / size
    }.sortedByDescending { it.second }
    if (visible.isEmpty()) return emptySet()
    val enough = visible.filter { it.second >= MIN_VISIBLE_FRACTION }.take(MAX_LIVE_CARDS)
    return (enough.ifEmpty { listOf(visible.first()) }).map { it.first }.toSet()
}

const val MIN_VISIBLE_FRACTION = 0.4f
const val MAX_LIVE_CARDS = 2
