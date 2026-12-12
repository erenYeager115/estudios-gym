package com.estudiosgym.app.domain.anatomy

/** Un giro que cambia durante la animación: la articulación y el eje del rig, del ángulo `fromDeg` (t = 0) a `toDeg` (t = 1). */
data class JointRotation(val joint: String, val axis: String, val fromDeg: Float, val toDeg: Float)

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
 * `reach` son las articulaciones (ids del rig) que deben quedar a la vista al encuadrar (la articulación siguiente,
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
 * de `move` interpolado en línea recta. La suavidad (aceleración y frenado) la pone quien reproduce, no esta función.
 */
fun anglesAt(movement: Movement, t: Float): List<JointAngle> {
    val u = if (t.isNaN()) 0f else t.coerceIn(0f, 1f)
    val out = ArrayList<JointAngle>(movement.hold.size + movement.move.size)
    out.addAll(movement.hold)
    for (r in movement.move) out.add(JointAngle(r.joint, r.axis, r.fromDeg + (r.toDeg - r.fromDeg) * u))
    return out
}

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
 * Cuánto se mueve el giro principal de cada movimiento en un libro (goniometría típica, en grados), para saber cuánto
 * se ha recortado. Para flexión y abducción del hombro, flexión de codo, de cadera y de rodilla son las cifras que pedía
 * la tarea (150, 150, 140, 100, 130; un libro de goniometría diría 180 en el hombro, así que el recorte real es mayor).
 * Para la escápula no hay cifra de libro en grados de este esqueleto: se usa la del dibujo esquemático.
 */
val BOOK_RANGE_DEG: Map<String, Float> = mapOf(
    "shoulder-flexion" to 150f, "shoulder-extension" to 60f, "shoulder-abduction" to 150f, "shoulder-adduction" to 90f,
    "shoulder-internal-rotation" to 70f, "shoulder-external-rotation" to 90f,
    "shoulder-horizontal-adduction" to 130f, "shoulder-horizontal-abduction" to 45f,
    "scapula-retraction" to 20f, "scapula-protraction" to 20f, "scapula-elevation" to 15f, "scapula-depression" to 15f,
    "elbow-flexion" to 140f, "elbow-extension" to 140f, "wrist-flexion" to 80f, "wrist-extension" to 70f,
    "trunk-flexion" to 80f, "trunk-extension" to 30f, "trunk-lateral-flexion" to 35f, "trunk-rotation" to 45f,
    "hip-flexion" to 100f, "hip-extension" to 30f, "hip-abduction" to 45f, "hip-adduction" to 30f, "hip-external-rotation" to 45f,
    "knee-flexion" to 130f, "knee-extension" to 130f, "ankle-plantarflexion" to 50f,
)

/** Fracción del rango de libro por debajo de la cual un movimiento tiene que estar en [NARROWED]. */
const val NARROWED_BELOW_FRACTION = 0.6f

/**
 * Un rango de un movimiento más corto que el de un libro porque con el rango entero un músculo se deformaba de forma
 * absurda (una arista fuera de 0,2–3 veces su longitud). `bookDeg` y `usedDeg` son lo que se mueve el giro principal
 * ([BOOK_RANGE_DEG] y `|toDeg − fromDeg|` de `MOVEMENTS`); `measured` lleva las razones medidas con el rango de libro
 * y con el usado. Es documentación comprobada por `MovementsTest` (los números coinciden con los reales y todo movimiento
 * por debajo del 60 % del libro figura aquí). Los rangos son por movimiento y valen para todos los músculos que lo listan.
 */
class NarrowedRange(
    val movement: String,
    val bookDeg: Float,
    val usedDeg: Float,
    val limitedBy: String,
    val measured: String,
    val reason: String,
)

/** Los movimientos con el rango recortado, con el caso que lo obligó y lo medido (arista deformada / original). */
val NARROWED: List<NarrowedRange> = listOf(
    NarrowedRange(
        "shoulder-flexion", 150f, 75f, "DELT_FRONT (y pectoral superior)", "×0,03 con 150° (×0,24 con 75°)",
        "La mezcla lineal del deltoides anterior aplasta las aristas en cuanto el húmero pasa de ~80°.",
    ),
    NarrowedRange(
        "shoulder-abduction", 150f, 80f, "DELT_SIDE (y manguito rotador)", "×0,04 con 150° (×0,22 con 80°)",
        "Igual que la flexión: el deltoides lateral se aplasta por encima de ~85°.",
    ),
    NarrowedRange(
        "shoulder-adduction", 90f, 80f, "CHEST_MID", "×3,17 con 90° (×2,98 con 80°)",
        "El pectoral medio se estira por encima de tres veces con más de ~85° de abducción de partida.",
    ),
    NarrowedRange(
        "shoulder-horizontal-adduction", 130f, 70f, "CHEST_MID (y deltoides anterior)",
        "×0,08–×3,68 con el brazo a 90° de flexión (×0,30–×2,92 con 35° y abd 70° → 0)",
        "El pectoral medio no pasa con más de ~40° de flexión sostenida y el deltoides anterior no pasa con 90°: se sostienen " +
            "35° en vez de 90° y el brazo no queda horizontal (de ~75° a ~40° de elevación). Limitación conocida.",
    ),
    NarrowedRange(
        "elbow-flexion", 140f, 90f, "BICEPS_BRACHII (y braquial)", "×0,05 con 140° (×0,24 con 90°)",
        "El vientre del bíceps se pliega sobre sí mismo con más de ~90°. La extensión del codo (solo el tríceps) conserva 140° → 0.",
    ),
    NarrowedRange(
        "hip-flexion", 100f, 90f, "QUADRICEPS", "×0,16 con 100° (×0,23 con 90°)",
        "El cuádriceps se pliega en la ingle por encima de ~95°.",
    ),
    NarrowedRange(
        "knee-flexion", 130f, 75f, "GASTROCNEMIUS (e isquiotibiales)", "×0,05 con 130° (×0,27 con 75°)",
        "El gemelo (y los isquios, ×0,02 con 120°) se pliegan detrás de la rodilla. La extensión de la rodilla (solo el cuádriceps) conserva 130° → 0.",
    ),
    NarrowedRange(
        "trunk-flexion", 80f, 40f, "OBLIQUES (recto abdominal: ×0,15 con 80°)", "OBLIQUES ×0,04 con 50° y con 80° (×0,22 con 40°)",
        "Los oblicuos se pliegan con más de ~45° de flexión de tronco. El tope de 40° lo puso la puerta, no el gusto.",
    ),
)

private fun rot(joint: String, axis: String, from: Float, to: Float) = JointRotation(joint, axis, from, to)

private fun movement(
    id: String,
    view: MovementView,
    reach: List<String>,
    move: JointRotation,
    hold: List<JointAngle> = emptyList(),
) = id to Movement(id, hold, listOf(move), view, reach)

/**
 * Los 28 movimientos (claves = [MOVEMENT_IDS]). Cuerpo derecho; los signos salen de los ejes del rig
 * (`flex` hacia delante, `abd` hacia fuera, `rot` positiva = rotación externa; tronco: `flex` hacia delante,
 * `abd` a la derecha, `rot` hacia la izquierda; escápula: `retr` positiva = retracción, `elev` positiva = elevación).
 * Los rangos son esquemáticos y, donde el músculo se deformaría de forma absurda, más cortos que los de un libro
 * (ver `NARROWED`). Limitación visual conocida: el gemelo casi no reacciona al tobillo (no hay tendón de Aquiles
 * modelado, la malla acaba antes de la zona que gira), así que su animación de flexión plantar apenas se nota.
 */
val MOVEMENTS: Map<String, Movement> = linkedMapOf(
    movement("shoulder-flexion", MovementView.SIDE, listOf("elbow"), rot("shoulder", "flex", 0f, 75f)),
    movement("shoulder-extension", MovementView.SIDE, listOf("elbow"), rot("shoulder", "flex", 0f, -50f)),
    movement("shoulder-abduction", MovementView.FACING, listOf("elbow"), rot("shoulder", "abd", 0f, 80f)),
    movement("shoulder-adduction", MovementView.FACING, listOf("elbow"), rot("shoulder", "abd", 80f, 0f)),
    movement(
        "shoulder-internal-rotation", MovementView.ABOVE, listOf("elbow", "wrist"), rot("shoulder", "rot", 0f, -70f),
        hold = listOf(JointAngle("elbow", "flex", 90f)),
    ),
    movement(
        "shoulder-external-rotation", MovementView.ABOVE, listOf("elbow", "wrist"), rot("shoulder", "rot", 0f, 70f),
        hold = listOf(JointAngle("elbow", "flex", 90f)),
    ),
    // Brazo levantado (`flex` sostenido): `abd` lo lleva del lado al frente y al revés. La aducción sostiene solo 35°
    // (el pectoral medio se deforma de forma absurda con más); la abducción, que es del deltoides posterior, sí llega a 90°.
    movement(
        "shoulder-horizontal-adduction", MovementView.ABOVE, listOf("elbow"), rot("shoulder", "abd", 70f, 0f),
        hold = listOf(JointAngle("shoulder", "flex", 35f)),
    ),
    movement(
        "shoulder-horizontal-abduction", MovementView.ABOVE, listOf("elbow"), rot("shoulder", "abd", 0f, 90f),
        hold = listOf(JointAngle("shoulder", "flex", 90f)),
    ),
    movement("scapula-retraction", MovementView.ABOVE, listOf("shoulder"), rot("scapula", "retr", 0f, 20f)),
    movement("scapula-protraction", MovementView.ABOVE, listOf("shoulder"), rot("scapula", "retr", 0f, -20f)),
    movement("scapula-elevation", MovementView.FACING, listOf("shoulder"), rot("scapula", "elev", 0f, 15f)),
    movement("scapula-depression", MovementView.FACING, listOf("shoulder"), rot("scapula", "elev", 15f, 0f)),
    movement("elbow-flexion", MovementView.SIDE, listOf("wrist"), rot("elbow", "flex", 0f, 90f)),
    movement("elbow-extension", MovementView.SIDE, listOf("wrist"), rot("elbow", "flex", 140f, 0f)),
    movement("wrist-flexion", MovementView.SIDE, emptyList(), rot("wrist", "flex", 0f, 70f)),
    movement("wrist-extension", MovementView.SIDE, emptyList(), rot("wrist", "flex", 0f, -60f)),
    movement("trunk-flexion", MovementView.SIDE, listOf("shoulder"), rot("lumbar", "flex", 0f, 40f)),
    movement("trunk-extension", MovementView.SIDE, listOf("shoulder"), rot("lumbar", "flex", 0f, -25f)),
    movement("trunk-lateral-flexion", MovementView.FACING, listOf("shoulder"), rot("lumbar", "abd", 0f, 30f)),
    movement("trunk-rotation", MovementView.ABOVE, listOf("shoulder"), rot("lumbar", "rot", 0f, 40f)),
    movement("hip-flexion", MovementView.SIDE, listOf("knee"), rot("hip", "flex", 0f, 90f)),
    movement("hip-extension", MovementView.SIDE, listOf("knee"), rot("hip", "flex", 0f, -20f)),
    movement("hip-abduction", MovementView.FACING, listOf("knee"), rot("hip", "abd", 0f, 45f)),
    movement("hip-adduction", MovementView.FACING, listOf("knee"), rot("hip", "abd", 30f, 0f)),
    movement(
        "hip-external-rotation", MovementView.FACING, listOf("knee", "ankle"), rot("hip", "rot", 0f, 40f),
        hold = listOf(JointAngle("knee", "flex", 90f)),
    ),
    movement("knee-flexion", MovementView.SIDE, listOf("ankle"), rot("knee", "flex", 0f, 75f)),
    movement("knee-extension", MovementView.SIDE, listOf("ankle"), rot("knee", "flex", 130f, 0f)),
    movement("ankle-plantarflexion", MovementView.SIDE, emptyList(), rot("ankle", "flex", 0f, 40f)),
)
