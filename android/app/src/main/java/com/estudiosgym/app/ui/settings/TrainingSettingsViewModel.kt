package com.estudiosgym.app.ui.settings

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.SettingsStore
import com.estudiosgym.app.domain.training.REST_SECONDS_OPTIONS
import com.estudiosgym.app.domain.training.REST_SECONDS_STEP
import com.estudiosgym.app.domain.training.TrainingSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Los ajustes de entreno vigentes para quien los necesite dentro de la interfaz (se da valor en `AppNav`). */
val LocalTrainingSettings = staticCompositionLocalOf { TrainingSettings() }

/** Ajustes › Entreno: cada cambio se guarda al momento. */
class TrainingSettingsViewModel(private val store: SettingsStore) : ViewModel() {

    val settings: StateFlow<TrainingSettings> =
        store.training.stateIn(viewModelScope, SharingStarted.Eagerly, store.current)

    private fun change(edit: (TrainingSettings) -> TrainingSettings) {
        viewModelScope.launch { store.update(edit) }
    }

    /** Sube o baja el descanso por defecto un paso de 15 s sin salirse de 60–300 s. */
    fun stepRest(direction: Int) = change {
        it.copy(defaultRestSeconds = (it.defaultRestSeconds + direction * REST_SECONDS_STEP).coerceIn(REST_SECONDS_OPTIONS))
    }

    fun setRestFollowsGoal(value: Boolean) = change { it.copy(restFollowsGoal = value) }
    fun setAutoStartRest(value: Boolean) = change { it.copy(autoStartRest = value) }
    fun setRestVibrate(value: Boolean) = change { it.copy(restVibrate = value) }
    fun setRestSound(value: Boolean) = change { it.copy(restSound = value) }
    fun setKeepScreenOn(value: Boolean) = change { it.copy(keepScreenOn = value) }
    fun setShowSuggestions(value: Boolean) = change { it.copy(showSuggestions = value) }
    fun setSmallestPlateKg(value: Double) = change { it.copy(smallestPlateKg = value) }
    fun setStaleHours(value: Int) = change { it.copy(staleHours = value) }
    fun setWeekStartsMonday(value: Boolean) = change { it.copy(weekStartsMonday = value) }
}
