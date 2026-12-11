package com.estudiosgym.app.domain.progress

/** Los tramos de rango, de menor a mayor. [from] es el percentil donde empieza cada uno. */
enum class Tier(val label: String, val from: Double, val hasDivisions: Boolean) {
    IRON("Hierro", 0.0, true),
    BRONZE("Bronce", 20.0, true),
    SILVER("Plata", 40.0, true),
    GOLD("Oro", 60.0, true),
    PLATINUM("Platino", 75.0, true),
    EMERALD("Esmeralda", 85.0, true),
    DIAMOND("Diamante", 92.0, true),
    MASTER("Maestro", 97.0, false),
    GRANDMASTER("Gran Maestro", 99.0, false),
    ELITE("Élite", 99.7, false),
}

private val DIVISION_LABELS = listOf("I", "II", "III", "IV")

/** Un escalón: el tramo y, si las tiene, la división (4 es la más baja y 1 la más alta). */
data class Rank(val tier: Tier, val division: Int?) : Comparable<Rank> {
    val label: String get() = if (division == null) tier.label else "${tier.label} ${DIVISION_LABELS[division - 1]}"

    override fun compareTo(other: Rank): Int =
        compareValuesBy(this, other, { it.tier }, { -(it.division ?: 0) })
}

private data class Step(val from: Double, val rank: Rank)

/** Todos los escalones en orden. Las divisiones tienen la misma anchura dentro de su tramo. */
private val STEPS: List<Step> = Tier.entries.flatMap { tier ->
    if (!tier.hasDivisions) {
        listOf(Step(tier.from, Rank(tier, null)))
    } else {
        val divisions = DIVISION_LABELS.size
        val width = (Tier.entries[tier.ordinal + 1].from - tier.from) / divisions
        (0 until divisions).map { Step(tier.from + it * width, Rank(tier, divisions - it)) }
    }
}

private fun stepFor(percentile: Double): Step = STEPS.lastOrNull { it.from <= percentile } ?: STEPS.first()

fun rankFor(percentile: Double): Rank = stepFor(percentile).rank

/** El percentil donde empieza el escalón actual. */
fun stepStart(percentile: Double): Double = stepFor(percentile).from

/** El percentil donde empieza el siguiente escalón, o null en el más alto. */
fun nextThreshold(percentile: Double): Double? = STEPS.firstOrNull { it.from > percentile }?.from
