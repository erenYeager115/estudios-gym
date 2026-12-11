package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.progress.ExerciseRating
import com.estudiosgym.app.domain.progress.FAMILIES_NEEDED
import com.estudiosgym.app.domain.progress.Family
import com.estudiosgym.app.domain.progress.RANKED_EXERCISES
import com.estudiosgym.app.domain.progress.Rating
import com.estudiosgym.app.domain.progress.nextThreshold
import com.estudiosgym.app.domain.progress.rankFor
import com.estudiosgym.app.domain.progress.stepStart
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.tableSex

// ── Textos ───────────────────────────────────────────────────────────────────

fun strongerThanText(percentile: Double): String {
    val people = when {
        percentile < 10 -> "menos de 1 de cada 10"
        percentile < 20 -> "1 de cada 10"
        percentile < 90 -> "unas ${(percentile / 10).toInt()} de cada 10"
        // Arriba se cuenta sobre 100: «9 de cada 10» se quedaría corto.
        else -> "unas ${percentile.toInt()} de cada 100"
    }
    return "Más fuerte que $people personas que entrenan"
}

/** La tabla elegida a mano, la única que se puede cambiar; null si la marca el sexo o no se ha elegido. */
fun chosenTable(profile: UserProfile?): Sex? = profile?.takeIf { it.sex == Sex.UNSPECIFIED }?.tableSex()

fun comparingText(table: Sex): String = "Comparando con la tabla de ${if (table == Sex.FEMALE) "mujeres" else "hombres"}"

fun otherTable(table: Sex): Sex = if (table == Sex.FEMALE) Sex.MALE else Sex.FEMALE

fun unrankedTitle(families: Set<Family>): String = "Sin clasificar: te faltan ${FAMILIES_NEEDED - families.size}"

fun neededText(families: Set<Family>): String {
    val missing = Family.entries.filter { it !in families }.joinToString { it.label }
    val needed = "Necesitas ejercicios de $FAMILIES_NEEDED tipos: $missing."
    if (families.isEmpty()) return needed
    return needed + "\nYa tienes: ${families.sorted().joinToString { it.label }}."
}

/**
 * Lo que falta de 1RM estimado para el siguiente escalón, o null en el más alto. Se dice si los
 * kilos son por mancuerna o contando el peso del cuerpo.
 */
fun missingText(rating: ExerciseRating, catalog: ExerciseCatalog): String? {
    val missing = rating.missingKg ?: return null
    val next = nextThreshold(rating.percentile) ?: return null
    val load = catalog.find(rating.exerciseId)?.load
    val note = when {
        rating.bodyweight -> " (cuerpo + lastre)"
        load == LoadType.DUMBBELL_PAIR || load == LoadType.DUMBBELL_SINGLE -> " (por mancuerna)"
        else -> ""
    }
    return "faltan ${formatKg(missing)} kg para ${rankFor(next).label}$note"
}

/** Cuánto se lleva recorrido del escalón actual, de 0 a 1. */
fun stepProgress(percentile: Double): Float {
    val start = stepStart(percentile)
    val next = nextThreshold(percentile) ?: return 1f
    return ((percentile - start) / (next - start)).toFloat().coerceIn(0f, 1f)
}

/** Los levantamientos con datos propios y el press militar que aún no tienen marca. */
fun withoutData(rating: Rating): List<String> {
    val rated = rating.exercises.map { it.exerciseId }.toSet()
    val wanted = RANKED_EXERCISES.filterValues { !it.approximate }.keys.sortedBy { RANKED_EXERCISES.getValue(it).lift } +
        "press-militar-barra"
    return wanted.filter { it !in rated }
}

private const val HOW_IT_IS_CALCULATED =
    "Es una estimación, no una medida.\n\n" +
        "Se calcula con tus series normales de los últimos 6 meses: no hace falta probar tu máximo.\n\n" +
        "Se compara con datos de competición de OpenPowerlifting (openpowerlifting.org) ajustados a " +
        "gente que entrena. Ese ajuste es una suposición.\n\n" +
        "Los ejercicios marcados con ≈ se puntúan por equivalencia con sentadilla, press banca o peso muerto.\n\n" +
        "Las máquinas y las poleas no puntúan."

// ── Pestaña ──────────────────────────────────────────────────────────────────

@Composable
fun RankTab(
    state: ProgressState,
    catalog: ExerciseCatalog,
    onCompareAs: (Sex) -> Unit,
    onQuestionnaire: () -> Unit,
    onExercise: (String) -> Unit,
) {
    var explaining by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val rating = state.rating
        when {
            state.needsProfile -> {
                Text("Para estimar tu rango hacen falta tu sexo y tu edad.", textAlign = TextAlign.Center)
                Button(onClick = onQuestionnaire) { Text("Contestar el cuestionario") }
            }
            state.needsTableChoice -> {
                Text(
                    "¿Con qué tabla quieres compararte?",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { onCompareAs(Sex.MALE) }) { Text("Hombres") }
                Button(onClick = { onCompareAs(Sex.FEMALE) }) { Text("Mujeres") }
            }
            rating != null -> {
                Overall(rating)
                chosenTable(state.profile)?.let { table ->
                    // Con la letra grande el botón baja de línea en vez de estrujar el texto.
                    FlowRow(horizontalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(comparingText(table), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { onCompareAs(otherTable(table)) }) { Text("Cambiar") }
                    }
                }
                if (rating.exercises.isNotEmpty()) {
                    Text(
                        "Rangos estimados. Los kilos que faltan son de tu 1RM estimado a partir de tus series: " +
                            "no hace falta probar tu máximo.",
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                rating.exercises.forEach { ExerciseRow(it, catalog) { onExercise(it.exerciseId) } }
                val missing = withoutData(rating)
                if (missing.isNotEmpty()) {
                    Text(
                        "Sin datos: " + missing.joinToString { catalog.name(it) },
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                OutlinedButton(onClick = { explaining = true }) { Text("Cómo se calcula") }
            }
        }
    }

    if (explaining) AlertDialog(
        onDismissRequest = { explaining = false },
        title = { Text("Cómo se calcula") },
        text = { Text(HOW_IT_IS_CALCULATED, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { explaining = false }) { Text("Entendido") } },
    )
}

@Composable
private fun Overall(rating: Rating) {
    val rank = rating.overall?.let(::rankFor)
    RankEmblem(rank?.tier, Modifier.size(128.dp))
    if (rank == null) {
        Text(unrankedTitle(rating.families), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(neededText(rating.families), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    } else {
        Text("${rank.label} (estimado)", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(strongerThanText(rating.overall), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ExerciseRow(rating: ExerciseRating, catalog: ExerciseCatalog, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(catalog.name(rating.exerciseId), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium)
        Text(rating.rank.label + if (rating.approximate) " ≈" else "", color = MaterialTheme.colorScheme.primary)
        LinearProgressIndicator(
            progress = { stepProgress(rating.percentile) },
            modifier = Modifier.fillMaxWidth(),
            drawStopIndicator = {},
        )
        missingText(rating, catalog)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
