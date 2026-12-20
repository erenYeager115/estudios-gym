package com.estudiosgym.app.service

import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.domain.training.WorkoutClock
import com.estudiosgym.app.domain.training.formatElapsed
import com.estudiosgym.app.ui.components.timerActionLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lo que enseña la notificación fija. Sin Android, para poder probarlo. */
data class NotificationContent(
    val title: String,
    val text: String,
    /** Con el cronómetro del sistema (corre solo, sin actualizar cada segundo) o con el tiempo congelado. */
    val chronometer: Boolean,
    /** Hora (ms de época) en la que habría empezado un entreno sin pausas: base del cronómetro. */
    val baseTimeMs: Long,
    val toggleLabel: String,
)

/**
 * Corriendo: el cronómetro del sistema cuenta desde `startedAt + pausedMs`, así no hay que tocar la
 * notificación cada segundo (ahorra batería). En pausa: tiempo congelado y «en pausa».
 */
fun notificationContent(clock: ActiveClock, now: Long): NotificationContent {
    val paused = clock.pausedAt != null
    val elapsed = formatElapsed(WorkoutClock.elapsedMs(clock.startedAt, clock.pausedAt, clock.pausedMs, now))
    return NotificationContent(
        title = if (paused) "Entreno en curso · en pausa" else "Entreno en curso",
        text = if (paused) "$elapsed · ${clock.title}" else clock.title,
        chronometer = !paused,
        baseTimeMs = clock.startedAt + clock.pausedMs,
        toggleLabel = timerActionLabel(paused),
    )
}

/** La burbuja solo se enseña con la app en segundo plano, con permiso de superposición y un entreno en curso. */
fun bubbleWanted(appInForeground: Boolean, canDrawOverlays: Boolean, hasWorkout: Boolean): Boolean =
    !appInForeground && canDrawOverlays && hasWorkout

/**
 * Si alguna pantalla de la app está visible. Cuenta las actividades iniciadas: al girar el móvil la
 * actividad se para y arranca otra casi a la vez, y el servicio espera un instante antes de dibujar la burbuja.
 */
class AppVisibility {
    private var started = 0
    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    fun onActivityStarted() {
        started++
        _foreground.value = true
    }

    fun onActivityStopped() {
        started = (started - 1).coerceAtLeast(0)
        _foreground.value = started > 0
    }
}
