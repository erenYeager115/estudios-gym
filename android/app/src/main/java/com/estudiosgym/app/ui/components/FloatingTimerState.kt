package com.estudiosgym.app.ui.components

import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.domain.training.WorkoutClock
import com.estudiosgym.app.domain.training.formatElapsed

/** Ruta de la pantalla del entreno: ahí el tiempo va en la cabecera y el botón flotante sobra. */
const val WORKOUT_ROUTE = "workout"

/**
 * El botón flotante se ve con un entreno en curso, en cualquier pantalla menos la del propio entreno,
 * y no con el teclado abierto ni con un diálogo encima. Sin ruta conocida (arranque) tampoco.
 */
fun floatingTimerVisible(route: String?, hasWorkout: Boolean, keyboardOpen: Boolean, dialogOpen: Boolean): Boolean =
    hasWorkout && route != null && route != WORKOUT_ROUTE && !keyboardOpen && !dialogOpen

/** El tiempo del entreno en mm:ss (h:mm:ss pasada una hora); congelado si hay una pausa en curso. */
fun timerText(clock: ActiveClock, now: Long): String =
    formatElapsed(WorkoutClock.elapsedMs(clock.startedAt, clock.pausedAt, clock.pausedMs, now))

/** Lo que dice el botón de pausa según el estado. */
fun timerActionLabel(paused: Boolean): String = if (paused) "Reanudar" else "Pausar"

/** Posición relativa (0..1) dentro del espacio libre; así sobrevive a girar el móvil. */
data class FloatingPosition(val x: Float, val y: Float)

/** Posición en píxeles dentro del contenedor. */
data class FloatingOffset(val x: Float, val y: Float)

/** Abajo a la derecha, un poco por encima del borde. */
val DEFAULT_FLOATING_POSITION = FloatingPosition(1f, 0.92f)

/** Lo guardado puede estar corrupto: lo que no sea un número se cambia por la posición por defecto. */
fun sanePosition(x: Float, y: Float): FloatingPosition =
    if (!x.isFinite() || !y.isFinite()) DEFAULT_FLOATING_POSITION
    else FloatingPosition(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))

private fun span(container: Float, size: Float, margin: Float) = (container - size - 2 * margin).coerceAtLeast(0f)

/** Dónde dibujar el botón: siempre dentro de los bordes, con margen; un contenedor pequeño no falla. */
fun floatingOffset(position: FloatingPosition, width: Float, height: Float, size: Float, margin: Float): FloatingOffset {
    val p = sanePosition(position.x, position.y)
    return FloatingOffset(margin + p.x * span(width, size, margin), margin + p.y * span(height, size, margin))
}

/** Lo contrario: la posición relativa de un punto en píxeles (al arrastrar), recortada a los bordes. */
fun floatingPositionAt(x: Float, y: Float, width: Float, height: Float, size: Float, margin: Float): FloatingPosition {
    fun fraction(value: Float, container: Float): Float {
        val s = span(container, size, margin)
        return if (s <= 0f) 0f else ((value - margin) / s).coerceIn(0f, 1f)
    }
    return FloatingPosition(fraction(x, width), fraction(y, height))
}
