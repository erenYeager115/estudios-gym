package com.estudiosgym.app.domain.anatomy

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Tirones: la app interpola en línea recta entre fotogramas, así que la velocidad cambia de golpe en cada uno si los tiempos no
 * siguen al recorrido. Se mira la velocidad media (mm/s) de unos puntos del cuerpo en ventanas seguidas de [WINDOW_S].
 * Las rodillas no se miran: con la pierna casi recta se van hacia delante de golpe por pura geometría.
 */
internal const val WINDOW_S = 0.1f
private const val STEP_S = 0.02f
private val MOVING = listOf("neck", "root", "wrist_R", "wrist_L", "ankle_R", "ankle_L")

/** De una ventana a la siguiente, como mucho esta parte de la velocidad máxima del punto... */
private const val JUMP = 0.4f

/** ...y, yendo las dos a más de media velocidad, como mucho esta proporción entre ellas. */
private const val RATIO = 1.6f

/** Por debajo de este cambio (mm/s) no se ve. */
private const val SEEN_MM_S = 80f

/** Casi parada: el cuello, la raíz o una muñeca bajan de esta parte de lo más deprisa que van antes y después, sin llegar a pararse... */
private const val SLOW = 0.5f

/**
 * ...porque por debajo de esta parte de la máxima del punto es una parada de verdad (arriba, abajo o un `--cortes`), y vale. No
 * es 0: `ritmo.py` arranca con un primer trozo de hasta 0,08 s ya en marcha, y una parada sin pausa da hasta un 12 %.
 */
private const val STOPPED = 0.16f
private val STEADY = listOf("neck", "root", "wrist_R", "wrist_L")

/** La velocidad (mm/s) de cada punto de [MOVING] en la ventana de [WINDOW_S] (`span` pasos) que empieza en cada `i * step` del bucle. */
private class Speeds(val step: Float, val span: Int, val of: Map<String, FloatArray>)

private fun speeds(model: AnatomyModel, clip: Clip): Speeds {
    val skeleton = model.skeleton
    val gear = clip.scene()
    val period = clip.periodS
    val n = ceil(period / STEP_S).toInt()
    val step = period / n
    val span = (WINDOW_S / step).roundToInt()
    val joints = MOVING.map { skeleton.requireJoint(it) }
    val points = (0 until n).map { i ->
        val world = skeleton.solve(clip.poseAt(step * i, skeleton, gear))
        joints.map { world[it].apply(skeleton.joints[it].center) }
    }
    return Speeds(step, span, MOVING.withIndex().associate { (p, name) ->
        name to FloatArray(n) { i ->
            val a = points[i][p]; val b = points[(i + span) % n][p]
            val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
            kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) / (span * step)
        }
    })
}

/** El peor tirón de cada punto. */
internal fun speedBursts(model: AnatomyModel, clip: Clip): List<String> {
    val speeds = speeds(model, clip)
    val step = speeds.step; val span = speeds.span
    return speeds.of.mapNotNull { (name, speed) ->
        val n = speed.size
        val top = speed.max()
        var worst = -1
        for (i in 0 until n) {
            val a = speed[i]; val b = speed[(i + span) % n]
            val jump = abs(b - a)
            if (jump <= SEEN_MM_S) continue
            val uneven = minOf(a, b) > top / 2 && maxOf(a, b) > RATIO * minOf(a, b)
            if ((jump > JUMP * top || uneven) && (worst < 0 || jump > abs(speed[(worst + span) % n] - speed[worst]))) worst = i
        }
        if (worst < 0) null else "tirón: $name pasa de %.0f a %.0f mm/s en t=%.2f (máximo del punto %.0f)".format(speed[worst], speed[(worst + span) % n], step * (worst + span), top)
    }
}

/** Un mínimo de la velocidad de un punto (mm/s) entre dos picos; `stop`: se para de verdad. */
private class Valley(val at: Float, val before: Float, val low: Float, val after: Float, val stop: Boolean)

/** Los mínimos de cada punto de [STEADY], dando la vuelta al bucle: a cada lado, el pico más alto antes de volver a bajar más. */
private fun valleys(speeds: Speeds): Map<String, List<Valley>> = STEADY.associateWith { name ->
    val speed = speeds.of.getValue(name)
    val n = speed.size
    val top = speed.max()
    fun peak(from: Int, way: Int): Float {
        var best = speed[from]
        for (k in 1 until n) {
            val v = speed[Math.floorMod(from + way * k, n)]
            if (v < speed[from]) break
            best = maxOf(best, v)
        }
        return best
    }
    (0 until n).filter { speed[it] <= speed[Math.floorMod(it - 1, n)] && speed[it] < speed[(it + 1) % n] }
        .map { Valley((it + speeds.span / 2f) * speeds.step % (n * speeds.step), peak(it, -1), speed[it], peak(it, 1), speed[it] < STOPPED * top) }
        .filter { minOf(it.before, it.after) - it.low > SEEN_MM_S }
}

/** La peor casi parada a mitad de una fase, del cuello, la raíz y las muñecas: el gesto se ve hecho en dos mitades. */
internal fun nearStops(model: AnatomyModel, clip: Clip): List<String> =
    valleys(speeds(model, clip)).mapNotNull { (name, found) ->
        found.filter { !it.stop && it.low < SLOW * minOf(it.before, it.after) }.minByOrNull { it.low / minOf(it.before, it.after) }?.let {
            "casi se para a mitad: $name va a %.0f, %.0f y %.0f mm/s en t=%.2f (o para del todo, o no baja de la mitad)".format(it.before, it.low, it.after, it.at)
        }
    }

/** Cuándo se para de verdad el tronco (el cuello), para que el autor vea si son las paradas que quería: la prueba las da por buenas. */
internal fun trunkStops(model: AnatomyModel, clip: Clip): List<Float> = valleys(speeds(model, clip)).getValue("neck").filter { it.stop }.map { it.at }
