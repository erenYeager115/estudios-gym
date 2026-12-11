package com.estudiosgym.app.domain.training

private const val MAX_REPS_FOR_ESTIMATE = 12

/** 1RM estimado (Epley). Con muchas repeticiones deja de ser fiable. */
fun estimatedOneRm(weightKg: Double, reps: Int): Double? =
    if (weightKg <= 0 || reps !in 1..MAX_REPS_FOR_ESTIMATE) null else weightKg * (1 + reps / 30.0)

fun volumeKg(measure: Measure, load: LoadType, sets: List<SetLog>): Double {
    if (measure == Measure.SECONDS || load == LoadType.ASSISTED) return 0.0
    val total = sets.filter { !it.warmup }.sumOf { it.weightKg * it.reps }
    return if (load == LoadType.DUMBBELL_PAIR) total * 2 else total
}

/** ¿Hay en `now` una marca mejor que todo lo anterior? La primera vez no cuenta como marca. */
fun isRecord(measure: Measure, load: LoadType, now: List<SetLog>, before: List<SetLog>): Boolean {
    val current = now.filter { !it.warmup }
    val past = before.filter { !it.warmup }
    if (current.isEmpty() || past.isEmpty() || load == LoadType.ASSISTED) return false
    if (current.maxOf { it.weightKg } > past.maxOf { it.weightKg }) return true
    return if (measure == Measure.SECONDS) {
        current.any { set ->
            val comparable = past.filter { it.weightKg >= set.weightKg }
            comparable.isNotEmpty() && set.reps > comparable.maxOf { it.reps }
        }
    } else {
        fun best(sets: List<SetLog>) = sets.mapNotNull { estimatedOneRm(it.weightKg, it.reps) }.maxOrNull() ?: 0.0
        best(current) > best(past) + 1e-9
    }
}

/** Las mejores marcas de un ejercicio. En los de ayuda, `weightKg` es la menor ayuda usada. */
data class BestMarks(val weightKg: Double?, val oneRmKg: Double?, val seconds: Int?)

fun bestMarks(measure: Measure, load: LoadType, sets: List<SetLog>): BestMarks {
    val work = sets.filter { !it.warmup }
    val weighted = work.filter { it.weightKg > 0 }
    return when {
        measure == Measure.SECONDS -> BestMarks(weighted.maxOfOrNull { it.weightKg }, null, work.maxOfOrNull { it.reps })
        load == LoadType.ASSISTED -> BestMarks(work.minOfOrNull { it.weightKg }, null, null)
        else -> BestMarks(
            weighted.maxOfOrNull { it.weightKg },
            // Con peso corporal el 1RM no dice nada: falta el peso del cuerpo.
            if (load == LoadType.BODYWEIGHT) null else weighted.mapNotNull { estimatedOneRm(it.weightKg, it.reps) }.maxOrNull(),
            null,
        )
    }
}

private const val IMPLAUSIBLE_JUMP = 1.5

/**
 * El peso apuntado hoy que probablemente esté mal escrito, o null.
 * Se compara con lo mejor hecho antes o, la primera vez, con la mediana de hoy.
 * En los ejercicios con ayuda lo arriesgado es apuntar de menos.
 */
fun mistypedWeight(sets: List<SetLog>, previousBestKg: Double?, increment: Double, assisted: Boolean): Double? {
    val weights = sets.filter { !it.warmup }.map { it.weightKg }.sorted()
    if (weights.isEmpty()) return null
    val reference = previousBestKg ?: weights[if (assisted) weights.size / 2 else (weights.size - 1) / 2]
    if (reference <= 0) return null
    val extreme = if (assisted) weights.first() else weights.last()
    val jump = if (assisted) reference - extreme else extreme - reference
    val far = if (assisted) extreme < reference / IMPLAUSIBLE_JUMP else extreme > reference * IMPLAUSIBLE_JUMP
    // Con pesos pequeños la proporción engaña: tienen que ser además más de dos escalones.
    return extreme.takeIf { far && jump > 2 * increment }
}
