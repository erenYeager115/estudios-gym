package com.estudiosgym.app.domain.anatomy

import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// --- El archivo (`exercise_clips.json`: los clips y qué ejercicio usa cuál) ---

@Serializable
private data class ClipFileDto(val clips: List<JsonObject>, val exercises: Map<String, JsonObject> = emptyMap())

/**
 * La animación de un ejercicio: un clip y, si es una variante, lo que cambia de él.
 *
 * - `equipment`: piezas que sustituyen a la del mismo `id` o, si no hay ninguna, se añaden (p. ej. otra barra, un cable).
 * - `params.angles`: ángulos que valen eso en todo el clip (`"forearm_R.pron": 80` convierte un curl en curl martillo). En
 *   un clip con `mirror` basta el lado derecho.
 */
@Serializable
data class ExerciseClipDto(val clip: String, val equipment: List<EquipmentDto> = emptyList(), val params: ParamsDto = ParamsDto())

@Serializable
data class ParamsDto(val angles: Map<String, Float> = emptyMap())

/**
 * Una animación escrita a mano. Unidades: mm, grados y segundos; mundo con x = izquierda del cuerpo de pie, y = espalda, z =
 * arriba y el suelo en z = 0. `loop`: `pingpong` (va y vuelve; `durationS` es solo la ida) o `loop` (vuelve a empezar, y del último
 * fotograma al primero también se interpola).
 *
 * `mirror`: se escribe solo el lado derecho y el izquierdo sale de él: los ángulos `_R` pasan a `_L` tal cual, y las manos y pies
 * fijados, reflejados en x = 0 (`world:`, `pole`, `dir`, `fingers` y `toes` con la x cambiada de signo; los puntos y piezas `_R`, por su
 * pareja `_L`). Un ángulo o un miembro `_L` que salga en algún fotograma es del autor en todo el clip y no se copia. El tronco y el
 * material no se tocan. Lo que no se puede reflejar sin adivinar se rechaza (ver [Mirror]).
 */
@Serializable
data class ClipDto(
    val id: String,
    val nameEs: String,
    val loop: String = "pingpong",
    val durationS: Float,
    val mirror: Boolean = false,
    val equipment: List<EquipmentDto> = emptyList(),
    val keys: List<KeyDto>,
    val view: ViewDto = ViewDto(),
    val contacts: List<ContactDto> = emptyList(),
    /** Barras o mancuernas que tienen que ir pegadas a las piernas (peso muerto y variantes). La app no lo usa: es para el repaso de los clips. */
    val closeToLegs: List<String> = emptyList(),
)

/**
 * Un roce **buscado** entre el cuerpo y una pieza: la barra en el trapecio, la espalda en el banco. La app no lo usa; es para el
 * repaso de los clips, que mide si la piel se mete en el material y avisa de todo lo que no esté aquí. `body` son articulaciones
 * (`thoracic` = la piel que se mueve con el pecho, `hip_R` = el muslo derecho; con los dos lados si toca con los dos) y `mm`, lo que se
 * deja que se hunda (12 como mucho). Una pieza que atraviesa el cuerpo no es un roce: sale siempre, esté aquí o no. Una mano o un pie que
 * agarra la pieza o que la lleva no hace falta ponerlo. La barra en el trapecio: `"body": ["thoracic", "scapula_R", "scapula_L"]`.
 *
 * Con `piece` = [BODY_PIECE] es un roce de las manos o los antebrazos con el propio cuerpo (manos en las caderas, brazos
 * cruzados): `body` es dónde se apoyan y `mm`, hasta [MAX_BODY_CONTACT_MM].
 */
@Serializable
data class ContactDto(val piece: String, val body: List<String>, val mm: Float = 10f)

/**
 * Desde dónde se mira al empezar (después se gira con el dedo). `yawDeg` (−180…180): 0 de frente, −90 desde la derecha del cuerpo,
 * 180 por detrás; `pitchDeg` (−80…80) > 0, desde arriba. Hay que elegirla para que el material no tape los músculos que trabajan.
 */
@Serializable
data class ViewDto(val yawDeg: Float = -35f, val pitchDeg: Float = 8f)

/**
 * Un fotograma clave. Cada eje, la raíz, cada miembro y cada pieza se interpolan **por separado** entre los fotogramas que los
 * nombran. En el primero (`t` = 0), lo que no se nombra vale su reposo: 0°, de pie, miembro libre y material en su sitio.
 *
 * - `angles`: `"knee_L.flex": 90`.
 * - `move`: material que se mueve, por id.
 * - `ease`: cómo pasa el tiempo **para todo el clip** de aquí al fotograma siguiente: `smooth` (arranca y frena), `linear`, `in` (solo
 *   arranca despacio) u `out` (solo frena). Lo que se salta un fotograma va al mismo paso que lo demás. Con `smooth` y `smooth` el
 *   movimiento se para en el de en medio; para pasar de largo, `in` y después `out`.
 */
@Serializable
data class KeyDto(
    val t: Float,
    val root: RootDto? = null,
    val angles: Map<String, Float> = emptyMap(),
    val ik: List<IkDto> = emptyList(),
    val move: Map<String, MoveDto> = emptyMap(),
    val ease: String = "smooth",
)

/**
 * La pelvis: `position` es el sitio **en el mundo** del punto medio de las caderas (no un desplazamiento, como en [BodyPose]);
 * sin ella, de pie en el origen. `rotationDeg`, ver [eulerDegrees].
 */
@Serializable
data class RootDto(val position: List<Float>? = null, val rotationDeg: List<Float>? = null)

/** Sitio nuevo de una pieza (como en [EquipmentDto]) o ángulo de la palanca de una `MACHINE`. */
@Serializable
data class MoveDto(val position: List<Float>? = null, val rotationDeg: List<Float>? = null, val leverDeg: Float? = null)

/**
 * Fija una mano o un pie.
 *
 * - `target`: `world:x,y,z`, `<pieza>.<punto>` o `free` (suelta el miembro: valen sus ángulos).
 * - `pole`: dirección del mundo hacia la que sale el codo o la rodilla. Vacía = la del fotograma anterior o la natural.
 * - `contact`: qué parte toca el objetivo (ver [Contacts]). Mano: `grip`, `palm` o `wrist`; pie: `sole`, `heel`, `ball` o `ankle`, y en
 *   la pierna `shin` (espinilla) o `calf` (detrás), que dejan el tobillo libre. Por defecto `grip` (`palm` si va plana) y `sole`.
 * - `orient`: mano `over` (el pulgar hacia el eje del punto), `under` (al revés), `flat` (la palma contra la superficie) o `none`
 *   (la muñeca y el antebrazo según los ángulos); pie `flat` o `none`. Por defecto, la mano según lo que tenga el punto (eje →
 *   `over`, normal → `flat`, nada → `none`) y el pie `flat` (`none` con `shin` y `calf`).
 * - `dir`: el eje (`over`/`under`) o la normal (`flat`) en el mundo, si el punto no lo tiene o se quiere otro.
 * - `fingers`: hacia dónde apuntan los dedos de una mano `flat`; sin ella, hacia la cabeza.
 * - `toes`: hacia dónde apunta la punta de un pie `flat`. Sin ella, hacia donde dobla la rodilla al apoyarse, y ahí se queda; con ella
 *   y sin `pole`, la rodilla va hacia la punta.
 *
 * `contact` y `orient` son del miembro para todo el clip. `pole`, `dir`, `fingers` y `toes` siguen valiendo hasta que se cambien.
 *
 * La mano se cierra sola al agarrar (`contact` = `grip`) un punto con mango o al llevar una pieza por él, según su grosor
 * ([HandGrip]), y se abre o se cierra a la vez que suelta o coge. Con `contact` = `palm` se queda abierta aunque lleve algo, y solo se
 * curva sobre lo redondo (un rodillo, la bola de una pesa). Un eje de `fingers_X`, `fingertips_X` o `thumb_X` que salga en
 * `angles` es del autor en todo el clip.
 */
@Serializable
data class IkDto(
    val limb: String,
    val target: String,
    val pole: List<Float> = emptyList(),
    val contact: String? = null,
    val orient: String? = null,
    val dir: List<Float>? = null,
    val fingers: List<Float>? = null,
    val toes: List<Float>? = null,
)

// --- El clip preparado ---

internal enum class Ease { SMOOTH, LINEAR, IN, OUT;

    fun at(x: Double) = when (this) {
        SMOOTH -> x * x * (3 - 2 * x)
        LINEAR -> x
        IN -> x * x
        OUT -> x * (2 - x)
    }
}

/** Entre qué dos valores de una pista se está y cuánto del segundo. */
internal class Span {
    var from = 0
    var to = 0
    var mix = 0.0
}

/**
 * El tiempo del clip con el suavizado de cada tramo entre dos fotogramas seguidos ya aplicado. Se calcula una vez por cuadro y las
 * pistas interpolan en línea recta sobre él: así todo arranca, frena y se para a la vez, nombre los fotogramas que nombre.
 */
internal class Timeline(val times: FloatArray, private val eases: Array<Ease>, private val wrapAt: Float?) {
    fun eased(t: Float): Double {
        var i = times.size - 1
        while (i > 0 && times[i] > t) i--
        val from = times[i].toDouble()
        val length = (if (i < times.size - 1) times[i + 1] else wrapAt ?: return t.toDouble()) - from
        return if (length <= 0) t.toDouble() else from + length * eases[i].at(((t - from) / length).coerceIn(0.0, 1.0))
    }
}

/** Los valores de una sola cosa (un eje, la raíz, un miembro…) en los fotogramas que la nombran, el primero en t = 0. */
internal class Track<T>(private val times: FloatArray, val values: List<T>, private val wrapAt: Float?) {
    fun time(i: Int) = times[i]

    /** `t`: el de [Timeline.eased]. */
    fun locate(t: Double, out: Span) {
        var i = values.size - 1
        while (i > 0 && times[i] > t) i--
        val last = i == values.size - 1
        val end = if (last) wrapAt else times[i + 1]
        out.from = i
        if (end == null || end <= times[i] || values.size == 1) {
            out.to = i
            out.mix = 0.0
            return
        }
        out.to = if (last) 0 else i + 1
        out.mix = ((t - times[i]) / (end.toDouble() - times[i])).coerceIn(0.0, 1.0)
    }
}

internal class AngleTrack(val joint: String, val axis: String, val track: Track<Float>)

/**
 * Objetivo de un miembro en un fotograma; sin `ref` ni `world`, libre. `aim` nulo = el eje o la normal del punto. `fingers`: los de la
 * mano o los del pie.
 */
internal class LimbKey(
    val name: String, val ref: PointRef?, val world: DoubleArray?, val pole: DoubleArray?, val aim: DoubleArray?, val fingers: DoubleArray?,
) {
    val free get() = ref == null && world == null
}

/** `flip` = −1 en `under`: el pulgar al revés que el eje. */
internal class LimbTrack(val limb: Limb, val contact: String, val orient: Orient, val flip: Double, val track: Track<LimbKey>)

internal class PieceTrack(val piece: Int, val position: Track<DoubleArray>, val turn: Track<Quat>, val lever: Track<Float>?)

/** Un paso de la colocación, en su orden: o un miembro o una pieza unida al cuerpo. */
internal class Step(val limb: LimbTrack?, val piece: Int)

/** Un clip listo para reproducir. Es inmutable; lo que cambia en cada cuadro vive en su [EquipmentScene]. */
class Clip internal constructor(
    val id: String,
    val nameEs: String,
    /** Va y vuelve (`pingpong`) en vez de empezar otra vez. */
    val pingpong: Boolean,
    val durationS: Float,
    val equipment: List<EquipmentDto>,
    val view: ViewDto,
    val contacts: List<ContactDto>,
    val closeToLegs: List<String>,
    internal val timeline: Timeline,
    internal val position: Track<DoubleArray>,
    internal val turn: Track<Quat>,
    internal val angles: List<AngleTrack>,
    internal val pieces: List<PieceTrack>,
    internal val steps: List<Step>,
) {
    /** Lo que tarda en repetirse: el doble de `durationS` en los de ida y vuelta. */
    val periodS: Float get() = if (pingpong) 2 * durationS else durationS

    /** El material de este clip; hace falta uno por vista. */
    fun scene() = EquipmentScene(equipment)

    /** Momento de la ida que corresponde a `seconds`. */
    private fun phase(seconds: Float): Float {
        if (!seconds.isFinite() || seconds <= 0) return 0f
        val t = seconds % periodS
        return if (pingpong && t > durationS) periodS - t else t
    }

    /**
     * La postura en ese segundo (cualquiera desde 0: el clip se repite solo). Deja `equipment`, que tiene que ser el de este
     * clip ([scene]), colocado para ese mismo instante.
     *
     * Orden: raíz y ángulos, material suelto, y después cada mano o pie fijado y cada pieza que cuelga del cuerpo, cada
     * uno detrás de lo que necesita; los cables, al final.
     */
    fun poseAt(seconds: Float, skeleton: Skeleton, equipment: EquipmentScene): BodyPose {
        val stage = stage(skeleton, equipment)
        stage.place(phase(seconds))
        return stage.body.toPose()
    }

    /** Cómo de bien queda fijado cada miembro en ese segundo (los sueltos o a medio soltar no salen). */
    fun limbResults(seconds: Float, skeleton: Skeleton, equipment: EquipmentScene): List<LimbResult> {
        val stage = stage(skeleton, equipment)
        stage.place(phase(seconds))
        return stage.results()
    }

    private fun stage(skeleton: Skeleton, scene: EquipmentScene): ClipStage {
        scene.stage?.let { if (it.clip === this && it.body.skeleton === skeleton) return it }
        require(scene.equipment == equipment) { "el material no es el del clip «$id»" }
        return ClipStage(this, skeleton, scene).also { scene.stage = it }
    }

    /**
     * Cuánto se aparta la punta de cada pie fijado de hacia dónde apunta su rodilla, en grados y con signo: positivo, la punta más
     * hacia fuera que la rodilla. El mayor de todo el clip. «Rodilla» es el plano en el que dobla (vale también con la pierna recta).
     * [check] no mira los grados sino los milímetros que se aparta la rodilla ([FootTurn.kneeOffFootMm]).
     */
    fun toesOutsideKnee(skeleton: Skeleton): Map<Limb, FootTurn> {
        val stage = stage(skeleton, scene())
        val worst = LinkedHashMap<Limb, FootTurn>()
        for (k in 0..24) {
            stage.place(durationS * k / 24)
            for (turn in stage.footTurns()) worst.merge(turn.limb, turn) { a, b -> if (abs(b.outsideKneeDeg) > abs(a.outsideKneeDeg)) b else a }
        }
        return worst
    }

    /**
     * Puntos (x, y, z seguidos) que abarcan todo el recorrido, para encuadrarlo con `OrbitCamera.frame`. El cuerpo se aproxima con bolas
     * en las articulaciones, algo más grandes que él. Del material cuentan las piezas enteras, menos el suelo y las estructuras altas
     * (soporte, barra de dominadas y columna de poleas): de esas, solo donde se agarran, y los postes pueden salirse de la vista.
     */
    fun framePoints(skeleton: Skeleton, equipment: EquipmentScene, samples: Int = 12): FloatArray {
        val stage = stage(skeleton, equipment)
        val out = PointList()
        for (k in 0..samples) {
            stage.place(durationS * k / samples)
            stage.addBody(out)
            for (piece in equipment.pieces) when (piece.kind) {
                EquipmentKind.FLOOR -> Unit
                EquipmentKind.RACK, EquipmentKind.PULLUP_BAR, EquipmentKind.CABLE -> for (p in piece.points) out.add(piece.world, p.local)
                else -> for (part in piece.parts) out.add(part)
            }
        }
        return out.toArray()
    }

    /**
     * Repaso para quien escribe el clip, cada 1/120 s y en cada fotograma clave: manos o pies que no llegan a su sitio o no quedan
     * como se pidió, pies que giran apoyados, rodillas que se meten o no van sobre el pie, codos y rodillas que no pueden ir hacia su polo, límites, partes del cuerpo o del material bajo el suelo y
     * saltos de un cuadro a otro (un codo que cambia de lado). A un miembro a medio soltar no se le pide que llegue. Vacía = bien.
     * De cada problema sale solo el peor momento.
     */
    fun check(skeleton: Skeleton): List<String> {
        val stage = stage(skeleton, scene())
        val worst = LinkedHashMap<String, Pair<Double, String>>()
        var t = 0f
        fun report(what: String, size: Double, text: () -> String) {
            if (size > (worst[what]?.first ?: 0.0)) worst[what] = size to "clip $id, t = %.2f s: %s".format(Locale.ROOT, t, text())
        }
        val joints = skeleton.joints
        val before = Array(joints.size) { Rigid() }
        val bends = stage.bends(timeline.times)
        val swivels = HashMap<Limb, FloatArray>()
        // La vuelta de un pingpong pasa por las mismas posturas.
        val steps = ceil(durationS * 120 - 1e-3).toInt()
        val moments = ((0..steps).map { durationS * it / steps } + timeline.times.toList()).distinct().sorted()
        for (moment in moments) {
            t = moment
            stage.place(t)
            for (bend in bends) {
                val dt = if (t > 0) t - bend.time else 0f
                bend.move(t)
                if (dt > 1e-4f && bend.step / dt > MAX_BEND_SPEED) report("${bend.name} deprisa", bend.step / dt) {
                    "${bend.name} va a ${(bend.step / dt).roundToInt()} mm/s respecto a ${bend.from} (como mucho $MAX_BEND_SPEED)"
                }
                if (bend.turns > 1) report("${bend.name} vaivén", bend.turns.toDouble()) {
                    "${bend.name} va y viene ${bend.turns} veces fuera de los fotogramas (más de $REVERSAL_MM mm cada vez): da otro polo o mueve el agarre"
                }
            }
            for (r in stage.results()) {
                val name = r.limb.id
                if (r.residualMm > MAX_RESIDUAL_MM) report("$name mm", r.residualMm.toDouble()) { "$name se queda a ${r.residualMm.toInt() + 1} mm de su objetivo" }
                if (r.orientationErrorDeg > if (r.limb.hand) MAX_HAND_TILT_DEG else MAX_FOOT_TILT_DEG) report("$name giro", r.orientationErrorDeg.toDouble()) {
                    "$name queda girado ${r.orientationErrorDeg.toInt()}° respecto a lo pedido (límites de ${if (r.limb.hand) "muñeca o antebrazo" else "tobillo"})"
                }
                if (abs(r.swivelDeg) > MAX_SWIVEL_DEG) report("$name polo", abs(r.swivelDeg).toDouble()) {
                    "${if (r.limb.hand) "el codo" else "la rodilla"} de $name se aparta ${abs(r.swivelDeg).toInt()}° del polo para respetar los límites"
                }
            }
            for (turn in stage.footTurns()) {
                val name = turn.limb.id
                val asked = turn.offAskedDeg
                if (abs(asked) > MAX_TOES_ASKED_DEG) report("$name punta", abs(asked).toDouble()) {
                    "la punta de $name queda ${abs(asked).roundToInt()}° más ${if (asked > 0) "afuera" else "adentro"} de lo pedido (el tobillo no gira más): acerca toes y pole"
                }
                val span = swivels.getOrPut(turn.limb) { floatArrayOf(asked, asked) }
                span[0] = minOf(span[0], asked); span[1] = maxOf(span[1], asked)
                if (span[1] - span[0] > MAX_TOES_ASKED_DEG) report("$name giro del pie", (span[1] - span[0]).toDouble()) {
                    "la punta de $name gira ${(span[1] - span[0]).roundToInt()}° con el pie apoyado sin que el clip lo pida: la rodilla la arrastra; acerca pole a toes"
                }
                if (turn.kneeOutMm < -MAX_KNEE_IN_MM) report("$name rodilla", -turn.kneeOutMm.toDouble()) {
                    "la rodilla de $name se mete ${-turn.kneeOutMm.roundToInt()} mm hacia dentro de la línea de la cadera al tobillo (como mucho $MAX_KNEE_IN_MM): abre pole"
                }
                val side = turn.kneeOffFootMm
                if (abs(side) > MAX_KNEE_OFF_MM && abs(turn.outsideKneeDeg) > MAX_KNEE_AWAY_DEG) report("$name línea", abs(side).toDouble()) {
                    "la rodilla de $name cae ${abs(side).roundToInt()} mm por ${if (side > 0) "fuera" else "dentro"} del pie (como mucho $MAX_KNEE_OFF_MM) y la punta mira ${abs(turn.outsideKneeDeg).roundToInt()}° a otro lado: acerca pole y toes"
                }
            }
            for (problem in skeleton.checkLimits(stage.body.toPose())) report(problem.substringBefore(':'), 1.0) { problem }
            stage.underFloor { what, depth -> report("$what suelo", depth) { "$what queda ${depth.roundToInt()} mm bajo el suelo" } }
            for (i in joints.indices) {
                val now = stage.body.world[i]
                if (t > 0) {
                    val turned = now.degreesTo(before[i])
                    if (turned > MAX_STEP_DEG) report("${joints[i].id} salto", turned) { "${joints[i].id} salta ${turned.toInt()}° de un cuadro a otro (prueba otro polo)" }
                }
                before[i].set(now)
            }
        }
        return worst.values.map { it.second }
    }
}

/**
 * Un pie fijado y plano, y su rodilla. Positivo es siempre hacia fuera.
 *
 * - `toesDeg` y `kneeDeg`: hacia dónde van la punta y la rodilla al doblar, desde el frente (−y). `outsideKneeDeg`, lo que se aparta la punta
 *   de la rodilla en el plano de la planta.
 * - `offAskedDeg`: lo que se aparta la punta de lo pedido (`toes` o, sin él, la dirección con la que se apoyó).
 * - `kneeOffFootMm`: lo que cae la rodilla fuera de la línea del pie por doblar hacia otro lado. La que está entre el tobillo y esa línea
 *   (pies muy abiertos, espinilla vertical) o casi sin doblar da 0.
 * - `kneeOutMm`: lo que sale la rodilla de la recta de la cadera al tobillo hacia fuera de la pelvis; negativo, metida.
 */
data class FootTurn(
    val limb: Limb, val toesDeg: Float, val kneeDeg: Float, val outsideKneeDeg: Float, val offAskedDeg: Float, val kneeOffFootMm: Float, val kneeOutMm: Float,
)

private const val MAX_RESIDUAL_MM = 2f

/** Velocidad del codo respecto al hombro, o de la rodilla respecto a la cadera, que ya no es de un ejercicio (mm/s). */
private const val MAX_BEND_SPEED = 1700.0

/** Un cambio de sentido del codo o la rodilla cuenta si después recorre más que esto. */
private const val REVERSAL_MM = 15.0

/** Más que esto no es un roce. Tiene que ser menos que el radio de la barra (14): lo que cuesta, como poco, sacarla del cuerpo si lo atraviesa. */
private const val MAX_CONTACT_MM = 12f

/** El nombre de «pieza» del propio cuerpo en `contacts`, y lo más que se puede declarar en él. */
const val BODY_PIECE = "cuerpo"
private const val MAX_BODY_CONTACT_MM = 80f

/** Un cambio de sentido a menos de esto de un fotograma es el del propio movimiento (s). */
private const val KEY_MARGIN_S = 0.03f

/** Una barra cruza la palma en diagonal, no justo a lo largo del pulgar: hasta aquí se da por bueno. */
private const val MAX_HAND_TILT_DEG = 20f
private const val MAX_FOOT_TILT_DEG = 5f
private const val MAX_SWIVEL_DEG = 45f

/** Lo que puede apartarse la punta del pie de lo pedido, y girar mientras el pie está apoyado: menos no se ve. */
private const val MAX_TOES_ASKED_DEG = 4f

/** Rodilla metida: por dentro de la recta de la cadera al tobillo. Con la pierna recta ya sale unos 9 mm por cómo son los huesos. */
private const val MAX_KNEE_IN_MM = 15f

/** Media anchura del antepié: con la rodilla más allá, ya no cae sobre el pie. */
private const val MAX_KNEE_OFF_MM = 45f

/** Y solo es un fallo si además dobla hacia otro lado que la punta: en un sumo muy hondo cae lejos doblando bien. */
private const val MAX_KNEE_AWAY_DEG = 4f

/** Giro máximo de una parte del cuerpo en 1/120 s: 720° por segundo, más que cualquier ejercicio. */
private const val MAX_STEP_DEG = 6.0

/** Hasta dónde puede bajar de z = 0 la planta del pie (criterio del plan) y lo demás, cuyo grosor es aproximado. */
private const val FOOT_UNDER_FLOOR_MM = 5.0
private const val BODY_UNDER_FLOOR_MM = 25.0
private const val EQUIPMENT_UNDER_FLOOR_MM = 5.0

// --- Reproducción ---

/**
 * Bola que envuelve una parte del cuerpo: `x` hacia fuera (en las de lado), `y` y `z` desde el centro de la articulación. `radius` es
 * para encuadrar y se pasa un poco; `floorRadius`, para el suelo, es lo que hay de verdad hasta la espalda, la nuca o la piel del
 * codo (medido en las mallas): tumbarse en el suelo no es hundirse.
 */
private class Ball(val joint: String, val name: String, val y: Double, val z: Double, val radius: Double, val floorRadius: Double)

private val BALLS = listOf(
    Ball("root", "pelvis", 0.0, 0.0, 130.0, 100.0), Ball("lumbar", "cintura", 0.0, 0.0, 110.0, 75.0),
    Ball("thoracic", "pecho", 0.0, 180.0, 140.0, 110.0), Ball("neck", "cabeza", -13.0, 180.0, 110.0, 110.0),
    Ball("shoulder", "hombro", 0.0, 0.0, 75.0, 50.0), Ball("elbow", "codo", 0.0, 0.0, 45.0, 45.0),
    Ball("hip", "cadera", 0.0, 0.0, 110.0, 75.0), Ball("knee", "rodilla", 0.0, 0.0, 55.0, 55.0),
)

/** Los puntos de la mano y el pie que cuentan para la caja, con el radio alrededor. */
private val END_BALLS = mapOf("grip" to 60.0, "palm" to 45.0, "heel" to 15.0, "ball" to 15.0, "toe" to 15.0)

/**
 * Recorrido de un codo (o rodilla) respecto a su hombro (o cadera). Todo lo que escribe el autor va en línea recta de un fotograma a
 * otro, así que el codo puede salir y volver una vez, pero no más: si `turns` pasa de 1 es que la solución salta de un lado a otro. Se
 * cuenta en todo el recorrido, aunque el salto se reparta entre dos tramos; solo vuelve a empezar cuando el codo da la vuelta justo en
 * un fotograma (`keys`), que es el autor cambiando de sentido.
 */
internal class Bend(private val body: BodyState, val limb: Limb, private val keys: FloatArray) {
    val name = (if (limb.hand) "el codo" else "la rodilla") + " de ${limb.id}"
    val from = if (limb.hand) "el hombro" else "la cadera"
    private val ball = body.skeleton.requireJoint(limb.joints[0])
    private val hinge = body.skeleton.requireJoint(limb.joints[1])
    private val at = DoubleArray(3)
    private val now = DoubleArray(3)
    private val far = DoubleArray(3)
    private val farAt = FloatArray(3)
    private val way = IntArray(3)
    private val turned = IntArray(3)
    var time = -1f; private set
    /** Milímetros desde la vez anterior. */
    var step = 0.0; private set
    val turns get() = turned.max()

    fun move(t: Float) {
        body.world[hinge].apply(body.skeleton.joints[hinge].center.toArray(), now)
        body.world[ball].apply(body.skeleton.joints[ball].center.toArray(), at.also { at.copyInto(last) })
        for (k in 0..2) at[k] = now[k] - at[k]
        step = if (time < 0) 0.0 else sqrt((0..2).sumOf { (at[it] - last[it]) * (at[it] - last[it]) })
        for (k in 0..2) {
            val d = at[k] - far[k]
            when {
                time < 0 -> { far[k] = at[k]; farAt[k] = t }
                way[k] != 0 && d * way[k] >= 0 -> { far[k] = at[k]; farAt[k] = t } // sigue igual: `far` es lo más lejos que ha llegado
                abs(d) > REVERSAL_MM -> {
                    if (keys.any { abs(it - farAt[k]) < KEY_MARGIN_S }) turned[k] = 0 else if (way[k] != 0) turned[k]++
                    way[k] = if (d > 0) 1 else -1
                    far[k] = at[k]
                    farAt[k] = t
                }
            }
        }
        time = t
    }

    private val last = DoubleArray(3)
}

/** Puntos del mundo, seguidos. */
internal class PointList {
    private val values = ArrayList<Float>()
    private val scratch = DoubleArray(3)

    fun toArray() = values.toFloatArray()

    /** Las seis puntas de una bola. */
    fun addBall(p: DoubleArray, radius: Double) {
        for (k in 0..2) for (side in intArrayOf(-1, 1)) for (c in 0..2) values += (p[c] + if (c == k) side * radius else 0.0).toFloat()
    }

    fun add(at: Rigid, local: DoubleArray) {
        at.apply(local, scratch)
        for (c in 0..2) values += scratch[c].toFloat()
    }

    /** Las esquinas de cada sólido de la malla. */
    fun add(part: EquipmentPart) {
        val m = part.transform
        for (box in part.solidBoxes) for (corner in 0..7) {
            val x = box[3 * (corner and 1)]; val y = box[1 + 3 * (corner shr 1 and 1)]; val z = box[2 + 3 * (corner shr 2)]
            for (c in 0..2) values += m[c] * x + m[4 + c] * y + m[8 + c] * z + m[12 + c]
        }
    }
}

/** Un clip con un esqueleto y un material concretos, y todos los números intermedios ya reservados. */
internal class ClipStage(val clip: Clip, skeleton: Skeleton, private val scene: EquipmentScene) {
    val body = BodyState(skeleton)
    private val slots = IntArray(clip.angles.size) { k ->
        val a = clip.angles[k]
        body.slot(a.joint, a.axis).also { require(it >= 0) { "«${a.joint}.${a.axis}» no existe en este esqueleto" } }
    }
    private val solvers = arrayOfNulls<LimbSolver>(Limb.entries.size)
    private val pinned = BooleanArray(Limb.entries.size)
    private val span = Span()
    private val restRoot = skeleton.joints[0].center
    private val standing = standingRoot(skeleton)
    private val target = DoubleArray(3)
    private val pole = DoubleArray(3)
    private val aim = DoubleArray(3)
    private val fingers = DoubleArray(3)
    private val other = DoubleArray(3)
    private val asked = Array(Limb.entries.size) { DoubleArray(3) }
    private val planted = arrayOfNulls<Map<LimbKey, DoubleArray>>(Limb.entries.size)
    private val frames = HashMap<Limb, EndFrame>()
    private val restPoints = ArrayList<RestPoint>()
    private val hands = Limb.entries.filter { it.hand }.map(::Hand)

    /** Los dedos de una mano: los ejes que se cierran solos (−1 = los pone el autor) y cuánto. */
    private inner class Hand(val limb: Limb) {
        val joints = IntArray(3) { body.skeleton.indexOf(limb.digits[it]) }
        val slots = IntArray(3) { k -> if (clip.angles.any { it.joint == limb.digits[k] }) -1 else body.slot(limb.digits[k], "flex") }
        val most = DoubleArray(3) { k -> if (joints[k] < 0) 0.0 else body.skeleton.joints[joints[k]].limits.getValue("flex").endInclusive.toDouble() }
        val track = clip.steps.firstOrNull { it.limb?.limb == limb }?.limb
        private val from = DoubleArray(3)
        private val to = DoubleArray(3)

        fun close(t: Double) {
            val held = if (track?.contact == "palm") null else scene.heldMm(limb)
            if (held != null) HandGrip.close(held, from) else if (track == null) HandGrip.RELAXED.copyInto(from) else {
                track.track.locate(t, span)
                shape(track.track.values[span.from], from)
                shape(track.track.values[span.to], to)
                mix(from, to, span.mix, from)
            }
            for (k in 0..2) if (slots[k] >= 0) body.angles[slots[k]] = minOf(from[k], most[k])
            for (i in joints) if (i >= 0) body.update(i)
        }

        private fun shape(key: LimbKey, out: DoubleArray) {
            val handle = key.ref?.point?.handleMm
            when {
                key.free -> HandGrip.RELAXED.copyInto(out)
                key.ref?.point?.curveMm != null && track!!.contact == "palm" -> HandGrip.drape(key.ref.point.curveMm, out)
                track!!.contact != "grip" || track.orient == Orient.FLAT -> HandGrip.OPEN.copyInto(out)
                handle != null -> HandGrip.close(handle, out)
                else -> HandGrip.OPEN.copyInto(out)
            }
        }
    }

    /** `radius` es para la caja. Con `name` cuenta también para el suelo: baja `floorRadius` del punto y se le pasan `allowed` mm. */
    private class RestPoint(val joint: Int, val rest: DoubleArray, val radius: Double, val name: String?, val floorRadius: Double, val allowed: Double)

    init {
        for (step in clip.steps) step.limb?.let { solvers[it.limb.ordinal] = LimbSolver(body, it.limb, it.contact) }
        for (ball in BALLS) for (side in listOf("", "_L", "_R")) {
            val i = skeleton.indexOf(ball.joint + side)
            if (i < 0) continue
            val c = skeleton.joints[i].center.toArray()
            c[1] += ball.y; c[2] += ball.z
            restPoints += RestPoint(i, c, ball.radius, ball.name + side.replace('_', ' '), ball.floorRadius, BODY_UNDER_FLOOR_MM)
        }
        for (limb in Limb.entries) for (contact in if (limb.hand) Contacts.HAND else Contacts.FOOT + "toe") {
            val radius = END_BALLS[contact] ?: continue
            // La palma y la planta son superficies: valen tal cual. El centro del agarre no dice nada del suelo.
            val name = if (contact == "grip") null else "${limb.id}.$contact"
            val allowed = if (limb.hand) BODY_UNDER_FLOOR_MM else FOOT_UNDER_FLOOR_MM
            restPoints += RestPoint(skeleton.requireJoint(Contacts.joint(limb, contact)), Contacts.rest(skeleton, limb, contact), radius, name, 0.0, allowed)
        }
    }

    init {
        for (step in clip.steps) step.limb?.let(::plant)
    }

    /** Coloca el cuerpo y el material en el momento `at` (0 a `durationS`). */
    fun place(at: Float) {
        val t = clip.timeline.eased(at)
        for (track in clip.pieces) {
            track.position.locate(t, span)
            mix(track.position.values[span.from], track.position.values[span.to], span.mix, other)
            track.turn.locate(t, span)
            scene.place(track.piece, other[0], other[1], other[2], slerp(track.turn.values[span.from], track.turn.values[span.to], span.mix))
            track.lever?.let {
                it.locate(t, span)
                scene.setLever(track.piece, (it.values[span.from] + (it.values[span.to] - it.values[span.from]) * span.mix).toFloat())
            }
        }
        clip.position.locate(t, span)
        val from = clip.position.values[span.from]; val to = clip.position.values[span.to]
        mix(if (from.isEmpty()) standing else from, if (to.isEmpty()) standing else to, span.mix, other)
        val move = Vec3((other[0] - restRoot.x).toFloat(), (other[1] - restRoot.y).toFloat(), (other[2] - restRoot.z).toFloat())
        clip.turn.locate(t, span)
        body.setRoot(move, slerp(clip.turn.values[span.from], clip.turn.values[span.to], span.mix))
        body.angles.fill(0.0)
        for (k in slots.indices) {
            val track = clip.angles[k].track
            track.locate(t, span)
            val a = track.values[span.from].toDouble()
            body.angles[slots[k]] = a + (track.values[span.to] - a) * span.mix
        }
        body.updateAll()
        for (k in clip.steps.indices) {
            val step = clip.steps[k]
            if (step.limb != null) pin(step.limb, t) else scene.attach(step.piece, body)
        }
        for (hand in hands) hand.close(t)
        scene.stretchCables(body)
    }

    private fun handleMm(key: LimbKey, limb: Limb) = key.ref?.point?.handleMm ?: scene.heldMm(limb) ?: HandGrip.BAR_MM

    private fun pin(track: LimbTrack, t: Double) {
        track.track.locate(t, span)
        var a = track.track.values[span.from]
        var b = track.track.values[span.to]
        val weight = (if (a.free) 0.0 else 1 - span.mix) + if (b.free) 0.0 else span.mix
        pinned[track.limb.ordinal] = weight > 1 - 1e-9
        if (weight <= 0) return
        // Al soltarse, el objetivo se queda donde estaba y lo que cambia es cuánto cuenta.
        if (a.free) a = b else if (b.free) b = a
        val solver = solvers[track.limb.ordinal]!!
        if (track.limb.hand) {
            val mm = handleMm(a, track.limb)
            solver.handleMm = mm + (handleMm(b, track.limb) - mm) * span.mix
        }
        position(a, other)
        position(b, target)
        mix(other, target, span.mix, target)
        polePart(a, solver, other)
        polePart(b, solver, pole)
        mix(other, pole, span.mix, pole)
        if (track.orient != Orient.NONE) {
            // La palma va contra la normal; el empeine, a favor.
            val sign = if (track.orient == Orient.FLAT && track.limb.hand) -1.0 else track.flip
            aimPart(a, track.orient, other)
            aimPart(b, track.orient, aim)
            mix(other, aim, span.mix, aim)
            for (k in 0..2) aim[k] *= sign
        }
        val first = fingersOf(track, a); val second = fingersOf(track, b)
        if (first != null && second != null) mix(first, second, span.mix, fingers)
        solver.solve(target, pole, track.orient, aim, if (first != null && second != null) fingers else null)
        if (first != null && second != null) fingers.copyInto(asked[track.limb.ordinal])
        solver.write(weight)
    }

    /** Hacia dónde van los dedos o la punta en ese fotograma; la de un pie sin `toes`, la que tenía al apoyarse ([planted]). */
    private fun fingersOf(track: LimbTrack, key: LimbKey) = key.fingers ?: planted[track.limb.ordinal]?.get(key)

    /**
     * La punta de los pies planos sin `toes`: hacia donde dobla la rodilla en el primer fotograma de cada apoyo (fotogramas seguidos sin
     * soltarlo), y ya no cambia. Un pie en el suelo no gira porque la rodilla se abra.
     */
    private fun plant(track: LimbTrack) {
        val keys = track.track.values
        if (track.limb.hand || track.orient != Orient.FLAT || keys.any { !it.free && it.fingers != null }) return
        val found = IdentityHashMap<LimbKey, DoubleArray>()
        val frame = frames.getOrPut(track.limb) { EndFrame(body.skeleton, track.limb) }
        for (i in keys.indices) if (!keys[i].free) {
            found[keys[i]] = keys.getOrNull(i - 1)?.let(found::get) ?: DoubleArray(3).also {
                place(track.track.time(i))
                body.world[body.skeleton.requireJoint(track.limb.joints[2])].turn(frame.second, it)
            }
        }
        // En un `loop`, el último apoyo sigue en el primero.
        if (!clip.pingpong && !keys[0].free) for (i in keys.indices.reversed()) {
            if (keys[i].free) break
            found[keys[i]] = found.getValue(keys[0])
        }
        planted[track.limb.ordinal] = found
    }

    private fun position(key: LimbKey, out: DoubleArray) {
        if (key.ref != null) scene.pointInto(key.ref, out) else key.world!!.copyInto(out)
    }

    private fun polePart(key: LimbKey, solver: LimbSolver, out: DoubleArray) {
        if (key.pole != null) key.pole.copyInto(out)
        else if (!solver.limb.hand && key.fingers != null) key.fingers.copyInto(out)
        else solver.defaultPole(out)
        normalize(out)
    }

    private fun aimPart(key: LimbKey, orient: Orient, out: DoubleArray) {
        if (key.aim != null) key.aim.copyInto(out) else scene.directionInto(key.ref!!, orient == Orient.FLAT, out)
        normalize(out)
    }

    /** Los de los miembros fijados del todo. */
    fun results(): List<LimbResult> = clip.steps.mapNotNull { it.limb }.filter { pinned[it.limb.ordinal] }.map {
        val s = solvers[it.limb.ordinal]!!
        LimbResult(it.limb, s.residualMm, s.orientationErrorDeg, s.swivelDeg)
    }

    /** Los codos y rodillas, los decida la cinemática inversa o los ángulos. */
    fun bends(keys: FloatArray): List<Bend> = Limb.entries.filter { l -> l.joints.all { body.skeleton.indexOf(it) >= 0 } }.map { Bend(body, it, keys) }

    /** Pies planos y fijados: hacia dónde van la punta y la rodilla. */
    fun footTurns(): List<FootTurn> = clip.steps.mapNotNull { it.limb }.filter { !it.limb.hand && it.orient == Orient.FLAT && pinned[it.limb.ordinal] }.map { track ->
        val limb = track.limb
        val out = if (limb.side == "R") -1.0 else 1.0
        fun outward(v: DoubleArray) = atan2(v[0] * out, -v[1]) * 180 / Math.PI
        val skeleton = body.skeleton
        val frame = frames.getOrPut(limb) { EndFrame(skeleton, limb) }
        val ankle = skeleton.requireJoint(limb.joints[2])
        val foot = DoubleArray(3); val up = DoubleArray(3)
        body.world[ankle].turn(frame.second, foot)
        body.world[ankle].turn(frame.third, up)
        // El eje de la rodilla apunta a la izquierda del cuerpo; delante = izquierda × arriba, siendo arriba la normal de la planta.
        val knee = skeleton.requireJoint(limb.joints[1])
        val hinge = DoubleArray(3) { skeleton.axisVectors[knee][3 * skeleton.axisNames[knee].indexOf("flex") + it] }
        body.world[knee].turn(hinge, hinge)
        val ahead = cross(hinge, up)
        /** Grados de `b` más hacia fuera que `a`, en el plano de la planta. */
        fun turned(a: DoubleArray, b: DoubleArray): Double = out * atan2(dot(cross(a, b), up), dot(a, b) - dot(a, up) * dot(b, up)) * 180 / Math.PI
        val at = DoubleArray(3); val hipAt = DoubleArray(3); val ankleAt = DoubleArray(3)
        val hip = skeleton.requireJoint(limb.joints[0])
        body.world[knee].apply(skeleton.joints[knee].center.toArray(), at)
        body.world[hip].apply(skeleton.joints[hip].center.toArray(), hipAt)
        body.world[ankle].apply(frame.center, ankleAt)
        for (k in 0..2) { at[k] -= ankleAt[k]; hipAt[k] -= ankleAt[k] }
        val side = doubleArrayOf(out, 0.0, 0.0)
        body.world[0].turn(side, side)
        // Lo que la rodilla sale de la recta de la cadera al tobillo por estar doblada.
        val across = cross(up, foot)
        val offFoot = out * dot(at, across)
        val along = dot(at, hipAt) / dot(hipAt, hipAt)
        for (k in 0..2) at[k] -= along * hipAt[k]
        val offLine = out * dot(at, across)
        FootTurn(
            limb, outward(foot).toFloat(), outward(ahead).toFloat(), turned(ahead, foot).toFloat(), turned(asked[limb.ordinal], foot).toFloat(),
            (if (offFoot * offLine <= 0) 0.0 else if (abs(offFoot) < abs(offLine)) offFoot else offLine).toFloat(), dot(at, side).toFloat(),
        )
    }

    fun addBody(out: PointList) {
        for (p in restPoints) {
            body.world[p.joint].apply(p.rest, other)
            out.addBall(other, p.radius)
        }
    }

    fun underFloor(report: (String, Double) -> Unit) {
        for (p in restPoints) {
            if (p.name == null) continue
            body.world[p.joint].apply(p.rest, other)
            val depth = p.floorRadius - other[2]
            if (depth > p.allowed) report(p.name, depth)
        }
        for (piece in scene.pieces) if (piece.kind != EquipmentKind.FLOOR) {
            val depth = -piece.parts.minOf { it.lowest(-EQUIPMENT_UNDER_FLOOR_MM) }
            if (depth > EQUIPMENT_UNDER_FLOOR_MM) report(piece.id, depth)
        }
    }
}

/** Dónde está la pelvis de pie, centrada en x = y = 0 y con las plantas en z = 0. */
private fun standingRoot(skeleton: Skeleton): DoubleArray {
    val ankle = skeleton.joints[skeleton.requireJoint("ankle_L")].center
    return doubleArrayOf(0.0, 0.0, skeleton.joints[0].center.z - (ankle.z - Contacts.SOLE_MM))
}

private fun mix(a: DoubleArray, b: DoubleArray, s: Double, out: DoubleArray) {
    for (k in 0..2) out[k] = a[k] + (b[k] - a[k]) * s
}

/** Interpolación esférica por el camino corto. */
private fun slerp(a: Quat, b: Quat, s: Double): Quat {
    if (s <= 0 || a == b) return a
    var d = a.x.toDouble() * b.x + a.y * b.y + a.z * b.z + a.w * b.w
    val sign = if (d < 0) -1.0 else 1.0
    d = abs(d)
    val angle = acos(d.coerceAtMost(1.0))
    val (p, q) = if (angle < 1e-4) (1 - s) to s * sign else sin((1 - s) * angle) / sin(angle) to sin(s * angle) / sin(angle) * sign
    return Quat((a.x * p + b.x * q).toFloat(), (a.y * p + b.y * q).toFloat(), (a.z * p + b.z * q).toFloat(), (a.w * p + b.w * q).toFloat())
}

// --- Lectura ---

private val clipJson = Json { ignoreUnknownKeys = false }

/**
 * Los ids de ejercicio que tienen animación, sin preparar nada (ni cargar el modelo). Falla si el archivo no se puede leer.
 */
fun parseClipIds(json: String): Set<String> = clipJson.decodeFromString<ClipFileDto>(json).exercises.keys

/** Los clips preparados y el de cada ejercicio. Los ejercicios que no cambian nada comparten el mismo [Clip]. */
class ClipLibrary internal constructor(val clips: List<Clip>, private val byExercise: Map<String, Clip>) {
    val exerciseIds: Set<String> get() = byExercise.keys

    /** La animación de ese ejercicio, o null si no tiene. */
    fun forExercise(id: String): Clip? = byExercise[id]
}

/**
 * Lee el archivo entero y comprueba con el esqueleto todo lo que se puede sin reproducirlos: articulaciones, límites, puntos de
 * agarre, tiempos y dependencias circulares. Cualquier fallo es una [AnatomyFormatException] que nombra el clip (y el ejercicio,
 * si es de una variante). Lo que depende del movimiento (si las manos llegan, si un pie atraviesa el suelo) lo dice [Clip.check].
 */
fun parseClipLibrary(json: String, skeleton: Skeleton): ClipLibrary {
    val file = readClips { clipJson.decodeFromString<ClipFileDto>(json) }
    val written = HashMap<String, ClipDto>()
    val clips = compileClips(file.clips, skeleton) { written[it.id] = it }
    val byId = clips.associateBy { it.id }
    val byExercise = file.exercises.mapValues { (id, item) ->
        try {
            val entry = clipJson.decodeFromJsonElement(ExerciseClipDto.serializer(), item)
            val base = byId[entry.clip] ?: bad("no hay ningún clip «${entry.clip}»")
            if (entry.equipment.isEmpty() && entry.params.angles.isEmpty()) base
            else ClipCompiler(variant(written.getValue(entry.clip), id, entry), skeleton).compile()
        } catch (e: Exception) {
            throw AnatomyFormatException("ejercicio «$id»: ${e.message}")
        }
    }
    return ClipLibrary(clips, byExercise)
}

/** El clip escrito con los cambios de un ejercicio, todavía sin reflejar: `mirror` copia también lo que se cambia aquí. */
private fun variant(base: ClipDto, exerciseId: String, entry: ExerciseClipDto): ClipDto {
    val replaced = entry.equipment.associateBy { it.id }
    val kept = base.equipment.map { replaced[it.id] ?: it }
    val added = entry.equipment.filter { new -> base.equipment.none { it.id == new.id } }
    val angles = entry.params.angles
    val keys = base.keys.mapIndexed { k, key ->
        val rest = key.angles - angles.keys
        key.copy(angles = if (k == 0) rest + angles else rest)
    }
    return base.copy(id = exerciseId, equipment = kept + added, keys = keys)
}

/** Los clips preparados para [skeleton], sin la tabla; vale también una lista suelta. Lanza [AnatomyFormatException] si algo no vale. */
fun parseClips(json: String, skeleton: Skeleton): List<Clip> {
    val list = readClips {
        val root = clipJson.parseToJsonElement(json)
        if (root is JsonArray) root.map { it as JsonObject } else clipJson.decodeFromJsonElement(ClipFileDto.serializer(), root).clips
    }
    return compileClips(list, skeleton)
}

private fun <T> readClips(read: () -> T): T = try {
    read()
} catch (e: Exception) {
    throw AnatomyFormatException("clips ilegibles: ${e.message}")
}

private fun compileClips(list: List<JsonObject>, skeleton: Skeleton, onRead: (ClipDto) -> Unit = {}): List<Clip> {
    val ids = HashSet<String>()
    return list.mapIndexed { k, item ->
        val name = (item["id"] as? JsonPrimitive)?.content ?: "n.º ${k + 1}"
        try {
            val dto = clipJson.decodeFromJsonElement(ClipDto.serializer(), item)
            if (!ids.add(dto.id)) throw AnatomyFormatException("id repetido")
            onRead(dto)
            ClipCompiler(dto, skeleton).compile()
        } catch (e: Exception) {
            throw AnatomyFormatException("clip «$name»: ${e.message}")
        }
    }
}

private fun bad(message: String): Nothing = throw AnatomyFormatException(message)

private const val FREE = "free"
private const val WORLD = "world:"

private fun triple(v: List<Float>, what: String): DoubleArray {
    if (v.size != 3 || v.any { !it.isFinite() }) bad("$what: se esperaban tres números y hay $v")
    return DoubleArray(3) { v[it].toDouble() }
}

private fun direction(v: List<Float>, what: String): DoubleArray = triple(v, what).also { if (normalize(it) < 1e-6) bad("$what: la dirección no puede ser cero") }

private fun worldPoint(limb: String, target: String): List<Float> {
    val numbers = target.removePrefix(WORLD).split(',').map { it.trim().toFloatOrNull() }
    if (numbers.size != 3 || numbers.any { it == null || !it.isFinite() }) bad("$limb: «$target» no es world:x,y,z")
    return numbers.filterNotNull()
}

/**
 * Escribe el lado izquierdo de un clip con `mirror`. Se rechaza lo que habría que adivinar: un `_L` sin nada a la derecha con lo que
 * hacer pareja, un punto sin pareja (dos manos en el mismo sitio), una raíz descentrada o girada hacia un lado con miembros
 * fijados, y material que lleva solo la mano derecha.
 */
private class Mirror(private val dto: ClipDto, private val scene: EquipmentScene) {
    private val angles = dto.keys.flatMap { it.angles.keys }.toSet()
    private val limbs = dto.keys.flatMap { key -> key.ik.map { it.limb } }.toSet()

    fun expand(): ClipDto {
        for (name in angles) if (left(name)) {
            val decidedByPin = Limb.entries.any { it.side == "R" && it.id in limbs && right(name.substringBefore('.')) in it.joints + it.digits }
            if (right(name) !in angles && !decidedByPin) bad("mirror: $name no tiene pareja ${right(name)}; con mirror se escribe el lado derecho")
        }
        for (limb in limbs) if (left(limb) && right(limb) !in limbs) bad("mirror: $limb no tiene pareja ${right(limb)}; con mirror se escribe el lado derecho")
        val copied = angles.filter { right(it) == it && other(it) != it && other(it) !in angles }.toSet()
        val pins = limbs.filter { right(it) == it && other(it) != it && other(it) !in limbs }.toSet()
        if (copied.isEmpty() && pins.isEmpty()) bad("mirror: no hay nada que copiar del lado derecho")
        if (pins.any { limb -> dto.keys.any { key -> key.ik.any { it.limb == limb && it.target != FREE } } }) checkCentred()
        for (key in dto.keys) for (ik in key.ik) if (ik.limb in pins && ik.target != FREE && !ik.target.startsWith(WORLD)) checkSymmetric(ik.target.substringBefore('.'))
        checkHeld()
        return dto.copy(keys = dto.keys.map { key ->
            key.copy(
                angles = key.angles + key.angles.filterKeys { it in copied }.mapKeys { other(it.key) },
                ik = key.ik + key.ik.filter { it.limb in pins }.map(::flip),
            )
        })
    }

    private fun flip(ik: IkDto) = ik.copy(
        limb = other(ik.limb), target = flipTarget(ik),
        pole = if (ik.pole.isEmpty()) ik.pole else flip(ik.pole, "${ik.limb}: pole"),
        dir = ik.dir?.let { flip(it, "${ik.limb}: dir") }, fingers = ik.fingers?.let { flip(it, "${ik.limb}: fingers") },
        toes = ik.toes?.let { flip(it, "${ik.limb}: toes") },
    )

    private fun flip(v: List<Float>, what: String): List<Float> {
        triple(v, what)
        return listOf(-v[0], v[1], v[2])
    }

    private fun flipTarget(ik: IkDto): String {
        if (ik.target == FREE) return FREE
        if (ik.target.startsWith(WORLD)) return worldPoint(ik.limb, ik.target).let { "$WORLD${-it[0]},${it[1]},${it[2]}" }
        scene.ref(ik.target)
        val id = ik.target.substringBefore('.')
        val piece = other(id).takeIf { scene.indexOf(it) >= 0 } ?: id
        val out = "$piece.${other(ik.target.substringAfter('.'))}"
        if (out == ik.target) bad("mirror: «$out» no tiene pareja _L; escribe tú ${other(ik.limb)}")
        return out
    }

    /**
     * El material que agarra un miembro copiado tiene que ser su propio reflejo en x = 0, o el de su pareja (`cajon_R` ↔ `cajon_L`), en
     * su sitio y en cada fotograma que lo mueve. Si no, el lado izquierdo iría a un punto que no es el reflejo del derecho.
     */
    private fun checkSymmetric(id: String) {
        val pair = other(id).takeIf { scene.indexOf(it) >= 0 } ?: id
        val a = dto.equipment.firstOrNull { it.id == id } ?: return // el nombre malo lo cuenta flipTarget
        val b = dto.equipment.first { it.id == pair }
        val holder = a.attachTo
        if (pair == id && holder != null && other(holder) != holder) bad("mirror: «$id» va en $holder, que es de un lado; escribe los dos lados")
        fun check(at: String, one: MoveDto?, two: MoveDto?) {
            if (reflected(one, two, upright = pair == id && a.kind == EquipmentKind.DUMBBELL.name)) return
            if (pair == id) bad("mirror: $at: «$id» no está centrada en x = 0 o está girada hacia un lado; escribe los dos lados")
            bad("mirror: $at: «$id» y «$pair» no son el reflejo una de otra en x = 0; escribe los dos lados")
        }
        val twins = a.kind == b.kind && a.params == b.params && b.attachTo == holder?.let(::other)
        check("en su sitio", MoveDto(a.position, a.rotationDeg), if (twins) MoveDto(b.position, b.rotationDeg) else null)
        for (key in dto.keys) check("t = ${key.t}", key.move[id], key.move[pair])
    }

    /** `upright`: una mancuerna de pie, que también es simétrica con su z hacia un lado (`cup_L/R`). */
    private fun reflected(a: MoveDto?, b: MoveDto?, upright: Boolean): Boolean {
        if (a == null || b == null) return a == b
        val p = a.position?.let { triple(it, "position") }
        val q = b.position?.let { triple(it, "position") }
        if ((p == null) != (q == null) || (a.rotationDeg == null) != (b.rotationDeg == null) || a.leverDeg != b.leverDeg) return false
        if (p != null && q != null && (abs(p[0] + q[0]) > 1 || abs(p[1] - q[1]) > 1 || abs(p[2] - q[2]) > 1)) return false
        if (a.rotationDeg == null || b.rotationDeg == null) return true
        triple(a.rotationDeg, "rotationDeg"); triple(b.rotationDeg, "rotationDeg")
        val r = a.rotationDeg.let { eulerDegrees(it[0], it[1], it[2]) }
        if (upright && 2 * abs(r.x * r.z + r.w * r.y) > 1 - 1e-6f) return true
        val s = b.rotationDeg.let { eulerDegrees(it[0], it[1], it[2]) }
        return abs(r.x * s.x - r.y * s.y - r.z * s.z + r.w * s.w) > 1 - 1e-6f // el reflejo de (x, y, z, w) es (x, −y, −z, w)
    }

    private fun checkCentred() {
        for (key in dto.keys) {
            val x = key.root?.position?.let { triple(it, "root.position")[0] } ?: 0.0
            val q = key.root?.rotationDeg?.let { triple(it, "root.rotationDeg"); eulerDegrees(it[0], it[1], it[2]) } ?: Quat.IDENTITY
            // Reflejado en x = 0, un giro (x, y, z, w) es (x, −y, −z, w): solo valen los que se quedan igual.
            val turned = minOf(maxOf(abs(q.y), abs(q.z)), maxOf(abs(q.x), abs(q.w)))
            if (abs(x) > 1 || turned > 1e-3f) bad("mirror: t = ${key.t}: la raíz no está centrada en x = 0 o está girada hacia un lado; escribe los dos lados")
        }
    }

    private fun checkHeld() {
        for (piece in dto.equipment) {
            val holder = piece.attachTo?.takeIf { '.' !in it && right(it) == it && other(it) != it } ?: continue
            val limb = Limb.entries.firstOrNull { it.id == other(holder) || other(holder) in it.joints }
            if (limb?.id in limbs) continue
            if (dto.equipment.none { it.kind == piece.kind && it.attachTo == other(holder) }) {
                bad("mirror: «${piece.id}» va en $holder y no hay otra en ${other(holder)}; ponla o escribe tú ${limb?.id ?: other(holder)}")
            }
        }
    }

    /** `knee_R.flex` ↔ `knee_L.flex`, `hand_R` ↔ `hand_L`, `grip_R` ↔ `grip_L`; lo que no es de un lado, igual. */
    private fun other(name: String): String {
        val head = name.substringBefore('.')
        val swapped = when {
            head.endsWith("_R") -> head.dropLast(1) + "L"
            head.endsWith("_L") -> head.dropLast(1) + "R"
            else -> head
        }
        return swapped + name.removePrefix(head)
    }

    private fun left(name: String) = name.substringBefore('.').endsWith("_L")
    private fun right(name: String) = if (left(name)) other(name) else name
}

private class ClipCompiler(written: ClipDto, private val skeleton: Skeleton) {
    private val scene: EquipmentScene
    private val dto: ClipDto
    private val eases: List<Ease>
    private val loops = written.loop == "loop"

    init {
        if (written.loop != "loop" && written.loop != "pingpong") bad("loop «${written.loop}»: tiene que ser loop o pingpong")
        if (!(written.durationS > 0) || !written.durationS.isFinite()) bad("durationS tiene que ser mayor que 0")
        val view = written.view
        if (!(abs(view.yawDeg) <= 180) || !(abs(view.pitchDeg) <= 80)) bad("view: yawDeg va de −180 a 180 y pitchDeg de −80 a 80, y pone $view")
        if (written.keys.isEmpty()) bad("no tiene ningún fotograma")
        if (written.keys[0].t != 0f) bad("el primer fotograma tiene que estar en t = 0")
        written.keys.zipWithNext { a, b -> if (!(b.t > a.t)) bad("los fotogramas no van en orden: ${a.t} y ${b.t}") }
        if (written.keys.last().t > written.durationS) bad("hay un fotograma en ${written.keys.last().t} s y el clip dura ${written.durationS}")
        eases = written.keys.map { key -> Ease.entries.firstOrNull { it.name.lowercase() == key.ease } ?: bad("t = ${key.t}: ease «${key.ease}» no es ${Ease.entries.map { it.name.lowercase() }}") }
        scene = EquipmentScene(written.equipment)
        dto = if (written.mirror) Mirror(written, scene).expand() else written
    }

    fun compile(): Clip {
        for (i in scene.pieces.indices) scene.anchor(i)?.joint?.let { if (skeleton.indexOf(it) < 0) bad("material «${scene.pieces[i].id}»: attachTo «$it» no es una mano, un pie ni una articulación") }
        val limbs = limbs()
        return Clip(
            dto.id, dto.nameEs, !loops, dto.durationS, dto.equipment, dto.view, contacts(), closeToLegs(),
            timeline = Timeline(FloatArray(dto.keys.size) { dto.keys[it].t }, eases.toTypedArray(), if (loops) dto.durationS else null),
            position = track("la raíz", DoubleArray(0)) { key -> key.root?.position?.let { triple(it, "root.position") } },
            turn = track("el giro de la raíz", Quat.IDENTITY) { key -> key.root?.rotationDeg?.let { euler(it, "root.rotationDeg") } },
            angles = angles(limbs), pieces = pieces(), steps = steps(limbs),
        )
    }

    private fun closeToLegs(): List<String> {
        for (id in dto.closeToLegs) if (scene.indexOf(id) < 0) bad("closeToLegs: no hay ninguna pieza «$id»")
        return dto.closeToLegs
    }

    private fun contacts(): List<ContactDto> {
        for (c in dto.contacts) {
            val own = c.piece == BODY_PIECE
            if (!own && scene.indexOf(c.piece) < 0) bad("contacts: no hay ninguna pieza «${c.piece}»")
            if (c.body.isEmpty()) bad("contacts: «${c.piece}» no dice con qué parte del cuerpo")
            for (id in c.body) if (skeleton.indexOf(id) < 0) bad("contacts: «$id» no es una articulación")
            val most = if (own) MAX_BODY_CONTACT_MM else MAX_CONTACT_MM
            if (!(c.mm > 0f && c.mm <= most)) bad("contacts: «${c.piece}»: mm va de 0 a $most y pone ${c.mm}")
        }
        return dto.contacts
    }

    private fun euler(v: List<Float>, what: String): Quat {
        triple(v, what)
        return eulerDegrees(v[0], v[1], v[2])
    }

    /** Reúne los fotogramas que nombran una cosa; si el primero no lo hace, ahí vale `rest`. */
    private fun <T : Any> track(what: String, rest: T, same: (T, T) -> Boolean = ::sameValue, value: (KeyDto) -> T?): Track<T> {
        val times = ArrayList<Float>()
        val values = ArrayList<T>()
        dto.keys.forEachIndexed { k, key ->
            val x = try { value(key) } catch (e: AnatomyFormatException) { bad("t = ${key.t}: ${e.message}") } ?: if (k == 0) rest else return@forEachIndexed
            times += key.t; values += x
        }
        if (loops && times.last() == dto.durationS && values.size > 1 && !same(values.first(), values.last())) {
            bad("$what salta al repetir: el fotograma de t = ${dto.durationS} no es igual que el primero, contando pole, dir y fingers (quítalo o iguálalos)")
        }
        return Track(times.toFloatArray(), values, if (loops) dto.durationS else null)
    }

    private fun sameKey(a: LimbKey, b: LimbKey): Boolean {
        fun same(x: DoubleArray?, y: DoubleArray?) = x.contentEquals(y)
        return a.ref?.piece == b.ref?.piece && a.ref?.point === b.ref?.point && same(a.world, b.world) &&
            (a.free || same(a.pole, b.pole) && same(a.aim, b.aim) && same(a.fingers, b.fingers))
    }

    private fun sameValue(a: Any, b: Any) = if (a is DoubleArray && b is DoubleArray) a.contentEquals(b) else a == b

    private fun angles(limbs: List<LimbTrack>): List<AngleTrack> {
        for (key in dto.keys) for ((name, deg) in key.angles) {
            val i = skeleton.indexOf(name.substringBefore('.'))
            if (i < 0) bad("t = ${key.t}: la articulación de «$name» no existe")
            val range = skeleton.joints[i].limits[name.substringAfter('.', "")] ?: bad("t = ${key.t}: «$name» no existe; los ejes de ${skeleton.joints[i].id} son ${skeleton.joints[i].axes.keys}")
            if (deg !in range) bad("t = ${key.t}: $name = $deg fuera de ${range.start} a ${range.endInclusive}")
        }
        val names = dto.keys.flatMap { it.angles.keys }.distinct()
        for (limb in limbs) if (limb.track.values.none { it.free }) for (name in names) {
            if (name in decided(limb)) bad("$name no pinta nada: la decide ${limb.limb.id}, que está fijado todo el clip")
        }
        return names.map { name -> AngleTrack(name.substringBefore('.'), name.substringAfter('.'), track(name, 0f) { it.angles[name] }) }
    }

    /** Los ejes que la cinemática inversa sobrescribe. */
    private fun decided(t: LimbTrack): Set<String> {
        val ids = t.limb.joints
        val out = hashSetOf("${ids[0]}.flex", "${ids[0]}.abd", "${ids[0]}.rot", "${ids[1]}.flex")
        if (t.orient != Orient.NONE) {
            if (t.limb.hand) {
                out += listOf("${ids[2]}.pron", "${ids[3]}.abd")
                if (t.orient == Orient.FLAT) out += "${ids[3]}.flex"
            } else {
                out += listOf("${ids[2]}.flex", "${ids[2]}.inv", "${ids[2]}.rot")
            }
        }
        return out
    }

    private fun pieces(): List<PieceTrack> {
        for (key in dto.keys) for ((id, move) in key.move) {
            val i = scene.indexOf(id)
            if (i < 0) bad("t = ${key.t}: move nombra la pieza «$id», que no existe")
            if (move.leverDeg != null) {
                if (scene.pieces[i].kind != EquipmentKind.MACHINE) bad("t = ${key.t}: «$id» no es una MACHINE y no tiene leverDeg")
                if (move.leverDeg !in LEVER_RANGE) bad("t = ${key.t}: leverDeg ${move.leverDeg} fuera de $LEVER_RANGE")
            }
        }
        return dto.equipment.mapIndexed { i, e ->
            PieceTrack(
                i,
                track("«${e.id}»", triple(e.position, "position")) { key -> key.move[e.id]?.position?.let { triple(it, "position de ${e.id}") } },
                track("el giro de «${e.id}»", euler(e.rotationDeg, "rotationDeg")) { key -> key.move[e.id]?.rotationDeg?.let { euler(it, "rotationDeg de ${e.id}") } },
                if (scene.pieces[i].kind == EquipmentKind.MACHINE) track("la palanca de «${e.id}»", scene.pieces[i].leverDeg) { it.move[e.id]?.leverDeg } else null,
            )
        }
    }

    private fun limbs(): List<LimbTrack> {
        for (key in dto.keys) {
            key.ik.forEach { if (Limb.of(it.limb) == null) bad("t = ${key.t}: «${it.limb}» no es ${Limb.entries.map { l -> l.id }}") }
            key.ik.groupBy { it.limb }.forEach { (id, all) -> if (all.size > 1) bad("t = ${key.t}: $id sale dos veces") }
        }
        return Limb.entries.filter { limb -> dto.keys.any { key -> key.ik.any { it.limb == limb.id } } }.map(::limb)
    }

    private fun limb(limb: Limb): LimbTrack {
        val all = dto.keys.flatMap { it.ik }.filter { it.limb == limb.id }
        fun only(what: String, values: List<String>): String? {
            if (values.distinct().size > 1) bad("${limb.id}: $what tiene que ser el mismo en todo el clip y hay ${values.distinct()}")
            return values.firstOrNull()
        }
        val firstPoint = all.firstOrNull { it.target != FREE }?.target?.takeIf { !it.startsWith(WORLD) }?.let { scene.ref(it).point }
        val asked = only("orient", all.mapNotNull { it.orient })
        val shank = all.firstNotNullOfOrNull { it.contact } in Contacts.SHANK
        if (shank && asked == "flat") bad("${limb.id}: con contact ${Contacts.SHANK} apoya la pierna y no la planta: orient none")
        for (ik in all) if (ik.target != FREE && !ik.target.startsWith(WORLD) && scene.ref(ik.target).point.buried) {
            bad("${limb.id}: «${ik.target}» es el eje del rodillo, por dentro; fíjalo a su superficie (pad_front, pad_back, pad_top o pad_bottom, con _L o _R)")
        }
        val orientName = asked ?: when {
            shank -> "none"
            !limb.hand -> "flat"
            firstPoint?.axis != null -> "over"
            firstPoint?.normal != null -> "flat"
            else -> "none"
        }
        val allowed = if (limb.hand) listOf("over", "under", "flat", "none") else listOf("flat", "none")
        if (orientName !in allowed) bad("${limb.id}: orient «$orientName» no es $allowed")
        val orient = when (orientName) { "over", "under" -> Orient.GRIP; "flat" -> Orient.FLAT; else -> Orient.NONE }
        val contacts = if (limb.hand) Contacts.HAND else Contacts.FOOT
        val contact = only("contact", all.mapNotNull { it.contact }) ?: if (!limb.hand) "sole" else if (orient == Orient.FLAT) "palm" else "grip"
        if (contact !in contacts) bad("${limb.id}: contact «$contact» no es $contacts")

        var pole: DoubleArray? = null
        var dir: DoubleArray? = null
        var fingers: DoubleArray? = null
        var started = false
        val track = track(limb.id, LimbKey(FREE, null, null, null, null, null), ::sameKey) { key ->
            val ik = key.ik.firstOrNull { it.limb == limb.id } ?: return@track null
            if (ik.pole.isNotEmpty()) pole = direction(ik.pole, "${limb.id}: pole")
            ik.dir?.let { dir = direction(it, "${limb.id}: dir") }
            if (ik.fingers != null && !limb.hand) bad("${limb.id}: fingers es de las manos; en un pie, toes")
            if (ik.toes != null && (limb.hand || orient != Orient.FLAT)) bad("${limb.id}: toes es de un pie con orient flat")
            (ik.fingers ?: ik.toes)?.let {
                val what = if (limb.hand) "fingers" else "toes"
                if (started && fingers == null) bad("${limb.id}: $what tiene que darse desde el primer objetivo")
                fingers = direction(it, "${limb.id}: $what")
            }
            if (ik.target == FREE) return@track LimbKey(FREE, null, null, null, null, null)
            started = true
            val world = if (ik.target.startsWith(WORLD)) {
                worldPoint(limb.id, ik.target).let { p -> DoubleArray(3) { p[it].toDouble() } }
            } else null
            val ref = if (world == null) scene.ref(ik.target) else null
            // Lo escrito en este fotograma manda; si no, lo del punto; si no, lo del fotograma anterior.
            val own = if (orient == Orient.FLAT) ref?.point?.normal else ref?.point?.axis
            var aim = if (ik.dir != null || own == null) dir else null
            if (orient != Orient.NONE && aim == null && own == null) {
                if (limb.hand) bad("${limb.id}: orient $orientName necesita dir, porque «${ik.target}» no tiene ${if (orient == Orient.FLAT) "normal" else "eje"}")
                aim = doubleArrayOf(0.0, 0.0, 1.0) // un pie, sobre el suelo
            }
            LimbKey(ik.target, ref, world, pole, aim, fingers)
        }
        return LimbTrack(limb, contact, orient, if (orientName == "under") -1.0 else 1.0, track)
    }

    /**
     * Ordena miembros y piezas unidas al cuerpo para que cada uno vaya detrás de lo que necesita: una mano, de la pieza a la
     * que se agarra; una pieza, del miembro del que cuelga.
     */
    private fun steps(limbs: List<LimbTrack>): List<Step> {
        val out = ArrayList<Step>()
        val done = HashSet<Any>()
        val open = ArrayList<Any>()

        fun name(node: Any) = if (node is Limb) node.id else scene.pieces[node as Int].id
        fun visit(node: Any) {
            if (node in done) return
            if (node in open) bad("dependencia en círculo: ${(open.drop(open.indexOf(node)) + node).joinToString(" → ", transform = ::name)}")
            open += node
            if (node is Limb) {
                val track = limbs.firstOrNull { it.limb == node }
                track?.track?.values?.forEach { key -> key.ref?.let { if (scene.isAttached(it.piece)) visit(it.piece) } }
                if (track != null) out += Step(track, -1)
            } else {
                val anchor = scene.anchor(node as Int)!!
                val limb = anchor.limb ?: Limb.entries.firstOrNull { anchor.joint in it.joints || !it.hand && anchor.joint == "toes_${it.side}" }
                limb?.let(::visit)
                out += Step(null, node)
            }
            open.removeAt(open.size - 1)
            done += node
        }
        limbs.forEach { visit(it.limb) }
        scene.pieces.indices.filter(scene::isAttached).forEach { visit(it) }
        return out
    }
}
