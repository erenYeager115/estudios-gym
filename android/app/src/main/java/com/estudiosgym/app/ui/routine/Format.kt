package com.estudiosgym.app.ui.routine

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.RoutineExercise

/** «3 × 6–10» o «3 × 20–60 s». */
fun prescription(entry: RoutineExercise, catalog: ExerciseCatalog): String {
    val unit = if (catalog.find(entry.exerciseId)?.measure == Measure.SECONDS) " s" else ""
    val range = if (entry.repMin == entry.repMax) "${entry.repMin}" else "${entry.repMin}–${entry.repMax}"
    return "${entry.sets} × $range$unit"
}
