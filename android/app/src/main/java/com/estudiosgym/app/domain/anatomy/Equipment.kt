package com.estudiosgym.app.domain.anatomy

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/**
 * Material que se puede dibujar. Cada pieza se describe en su sistema propio (mm; x = izquierda del cuerpo, y = espalda,
 * z = arriba, como el cuerpo de pie) y [EquipmentDto.position] y [EquipmentDto.rotationDeg] la colocan en el mundo.
 *
 * Cada punto con nombre tiene, según lo que sea, un **eje** (barra que se agarra: hacia dónde apunta el pulgar en el agarre
 * `over`) o una **normal** (superficie en la que se apoya la mano o el pie). «±» = `_L` en +x y `_R` en −x. Los que se agarran tienen
 * además el **grosor** del mango (diámetro en mm), que decide cuánto se cierra la mano: barra y barra Z 28, mancuerna 30, pesa rusa y
 * dominadas 32, paralelas 36, agarre del cable 30, palanca 28 (con `pad` 0).
 *
 * | Tipo | Origen | Puntos (eje o normal) | Parámetros (por defecto) |
 * |---|---|---|---|
 * | `BARBELL` | centro de la barra, a lo largo de x | `center` (eje −x), `grip_L/R` (x = ±gripMm; pulgares hacia el centro), `end_L/R` | `lengthMm` 2200, `gripMm` 400 (menos en las cortas), `plateMm` 450 (diámetro), `plates` 1 (por lado; 0 y menos de 1500 mm = barra lisa, p. ej. la de jalón) |
 * | `EZ_BAR` | centro, a lo largo de x; los agarres van inclinados 20° en el plano xy | `center`, `grip_L/R` (x = ±110) | `plateMm` 250, `plates` 1 |
 * | `DUMBBELL` | centro del mango, a lo largo de x | `grip` (eje +x), `end_L/R` (normal ±x), `cup_L/R` (canto de dentro del disco de +x, para llevarla de pie en las palmas; normal hacia fuera y hacia el mango) | `headMm` 130 |
 * | `KETTLEBELL` | centro del asa, a lo largo de x; la bola cuelga hacia −z | `grip` (eje +x), `cup_L/R` (la bola por los lados y abajo, para las palmas), `bottom` (normal −z) | `ballMm` 200 |
 * | `FLAT_BENCH` | suelo, bajo el centro; se tumba uno a lo largo de y | `top` (centro), `head` (450 mm hacia +y), `foot` (450 mm hacia −y), `side_L/R` (x = ±100), todos con normal +z; `edge_L/R` (borde, x = ±140, eje −y) | `heightMm` 440, `lengthMm` 1200 |
 * | `INCLINE_BENCH` | suelo, bajo la unión de asiento y respaldo; el asiento va hacia −y y el respaldo sube hacia +y | `seat` (normal +z), `back_low/mid/high` (a 150, 400 y 700 mm por el respaldo; normal del respaldo), `top` (canto de arriba, normal +z) | `heightMm` 440 (asiento), `backDeg` 45 (sobre la horizontal), `backWidthMm` 280 (ancho del respaldo) |
 * | `RACK` | suelo, entre los dos postes | `hook` (donde va `center` de la barra), `hook_L/R` (x = ±560), todos con eje como una barra | `hookMm` 1400, `heightMm` 2200 |
 * | `PULLUP_BAR` | suelo, bajo el centro de la barra | `center`, `grip_L/R` (x = ±gripMm; pulgares hacia el centro) | `heightMm` 2300, `gripMm` 300 |
 * | `DIP_BARS` | suelo, entre las dos barras, que van a lo largo de y | `grip_L/R` (x = ±widthMm/2; pulgares hacia −y) | `heightMm` 1250, `widthMm` 550 |
 * | `CABLE` | suelo, bajo la polea; la columna queda detrás (+y) | `pulley` (de donde sale el cable) | `heightMm` 2000 (polea), `handle` 1 (agarre en la mano; 0 = no) |
 * | `MACHINE` | suelo, bajo la unión de asiento y respaldo (como `INCLINE_BENCH`) | `seat`, `back_low/mid/high` (100, 300 y 550 mm), `lever` (centro de la punta); con `pad` 0, `lever_L/R` (x = ±gripMm; pulgares hacia el centro); con rodillo, su superficie: `pad_front/back/top/bottom_L/R` (hacia −y, +y, el eje y la punta con la palanca colgando; x = ±gripMm) | `heightMm` 450, `backDeg` 80, `backWidthMm` 280 (ancho del respaldo), `pivotYMm` −420, `pivotZMm` 440, `leverMm` 350, `gripMm` 200, `pad` 1 (rodillo; 0 = barra de agarre) y **`leverDeg`** 0, el único que se puede animar: 0 = palanca colgando, positivo = la punta va hacia −y y sube |
 * | `FLOOR` | centro, a la altura del suelo | `center` (normal +z) | `widthMm` 2400, `lengthMm` 2400 |
 */
enum class EquipmentKind { BARBELL, EZ_BAR, DUMBBELL, KETTLEBELL, FLAT_BENCH, INCLINE_BENCH, RACK, PULLUP_BAR, DIP_BARS, CABLE, MACHINE, FLOOR }

/**
 * Una pieza de material de un clip.
 *
 * - Sin `attachTo`: `position` (mm, mundo) es dónde va su origen y `rotationDeg` su giro ([eulerDegrees]).
 * - Con `attachTo` se mueve con el cuerpo: `hand_L`, `hand_R`, `foot_L`, `foot_R` o cualquier articulación (`thoracic`,
 *   `root`…). Entonces `position` y `rotationDeg` son relativos al punto de agarre de la mano, a la planta del pie o al centro de
 *   la articulación, con los ejes que esa parte tiene **de pie en reposo, brazos colgando** (x izquierda, y espalda, z arriba): una mancuerna
 *   en la mano no necesita ninguno de los dos.
 * - En `CABLE`, `attachTo` no mueve la columna: es el otro extremo del cable, una mano o un pie (`hand_R`) o un punto de otra
 *   pieza (`barra.center`).
 */
@Serializable
data class EquipmentDto(
    val id: String,
    val kind: String,
    val position: List<Float> = listOf(0f, 0f, 0f),
    val rotationDeg: List<Float> = listOf(0f, 0f, 0f),
    val attachTo: String? = null,
    val params: Map<String, Float> = emptyMap(),
)

/**
 * Una malla y dónde está ahora: `transform` son 16 números columna a columna (modelo → mundo), que cambian en cada cuadro
 * mientras `mesh` se sube una sola vez. El del cable estira la malla a lo largo de su eje, así que en el sombreador hay que
 * normalizar la normal después de girarla.
 */
class EquipmentPart internal constructor(val mesh: EquipmentMesh) {
    val transform = Mat4.identity().m

    private val low = FloatArray(3) { k -> (k until mesh.positions.size step 3).minOf { mesh.positions[it] } }
    private val high = FloatArray(3) { k -> (k until mesh.positions.size step 3).maxOf { mesh.positions[it] } }

    /** Caja (mín. y máx., x, y, z) de cada caja, cilindro o bola de la malla. */
    internal val solidBoxes: List<FloatArray> by lazy {
        mesh.solids.indices.map { s ->
            val used = (mesh.solids[s] until mesh.solids.getOrElse(s + 1) { mesh.indices.size }).map { 3 * (mesh.indices[it].toInt() and 0xFFFF) }
            FloatArray(6) { k -> if (k < 3) used.minOf { mesh.positions[it + k] } else used.maxOf { mesh.positions[it + k - 3] } }
        }
    }

    /** Lado bajo (0) o alto (1) de la caja de la malla en el eje `k`. */
    internal fun corner(side: Int, k: Int) = if (side == 0) low[k] else high[k]

    /** Altura (mm, mundo) del punto más bajo. Si la caja ya está por encima de `enough` vale con la suya, que es más rápida. */
    internal fun lowest(enough: Double): Double {
        val m = transform
        var box = m[14].toDouble()
        for (k in 0..2) box += m[4 * k + 2] * (if (m[4 * k + 2] > 0) low[k] else high[k])
        if (box >= enough) return box
        val p = mesh.positions
        var least = Double.MAX_VALUE
        for (i in p.indices step 3) least = minOf(least, (m[2] * p[i] + m[6] * p[i + 1] + m[10] * p[i + 2] + m[14]).toDouble())
        return least
    }
}

/**
 * `handleMm`: grosor del mango, si se agarra. `curveMm`: diámetro de la superficie, si es redonda y se apoya la palma. `buried`: está
 * dentro de la pieza y ahí no se puede apoyar nadie.
 */
internal class EquipmentPoint(
    val name: String, val local: DoubleArray, val axis: DoubleArray?, val normal: DoubleArray?, val onLever: Boolean, val handleMm: Double?,
    val curveMm: Double? = null, val buried: Boolean = false,
)

/** Una pieza colocada. */
class EquipmentPiece internal constructor(
    val dto: EquipmentDto,
    val kind: EquipmentKind,
    val parts: List<EquipmentPart>,
    internal val points: List<EquipmentPoint>,
    internal val leverPivot: DoubleArray,
) {
    val id: String get() = dto.id

    /** Los nombres que admite [EquipmentScene.point] detrás de `id.`. */
    val pointNames: List<String> get() = points.map { it.name }

    /** Grosor (mm) de su mango, si tiene; el de un cable es el agarre de su extremo. */
    internal val handleMm: Double? = if (kind == EquipmentKind.CABLE) CABLE_HANDLE_MM.takeIf { parts.size > 2 } else points.firstNotNullOfOrNull { it.handleMm }

    /** Donde la pone el clip: el mundo o, si va unida al cuerpo, relativo a él. */
    internal val placed = Rigid()
    internal val world = Rigid()
    internal val lever = Rigid()
    internal val leverWorld = Rigid()
    internal var leverDeg = 0f
}

/** Un punto de una pieza, ya buscado. */
internal class PointRef(val piece: Int, val point: EquipmentPoint)

/**
 * El material de un clip, colocado en un instante. Es **mutable**: `Clip.poseAt` lo coloca y después [point] y
 * [EquipmentPart.transform] dicen dónde está cada cosa. Es de un solo hilo (el que dibuja) y de una sola vista.
 *
 * Un dato incorrecto (tipo, parámetro o id desconocidos, medidas imposibles) es una [AnatomyFormatException] que nombra la pieza.
 */
class EquipmentScene(val equipment: List<EquipmentDto>) {
    val pieces: List<EquipmentPiece> = equipment.map(::buildPiece)
    val triangleCount: Int get() = pieces.sumOf { piece -> piece.parts.sumOf { it.mesh.triangleCount } }

    /** Lo que el clip que la usa tiene ya preparado entre cuadros. */
    internal var stage: ClipStage? = null

    private val indexById = HashMap<String, Int>()
    private val anchors: Array<Anchor?>
    private var frames: Array<Rigid?> = arrayOfNulls(pieces.size)
    private var framesFor: Skeleton? = null
    private val scratch = Rigid()
    private val from = DoubleArray(3)
    private val to = DoubleArray(3)
    private val along = DoubleArray(3)
    private val across = DoubleArray(3)
    private val other = DoubleArray(3)

    /** A qué va unida una pieza: un miembro, una articulación o (el cable) un punto de otra pieza. */
    internal class Anchor(val limb: Limb?, val joint: String?, val point: PointRef?)

    init {
        pieces.forEachIndexed { i, p ->
            if (p.id.isBlank() || '.' in p.id || ':' in p.id) failEquipment(p.id, "el id no puede estar vacío ni llevar «.» o «:»")
            if (Limb.of(p.id) != null || p.id == "world" || p.id == "free") failEquipment(p.id, "ese id está reservado")
            if (indexById.put(p.id, i) != null) failEquipment(p.id, "id repetido")
        }
        anchors = Array(pieces.size) { i ->
            val name = equipment[i].attachTo
            when {
                name == null -> if (pieces[i].kind == EquipmentKind.CABLE) failEquipment(pieces[i].id, "un cable necesita attachTo (la mano o el punto donde acaba)") else null
                Limb.of(name) != null -> Anchor(Limb.of(name), null, null)
                '.' in name -> {
                    if (pieces[i].kind != EquipmentKind.CABLE) failEquipment(pieces[i].id, "solo un cable se une a otra pieza ($name)")
                    val ref = try { ref(name) } catch (e: IllegalArgumentException) { failEquipment(pieces[i].id, e.message!!) }
                    Anchor(null, null, ref)
                }
                else -> Anchor(null, name, null)
            }
        }
        for (i in pieces.indices) {
            place(i, equipment[i].position, eulerDegrees(equipment[i].rotationDeg[0], equipment[i].rotationDeg[1], equipment[i].rotationDeg[2]))
        }
        for (i in pieces.indices) if (pieces[i].kind == EquipmentKind.CABLE) anchors[i]?.point?.let { stretchCable(i, null) }
    }

    /**
     * Dónde está ahora (mm, mundo) un punto, p. ej. `barra.grip_L`; los nombres están en [EquipmentKind]. Uno que no existe es
     * un `IllegalArgumentException` que dice los que hay.
     */
    fun point(name: String): Vec3 {
        val out = DoubleArray(3)
        pointInto(ref(name), out)
        return Vec3(out[0].toFloat(), out[1].toFloat(), out[2].toFloat())
    }

    /** Coloca lo que va unido al cuerpo (y los cables) para esa postura, dejando el resto donde esté. */
    fun follow(skeleton: Skeleton, pose: BodyPose) {
        val body = BodyState(skeleton)
        body.set(pose)
        for (i in pieces.indices) if (isAttached(i)) attach(i, body)
        stretchCables(body)
    }

    internal fun indexOf(id: String): Int = indexById[id] ?: -1
    internal fun anchor(piece: Int): Anchor? = anchors[piece]

    /** Si la pieza entera se mueve con el cuerpo (un cable no: solo su extremo). */
    internal fun isAttached(piece: Int) = anchors[piece] != null && pieces[piece].kind != EquipmentKind.CABLE

    internal fun ref(name: String): PointRef {
        val id = name.substringBefore('.', "")
        val piece = indexOf(id)
        require(piece >= 0) { "«$name»: no hay ninguna pieza «$id» (hay ${indexById.keys})" }
        val point = pieces[piece].points.firstOrNull { it.name == name.substringAfter('.') }
        requireNotNull(point) { "«$name» no existe; los puntos de $id son ${pieces[piece].pointNames}" }
        return PointRef(piece, point)
    }

    internal fun pointInto(ref: PointRef, out: DoubleArray) {
        val piece = pieces[ref.piece]
        (if (ref.point.onLever) piece.leverWorld else piece.world).apply(ref.point.local, out)
    }

    /** Eje o normal del punto en el mundo; falso si no tiene. */
    internal fun directionInto(ref: PointRef, normal: Boolean, out: DoubleArray): Boolean {
        val d = (if (normal) ref.point.normal else ref.point.axis) ?: return false
        val piece = pieces[ref.piece]
        (if (ref.point.onLever) piece.leverWorld else piece.world).turn(d, out)
        return true
    }

    /** Pone una pieza en su sitio: el mundo o, si va unida al cuerpo, relativo a él (y entonces falta [attach]). */
    internal fun place(piece: Int, position: List<Float>, turn: Quat) =
        place(piece, position[0].toDouble(), position[1].toDouble(), position[2].toDouble(), turn)

    internal fun place(piece: Int, x: Double, y: Double, z: Double, turn: Quat) {
        val p = pieces[piece]
        p.placed.set(turn, x, y, z)
        p.world.set(p.placed)
        moved(p)
    }

    /** Lleva al mundo una pieza unida al cuerpo; su articulación tiene que estar al día en `body`. */
    internal fun attach(piece: Int, body: BodyState) {
        val anchor = anchors[piece]!!
        val p = pieces[piece]
        scratch.setProduct(frame(piece, body.skeleton), p.placed)
        p.world.setProduct(body.world[segment(anchor, body.skeleton)], scratch)
        moved(p)
    }

    /**
     * Grosor (mm) del mango que lleva una mano, o nulo si no lleva ninguno. Una pieza unida a la mano pero apartada (`position`) no
     * cuenta si su mango no pasa por el agarre.
     */
    internal fun heldMm(limb: Limb): Double? {
        for (i in pieces.indices) {
            if (anchors[i]?.limb != limb) continue
            val p = pieces[i]
            if (p.kind == EquipmentKind.CABLE) p.handleMm?.let { return it } else for (point in p.points) {
                if (point.handleMm == null || point.axis == null) continue
                p.placed.apply(point.local, from)
                p.placed.turn(point.axis, along)
                cross(from, along, across)
                if (dot(across, across) < HELD_WITHIN_MM * HELD_WITHIN_MM) return point.handleMm
            }
        }
        return null
    }

    /** Gira la palanca de una máquina (grados). */
    internal fun setLever(piece: Int, deg: Float) {
        val p = pieces[piece]
        p.leverDeg = deg
        moved(p)
    }

    /** Une cada cable con su otro extremo; todo lo demás tiene que estar ya en su sitio. */
    internal fun stretchCables(body: BodyState) {
        for (i in pieces.indices) if (pieces[i].kind == EquipmentKind.CABLE) stretchCable(i, body)
    }

    private fun stretchCable(piece: Int, body: BodyState?) {
        val anchor = anchors[piece]!!
        val p = pieces[piece]
        p.world.apply(p.points[0].local, from)
        if (anchor.point != null) {
            pointInto(anchor.point, to)
        } else {
            scratch.setProduct(body!!.world[segment(anchor, body.skeleton)], frame(piece, body.skeleton))
            scratch.t.copyInto(to)
            if (p.parts.size > 2) scratch.writeTo(p.parts[2].transform)
        }
        val m = p.parts[1].transform
        val x = to[0] - from[0]; val y = to[1] - from[1]; val z = to[2] - from[2]
        val length = sqrt(x * x + y * y + z * z)
        // La malla mide 1 a lo largo de z: z' = cable entero; x', y' = dos perpendiculares cualesquiera.
        along[0] = 0.0; along[1] = 0.0; along[2] = 1.0
        if (length > 1e-6) { along[0] = x / length; along[1] = y / length; along[2] = z / length }
        across[0] = 0.0; across[1] = 0.0; across[2] = 0.0
        across[if (kotlin.math.abs(along[2]) < 0.9) 2 else 0] = 1.0
        cross(across, along, across)
        normalize(across)
        cross(along, across, other)
        for (k in 0..2) {
            m[k] = across[k].toFloat(); m[4 + k] = other[k].toFloat()
            m[8 + k] = (along[k] * length).toFloat(); m[12 + k] = from[k].toFloat()
        }
    }

    private fun segment(anchor: Anchor, skeleton: Skeleton) = skeleton.requireJoint(anchor.joint ?: anchor.limb!!.joints.last())

    /** Sistema de lo que va unido a una parte del cuerpo, en coordenadas de reposo (ver [EquipmentDto]). */
    private fun frame(piece: Int, skeleton: Skeleton): Rigid {
        if (framesFor !== skeleton) {
            frames.fill(null)
            framesFor = skeleton
        }
        return frames[piece] ?: buildFrame(anchors[piece]!!, pieces[piece].handleMm, skeleton).also { frames[piece] = it }
    }

    private fun buildFrame(anchor: Anchor, handleMm: Double?, skeleton: Skeleton): Rigid {
        val out = Rigid()
        val limb = anchor.limb
        if (limb == null) {
            skeleton.joints[segment(anchor, skeleton)].center.toArray().copyInto(out.t)
            return out
        }
        Contacts.rest(skeleton, limb, if (limb.hand) "grip" else "sole", handleMm ?: HandGrip.BAR_MM).copyInto(out.t)
        if (limb.hand) {
            val f = EndFrame(skeleton, limb)
            val toLeft = if (limb.side == "R") -1.0 else 1.0
            val x = DoubleArray(3) { f.first[it] * toLeft }
            val z = DoubleArray(3) { -f.third[it] }
            val y = cross(z, x)
            for (k in 0..2) { out.r[3 * k] = x[k]; out.r[3 * k + 1] = y[k]; out.r[3 * k + 2] = z[k] }
        }
        return out
    }

    private fun moved(p: EquipmentPiece) {
        p.world.writeTo(p.parts[0].transform)
        if (p.kind == EquipmentKind.MACHINE) {
            p.lever.setTurn(LEVER_AXIS, 0, p.leverDeg.toDouble(), p.leverPivot)
            p.leverWorld.setProduct(p.world, p.lever)
            p.leverWorld.writeTo(p.parts[1].transform)
        }
    }
}

/** Lo que puede pasar un mango del centro del agarre y seguir en la mano. */
private const val HELD_WITHIN_MM = 5.0
private const val CABLE_HANDLE_MM = 30.0

/** Al girar en positivo alrededor de −x, la punta que cuelga va hacia −y (adelante) y sube. */
private val LEVER_AXIS = doubleArrayOf(-1.0, 0.0, 0.0)

internal fun failEquipment(id: String, message: String): Nothing = throw AnatomyFormatException("material «$id»: $message")

// --- Construcción de las piezas ---

/** Parámetros de una pieza: solo valen los que se piden aquí, y dentro de su intervalo. */
private class Params(private val dto: EquipmentDto) {
    private val known = LinkedHashSet<String>()

    fun get(name: String, default: Float, range: ClosedFloatingPointRange<Float>): Double {
        known += name
        val value = dto.params[name] ?: default
        if (value !in range) failEquipment(dto.id, "$name = $value fuera de ${range.start} a ${range.endInclusive}")
        return value.toDouble()
    }

    fun finish() {
        val extra = dto.params.keys - known
        if (extra.isNotEmpty()) failEquipment(dto.id, "parámetros desconocidos $extra; los de ${dto.kind} son $known")
    }
}

private fun p(x: Double, y: Double, z: Double) = doubleArrayOf(x, y, z)
private val UP = p(0.0, 0.0, 1.0)
private val TO_LEFT = p(1.0, 0.0, 0.0)
private val TO_RIGHT = p(-1.0, 0.0, 0.0)
private val FORWARD = p(0.0, -1.0, 0.0)

private class PieceBuilder {
    val main = MeshBuilder()
    val points = ArrayList<EquipmentPoint>()
    val extra = ArrayList<EquipmentMesh>()
    var pivot = DoubleArray(3)
    var leverDeg = 0f

    fun point(name: String, at: DoubleArray, axis: DoubleArray? = null, normal: DoubleArray? = null, onLever: Boolean = false, handle: Double? = null, curve: Double? = null, buried: Boolean = false) {
        points += EquipmentPoint(name, at, axis, normal, onLever, handle, curve, buried)
    }

    /** `center` y `grip_L/R` a ±`grip` de una barra a lo largo de x, con los pulgares hacia el centro. */
    fun barGrips(grip: Double, handle: Double, y: Double = 0.0, z: Double = 0.0) {
        point("center", p(0.0, y, z), axis = TO_RIGHT, handle = handle)
        point("grip_L", p(grip, y, z), axis = TO_RIGHT, handle = handle)
        point("grip_R", p(-grip, y, z), axis = TO_LEFT, handle = handle)
    }
}

private fun buildPiece(dto: EquipmentDto): EquipmentPiece {
    val kind = EquipmentKind.entries.firstOrNull { it.name == dto.kind }
        ?: failEquipment(dto.id, "tipo «${dto.kind}» desconocido; hay ${EquipmentKind.entries}")
    if (dto.position.size != 3 || dto.position.any { !it.isFinite() }) failEquipment(dto.id, "position necesita tres números")
    if (dto.rotationDeg.size != 3 || dto.rotationDeg.any { !it.isFinite() }) failEquipment(dto.id, "rotationDeg necesita tres números")
    val params = Params(dto)
    val b = PieceBuilder()
    when (kind) {
        EquipmentKind.BARBELL -> b.barbell(dto, params)
        EquipmentKind.EZ_BAR -> b.ezBar(params)
        EquipmentKind.DUMBBELL -> b.dumbbell(params)
        EquipmentKind.KETTLEBELL -> b.kettlebell(params)
        EquipmentKind.FLAT_BENCH -> b.flatBench(params)
        EquipmentKind.INCLINE_BENCH -> b.inclineBench(params)
        EquipmentKind.RACK -> b.rack(dto, params)
        EquipmentKind.PULLUP_BAR -> b.pullUpBar(params)
        EquipmentKind.DIP_BARS -> b.dipBars(params)
        EquipmentKind.CABLE -> b.cable(dto, params)
        EquipmentKind.MACHINE -> b.machine(params)
        EquipmentKind.FLOOR -> {
            b.main.quad(params.get("widthMm", 2400f, 100f..10_000f), params.get("lengthMm", 2400f, 100f..10_000f))
            b.point("center", p(0.0, 0.0, 0.0), normal = UP)
        }
    }
    params.finish()
    return EquipmentPiece(dto, kind, (listOf(b.main.build()) + b.extra).map(::EquipmentPart), b.points, b.pivot).also { it.leverDeg = b.leverDeg }
}

private const val SHAFT_RADIUS = 14.0

/** Manguitos y discos de los dos lados, desde `inner` hasta `end` (distancias al centro). */
private fun MeshBuilder.sleeves(inner: Double, end: Double, sleeveRadius: Double, plateRadius: Double, plates: Int) {
    for (s in intArrayOf(-1, 1)) {
        cylinder(p(s * inner, 0.0, 0.0), p(s * (inner + 30), 0.0, 0.0), sleeveRadius + 12)
        cylinder(p(s * (inner + 30), 0.0, 0.0), p(s * end, 0.0, 0.0), sleeveRadius)
        for (k in 0 until plates) {
            val from = inner + 32 + k * (PLATE_MM + 2)
            cylinder(p(s * from, 0.0, 0.0), p(s * (from + PLATE_MM), 0.0, 0.0), plateRadius, 28)
        }
    }
}

private const val PLATE_MM = 40.0

private fun PieceBuilder.barbell(dto: EquipmentDto, params: Params) {
    val half = params.get("lengthMm", 2200f, 300f..2400f) / 2
    val plates = params.get("plates", 1f, 0f..5f).toInt()
    val plate = params.get("plateMm", 450f, 100f..500f) / 2
    val plain = plates == 0 && half < 750
    // Olímpica: 1310 mm entre topes y 415 de manguito; las cortas, en proporción.
    val inner = if (plain) half else half * 655 / 1100
    val grip = params.get("gripMm", minOf(400.0, inner * 0.62).toFloat(), 0f..inner.toFloat())
    main.cylinder(p(-inner, 0.0, 0.0), p(inner, 0.0, 0.0), SHAFT_RADIUS)
    if (!plain) {
        if (inner + 32 + plates * (PLATE_MM + 2) > half) failEquipment(dto.id, "$plates discos por lado no caben en ${2 * half} mm")
        main.sleeves(inner, half, 25.0, plate, plates)
    }
    barGrips(grip, 2 * SHAFT_RADIUS)
    point("end_L", p(half, 0.0, 0.0), normal = TO_LEFT)
    point("end_R", p(-half, 0.0, 0.0), normal = TO_RIGHT)
}

private fun PieceBuilder.ezBar(params: Params) {
    val plates = params.get("plates", 1f, 0f..3f).toInt()
    val plate = params.get("plateMm", 250f, 100f..450f) / 2
    // Media barra en el plano xy: el tramo de 45 a 175 mm es el agarre, inclinado 20°.
    val x = doubleArrayOf(0.0, 45.0, 175.0, 235.0, 400.0)
    val y = doubleArrayOf(0.0, 0.0, -47.0, 0.0, 0.0)
    for (s in intArrayOf(-1, 1)) for (k in 0 until x.size - 1) {
        main.cylinder(p(s * x[k], y[k], 0.0), p(s * x[k + 1], y[k + 1], 0.0), SHAFT_RADIUS, 12)
    }
    main.sleeves(400.0, 600.0, 22.0, plate, plates)
    val slope = sqrt(130.0 * 130 + 47.0 * 47)
    point("center", p(0.0, 0.0, 0.0), axis = TO_RIGHT, handle = 2 * SHAFT_RADIUS)
    point("grip_L", p(110.0, -23.5, 0.0), axis = p(-130 / slope, 47 / slope, 0.0), handle = 2 * SHAFT_RADIUS)
    point("grip_R", p(-110.0, -23.5, 0.0), axis = p(130 / slope, 47 / slope, 0.0), handle = 2 * SHAFT_RADIUS)
}

private fun PieceBuilder.dumbbell(params: Params) {
    val radius = params.get("headMm", 130f, 60f..260f) / 2
    main.cylinder(p(-65.0, 0.0, 0.0), p(65.0, 0.0, 0.0), 15.0)
    for (s in intArrayOf(-1, 1)) {
        main.cylinder(p(s * 65.0, 0.0, 0.0), p(s * 80.0, 0.0, 0.0), radius * 0.8, 20)
        main.cylinder(p(s * 80.0, 0.0, 0.0), p(s * 145.0, 0.0, 0.0), radius, 20)
    }
    point("grip", p(0.0, 0.0, 0.0), axis = TO_LEFT, handle = 30.0)
    point("end_L", p(145.0, 0.0, 0.0), normal = TO_LEFT)
    point("end_R", p(-145.0, 0.0, 0.0), normal = TO_RIGHT)
    // De pie con el disco de +x arriba (`rotationDeg` [0, -90, 0]), z va hacia la derecha del cuerpo.
    for (s in intArrayOf(-1, 1)) point(if (s < 0) "cup_L" else "cup_R", p(80.0, 0.0, s * radius), normal = p(-sqrt(0.5), 0.0, s * sqrt(0.5)), curve = 2 * radius)
}


private fun PieceBuilder.kettlebell(params: Params) {
    val radius = params.get("ballMm", 200f, 120f..300f) / 2
    val ball = -55 - radius
    main.cylinder(p(-68.0, 0.0, 0.0), p(68.0, 0.0, 0.0), 16.0)
    for (s in intArrayOf(-1, 1)) {
        main.sphere(p(s * 68.0, 0.0, 0.0), 16.0, 12, 8)
        main.cylinder(p(s * 68.0, 0.0, 0.0), p(s * 56.0, 0.0, ball + radius * 0.6), 16.0)
        val low = p(s * sqrt(0.5), 0.0, -sqrt(0.5))
        point(if (s > 0) "cup_L" else "cup_R", p(low[0] * radius, 0.0, ball + low[2] * radius), normal = low, curve = 2 * radius)
    }
    main.sphere(p(0.0, 0.0, ball), radius)
    point("grip", p(0.0, 0.0, 0.0), axis = TO_LEFT, handle = 32.0)
    point("bottom", p(0.0, 0.0, ball - radius), normal = p(0.0, 0.0, -1.0))
}

private const val PAD_MM = 80.0
private const val BENCH_WIDTH = 280.0

private fun PieceBuilder.flatBench(params: Params) {
    val top = params.get("heightMm", 440f, 200f..900f)
    val length = params.get("lengthMm", 1200f, 300f..1600f)
    main.box(p(0.0, 0.0, top - PAD_MM / 2), p(BENCH_WIDTH, length, PAD_MM))
    main.box(p(0.0, 0.0, top - PAD_MM - 25), p(60.0, length - 100, 50.0))
    for (s in intArrayOf(-1, 1)) {
        val y = s * (length / 2 - 130)
        main.box(p(0.0, y, (top - PAD_MM) / 2), p(60.0, 60.0, top - PAD_MM - 100))
        main.box(p(0.0, y, 25.0), p(400.0, 60.0, 50.0))
        point(if (s > 0) "head" else "foot", p(0.0, s * minOf(450.0, length / 2 - 50), top), normal = UP)
        point(if (s > 0) "side_L" else "side_R", p(s * 100.0, 0.0, top), normal = UP)
        point(if (s > 0) "edge_L" else "edge_R", p(s * BENCH_WIDTH / 2, 0.0, top - PAD_MM / 2), axis = FORWARD)
    }
    point("top", p(0.0, 0.0, top), normal = UP)
}

/** Asiento y respaldo con la superficie a `seat` mm y `back` grados; puntos del respaldo a las distancias dadas. */
private fun PieceBuilder.seatAndBack(seat: Double, back: Double, low: Double, mid: Double, high: Double, backWidth: Double = BENCH_WIDTH) {
    val a = Math.toRadians(back)
    main.box(p(0.0, -190.0, seat - PAD_MM / 2), p(BENCH_WIDTH + 40, 380.0, PAD_MM))
    // Respaldo: caja echada a lo largo de y con la superficie en z = 0, girada alrededor de la unión.
    val tilt = Rigid().apply { set(Quat.about(Vec3(1f, 0f, 0f), back.toFloat()), 0.0, 20.0, seat) }
    val length = high + 50
    main.box(p(0.0, length / 2, -PAD_MM / 2), p(backWidth, length, PAD_MM), tilt)
    // Armazón: larguero en el suelo, dos patas y un puntal hasta medio respaldo.
    main.box(p(0.0, 50.0, 25.0), p(60.0, 900.0, 50.0))
    for (y in doubleArrayOf(-375.0, 475.0)) main.box(p(0.0, y, 25.0), p(450.0, 60.0, 50.0))
    main.box(p(0.0, -60.0, (seat - PAD_MM + 50) / 2), p(60.0, 60.0, seat - PAD_MM - 50))
    val hold = p(0.0, length * 0.5, -PAD_MM).also { tilt.apply(it, it) }
    main.cylinder(p(0.0, 440.0, 50.0), hold, 22.0, 12)
    val normal = p(0.0, -sin(a), cos(a))
    fun along(d: Double) = p(0.0, 20 + d * cos(a), seat + d * sin(a))
    point("seat", p(0.0, -200.0, seat), normal = UP)
    point("back_low", along(low), normal = normal)
    point("back_mid", along(mid), normal = normal)
    point("back_high", along(high), normal = normal)
    point("top", along(length), normal = UP)
}

private fun PieceBuilder.inclineBench(params: Params) =
    seatAndBack(params.get("heightMm", 440f, 250f..700f), params.get("backDeg", 45f, 0f..90f), 150.0, 400.0, 700.0, params.get("backWidthMm", BENCH_WIDTH.toFloat(), 200f..700f))

private fun PieceBuilder.rack(dto: EquipmentDto, params: Params) {
    val height = params.get("heightMm", 2200f, 300f..2600f)
    val hook = params.get("hookMm", 1400f, 200f..2500f)
    if (hook > height - 50) failEquipment(dto.id, "hookMm $hook no cabe en un soporte de $height mm")
    // Los postes van detrás de la barra (+y); el gancho sale hacia −y y la recoge por debajo.
    val post = 60.0
    for (s in intArrayOf(-1, 1)) {
        val x = s * 560.0
        main.box(p(x, post, height / 2), p(post, post, height))
        main.box(p(x, post, 25.0), p(post + 2, 1100.0, 50.0))
        main.box(p(x, 0.0, hook - SHAFT_RADIUS - 15), p(50.0, 62.0, 30.0))
        main.box(p(x, -36.0, hook), p(50.0, 14.0, 60.0))
    }
    main.box(p(0.0, post, height - 30), p(1060.0, 50.0, 50.0))
    main.box(p(0.0, 560.0, 25.0), p(1060.0, 50.0, 48.0))
    point("hook", p(0.0, 0.0, hook), axis = TO_RIGHT, handle = 2 * SHAFT_RADIUS)
    point("hook_L", p(560.0, 0.0, hook), axis = TO_RIGHT, handle = 2 * SHAFT_RADIUS)
    point("hook_R", p(-560.0, 0.0, hook), axis = TO_LEFT, handle = 2 * SHAFT_RADIUS)
}

private fun PieceBuilder.pullUpBar(params: Params) {
    val height = params.get("heightMm", 2300f, 500f..3000f)
    val grip = params.get("gripMm", 300f, 0f..550f)
    main.cylinder(p(-620.0, 0.0, height), p(620.0, 0.0, height), 16.0)
    for (s in intArrayOf(-1, 1)) {
        main.box(p(s * 650.0, 0.0, (height + 50) / 2), p(60.0, 60.0, height + 50))
        main.box(p(s * 650.0, 0.0, 25.0), p(62.0, 1000.0, 50.0))
    }
    barGrips(grip, 32.0, z = height)
}

private fun PieceBuilder.dipBars(params: Params) {
    val height = params.get("heightMm", 1250f, 80f..1600f)
    val x = params.get("widthMm", 550f, 300f..900f) / 2
    for (s in intArrayOf(-1, 1)) {
        main.cylinder(p(s * x, -300.0, height), p(s * x, 300.0, height), 18.0)
        for (y in intArrayOf(-280, 280)) {
            main.cylinder(p(s * x, y.toDouble(), 0.0), p(s * x, y.toDouble(), height), 18.0, 12)
            main.box(p(s * x, y.toDouble(), 10.0), p(200.0, 80.0, 20.0))
        }
        point(if (s > 0) "grip_L" else "grip_R", p(s * x, 0.0, height), axis = FORWARD, handle = 36.0)
    }
}

private fun PieceBuilder.cable(dto: EquipmentDto, params: Params) {
    val height = params.get("heightMm", 2000f, 50f..2300f)
    val withHandle = params.get("handle", 1f, 0f..1f) >= 0.5
    val wheel = 45.0
    main.box(p(0.0, 180.0, 1175.0), p(120.0, 100.0, 2350.0))
    main.box(p(0.0, 180.0, 25.0), p(600.0, 500.0, 50.0))
    main.box(p(0.0, 90.0, height + 20), p(50.0, 100.0, 50.0))
    // La polea: el cable sale por debajo, en el origen de la columna.
    main.cylinder(p(-12.0, wheel, height), p(12.0, wheel, height), wheel, 20)
    point("pulley", p(0.0, 0.0, height))
    extra += MeshBuilder().apply { cylinder(p(0.0, 0.0, 0.0), p(0.0, 0.0, 1.0), 4.0, 8) }.build()
    val end = dto.attachTo?.let(Limb::of)
    if (withHandle && end?.hand == true) extra += MeshBuilder().apply { cylinder(p(-65.0, 0.0, 0.0), p(65.0, 0.0, 0.0), CABLE_HANDLE_MM / 2) }.build()
}

private fun PieceBuilder.machine(params: Params) {
    seatAndBack(params.get("heightMm", 450f, 250f..900f), params.get("backDeg", 80f, 0f..90f), 100.0, 300.0, 550.0, params.get("backWidthMm", BENCH_WIDTH.toFloat(), 200f..700f))
    val y = params.get("pivotYMm", -420f, -1500f..1500f)
    val z = params.get("pivotZMm", 440f, 50f..2300f)
    val length = params.get("leverMm", 350f, 100f..1500f)
    val grip = params.get("gripMm", 200f, 0f..500f)
    val pad = params.get("pad", 1f, 0f..1f) >= 0.5
    leverDeg = params.get("leverDeg", 0f, LEVER_RANGE).toFloat()
    pivot = p(0.0, y, z)
    // Poste del eje, a un lado para no cruzarse con el cuerpo.
    val side = maxOf(grip + 80, 260.0)
    main.box(p(side + 40, y, z / 2 + 30), p(50.0, 80.0, z + 60))
    main.box(p((side + 40) / 2, y, 25.0), p(side + 40, 60.0, 48.0))
    extra += MeshBuilder().apply {
        cylinder(p(side - 20, y, z), p(side + 70, y, z), 25.0)
        cylinder(p(side, y, z), p(side, y, z - length), 18.0, 12)
        val end = -(grip + 60)
        cylinder(p(end, y, z - length), p(side, y, z - length), if (pad) 14.0 else SHAFT_RADIUS)
        if (pad) cylinder(p(end + 10, y, z - length), p(side - 40, y, z - length), ROLLER_RADIUS, 20)
    }.build()
    val tip = z - length
    if (!pad) {
        point("lever", p(0.0, y, tip), axis = TO_RIGHT, onLever = true, handle = 2 * SHAFT_RADIUS)
        point("lever_L", p(grip, y, tip), axis = TO_RIGHT, onLever = true, handle = 2 * SHAFT_RADIUS)
        point("lever_R", p(-grip, y, tip), axis = TO_LEFT, onLever = true, handle = 2 * SHAFT_RADIUS)
        return
    }
    point("lever", p(0.0, y, tip), onLever = true, buried = true)
    for (s in intArrayOf(-1, 1)) for ((name, normal) in listOf("front" to FORWARD, "back" to p(0.0, 1.0, 0.0), "top" to UP, "bottom" to p(0.0, 0.0, -1.0))) {
        val at = p(s * grip, y + normal[1] * ROLLER_RADIUS, tip + normal[2] * ROLLER_RADIUS)
        point("pad_${name}_${if (s > 0) "L" else "R"}", at, normal = normal, onLever = true, curve = 2 * ROLLER_RADIUS)
    }
}

private const val ROLLER_RADIUS = 50.0

/** Lo que puede girar la palanca de una máquina. Pasa de ±180 para animarla sin que una clave salte al otro lado. */
internal val LEVER_RANGE = -270f..270f
