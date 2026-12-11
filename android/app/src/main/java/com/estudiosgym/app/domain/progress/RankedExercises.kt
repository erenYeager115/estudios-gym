package com.estudiosgym.app.domain.progress

/** Las familias de movimiento que entran en la puntuación general. */
enum class Family(val label: String) {
    SQUAT("sentadilla"),
    HINGE("bisagra de cadera"),
    HORIZONTAL_PUSH("empuje horizontal"),
    VERTICAL_PUSH("empuje vertical"),
    PULL("tirón"),
}

/**
 * Cómo se puntúa un ejercicio: su marca de referencia es la de [lift] multiplicada por la
 * proporción de cada sexo. En los de [bodyweight] la marca es peso corporal más lastre.
 * Todo lo que no es el levantamiento mismo es [approximate].
 */
data class RankedExercise(
    val lift: Lift,
    val maleRatio: Double,
    val femaleRatio: Double,
    val family: Family?,
    val bodyweight: Boolean,
    val approximate: Boolean,
)

private fun exact(lift: Lift, family: Family) = RankedExercise(lift, 1.0, 1.0, family, bodyweight = false, approximate = false)

private fun approx(lift: Lift, ratio: Double, family: Family?) =
    RankedExercise(lift, ratio, ratio, family, bodyweight = false, approximate = true)

private fun body(maleRatio: Double, femaleRatio: Double, family: Family) =
    RankedExercise(Lift.BENCH, maleRatio, femaleRatio, family, bodyweight = true, approximate = true)

/** Los ejercicios que se puntúan, por id del catálogo. En los de mancuernas el peso es el de una. */
val RANKED_EXERCISES: Map<String, RankedExercise> = mapOf(
    "sentadilla-barra" to exact(Lift.SQUAT, Family.SQUAT),
    "sentadilla-frontal" to approx(Lift.SQUAT, 0.80, Family.SQUAT),
    "peso-muerto" to exact(Lift.DEADLIFT, Family.HINGE),
    "peso-muerto-sumo" to approx(Lift.DEADLIFT, 1.00, Family.HINGE),
    "peso-muerto-rumano" to approx(Lift.DEADLIFT, 0.80, Family.HINGE),
    "hip-thrust-barra" to approx(Lift.DEADLIFT, 1.15, Family.HINGE),
    "press-banca-barra" to exact(Lift.BENCH, Family.HORIZONTAL_PUSH),
    "press-inclinado-barra" to approx(Lift.BENCH, 0.82, Family.HORIZONTAL_PUSH),
    "press-cerrado" to approx(Lift.BENCH, 0.90, Family.HORIZONTAL_PUSH),
    "press-banca-mancuernas" to approx(Lift.BENCH, 0.38, Family.HORIZONTAL_PUSH),
    "press-inclinado-mancuernas" to approx(Lift.BENCH, 0.33, Family.HORIZONTAL_PUSH),
    "press-militar-barra" to approx(Lift.BENCH, 0.64, Family.VERTICAL_PUSH),
    "press-hombro-mancuernas-sentado" to approx(Lift.BENCH, 0.28, Family.VERTICAL_PUSH),
    "press-hombro-mancuernas-pie" to approx(Lift.BENCH, 0.28, Family.VERTICAL_PUSH),
    "remo-barra" to approx(Lift.BENCH, 0.85, Family.PULL),
    "curl-barra" to approx(Lift.BENCH, 0.45, null),
    "dominada-pronacion" to body(1.20, 1.45, Family.PULL),
    "dominada-supinacion" to body(1.20, 1.45, Family.PULL),
    "fondos-pecho" to body(1.30, 1.55, Family.HORIZONTAL_PUSH),
    "fondos-triceps" to body(1.30, 1.55, Family.HORIZONTAL_PUSH),
)
