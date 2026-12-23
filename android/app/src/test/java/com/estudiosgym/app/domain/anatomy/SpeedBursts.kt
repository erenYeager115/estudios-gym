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

/** El peor tirón de cada punto. */
internal fun speedBursts(model: AnatomyModel, clip: Clip): List<String> {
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
    return MOVING.indices.mapNotNull { p ->
        val speed = FloatArray(n) { i ->
            val a = points[i][p]; val b = points[(i + span) % n][p]
            val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
            kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) / (span * step)
        }
        val top = speed.max()
        var worst = -1
        for (i in 0 until n) {
            val a = speed[i]; val b = speed[(i + span) % n]
            val jump = abs(b - a)
            if (jump <= SEEN_MM_S) continue
            val uneven = minOf(a, b) > top / 2 && maxOf(a, b) > RATIO * minOf(a, b)
            if ((jump > JUMP * top || uneven) && (worst < 0 || jump > abs(speed[(worst + span) % n] - speed[worst]))) worst = i
        }
        if (worst < 0) null else "tirón: ${MOVING[p]} pasa de %.0f a %.0f mm/s en t=%.2f (máximo del punto %.0f)".format(speed[worst], speed[(worst + span) % n], step * (worst + span), top)
    }
}
