package com.estudiosgym.app.domain.training

import java.time.Duration
import java.time.Instant

/** Los cronómetros salen del reloj, no de un contador: aguantan giros y segundo plano. */
data class RestTimer(val endsAt: Instant) {
    /** Redondeando hacia arriba: mientras quede algo, no marca 0. */
    fun remainingSeconds(now: Instant): Long = (Duration.between(now, endsAt).toMillis().coerceAtLeast(0) + 999) / 1000
}

const val PREP_SECONDS = 5L

/** Ejercicio por tiempo: unos segundos para colocarse y después se cuenta. */
data class HoldTimer(val startedAt: Instant) {
    private fun elapsed(now: Instant) = Duration.between(startedAt, now).toMillis()

    fun prepSeconds(now: Instant): Long = ((PREP_SECONDS * 1000 - elapsed(now)).coerceAtLeast(0) + 999) / 1000

    fun heldSeconds(now: Instant): Long = (elapsed(now) / 1000 - PREP_SECONDS).coerceIn(0, MAX_SECONDS.toLong())
}
