package com.estudiosgym.app.domain.anatomy

/**
 * Un giro que cambia durante la animación: la articulación (sin lado, p. ej. `shoulder`, o de un solo lado, `hip_R`) y el eje, del ángulo `fromDeg` (t = 0) a
 * `toDeg` (t = 1). `accompanies` = solo acompaña para que la postura sea natural y no cuenta en el recorrido del movimiento.
 * `late` = va con el cubo de `t`: casi todo el giro ocurre al final.
 */
data class JointRotation(
    val joint: String,
    val axis: String,
    val fromDeg: Float,
    val toDeg: Float,
    val accompanies: Boolean = false,
    val late: Boolean = false,
)

/** Desde dónde se mira la animación de un movimiento. */
enum class MovementView {
    /** De frente o de espalda, hacia el lado donde está el músculo (ver `facingYaw`). */
    FACING,

    /** Desde la derecha del cuerpo (los movimientos hacia delante y hacia atrás). */
    SIDE,

    /** De frente y desde arriba (los giros y los movimientos horizontales). */
    ABOVE,
}

/**
 * Un movimiento del cuerpo como ángulos de articulación. `hold` son los ángulos que se mantienen durante toda
 * la animación (p. ej. el codo a 90° en las rotaciones del hombro) y `move` los que van de `fromDeg` a `toDeg`.
 * `reach` son las articulaciones (sin lado) que deben quedar a la vista al encuadrar (la articulación siguiente,
 * que es la que más se aleja); `view`, desde dónde se ve. Un mismo eje no debe estar en `hold` y en `move`.
 */
class Movement(
    val id: String,
    val hold: List<JointAngle>,
    val move: List<JointRotation>,
    val view: MovementView = MovementView.FACING,
    val reach: List<String> = emptyList(),
)

/**
 * Los ángulos de `movement` en el instante `t` (0 a 1; fuera se recorta y NaN cuenta como 0): `hold` más cada giro
 * de `move` interpolado en línea recta (los `late`, con el cubo de `t`). La suavidad (aceleración y frenado) la pone quien reproduce, no esta función.
 */
fun anglesAt(movement: Movement, t: Float): List<JointAngle> {
    val u = if (t.isNaN()) 0f else t.coerceIn(0f, 1f)
    val out = ArrayList<JointAngle>(movement.hold.size + movement.move.size)
    out.addAll(movement.hold)
    for (r in movement.move) out.add(JointAngle(r.joint, r.axis, r.fromDeg + (r.toDeg - r.fromDeg) * (if (r.late) u * u * u else u)))
    return out
}

/** Las articulaciones de la línea media; las demás existen a los dos lados (`_R` y `_L`). */
private val CENTRE_JOINTS = setOf("root", "lumbar", "thoracic", "neck")

/** Postura con los mismos ángulos a los dos lados: una articulación sin lado se pone en `_R` y en `_L`; las que ya lo llevan, tal cual. */
fun bothSides(angles: List<JointAngle>): BodyPose = BodyPose(
    angles = angles.flatMap { a ->
        if (a.joint in CENTRE_JOINTS || a.joint.endsWith("_R") || a.joint.endsWith("_L")) listOf(a)
        else listOf(a.copy(joint = a.joint + "_R"), a.copy(joint = a.joint + "_L"))
    },
)

/** La postura del cuerpo en el instante `t` de `movement` (ver [anglesAt]): lo que no lleva lado lo hacen los dos. */
fun poseAt(movement: Movement, t: Float): BodyPose = bothSides(anglesAt(movement, t))

/** Lo que dura un ciclo completo de la animación (ida y vuelta, 0 → 1 → 0), en segundos. */
const val MOVEMENT_CYCLE_SECONDS = 2.4f

/**
 * El `t` (0 a 1) de la animación en bucle tras `elapsedSeconds` segundos: sube de 0 a 1 en la primera mitad del ciclo
 * y baja en la segunda, con aceleración y frenado (smoothstep) en cada extremo. Con 0 s vale 0 y con media ciclo, 1.
 */
fun loopT(elapsedSeconds: Float): Float {
    if (!elapsedSeconds.isFinite()) return 0f
    var phase = (elapsedSeconds % MOVEMENT_CYCLE_SECONDS) / MOVEMENT_CYCLE_SECONDS
    if (phase < 0f) phase += 1f
    val triangle = if (phase < 0.5f) 2f * phase else 2f - 2f * phase
    return triangle * triangle * (3f - 2f * triangle)
}

/**
 * El recorrido de cada movimiento en un libro (goniometría típica, en grados), que es el que hacen las animaciones: un
 * `MovementsTest` comprueba que ninguna se queda corta. El del hombro es el del brazo entero (escápula y hombro), el horizontal se cuenta desde el lado y el del
 * tronco, el de los dos tramos de la columna. Para la escápula no hay cifra de libro en grados de este esqueleto: es esquemática.
 */
val BOOK_RANGE_DEG: Map<String, Float> = mapOf(
    "shoulder-flexion" to 180f, "shoulder-extension" to 60f, "shoulder-abduction" to 180f, "shoulder-adduction" to 90f,
    "shoulder-internal-rotation" to 70f, "shoulder-external-rotation" to 90f,
    "shoulder-horizontal-adduction" to 130f, "shoulder-horizontal-abduction" to 45f,
    "scapula-retraction" to 15f, "scapula-protraction" to 20f, "scapula-elevation" to 30f, "scapula-depression" to 15f,
    "elbow-flexion" to 150f, "elbow-extension" to 150f, "wrist-flexion" to 80f, "wrist-extension" to 70f,
    "trunk-flexion" to 80f, "trunk-extension" to 30f, "trunk-lateral-flexion" to 35f, "trunk-rotation" to 45f,
    "hip-flexion" to 120f, "hip-extension" to 30f, "hip-abduction" to 45f, "hip-adduction" to 30f, "hip-external-rotation" to 45f,
    "knee-flexion" to 135f, "knee-extension" to 135f, "ankle-plantarflexion" to 50f,
)

private fun rot(joint: String, axis: String, from: Float, to: Float) = JointRotation(joint, axis, from, to)

/** Un giro que solo acompaña (no cuenta en el recorrido). */
private fun with(joint: String, axis: String, from: Float, to: Float, late: Boolean = false) = JointRotation(joint, axis, from, to, accompanies = true, late)

/**
 * Levantar (o bajar) el brazo de `from` a `to` grados **en total**: un tercio lo pone la escápula y dos el hombro, como en el
 * cuerpo. La escápula baja además un poco, para que el hombro no suba hasta la oreja (como `elevar` en `tools/anatomia/pesos.py`).
 */
private fun raise(axis: String, from: Float, to: Float, shoulderTo: Float = to * 2 / 3) = arrayOf(
    rot("shoulder", axis, from * 2 / 3, shoulderTo), rot("scapula", "uprot", from / 3, to / 3), with("scapula", "elev", -from / 12, -to / 12),
)

private fun movement(
    id: String,
    view: MovementView,
    reach: List<String>,
    vararg move: JointRotation,
    hold: List<JointAngle> = emptyList(),
) = id to Movement(id, hold, move.toList(), view, reach)

/**
 * Los 28 movimientos (claves = [MOVEMENT_IDS]), con el recorrido de [BOOK_RANGE_DEG]. Los signos son los de los ejes del
 * esqueleto: `flex` hacia delante (en la rodilla, talón atrás; en el tobillo, punta abajo), `abd` hacia fuera, `rot` positiva =
 * rotación externa; tronco: `flex` hacia delante, `abd` a la derecha, `rot` hacia la izquierda; escápula: `retr` positiva =
 * retracción, `elev` positiva = elevación, `uprot` = el hombro sube. Las articulaciones van sin lado: [poseAt] mueve los dos (menos en
 * `hip-adduction`, donde las piernas chocarían).
 */
val MOVEMENTS: Map<String, Movement> = linkedMapOf(
    // Con el brazo arriba cuenta hacia dónde apunta (a menos de 10° de la vertical), no la suma exacta de los ángulos: el giro
    // de la escápula va en su plano inclinado y, con el hombro solo en flexión (o solo en abducción), el brazo acababa 40° fuera.
    // Lo corrige el otro eje del hombro, al final. El giro del brazo sobre sí mismo (hacia dentro al subir por delante, hacia
    // fuera al subir por el lado) es el que hace el cuerpo, y así la piel de la axila se retuerce menos.
    movement(
        "shoulder-flexion", MovementView.SIDE, listOf("elbow"), *raise("flex", 0f, 180f),
        with("shoulder", "abd", 0f, 40f, late = true), with("shoulder", "rot", 0f, -60f, late = true),
    ),
    movement("shoulder-extension", MovementView.SIDE, listOf("elbow"), rot("shoulder", "flex", 0f, -60f)),
    movement(
        "shoulder-abduction", MovementView.FACING, listOf("elbow"), *raise("abd", 0f, 180f, shoulderTo = 135f),
        with("shoulder", "flex", 0f, -55f, late = true), with("shoulder", "rot", 0f, 40f, late = true),
    ),
    movement("shoulder-adduction", MovementView.FACING, listOf("elbow"), *raise("abd", 90f, 0f)),
    movement(
        "shoulder-internal-rotation", MovementView.ABOVE, listOf("elbow", "wrist"), rot("shoulder", "rot", 0f, -70f),
        hold = listOf(JointAngle("elbow", "flex", 90f)),
    ),
    movement(
        "shoulder-external-rotation", MovementView.ABOVE, listOf("elbow", "wrist"), rot("shoulder", "rot", 0f, 90f),
        hold = listOf(JointAngle("elbow", "flex", 90f)),
    ),
    // Brazo horizontal (`flex` sostenido; `abd` 0 = al frente, 90 = justo al lado): del lado al frente pasando del centro, y del
    // frente a 45° por detrás de la línea de los hombros.
    movement(
        "shoulder-horizontal-adduction", MovementView.ABOVE, listOf("elbow"), rot("shoulder", "abd", 90f, -40f),
        hold = listOf(JointAngle("shoulder", "flex", 90f)),
    ),
    movement(
        "shoulder-horizontal-abduction", MovementView.ABOVE, listOf("elbow"), rot("shoulder", "abd", 0f, 135f),
        hold = listOf(JointAngle("shoulder", "flex", 90f)),
    ),
    // La retracción se queda en 15°: a los 20° del límite el borde de la escápula asoma por el trapecio.
    movement("scapula-retraction", MovementView.ABOVE, listOf("shoulder"), rot("scapula", "retr", 0f, 15f)),
    movement("scapula-protraction", MovementView.ABOVE, listOf("shoulder"), rot("scapula", "retr", 0f, -20f)),
    // El brazo sigue colgando: sin el segundo giro se separaba del cuerpo lo mismo que sube la escápula.
    movement("scapula-elevation", MovementView.FACING, listOf("shoulder"), rot("scapula", "elev", 0f, 30f), with("shoulder", "abd", 0f, -25f)),
    movement("scapula-depression", MovementView.FACING, listOf("shoulder"), rot("scapula", "elev", 15f, -15f), with("shoulder", "abd", -12f, 12f)),
    movement("elbow-flexion", MovementView.SIDE, listOf("wrist"), rot("elbow", "flex", 0f, 150f)),
    movement("elbow-extension", MovementView.SIDE, listOf("wrist"), rot("elbow", "flex", 150f, 0f)),
    movement("wrist-flexion", MovementView.SIDE, emptyList(), rot("wrist", "flex", 0f, 80f)),
    movement("wrist-extension", MovementView.SIDE, emptyList(), rot("wrist", "flex", 0f, -70f)),
    movement(
        "trunk-flexion", MovementView.SIDE, listOf("shoulder"), rot("lumbar", "flex", 0f, 50f), rot("thoracic", "flex", 0f, 30f),
        with("shoulder", "flex", 0f, 70f), // los brazos cuelgan: pegados al tronco acababan estirados hacia atrás
    ),
    movement("trunk-extension", MovementView.SIDE, listOf("shoulder"), rot("lumbar", "flex", 0f, -15f), rot("thoracic", "flex", 0f, -15f)),
    movement("trunk-lateral-flexion", MovementView.FACING, listOf("shoulder"), rot("lumbar", "abd", 0f, 17.5f), rot("thoracic", "abd", 0f, 17.5f)),
    movement("trunk-rotation", MovementView.ABOVE, listOf("shoulder"), rot("lumbar", "rot", 0f, 10f), rot("thoracic", "rot", 0f, 35f)),
    // La rodilla se dobla con la cadera, como al subirla de verdad (con la pierna recta no se llega).
    movement("hip-flexion", MovementView.SIDE, listOf("knee"), rot("hip", "flex", 0f, 120f), with("knee", "flex", 0f, 90f)),
    movement("hip-extension", MovementView.SIDE, listOf("knee"), rot("hip", "flex", 0f, -30f)),
    movement("hip-abduction", MovementView.FACING, listOf("knee"), rot("hip", "abd", 0f, 45f)),
    // Pasa del centro: la pierna izquierda se queda apartada, como en la camilla, para que la derecha no la atraviese.
    movement(
        "hip-adduction", MovementView.FACING, listOf("knee"), rot("hip_R", "abd", 30f, -30f),
        hold = listOf(JointAngle("hip_L", "abd", 30f)),
    ),
    movement(
        "hip-external-rotation", MovementView.FACING, listOf("knee", "ankle"), rot("hip", "rot", 0f, 45f),
        hold = listOf(JointAngle("knee", "flex", 90f)),
    ),
    movement("knee-flexion", MovementView.SIDE, listOf("ankle"), rot("knee", "flex", 0f, 135f)),
    movement("knee-extension", MovementView.SIDE, listOf("ankle"), rot("knee", "flex", 135f, 0f)),
    movement("ankle-plantarflexion", MovementView.SIDE, emptyList(), rot("ankle", "flex", 0f, 50f)),
)
