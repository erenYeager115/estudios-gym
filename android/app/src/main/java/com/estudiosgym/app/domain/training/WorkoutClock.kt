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

/** 754_000 -> "12:34"; pasada una hora, "1:02:03". */
fun formatElapsed(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0) "$hours:$mm:$ss" else "$mm:$ss"
}
