package com.estudiosgym.app.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.TrainingLog
import com.estudiosgym.app.domain.progress.ExerciseRecords
import com.estudiosgym.app.domain.progress.personalRecords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Los récords por ejercicio. [loaded] es falso hasta que llega el historial. */
data class RecordsState(val loaded: Boolean = false, val records: List<ExerciseRecords> = emptyList()) {
    /** Los ejercicios de barra con 1RM estimado: los que se pueden elegir en la calculadora de porcentajes. */
    val withOneRm: List<ExerciseRecords> get() = records.filter { it.oneRm != null && it.barbell }
}

/** Mis récords y, de ahí, los 1RM estimados de la calculadora de porcentajes: una sola definición de «marca». */
class RecordsViewModel(log: Flow<TrainingLog>, catalog: ExerciseCatalog) : ViewModel() {

    /** Solo se lee y calcula el historial mientras la pantalla está a la vista. */
    val state: StateFlow<RecordsState> = log
        .map { RecordsState(true, personalRecords(it.exercises, catalog)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordsState())
}
