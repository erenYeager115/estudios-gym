package com.estudiosgym.app.ui.history

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.bestMarks
import com.estudiosgym.app.domain.training.describeSets
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.ui.components.SectionHeader
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHORT_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-ES"))
private const val SHOWN = 10

/** Marcas y últimas sesiones de un ejercicio, dentro de su ficha. */
@Composable
fun ExerciseHistory(exercise: Exercise, repository: TrainingRepository) {
    val history by produceState(emptyList<Performance>(), exercise.id) { value = repository.performances(exercise.id) }
    if (history.isEmpty()) return

    val marks = bestMarks(exercise.measure, exercise.load, history.flatMap { it.sets })
    SectionHeader("Tus marcas")
    marks.seconds?.let { Text("Más tiempo: $it s") }
    marks.weightKg?.let {
        Text((if (exercise.load == LoadType.ASSISTED) "Menor ayuda: " else "Mejor peso: ") + "${formatKg(it)} kg")
    }
    marks.oneRmKg?.let { Text("1RM estimado: ${formatKg(Math.round(it * 2) / 2.0)} kg") }

    SectionHeader("Últimas sesiones")
    history.take(SHOWN).forEach {
        Text(
            "${SHORT_DAY.format(it.date)}: ${describeSets(it.sets, exercise.measure).ifEmpty { "solo calentamiento" }}",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
