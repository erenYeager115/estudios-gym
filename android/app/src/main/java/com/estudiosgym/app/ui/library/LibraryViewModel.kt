package com.estudiosgym.app.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.domain.training.Equipment
import com.estudiosgym.app.domain.training.LibraryFilter
import com.estudiosgym.app.domain.training.LibraryOrder
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.MuscleGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** Recuerda la búsqueda y los filtros al volver de una ficha, al girar y si el sistema cierra la app. */
class LibraryViewModel(ratings: Flow<Map<String, Int>>, private val saved: SavedStateHandle) : ViewModel() {

    /** null solo hasta la primera lectura: se guarda aquí para que al volver la lista esté entera desde el principio. */
    val ratings: StateFlow<Map<String, Int>?> = ratings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Estado de Compose y no un flujo: el campo de texto necesita ver cada letra al momento.
    var filter by mutableStateOf(restore())
        private set

    fun update(new: LibraryFilter) {
        filter = new
        saved["query"] = new.query
        saved["groups"] = names(new.groups)
        saved["equipment"] = names(new.equipment)
        saved["levels"] = names(new.levels)
        saved["noEquipment"] = new.noEquipment
        saved["ratedOnly"] = new.ratedOnly
        saved["order"] = new.order.name
    }

    /** «Quitar filtros»: también la búsqueda; el orden se queda. */
    fun clear() = update(LibraryFilter(order = filter.order))

    private fun names(values: Set<Enum<*>>) = ArrayList(values.map { it.name })

    private inline fun <reified T : Enum<T>> set(key: String): Set<T> =
        saved.get<ArrayList<String>>(key).orEmpty().mapNotNull { name -> enumValues<T>().firstOrNull { it.name == name } }.toSet()

    private fun restore() = LibraryFilter(
        query = saved["query"] ?: "",
        groups = set<MuscleGroup>("groups"),
        equipment = set<Equipment>("equipment"),
        levels = set<Level>("levels"),
        ratedOnly = saved["ratedOnly"] ?: false,
        order = LibraryOrder.entries.firstOrNull { it.name == saved.get<String>("order") } ?: LibraryOrder.NAME,
        noEquipment = saved["noEquipment"] ?: false,
    )
}
