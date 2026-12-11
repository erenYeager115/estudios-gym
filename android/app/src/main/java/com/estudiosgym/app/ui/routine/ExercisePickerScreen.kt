package com.estudiosgym.app.ui.routine

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.normalize
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.alternatives
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader

/** Elegir un ejercicio: primero las alternativas de [current], debajo todo el catálogo con buscador. */
@Composable
fun ExercisePickerScreen(
    current: Exercise?,
    catalog: ExerciseCatalog,
    profile: UserProfile?,
    onBack: () -> Unit,
    onPick: (Exercise) -> Unit,
) {
    BackHandler(onBack = onBack)
    var search by rememberSaveable { mutableStateOf("") }
    val similar = remember(current, profile) { current?.let { alternatives(it, catalog, profile) }.orEmpty() }
    val all = remember(search) {
        val words = normalize(search).split(' ').filter { it.isNotBlank() }
        catalog.all.filter { exercise -> normalize(exercise.name).let { name -> words.all { it in name } } }
            .sortedBy { normalize(it.name) }
    }

    Scaffold(topBar = { BackTopBar(if (current == null) "Añadir ejercicio" else "Cambiar ejercicio", onBack) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            if (similar.isNotEmpty() && search.isBlank()) {
                item { SectionHeader("Alternativas", Modifier.padding(horizontal = 16.dp)) }
                items(similar, key = { "alt-${it.id}" }) { Option(it, profile, onPick) }
            }
            item { SectionHeader("Todos los ejercicios", Modifier.padding(horizontal = 16.dp)) }
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text("Buscar ejercicio") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                )
            }
            items(all, key = { it.id }) { Option(it, profile, onPick) }
        }
    }
}

@Composable
private fun Option(exercise: Exercise, profile: UserProfile?, onPick: (Exercise) -> Unit) {
    val loaded = exercise.stresses.filter { it in profile?.pains.orEmpty() }
    Column(Modifier.fillMaxWidth().clickable { onPick(exercise) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            exercise.primary.joinToString { it.label },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (loaded.isNotEmpty()) Text(
            "Carga " + loaded.joinToString { it.label.lowercase() },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    HorizontalDivider()
}
