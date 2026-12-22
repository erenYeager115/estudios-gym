package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.anatomy.muscleExercises
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.components.SectionHeader

/** La pestaña Ejercicios de un músculo: buscador, los suyos primero y debajo todos los demás. */
@Composable
internal fun MuscleExercisesTab(
    muscle: Muscle,
    catalog: ExerciseCatalog,
    query: String,
    onQuery: (String) -> Unit,
    list: LazyListState,
    onExercise: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val found = remember(catalog, muscle, query) { muscleExercises(catalog, muscle, query) }
    val none = remember(catalog, muscle) { muscleExercises(catalog, muscle, "").own.isEmpty() }
    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                if (it != query) list.requestScrollToItem(0)
                onQuery(it)
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            label = { Text("Buscar ejercicio") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
        )
        LazyColumn(Modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 16.dp)) {
            if (none) item { Text("Todavía no hay ejercicios del catálogo que trabajen este músculo.", Modifier.padding(vertical = 8.dp)) }
            if (found.own.isEmpty() && found.rest.isEmpty()) item { Text("Ningún ejercicio coincide.", Modifier.padding(vertical = 8.dp)) }
            if (found.own.isNotEmpty()) item { Heading("De este músculo") }
            items(found.own, key = { it.id }) {
                ExerciseItem(it, if (muscle in it.primary) "Músculo principal" else "Músculo secundario", onExercise)
            }
            if (found.rest.isNotEmpty()) item { Heading("Resto de ejercicios") }
            items(found.rest, key = { it.id }) { ExerciseItem(it, it.primary.joinToString { m -> m.label }, onExercise) }
        }
    }
}

@Composable
private fun Heading(text: String) = SectionHeader(text, Modifier.semantics { heading() })

@Composable
private fun ExerciseItem(exercise: Exercise, detail: String, onExercise: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onExercise(exercise.id) }.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}
