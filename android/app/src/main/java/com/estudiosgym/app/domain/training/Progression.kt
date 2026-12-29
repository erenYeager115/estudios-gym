package com.estudiosgym.app.domain.training

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** Una serie hecha. En ejercicios por tiempo, `reps` son segundos. */
@Serializable
data class SetLog(val weightKg: Double, val reps: Int, val warmup: Boolean = false)

enum class Effort { LOW_RESERVE_NONE, SOME, PLENTY }

fun effortLabel(effort: Effort, measure: Measure): String = when (effort) {
    Effort.LOW_RESERVE_NONE -> if (measure == Measure.SECONDS) "Ninguno" else "Ninguna"
    Effort.SOME -> if (measure == Measure.SECONDS) "5–10" else "1–2"
    Effort.PLENTY -> if (measure == Measure.SECONDS) "15 o más" else "3 o más"
}

/** Lo que se hizo un día en un ejercicio. */
data class Performance(
    val date: LocalDate,
    val repMin: Int,
    val repMax: Int,
    val plannedSets: Int,
    val sets: List<SetLog>,
    val effort: Effort?,
)

data class Suggestion(val weightKg: Double?, val reps: List<Int>, val reason: String)

/**
 * Lleva el peso sugerido de una barra a lo que se puede cargar: la barra ([barKg]) más múltiplos de dos discos mínimos
 * (uno a cada lado); la barra no se redondea. Si sube respecto a [lastKg] se redondea hacia arriba (nunca se queda
 * en el mismo peso), si baja, hacia abajo; si es el mismo peso de la última vez se deja tal cual (ya se cargó entonces).
 * Sin peso o sin última marca, al más cercano. Nunca queda por debajo de la barra más un par de discos:
 * si no cabe (o la sugerencia no llega ni a la barra) se conserva la sugerencia original.
 */
fun roundToPlates(weightKg: Double, lastKg: Double?, smallestPlateKg: Double, barKg: Double = 0.0): Double {
    val step = 2 * smallestPlateKg
    val load = weightKg - barKg
    if (step <= 0 || load <= 0) return weightKg
    val units = load / step
    val rounded = when {
        lastKg != null && abs(weightKg - lastKg) < EPSILON -> return weightKg
        lastKg != null && weightKg > lastKg -> ceil(units - EPSILON)
        lastKg != null -> floor(units + EPSILON)
        else -> Math.round(units).toDouble()
    }
    val result = Math.round(rounded * step * 100) / 100.0
    // Bajar nunca deja en cero (ni por debajo de una carga mínima): ahí se conserva la sugerencia original.
    return if (result < step - EPSILON) weightKg else Math.round((barKg + result) * 100) / 100.0
}

/** Aplica [roundToPlates] a una sugerencia de barra (si trae peso). */
fun Suggestion.roundedToPlates(lastKg: Double?, smallestPlateKg: Double, barKg: Double = 0.0): Suggestion =
    if (weightKg == null) this else copy(weightKg = roundToPlates(weightKg, lastKg, smallestPlateKg, barKg))

private const val BREAK_DAYS = 21
private const val EPSILON = 1e-9

/** Doble progresión: primero repeticiones, y al llenar el rango, peso. Se aplica la primera regla que toque. */
fun suggest(
    exercise: Exercise,
    increment: Double,
    history: List<Performance>,
    repMin: Int,
    repMax: Int,
    sets: Int,
    today: LocalDate,
    harderName: String? = null,
    /** Ejercicio en versión suave: nunca se sube por su cuenta, lo decide el usuario. */
    adapted: Boolean = false,
): Suggestion {
    val timed = exercise.measure == Measure.SECONDS
    val unit = if (timed) "segundos" else "repeticiones"
    val bodyweight = exercise.load == LoadType.BODYWEIGHT
    val assisted = exercise.load == LoadType.ASSISTED
    val fromBottom = List(sets) { repMin }

    val usable = history.filter { p -> p.repMin == repMin && p.repMax == repMax && p.sets.any { !it.warmup } }
    val last = usable.firstOrNull() ?: return Suggestion(
        if (bodyweight) 0.0 else null,
        fromBottom,
        when {
            adapted && timed -> "Aguanta hasta $repMax segundos mientras no moleste."
            adapted && bodyweight -> "Haz hasta $repMax sin que moleste y sin llegar al límite."
            adapted -> "Elige un peso con el que llegues a $repMax repeticiones sin que moleste y pudiendo hacer 3 o 4 más."
            bodyweight && timed -> "Es la primera vez: aguanta lo que puedas con buena técnica, hasta $repMax segundos."
            bodyweight -> "Es la primera vez: haz las que puedas con buena técnica, hasta $repMax."
            else -> "Es la primera vez: elige un peso con el que llegues a $repMax $unit pudiendo hacer " +
                (if (timed) "algo más." else "2 más.")
        },
    )

    val work = last.sets.filter { !it.warmup }
    // Con ayuda, la serie más dura es la que menos ayuda usa.
    val weight = if (assisted) work.minOf { it.weightKg } else work.maxOf { it.weightKg }

    fun lighter(): Double =
        if (assisted) maxOf(ceil(weight * 1.1 / increment - EPSILON) * increment, weight + increment)
        else maxOf(floor(weight * 0.9 / increment + EPSILON) * increment, minOf(weight, increment))

    fun easier(reason: String): Suggestion =
        if (weight == 0.0 && !assisted) Suggestion(0.0, fromBottom, reason.substringBefore(':') + ": vuelve a empezar por $repMin.")
        else Suggestion(lighter(), fromBottom, reason)

    if (ChronoUnit.DAYS.between(last.date, today) > BREAK_DAYS) {
        val direction = if (assisted) "usa un 10 % más de ayuda." else "empieza un 10 % por debajo."
        return easier("Llevas más de 3 semanas sin hacerlo: $direction")
    }

    if (work.count { it.weightKg == weight && it.reps >= repMax } >= last.plannedSets) {
        if (adapted) {
            val done = "Completaste todas las series."
            val onlyIf = "solo si no te ha molestado, tampoco al día siguiente."
            return Suggestion(
                weight,
                List(sets) { repMax },
                when {
                    assisted && weight > 0 -> "$done Reduce la ayuda $onlyIf"
                    bodyweight && exercise.loadable -> "$done Añade lastre $onlyIf"
                    bodyweight || assisted -> "$done Sigue así mientras no moleste."
                    else -> "$done Súbelo $onlyIf"
                },
            )
        }
        val done = "La última vez completaste todas las series"
        return when {
            assisted && weight <= 0 -> Suggestion(0.0, fromBottom, "Ya no necesitas ayuda: prueba sin máquina.")
            assisted -> Suggestion(maxOf(weight - increment, 0.0), fromBottom, "$done: reduce la ayuda.")
            bodyweight && exercise.loadable -> Suggestion(weight + increment, fromBottom, "$done: añade lastre.")
            bodyweight -> Suggestion(
                weight,
                List(sets) { repMax },
                "Ya llegas al máximo: " + (harderName?.let { "prueba $it." }
                    ?: if (timed) "mantén la técnica perfecta." else "hazlo más lento."),
            )
            else -> Suggestion(weight + increment, fromBottom, "$done: sube el peso.")
        }
    }

    fun mostlyShort(p: Performance): Boolean {
        val done = p.sets.filter { !it.warmup }
        return done.count { it.reps < repMin } * 2 > done.size
    }
    if (usable.size >= 2 && mostlyShort(usable[0]) && mostlyShort(usable[1])) {
        val direction = if (assisted) "usa más ayuda." else "baja el peso."
        return easier("Dos sesiones por debajo de $repMin $unit: $direction")
    }

    val step = if (timed) 5 else 1
    val extra = when (last.effort) {
        Effort.LOW_RESERVE_NONE -> 0
        Effort.PLENTY -> 2 * step
        else -> step
    }
    return Suggestion(
        weight,
        List(sets) { i -> minOf(repMax, (work.getOrNull(i) ?: work.last()).reps + extra) },
        when {
            extra == 0 -> "Mismo peso y $unit que la última vez."
            timed -> "Mismo peso que la última vez: intenta aguantar un poco más."
            else -> "Mismo peso que la última vez: intenta sumar repeticiones."
        },
    )
}
