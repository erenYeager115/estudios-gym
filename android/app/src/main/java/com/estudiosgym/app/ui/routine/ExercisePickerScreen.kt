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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.alternatives
import com.estudiosgym.app.domain.training.alternativesAnyEquipment
import com.estudiosgym.app.domain.training.painTags
import com.estudiosgym.app.domain.training.searchByName
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader

/** Elegir un ejercicio: buscador fijo; debajo las alternativas de [current] y todo el catálogo. */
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
    var wholeMuscle by rememberSaveable { mutableStateOf(false) }
    // Sin repetir las alternativas que ya se ven arriba.
    val sameMuscle = remember(current, similar) {
        current?.let { alternativesAnyEquipment(it, catalog) }.orEmpty().filter { it !in similar }
    }
    val all = remember(search) { searchByName(catalog.all, search) }

    Scaffold(topBar = { BackTopBar(if (current == null) "Añadir ejercicio" else "Cambiar ejercicio", onBack) }) { padding ->
        Column(Modifier.padding(padding)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text("Buscar ejercicio") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
            )
            LazyColumn {
                if (current != null && search.isBlank()) {
                    item { SectionHeader("Alternativas", Modifier.padding(horizontal = 16.dp)) }
                    if (similar.isEmpty()) item {
                        Text(
                            "No hay alternativas con tu material y tus molestias.",
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    items(similar, key = { "alt-${it.id}" }) { Option(it, profile, onPick) }
                    if (sameMuscle.isNotEmpty() && !wholeMuscle) item {
                        TextButton(onClick = { wholeMuscle = true }, Modifier.padding(horizontal = 8.dp)) {
                            Text("Ver todo el catálogo de ese músculo")
                        }
                    }
                    if (wholeMuscle) {
                        item { SectionHeader("Mismo músculo, cualquier material", Modifier.padding(horizontal = 16.dp)) }
                        items(sameMuscle, key = { "muscle-${it.id}" }) { Option(it, profile, onPick) }
                    }
                }
                item { SectionHeader("Todos los ejercicios", Modifier.padding(horizontal = 16.dp)) }
                items(all, key = { it.id }) { Option(it, profile, onPick) }
            }
        }
    }
}

@Composable
private fun Option(exercise: Exercise, profile: UserProfile?, onPick: (Exercise) -> Unit) {
    val (gentle, loaded) = painTags(exercise, profile)
    Column(Modifier.fillMaxWidth().clickable { onPick(exercise) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            exercise.primary.joinToString { it.label },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (gentle.isNotEmpty()) Text(
            "Suave para " + gentle.joinToString { it.label.lowercase() } +
                if (exercise.load == LoadType.BODYWEIGHT) " si no fuerzas" else " si usas poco peso",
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
