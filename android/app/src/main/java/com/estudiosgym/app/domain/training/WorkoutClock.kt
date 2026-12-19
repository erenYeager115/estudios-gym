package com.estudiosgym.app.domain.training

/**
 * Tiempo de un entreno. Cuenta de principio a fin, descansos incluidos (es el tiempo en el gimnasio):
 * solo la pausa explícita del cronómetro lo descuenta.
 */
object WorkoutClock {
    /**
     * `now − startedAt − pausedMs − (now − pausedAt)` si hay una pausa en curso. Nunca es negativo,
     * aunque el reloj del móvil cambie hacia atrás.
     */
    fun elapsedMs(startedAt: Long, pausedAt: Long?, pausedMs: Long, now: Long): Long {
        val currentPause = if (pausedAt == null) 0L else (now - pausedAt).coerceAtLeast(0L)
        return (now - startedAt - pausedMs - currentPause).coerceAtLeast(0L)
    }
}
