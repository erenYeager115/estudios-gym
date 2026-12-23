package com.estudiosgym.app.domain.anatomy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val DEG = 180 / PI

/**
 * Cinemática inversa de dos huesos sin límites ni ejes: `root → mid → end` (dónde están ahora) para que `end` llegue a `target`
 * y `mid` salga hacia la dirección `pole`. Devuelve los giros `(a, b)` tales que `mid' = root + a·(mid − root)` y
 * `end' = mid' + a·b·(end − mid)`. Si no llega, los huesos quedan estirados (o plegados) hacia el objetivo; nunca da NaN.
 *
 * Es la geometría pura; el cuerpo usa [LimbSolver], que además respeta los ejes y límites de cada articulación.
 */
fun solveTwoBone(root: Vec3, mid: Vec3, end: Vec3, target: Vec3, pole: Vec3): Pair<Quat, Quat> {
    fun minus(a: Vec3, b: Vec3) = doubleArrayOf(a.x.toDouble() - b.x, a.y.toDouble() - b.y, a.z.toDouble() - b.z)
    val upper = minus(mid, root)
    val lower = minus(end, mid)
    val upperLength = normalize(upper)
    val lowerLength = normalize(lower)
    if (upperLength < 1e-6 || lowerLength < 1e-6) return Quat.IDENTITY to Quat.IDENTITY
    val line = minus(target, root)
    val distance = normalize(line)
    if (distance < 1e-6) upper.copyInto(line)
    val reach = distance.coerceIn(abs(upperLength - lowerLength) + 1e-6, upperLength + lowerLength)
    // Hacia dónde sale `mid`: el polo sin su parte a lo largo de la recta o, si no la tiene, el lado por el que ya sale.
    val side = pole.toArray()
    normalize(side)
    if (!removeAlong(side, line)) {
        upper.copyInto(side)
        if (!removeAlong(side, line)) anyPerpendicular(line, side)
    }
    val c = ((upperLength * upperLength + reach * reach - lowerLength * lowerLength) / (2 * upperLength * reach)).coerceIn(-1.0, 1.0)
    val s = sqrt(1 - c * c)
    val newUpper = DoubleArray(3) { line[it] * c + side[it] * s }
    val newLower = DoubleArray(3) { line[it] * reach - newUpper[it] * upperLength }
    normalize(newLower)
    val a = between(upper, newUpper, side)
    val back = Quat(-a.x, -a.y, -a.z, a.w).rotate(Vec3(newLower[0].toFloat(), newLower[1].toFloat(), newLower[2].toFloat())).toArray()
    normalize(back)
    return a to between(lower, back, side)
}

/** Quita a `v` su parte a lo largo del unitario `line` y lo normaliza; falso si no queda casi nada. */
private fun removeAlong(v: DoubleArray, line: DoubleArray): Boolean {
    val d = dot(v, line)
    for (k in 0..2) v[k] -= d * line[k]
    return normalize(v) > MIN_POLE
}

private const val MIN_POLE = 0.02

private fun anyPerpendicular(line: DoubleArray, out: DoubleArray) {
    out[0] = 0.0; out[1] = 0.0; out[2] = 0.0
    out[if (abs(line[2]) < 0.9) 2 else 0] = 1.0
    removeAlong(out, line)
}

/** Giro más corto entre dos unitarios; si son opuestos, media vuelta alrededor de algo perpendicular (mejor `hint`). */
private fun between(from: DoubleArray, to: DoubleArray, hint: DoubleArray): Quat {
    val axis = cross(from, to)
    val s = normalize(axis)
    val c = dot(from, to)
    if (s < 1e-6 && c < 0) {
        hint.copyInto(axis)
        if (!removeAlong(axis, from)) anyPerpendicular(from, axis)
    }
    return Quat.about(Vec3(axis[0].toFloat(), axis[1].toFloat(), axis[2].toFloat()), (atan2(s, c) * DEG).toFloat())
}

/**
 * Cómo de bien se ha podido fijar un miembro: `residualMm` es lo que le falta al punto de contacto para llegar al objetivo,
 * `orientationErrorDeg` lo que la mano o el pie se apartan de la orientación pedida y `swivelDeg` lo que el codo o la rodilla
 * han tenido que girar desde el polo para respetar los límites. Ningún límite se rompe nunca.
 */
data class LimbResult(val limb: Limb, val residualMm: Float, val orientationErrorDeg: Float, val swivelDeg: Float)

/**
 * Qué orienta la mano o el pie. `GRIP`: el pulgar apunta a lo largo de la barra. `FLAT`: la palma (con los dedos hacia un
 * lado dado) o la planta (con la punta hacia un lado dado o hacia donde dobla la rodilla), contra una superficie. `NONE`: la muñeca, el antebrazo y el tobillo quedan como digan los ángulos.
 */
internal enum class Orient { NONE, GRIP, FLAT }

/**
 * Cinemática inversa de un brazo (hombro, codo, antebrazo y muñeca) o una pierna (cadera, rodilla y tobillo), dada en los
 * ángulos de cada eje en el orden de [AXIS_ORDER]. Trabaja sobre `body`: el tronco y el omóplato tienen que estar al día.
 *
 * **Prioridades:** límites › que el punto de contacto llegue › orientación del agarre › polo. No depende del cuadro anterior: la
 * misma entrada da siempre la misma postura, así que se puede ir a cualquier instante.
 *
 * **Cómo:** el codo sale de la distancia y el hombro de la dirección y del polo, exactos. Como el contacto no está en la
 * muñeca y su sitio depende de la orientación, se repite corrigiendo lo que falte (converge en pocas vueltas). Si con ese
 * polo el hombro o el agarre se salen de sus límites, se busca el giro del codo más pequeño que lo arregle; y si aun así no
 * llega, se acerca por mínimos cuadrados dentro de los límites, primero desde ahí y después desde otros giros del codo.
 */
internal class LimbSolver(private val body: BodyState, val limb: Limb, contact: String) {
    // Ejes: 0-2 flex, abd y rot de hombro o cadera; 3 codo o rodilla; 4 pronación; 5-6 los dos de muñeca o tobillo; 7 el giro del tobillo.
    private val slot = IntArray(AXES) { -1 }
    private val axis = Array(AXES) { DoubleArray(3) }
    private val center = Array(AXES) { DoubleArray(3) }
    private val lo = DoubleArray(AXES)
    private val hi = DoubleArray(AXES)
    private val ang = DoubleArray(AXES)
    private val best = DoubleArray(AXES)
    private val parent: Int
    private val trunk: Int
    private val chain: IntArray
    private val below: IntArray
    private val contactRest = Contacts.rest(body.skeleton, limb, contact)
    private val frame = EndFrame(body.skeleton, limb)
    private val grips = limb.hand && contact == "grip"

    /** El último eje que mueve el contacto: el de la rodilla si está en la pierna. */
    private val lastAxis = if (contact in Contacts.SHANK) 3 else AXES - 1

    /** Diámetro (mm) de lo que agarra la mano: el centro del mango se separa de la palma lo que mide su radio. */
    var handleMm = HandGrip.BAR_MM
        set(value) {
            if (grips) for (k in 0..2) contactRest[k] += frame.second[k] * (value - field) / 2
            field = value
        }

    // Base ortonormal del hombro: flex, abd y flex × abd (que es rot).
    private val fx: DoubleArray
    private val fy: DoubleArray
    private val fz: DoubleArray

    var residualMm = 0f; private set
    var orientationErrorDeg = 0f; private set
    var swivelDeg = 0f; private set

    init {
        val s = body.skeleton
        val ids = limb.joints
        chain = IntArray(ids.size) { s.requireJoint(ids[it]) }
        val names = if (limb.hand) listOf(0 to "flex", 0 to "abd", 0 to "rot", 1 to "flex", 2 to "pron", 3 to "flex", 3 to "abd")
        else listOf(0 to "flex", 0 to "abd", 0 to "rot", 1 to "flex", null, 2 to "flex", 2 to "inv", 2 to "rot")
        names.forEachIndexed { k, pair ->
            if (pair == null) return@forEachIndexed
            val (j, name) = pair
            slot[k] = body.slot(ids[j], name)
            require(slot[k] >= 0) { "la articulación «${ids[j]}» no tiene el eje «$name»" }
            val i = chain[j]
            val at = 3 * s.axisNames[i].indexOf(name)
            for (c in 0..2) axis[k][c] = s.axisVectors[i][at + c]
            s.joints[i].center.toArray().copyInto(center[k])
            val range = s.joints[i].limits.getValue(name)
            lo[k] = range.start.toDouble(); hi[k] = range.endInclusive.toDouble()
        }
        // Todo lo que se mueve con el miembro, también los dedos del pie; los padres van antes.
        val moved = LinkedHashSet<Int>().apply { add(chain[0]) }
        for (i in s.joints.indices) if (s.parents[i] in moved) moved += i
        below = moved.toIntArray()
        parent = s.parents[chain[0]]
        trunk = s.requireJoint(if (limb.hand) "thoracic" else "root")
        fx = axis[0].copyOf()
        fy = axis[1].copyOf().also { removeAlong(it, fx) }
        fz = cross(fx, fy)
        require(dot(fz, axis[2]) > 0.9) { "los ejes de «${ids[0]}» no son flex, abd y rot perpendiculares" }
    }

    /** Hacia dónde sale el codo o la rodilla si el clip no lo dice: codo abajo, atrás y algo afuera; rodilla hacia delante. */
    fun defaultPole(out: DoubleArray) {
        out[0] = if (limb.hand) (if (limb.side == "R") -0.5 else 0.5) else 0.0
        out[1] = if (limb.hand) 0.3 else -1.0
        out[2] = if (limb.hand) -0.7 else 0.0
        body.world[trunk].turn(out, out)
    }

    /** Dedos hacia la cabeza y, con el tronco vertical, hacia delante. */
    private fun defaultFingers(out: DoubleArray) {
        out[0] = 0.0; out[1] = -0.6; out[2] = 1.0
        body.world[trunk].turn(out, out)
    }

    private val goal = DoubleArray(3)
    private val hint = DoubleArray(3)
    private val aim = DoubleArray(3)
    private val thumb = DoubleArray(3)
    private val toes = DoubleArray(3)
    private var toesGiven = false
    private val wrist = DoubleArray(3)
    private val point = DoubleArray(3)
    private var orient = Orient.NONE
    private var searched = false
    private var swivel = 0.0

    /**
     * Todo en el mundo. `aim` (hace falta si `orient` no es `NONE`) es hacia dónde va el pulgar en `GRIP`, y en `FLAT`, la palma o
     * el empeine; `fingers`, hacia dónde van los dedos de una mano plana (nulo = [defaultFingers]) o la punta de un pie plano
     * (nulo = hacia donde dobla la rodilla). El resultado queda aquí hasta que se llame a [write].
     */
    fun solve(target: DoubleArray, pole: DoubleArray, orient: Orient, aim: DoubleArray?, fingers: DoubleArray?) {
        val base = body.world[parent]
        base.undo(target, goal)
        base.undoTurn(pole, hint)
        normalize(hint)
        this.orient = orient
        if (orient != Orient.NONE) {
            base.undoTurn(aim!!, this.aim)
            normalize(this.aim)
            if (limb.hand && orient == Orient.FLAT) {
                if (fingers == null) defaultFingers(thumb) else fingers.copyInto(thumb)
                base.undoTurn(thumb, thumb)
                if (!removeAlong(thumb, this.aim)) anyPerpendicular(this.aim, thumb)
                // pulgar = dedos × palma en la mano derecha, y al revés en la izquierda
                cross(thumb, this.aim, thumb)
                if (limb.side == "L") for (k in 0..2) thumb[k] = -thumb[k]
            }
        }
        toesGiven = !limb.hand && fingers != null
        if (toesGiven) base.undoTurn(fingers!!, toes)
        for (k in 0 until AXES) ang[k] = if (slot[k] < 0) 0.0 else body.angles[slot[k]]
        searched = false
        swivel = 0.0
        goal.copyInto(wrist)
        var gap = Double.MAX_VALUE
        var bestSwivel = 0.0
        for (turn in 0 until MAX_TURNS) {
            reach(turn < SWIVEL_TURNS)
            contactPoint(point)
            val e = distanceToGoal(point)
            if (e < gap) {
                gap = e
                ang.copyInto(best)
                bestSwivel = swivel
            }
            if (e < CLOSE_ENOUGH) break
            for (k in 0..2) wrist[k] += goal[k] - point[k]
        }
        best.copyInto(ang)
        if (gap > POLISH_ABOVE) {
            gap = approach(gap)
            // Con el brazo estirado del todo es que está lejos: por otro lado tampoco llegaría.
            if (gap > POLISH_ABOVE && ang[3] > lo[3] + 1) gap = otherStarts(gap, bestSwivel)?.let { bestSwivel = swivel; it } ?: gap
        }
        residualMm = gap.toFloat()
        swivelDeg = bestSwivel.toFloat()
        orientationErrorDeg = orientationError().toFloat()
    }

    /** Pasa el resultado a `body` y pone al día sus articulaciones; con `weight` < 1, a medias con los ángulos que ya tenía. */
    fun write(weight: Double) {
        for (k in 0 until AXES) if (slot[k] >= 0) {
            val keyed = body.angles[slot[k]]
            body.angles[slot[k]] = keyed + (ang[k] - keyed) * weight
        }
        for (i in below) body.update(i)
    }

    // --- Codo y hombro ---

    private val v = DoubleArray(3)
    private val u = DoubleArray(3)
    private val w = DoubleArray(3)
    private val line = DoubleArray(3)
    private val restLine = DoubleArray(3)
    private val restHinge = DoubleArray(3)
    private val restSide = DoubleArray(3)
    private val newHinge = DoubleArray(3)
    private val newSide = DoubleArray(3)
    private val turnedHinge = DoubleArray(3)
    private val turnedSide = DoubleArray(3)

    /** Pone los ángulos para que la articulación de la punta (muñeca, tobillo) llegue a [wrist], que se recorta a lo alcanzable. Sin `search`, deja el giro del codo como está. */
    private fun reach(search: Boolean) {
        val shoulder = center[0]
        val elbow = center[3]
        // La muñeca con el codo a 0: la pronación la mueve un poco.
        center[5].copyInto(w)
        if (slot[4] >= 0) turnPoint(w, 4, ang[4])
        for (k in 0..2) { v[k] = w[k] - elbow[k]; u[k] = shoulder[k] - elbow[k] }
        // |giro(v) − u|² = sum + 2·h·cos(ángulo − straight): `straight` es el codo estirado del todo.
        val hinge = axis[3]
        val along = dot(hinge, v)
        val c0 = dot(u, hinge) * along
        val p = dot(u, v) - c0
        cross(hinge, v, point)
        val q = dot(u, point)
        val h = hypot(p, q)
        val straight = wrap(atan2(q, p) * DEG + 180, 0.0)
        val sum = dot(v, v) + dot(u, u) - 2 * c0
        fun distance(deg: Double) = sqrt(maxOf(0.0, sum + 2 * h * cos((deg - straight) / DEG)))
        val open = straight.coerceIn(lo[3], hi[3])
        val far = distance(open)
        val near = distance(hi[3])
        for (k in 0..2) line[k] = wrist[k] - shoulder[k]
        var d = normalize(line)
        if (d < 1e-6) for (k in 0..2) line[k] = -fz[k]
        d = d.coerceIn(minOf(near, far), far)
        for (k in 0..2) wrist[k] = shoulder[k] + line[k] * d
        val bend = acos(((d * d - sum) / (2 * h)).coerceIn(-1.0, 1.0)) * DEG
        ang[3] = (straight + bend).coerceIn(open, hi[3])

        // Plano del codo en reposo, con el codo ya doblado: la recta, el eje del codo y la perpendicular.
        turnPoint(w, 3, ang[3])
        for (k in 0..2) restLine[k] = w[k] - shoulder[k]
        normalize(restLine)
        hinge.copyInto(restHinge)
        removeAlong(restHinge, restLine)
        cross(restLine, restHinge, restSide)
        // Y dónde tiene que quedar: el codo sale hacia el polo si su eje es polo × recta.
        hint.copyInto(newSide)
        if (removeAlong(newSide, line)) {
            cross(newSide, line, newHinge)
        } else {
            restHinge.copyInto(newHinge)
            if (!removeAlong(newHinge, line)) anyPerpendicular(line, newHinge)
        }
        cross(line, newHinge, newSide)

        if (search) swivel = when {
            attempt(0.0) <= GOOD_ENOUGH_DEG -> 0.0
            !searched -> searchAll()
            // Si cerca del de antes ya no hay ninguno que valga para el hombro, se busca otra vez en toda la vuelta.
            else -> refine(swivel).let { if (attempt(it) < SHOULDER_WEIGHT) it else searchAll() }
        }
        attempt(swivel)
    }

    private fun searchAll(): Double {
        searched = true
        var bestDeg = 0.0
        var bestCost = Double.MAX_VALUE
        var deg = -180.0
        while (deg < 180) {
            val cost = attempt(deg)
            if (cost < bestCost) { bestCost = cost; bestDeg = deg }
            deg += SEARCH_STEP
        }
        return refine(bestDeg)
    }

    /** Sección áurea alrededor de `around`. */
    private fun refine(around: Double): Double {
        var a = around - SEARCH_STEP
        var b = around + SEARCH_STEP
        var x = b - GOLDEN * (b - a); var y = a + GOLDEN * (b - a)
        var fa = attempt(x); var fb = attempt(y)
        repeat(REFINE_STEPS) {
            if (fa < fb) { b = y; y = x; fb = fa; x = b - GOLDEN * (b - a); fa = attempt(x) }
            else { a = x; x = y; fa = fb; y = a + GOLDEN * (b - a); fb = attempt(y) }
        }
        return if (fa < fb) x else y
    }

    /**
     * Ángulos (ya dentro de límites) con el codo girado `deg` desde el polo. Devuelve lo malo que es: sobre todo lo que se
     * sale el hombro, después el agarre y después lo que se aparta del polo.
     */
    private fun attempt(deg: Double): Double {
        val c = cos(deg / DEG); val s = sin(deg / DEG)
        for (k in 0..2) {
            turnedHinge[k] = newHinge[k] * c + newSide[k] * s
            turnedSide[k] = newSide[k] * c - newHinge[k] * s
        }
        // Giro que lleva (restLine, restHinge, restSide) a (line, turnedHinge, turnedSide), en la base flex, abd, rot.
        val m02 = turned(fx, fz); val m12 = turned(fy, fz); val m22 = turned(fz, fz)
        val m01 = turned(fx, fy); val m00 = turned(fx, fx)
        // R = Rx(flex)·Ry(abd)·Rz(rot), y su otra solución.
        val abd: Double; val flex: Double; val rot: Double
        if (hypot(m00, m01) > 1e-7) {
            abd = asin(m02.coerceIn(-1.0, 1.0)) * DEG
            flex = atan2(-m12, m22) * DEG
            rot = atan2(-m01, m00) * DEG
        } else {
            // abd = ±90 justos: solo cuenta la suma (o la resta) de los otros dos.
            abd = if (m02 > 0) 90.0 else -90.0
            rot = 0.0
            flex = atan2(turned(fz, fy), turned(fy, fy)) * DEG
        }
        val one = outsideBall(flex, abd, rot)
        val two = outsideBall(flex + 180, 180 - abd, rot + 180)
        // Con los límites de verdad nunca valen las dos; si pasara, la de menos giro.
        val first = if (abs(one - two) > 1e-6) one < two else abs(flex) + abs(abd) + abs(rot) <= 270
        ang[0] = inside(if (first) flex else flex + 180, 0)
        ang[1] = inside(if (first) abd else 180 - abd, 1)
        ang[2] = inside(if (first) rot else rot + 180, 2)
        if (ang[0] > FOLD && ang[1] > FOLD) ang[if (ang[0] < ang[1]) 0 else 1] = FOLD
        val missed = orientEnd()
        val cost = SHOULDER_WEIGHT * minOf(one, two) + if (orient == Orient.GRIP) GRIP_WEIGHT * missed else 0.0
        return cost + deg * deg / SWIVEL_SOFTNESS
    }

    /**
     * Lo que se salen los tres ejes del hombro o la cadera. Flexión y abducción pasadas las dos de 90° caben cada una en sus
     * límites, pero son otra forma de escribir una rotación imposible (180, 167, −65 es 0, 13, 115), así que tampoco valen.
     */
    private fun outsideBall(flex: Double, abd: Double, rot: Double): Double {
        val folded = minOf(inside(flex, 0), inside(abd, 1)) - FOLD
        return outside(flex, 0) + outside(abd, 1) + outside(rot, 2) + maxOf(0.0, folded)
    }

    /** `a · R·b`, con R el giro buscado. */
    private fun turned(a: DoubleArray, b: DoubleArray) =
        dot(a, line) * dot(restLine, b) + dot(a, turnedHinge) * dot(restHinge, b) + dot(a, turnedSide) * dot(restSide, b)

    // --- Orientación de la mano o el pie ---

    private val want = DoubleArray(3)
    private val part = DoubleArray(3)
    private val vec = DoubleArray(3)
    private val pre = DoubleArray(3)
    private val tmp = DoubleArray(3)

    /** Pone pronación y muñeca (o tobillo) para la orientación pedida. Devuelve los grados que faltan por los límites. */
    private fun orientEnd(): Double {
        if (orient == Orient.NONE) return 0.0
        if (!limb.hand) {
            orientFoot()
            return 0.0
        }
        if (orient == Orient.GRIP) {
            ang[5] = body.angles[slot[5]].coerceIn(lo[5], hi[5])
            toForearm(aim)
            return cone(4, 5, 6, frame.first)
        }
        ang[5] = 0.0
        repeat(FLAT_TURNS) {
            toForearm(thumb)
            cone(4, 5, 6, frame.first)
            // Y la muñeca, la mejor flexión para que la palma mire a la superficie.
            toForearm(aim)
            turnVector(want, 4, -ang[4])
            frame.second.copyInto(part)
            turnVector(part, 6, ang[6])
            ang[5] = inside(bestTurn(5, part, want), 5)
        }
        return 0.0
    }

    private val sole = DoubleArray(3)
    private val ahead = DoubleArray(3)

    /**
     * La planta contra la superficie con flexión e inversión, y la punta hacia su sitio con el giro. El eje del giro es casi la normal
     * de la planta, así que apenas se estorban y con unas vueltas basta.
     */
    private fun orientFoot() {
        ang[7] = 0.0
        for (turn in 0 until FOOT_TURNS) {
            toForearm(aim)
            frame.third.copyInto(sole)
            turnVector(sole, 7, ang[7])
            cone(5, -1, 6, sole)
            // Delante de la rodilla = su eje × arriba. Si no, la dirección pedida, en el plano de la planta.
            if (toesGiven) {
                want.copyInto(sole)
                toForearm(toes)
                want.copyInto(ahead)
                if (!removeAlong(ahead, sole)) return
            } else {
                cross(axis[3], want, ahead)
                if (normalize(ahead) < MIN_POLE) return
            }
            turnVector(ahead, 5, -ang[5])
            turnVector(ahead, 6, -ang[6])
            ang[7] = inside(bestTurn(7, frame.second, ahead), 7)
        }
    }

    /** `d` (en el sistema del padre) visto desde el segmento de debajo del codo o la rodilla, en [want]. */
    private fun toForearm(d: DoubleArray) {
        d.copyInto(want)
        for (k in 0..3) turnVector(want, k, -ang[k])
    }

    /** Ángulos de los ejes `outer` e `inner` (con `fixed` en medio, ya puesto) para que `from` acabe en [want]. */
    private fun cone(outer: Int, fixed: Int, inner: Int, from: DoubleArray): Double {
        axis[outer].copyInto(pre)
        if (fixed >= 0) turnVector(pre, fixed, -ang[fixed])
        val k = axis[inner]
        val c0 = dot(pre, k) * dot(k, from)
        val p = dot(pre, from) - c0
        cross(k, from, tmp)
        val q = dot(pre, tmp)
        val h = hypot(p, q)
        if (h < 1e-9) return 0.0
        val mid = atan2(q, p) * DEG
        val open = acos(((dot(axis[outer], want) - c0) / h).coerceIn(-1.0, 1.0)) * DEG
        val a = outerFor(outer, fixed, inner, from, mid + open)
        val b = outerFor(outer, fixed, inner, from, mid - open)
        val y = if (abs(a - b) > GOOD_ENOUGH_DEG) (if (a < b) mid + open else mid - open)
        else if (abs(wrap(mid + open, 0.0)) < abs(wrap(mid - open, 0.0))) mid + open else mid - open
        return outerFor(outer, fixed, inner, from, y)
    }

    /** Pone `inner` a `deg` y `outer` en consecuencia, dentro de límites; devuelve los grados que faltan. */
    private fun outerFor(outer: Int, fixed: Int, inner: Int, from: DoubleArray, deg: Double): Double {
        ang[inner] = inside(deg, inner)
        from.copyInto(vec)
        turnVector(vec, inner, ang[inner])
        if (fixed >= 0) turnVector(vec, fixed, ang[fixed])
        ang[outer] = inside(bestTurn(outer, vec, want), outer)
        turnVector(vec, outer, ang[outer])
        return angle(vec, want)
    }

    /** Giro alrededor del eje `k` que más acerca `from` a `to`. */
    private fun bestTurn(k: Int, from: DoubleArray, to: DoubleArray): Double {
        val e = axis[k]
        cross(e, from, tmp)
        return atan2(dot(to, tmp), dot(to, from) - dot(to, e) * dot(e, from)) * DEG
    }

    /** Grados entre dos unitarios. */
    private fun angle(a: DoubleArray, b: DoubleArray): Double {
        cross(a, b, tmp)
        return atan2(sqrt(dot(tmp, tmp)), dot(a, b)) * DEG
    }

    private fun orientationError(): Double {
        if (orient == Orient.NONE) return 0.0
        (if (!limb.hand) frame.third else if (orient == Orient.GRIP) frame.first else frame.second).copyInto(vec)
        for (k in AXES - 1 downTo 0) turnVector(vec, k, ang[k])
        return angle(vec, aim)
    }

    // --- Último recurso ---

    private val columns = Array(4) { DoubleArray(3) }
    private val step = DoubleArray(4)
    private val kept = DoubleArray(AXES)
    private val start = DoubleArray(AXES)
    private val free = BooleanArray(4)
    private val rows = Array(3) { DoubleArray(3) }

    /**
     * Prueba con el codo cada vez más apartado del polo, por si [approach] se quedó atascado contra un límite (pasa sobre todo
     * con la abducción cerca de 90°, donde flexión y rotación se confunden). Nulo si nada mejora; los ángulos quedan en el mejor.
     */
    private fun otherStarts(gap: Double, from: Double): Double? {
        var least = gap
        var found: Double? = null
        ang.copyInto(start)
        for (k in 1..OTHER_STARTS) {
            val deg = wrap(from + (if (k % 2 == 0) -1 else 1) * (k + 1) / 2 * START_STEP, 0.0)
            goal.copyInto(wrist)
            swivel = deg
            reach(false)
            contactPoint(point)
            val g = approach(distanceToGoal(point))
            if (g < least) {
                least = g
                found = deg
                ang.copyInto(start)
            }
            if (least < POLISH_ABOVE) break
        }
        start.copyInto(ang)
        swivel = found ?: return null
        return least
    }

    /** Acerca el contacto moviendo hombro y codo y vuelve a orientar la mano o el pie, unas cuantas veces; nunca lo aleja. */
    private fun approach(from: Double): Double {
        var gap = polish(from)
        if (orient == Orient.NONE) return gap
        for (round in 0 until ORIENT_ROUNDS) {
            ang.copyInto(best)
            orientEnd()
            contactPoint(point)
            val now = polish(distanceToGoal(point))
            if (now > maxOf(gap, CLOSE_ENOUGH)) {
                best.copyInto(ang)
                break
            }
            gap = now
        }
        return gap
    }

    /** Mínimos cuadrados amortiguados sobre hombro y codo, sin salir de los límites; nunca aleja el contacto. */
    private fun polish(from: Double): Double {
        var gap = from
        var damping = 1e3
        for (turn in 0 until POLISH_TURNS) {
            if (gap < CLOSE_ENOUGH || damping > 1e9) break
            contactPoint(point)
            for (k in 0..3) {
                // Hacia dónde va el contacto por cada radián de este eje.
                axis[k].copyInto(u)
                center[k].copyInto(w)
                for (j in k - 1 downTo 0) { turnVector(u, j, ang[j]); turnPoint(w, j, ang[j]) }
                for (c in 0..2) v[c] = point[c] - w[c]
                cross(u, v, columns[k])
                free[k] = true
            }
            for (c in 0..2) v[c] = goal[c] - point[c]
            // Los ejes que ya están en su tope y empujan hacia fuera no cuentan.
            do {
                stepTowards(v, damping)
                var stuck = false
                for (k in 0..3) if (free[k] && (step[k] > 0 && ang[k] >= hi[k] - 1e-9 || step[k] < 0 && ang[k] <= lo[k] + 1e-9)) {
                    free[k] = false
                    stuck = true
                }
            } while (stuck)
            ang.copyInto(kept)
            for (k in 0..3) ang[k] = (ang[k] + step[k]).coerceIn(lo[k], hi[k])
            if (ang[0] > FOLD && ang[1] > FOLD) ang[if (ang[0] < ang[1]) 0 else 1] = FOLD
            contactPoint(point)
            val now = distanceToGoal(point)
            if (now < gap) {
                val gained = gap - now
                gap = now
                damping = maxOf(damping / 5, 1e-2)
                if (gained < 1e-4 && damping <= 1) break
            } else {
                kept.copyInto(ang)
                damping *= 5
            }
        }
        return gap
    }

    /** Grados de cada eje libre para avanzar `e`: Jᵀ·(J·Jᵀ + amortiguación)⁻¹·e. */
    private fun stepTowards(e: DoubleArray, damping: Double) {
        for (i in 0..2) for (j in 0..2) {
            var sum = if (i == j) damping else 0.0
            for (k in 0..3) if (free[k]) sum += columns[k][i] * columns[k][j]
            rows[i][j] = sum
        }
        cross(rows[1], rows[2], u)
        val det = dot(rows[0], u)
        for (i in 0..2) w[i] = u[i] * e[0]
        cross(rows[2], rows[0], u)
        for (i in 0..2) w[i] += u[i] * e[1]
        cross(rows[0], rows[1], u)
        for (i in 0..2) w[i] = (w[i] + u[i] * e[2]) / det
        for (k in 0..3) step[k] = if (free[k]) dot(columns[k], w) * DEG else 0.0
    }

    private fun contactPoint(out: DoubleArray) {
        contactRest.copyInto(out)
        for (k in lastAxis downTo 0) turnPoint(out, k, ang[k])
    }

    private fun distanceToGoal(p: DoubleArray): Double {
        val x = p[0] - goal[0]; val y = p[1] - goal[1]; val z = p[2] - goal[2]
        return sqrt(x * x + y * y + z * z)
    }

    // --- Utilidades ---

    private fun turnPoint(p: DoubleArray, k: Int, deg: Double) {
        if (deg == 0.0) return
        val c = center[k]
        for (i in 0..2) p[i] -= c[i]
        turnVector(p, k, deg)
        for (i in 0..2) p[i] += c[i]
    }

    private fun turnVector(p: DoubleArray, k: Int, deg: Double) {
        if (deg == 0.0) return
        val e = axis[k]
        val c = cos(deg / DEG); val s = sin(deg / DEG)
        val d = dot(e, p) * (1 - c)
        val x = p[0] * c + (e[1] * p[2] - e[2] * p[1]) * s + e[0] * d
        val y = p[1] * c + (e[2] * p[0] - e[0] * p[2]) * s + e[1] * d
        val z = p[2] * c + (e[0] * p[1] - e[1] * p[0]) * s + e[2] * d
        p[0] = x; p[1] = y; p[2] = z
    }

    /** `deg` más o menos vueltas enteras, a menos de media vuelta de `middle`. */
    private fun wrap(deg: Double, middle: Double): Double {
        val d = (deg - middle) % 360
        return middle + if (d > 180) d - 360 else if (d <= -180) d + 360 else d
    }

    private fun outside(deg: Double, k: Int): Double {
        val a = wrap(deg, (lo[k] + hi[k]) / 2)
        return maxOf(0.0, lo[k] - a, a - hi[k])
    }

    private fun inside(deg: Double, k: Int) = wrap(deg, (lo[k] + hi[k]) / 2).coerceIn(lo[k], hi[k])

    private companion object {
        const val AXES = 8

        /** Flexión y abducción no pueden pasar las dos de aquí (ver [outsideBall]). */
        const val FOLD = 90.0
        const val MAX_TURNS = 60
        /** Vueltas en las que se busca el giro del codo; después apenas cambia y buscarlo es lo más caro. */
        const val SWIVEL_TURNS = 6
        const val CLOSE_ENOUGH = 0.02
        const val POLISH_ABOVE = 0.5
        const val POLISH_TURNS = 80
        const val ORIENT_ROUNDS = 4
        const val OTHER_STARTS = 11
        const val START_STEP = 30.0
        /**
         * Cuánto pesan un grado fuera de los límites del hombro, uno de agarre torcido y el codo apartado del polo (g² / softness: suave, para que no salte de un
         * cuadro a otro). Con más peso, un agarre algo torcido le daría la vuelta al codo.
         */
        const val SHOULDER_WEIGHT = 1000.0
        const val GRIP_WEIGHT = 6.0
        const val SWIVEL_SOFTNESS = 20.0
        const val GOOD_ENOUGH_DEG = 1e-3
        const val SEARCH_STEP = 15.0
        const val REFINE_STEPS = 18
        const val FLAT_TURNS = 4
        const val FOOT_TURNS = 3
        val GOLDEN = (sqrt(5.0) - 1) / 2
    }
}
