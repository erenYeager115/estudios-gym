package com.estudiosgym.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.App
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.ExerciseInfo
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.alternatives
import com.estudiosgym.app.domain.training.equipmentText
import com.estudiosgym.app.ui.SAVE_FAILED_TEXT
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.launchSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val PAIN_NOTICE = "Si notas dolor, para. Esto no sustituye a un profesional."
const val RATING_CAPTION = "Tu nota. Solo la ves tú"
const val UNKNOWN_EXERCISE = "No encuentro este ejercicio"

/** Cuántas alternativas se enseñan; el resto se encuentra en la biblioteca. */
private const val MAX_ALTERNATIVES = 6

/** Si aún se están leyendo los textos, `Result` es null. */
private class Texts(val info: ExerciseInfo?)

/**
 * La ficha de la biblioteca: animación, nota, explicaciones, músculos, material y alternativas.
 * No enseña nada del entreno del usuario y no necesita rutina ni perfil.
 */
@Composable
fun ExerciseInfoScreen(
    id: String,
    app: App,
    onBack: () -> Unit,
    onMuscle: (Muscle) -> Unit,
    onExercise: (String) -> Unit,
) {
    val exercise = app.exercises.find(id)
    Scaffold(topBar = { BackTopBar(exercise?.name ?: "Ejercicio", onBack) }) { padding ->
        if (exercise == null) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(16.dp),
                Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Text(UNKNOWN_EXERCISE, style = MaterialTheme.typography.titleMedium)
                Button(onClick = onBack) { Text("Volver") }
            }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            // Alto del 3D: casi toda la pantalla si es baja (horizontal) y con un tope en vertical.
            val playerHeight = (maxHeight * 0.85f).coerceIn(240.dp, 440.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExerciseAnimation(app.anatomy, exercise, playerHeight)
                Rating(app, exercise.id)
                Explanations(app, exercise.id)
                Facts(app, exercise, onMuscle, onExercise)
            }
        }
    }
}

@Composable
private fun Title(text: String) = SectionHeader(text, Modifier.semantics { heading() })

@Composable
private fun Rating(app: App, id: String) {
    val ratings by app.training.ratings.collectAsStateWithLifecycle(initialValue = null)
    var failed by remember { mutableStateOf(false) }
    Column {
        // Se guarda al momento y en el ámbito de la app: salir de la ficha no lo corta.
        StarRating(ratings?.get(id)) { stars ->
            failed = false
            app.scope.launchSafely(onError = { failed = true }) {
                withContext(Dispatchers.Main.immediate) { app.training.setRating(id, stars) }
            }
        }
        Text(RATING_CAPTION, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (failed) Text(SAVE_FAILED_TEXT, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/** Los textos se leen fuera del hilo principal (unos 200 KB la primera vez). */
@Composable
private fun Explanations(app: App, id: String) {
    val texts by produceState<Texts?>(null, id) { value = withContext(Dispatchers.IO) { Texts(app.exercises.info(id)) } }
    val loaded = texts ?: return
    val info = loaded.info
    if (info == null) {
        Text(
            "No se han podido cargar las explicaciones de este ejercicio.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
        Text(PAIN_NOTICE, style = MaterialTheme.typography.titleSmall)
        return
    }
    Title("Para qué sirve")
    Text(info.summary, style = MaterialTheme.typography.bodyLarge)
    Title("Cómo se hace")
    info.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyLarge) }
    Bullets("Consejos", info.tips)
    Bullets("Errores comunes", info.mistakes)
    Bullets("Precauciones", info.cautions)
    Text(PAIN_NOTICE, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Bullets(title: String, items: List<String>) {
    Title(title)
    items.forEach { Text("• $it", style = MaterialTheme.typography.bodyLarge) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(app: App, exercise: Exercise, onMuscle: (Muscle) -> Unit, onExercise: (String) -> Unit) {
    Title("Músculos")
    listOf("Principales" to exercise.primary, "Secundarios" to exercise.secondary).forEach { (label, muscles) ->
        if (muscles.isNotEmpty()) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                muscles.forEach { muscle ->
                    OutlinedButton(
                        onClick = { onMuscle(muscle) },
                        modifier = Modifier.semantics { contentDescription = "Ver en anatomía: ${muscle.label}" },
                    ) { Text(muscle.label) }
                }
            }
        }
    }
    Title("Material")
    Text(equipmentText(exercise))
    Title("Nivel")
    Text(exercise.level.label)
    // Sin perfil a propósito: la biblioteca vale igual sin haber contestado el cuestionario.
    val similar = remember(exercise) { alternatives(exercise, app.exercises, null).take(MAX_ALTERNATIVES) }
    if (similar.isNotEmpty()) {
        Title("Alternativas")
        Column {
            similar.forEachIndexed { i, other ->
                if (i > 0) HorizontalDivider()
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onExercise(other.id) }.padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(other.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        equipmentText(other),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
