package com.estudiosgym.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.ui.anatomy.ResizeForKeyboard
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Equipment
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.LibraryOrder
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.MuscleGroup
import com.estudiosgym.app.domain.training.NO_EQUIPMENT
import com.estudiosgym.app.domain.training.equipmentText
import com.estudiosgym.app.domain.training.searchExercises
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader

private const val RATED_ONLY = "Con mi nota"

/** La biblioteca: buscador fijo; debajo el número de resultados, los filtros puestos y la lista. */
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    catalog: ExerciseCatalog,
    onBack: () -> Unit,
    onExercise: (String) -> Unit,
) {
    // null hasta leer las notas: así no parpadea un «sin resultados» con «Con mi nota» puesto.
    val ratings by viewModel.ratings.collectAsStateWithLifecycle()
    val filter = viewModel.filter
    var choosing by rememberSaveable { mutableStateOf(false) }
    val results = remember(filter, ratings) { ratings?.let { searchExercises(catalog.all, filter, it) } }
    // Fuera de la condición de abajo: la posición guardada no se toca mientras no haya lista.
    val list = rememberLazyListState()
    // Por nota, una fila cambia de sitio al puntuarla: la lista se queda donde estaba en vez de seguirla.
    if (filter.order == LibraryOrder.RATING) remember(results) {
        Snapshot.withoutReadObservation {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
    }
    // Solo al cambiar la búsqueda o los filtros (no al restaurarlos): se vuelve arriba, donde están los mejores.
    fun change(new: LibraryFilter) {
        if (new == viewModel.filter) return
        viewModel.update(new)
        list.requestScrollToItem(0)
    }
    val clear = {
        viewModel.clear()
        list.requestScrollToItem(0)
    }

    Scaffold(topBar = { BackTopBar("Biblioteca de ejercicios", onBack) }) { padding ->
        ResizeForKeyboard() // sin él, en Android 8 a 10 `imePadding` vale 0
        Column(Modifier.padding(padding).imePadding().fillMaxSize()) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { change(filter.copy(query = it)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                // Etiqueta y no texto de ayuda: se sigue viendo y leyendo con algo escrito.
                label = { Text("Nombre o músculo") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
            )
            Summary(results?.size, onFilters = { choosing = true })
            if (results != null) LazyColumn(Modifier.fillMaxSize(), state = list) {
                if (filter.narrows) item(key = "filtros") { ActiveFilters(filter, ::change, clear) }
                if (results.isEmpty()) item(key = "vacio") {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ningún ejercicio coincide.")
                    }
                }
                items(results, key = { it.id }) { ExerciseRow(it, ratings?.get(it.id), onExercise) }
            }
        }
    }

    if (choosing) FilterSheet(filter, results?.size, ::change, clear, onDismiss = { choosing = false })
}

/** Siempre a la vista, bajo el buscador: cuántos hay y el botón de los filtros. */
@Composable
private fun Summary(count: Int?, onFilters: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            count?.let(::countText).orEmpty(),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall,
        )
        OutlinedButton(onClick = onFilters) {
            Icon(Icons.Filled.FilterList, contentDescription = null, Modifier.padding(end = 6.dp))
            Text("Filtros")
        }
    }
}

private fun countText(count: Int) = if (count == 1) "1 ejercicio" else "$count ejercicios"

/** Los filtros puestos, cada uno como una etiqueta que se quita al tocarla, y «Quitar filtros». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveFilters(filter: LibraryFilter, onChange: (LibraryFilter) -> Unit, onClear: () -> Unit) {
    val chosen = buildList<Pair<String, LibraryFilter>> {
        filter.groups.forEach { add(it.label to filter.copy(groups = filter.groups - it)) }
        if (filter.noEquipment) add(NO_EQUIPMENT to filter.copy(noEquipment = false))
        filter.equipment.forEach { add(it.label to filter.copy(equipment = filter.equipment - it)) }
        filter.levels.forEach { add(it.label to filter.copy(levels = filter.levels - it)) }
        if (filter.ratedOnly) add(RATED_ONLY to filter.copy(ratedOnly = false))
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chosen.forEach { (label, without) ->
            InputChip(
                selected = true,
                onClick = { onChange(without) },
                label = { Text(label) },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null, Modifier.size(18.dp)) },
                modifier = Modifier.semantics { contentDescription = "Quitar filtro $label" },
            )
        }
        TextButton(onClick = onClear) { Text("Quitar filtros") }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    filter: LibraryFilter,
    count: Int?,
    onChange: (LibraryFilter) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Abierta del todo: a medias, la mitad de abajo queda fuera de la pantalla y desplazando no se llega a «Ordenar por».
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            @Composable
            fun Section(title: String, chips: @Composable () -> Unit) {
                SectionHeader(title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
            }
            Section("Grupo muscular") {
                MuscleGroup.entries.forEach { group ->
                    Choice("Grupo muscular", group.label, group in filter.groups) {
                        onChange(filter.copy(groups = filter.groups.toggle(group)))
                    }
                }
            }
            Section("Material") {
                Choice("Material", NO_EQUIPMENT, filter.noEquipment) { onChange(filter.copy(noEquipment = !filter.noEquipment)) }
                Equipment.entries.forEach { gear ->
                    Choice("Material", gear.label, gear in filter.equipment) {
                        onChange(filter.copy(equipment = filter.equipment.toggle(gear)))
                    }
                }
            }
            Section("Nivel") {
                Level.entries.forEach { level ->
                    Choice("Nivel", level.label, level in filter.levels) {
                        onChange(filter.copy(levels = filter.levels.toggle(level)))
                    }
                }
            }
            Section("Mi opinión") {
                Choice("Mi opinión", RATED_ONLY, filter.ratedOnly) { onChange(filter.copy(ratedOnly = !filter.ratedOnly)) }
            }
            Section("Ordenar por") {
                LibraryOrder.entries.forEach { order ->
                    Choice("Ordenar por", order.label, filter.order == order) { onChange(filter.copy(order = order)) }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(count?.let { "Ver ${countText(it)}" } ?: "Cerrar")
            }
            if (filter.narrows) TextButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) { Text("Quitar filtros") }
        }
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

@Composable
private fun Choice(section: String, label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = "$section: $label" },
    )
}

@Composable
private fun ExerciseRow(exercise: Exercise, stars: Int?, onExercise: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onExercise(exercise.id) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            exercise.primary.joinToString { it.label },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            equipmentText(exercise),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stars != null) SmallStars(stars)
    }
    HorizontalDivider()
}
