package com.estudiosgym.app.data.training

import android.content.Context
import android.content.SharedPreferences
import com.estudiosgym.app.domain.anatomy.bodyLookNamed
import com.estudiosgym.app.domain.training.TrainingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Las preferencias de entreno. Existe para probar los ViewModels sin Android; la real es [SharedPrefsSettingsStore]. */
interface SettingsStore {
    val training: Flow<TrainingSettings>

    /** El valor de ahora mismo (para quien lo necesita una vez, sin suscribirse). */
    val current: TrainingSettings

    /** Cambia los ajustes de forma atómica: el cambio se aplica sobre el valor más reciente. */
    suspend fun update(change: (TrainingSettings) -> TrainingSettings)
}

/** En memoria: para las pruebas y como valor por defecto. */
class InMemorySettingsStore(initial: TrainingSettings = TrainingSettings()) : SettingsStore {
    private val state = MutableStateFlow(initial.sanitized())
    override val training: Flow<TrainingSettings> = state.asStateFlow()
    override val current: TrainingSettings get() = state.value
    override suspend fun update(change: (TrainingSettings) -> TrainingSettings) {
        state.value = change(state.value).sanitized()
    }
}

/** Guarda los ajustes en las preferencias del móvil (sin librerías nuevas). Un valor ilegible vuelve al de fábrica. */
class SharedPrefsSettingsStore(context: Context, name: String = "training_settings") : SettingsStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    override val training: Flow<TrainingSettings> = state.asStateFlow()
    override val current: TrainingSettings get() = state.value

    override suspend fun update(change: (TrainingSettings) -> TrainingSettings) {
        synchronized(this) {
            val next = change(state.value).sanitized()
            write(next)
            state.value = next
        }
    }

    private fun read(): TrainingSettings {
        val d = TrainingSettings()
        // Cada clave se lee por separado: una mal escrita no tira las demás.
        fun bool(key: String, default: Boolean) = runCatching { prefs.getBoolean(key, default) }.getOrDefault(default)
        fun int(key: String, default: Int) = runCatching { prefs.getInt(key, default) }.getOrDefault(default)
        val plate = runCatching { prefs.getFloat("smallestPlateKg", d.smallestPlateKg.toFloat()).toDouble() }.getOrDefault(d.smallestPlateKg)
        return TrainingSettings(
            defaultRestSeconds = int("defaultRestSeconds", d.defaultRestSeconds),
            restFollowsGoal = bool("restFollowsGoal", d.restFollowsGoal),
            autoStartRest = bool("autoStartRest", d.autoStartRest),
            restVibrate = bool("restVibrate", d.restVibrate),
            restSound = bool("restSound", d.restSound),
            keepScreenOn = bool("keepScreenOn", d.keepScreenOn),
            showSuggestions = bool("showSuggestions", d.showSuggestions),
            smallestPlateKg = plate,
            barKg = runCatching { prefs.getFloat("barKg", d.barKg.toFloat()).toDouble() }.getOrDefault(d.barKg),
            availablePlates = readPlates(d.availablePlates),
            staleHours = int("staleHours", d.staleHours),
            weekStartsMonday = bool("weekStartsMonday", d.weekStartsMonday),
            bodyLook = bodyLookNamed(runCatching { prefs.getString("bodyLook", null) }.getOrNull()),
        ).sanitized()
    }

    /** Los discos van como texto («25,20,15…»); lo ilegible vuelve a los de fábrica. */
    private fun readPlates(default: List<Double>): List<Double> = runCatching {
        prefs.getString("availablePlates", null)?.split(',')?.map { it.trim().toDouble() }
    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: default

    private fun write(s: TrainingSettings) {
        prefs.edit()
            .putInt("defaultRestSeconds", s.defaultRestSeconds)
            .putBoolean("restFollowsGoal", s.restFollowsGoal)
            .putBoolean("autoStartRest", s.autoStartRest)
            .putBoolean("restVibrate", s.restVibrate)
            .putBoolean("restSound", s.restSound)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putBoolean("showSuggestions", s.showSuggestions)
            .putFloat("smallestPlateKg", s.smallestPlateKg.toFloat())
            .putFloat("barKg", s.barKg.toFloat())
            .putString("availablePlates", s.availablePlates.joinToString(","))
            .putInt("staleHours", s.staleHours)
            .putBoolean("weekStartsMonday", s.weekStartsMonday)
            .putString("bodyLook", s.bodyLook.name)
            .apply()
    }
}
