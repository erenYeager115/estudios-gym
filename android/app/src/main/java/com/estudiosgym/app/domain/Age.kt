package com.estudiosgym.app.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

fun relativeAge(published: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(published, today)
    if (days <= 0) return "hoy"
    if (days < 30) return if (days == 1L) "hace 1 día" else "hace $days días"
    val months = ChronoUnit.MONTHS.between(published, today).coerceAtLeast(1)
    if (months < 12) return if (months == 1L) "hace 1 mes" else "hace $months meses"
    val years = ChronoUnit.YEARS.between(published, today)
    return if (years == 1L) "hace 1 año" else "hace $years años"
}

enum class AgeFilter(val label: String) {
    M6("6 meses"), Y1("1 año"), Y3("3 años"), Y5("5 años"), ALL("Todo");

    fun cutoff(today: LocalDate): LocalDate? = when (this) {
        M6 -> today.minusMonths(6)
        Y1 -> today.minusYears(1)
        Y3 -> today.minusYears(3)
        Y5 -> today.minusYears(5)
        ALL -> null
    }
}

private val STALE_AFTER: Duration = Duration.ofDays(7)

fun isStale(generatedAt: Instant?, now: Instant): Boolean =
    generatedAt == null || Duration.between(generatedAt, now) > STALE_AFTER

/** Lee las horas ISO 8601 del catálogo (con zona); null si no se entienden. */
fun parseInstant(text: String): Instant? = try {
    OffsetDateTime.parse(text).toInstant()
} catch (e: DateTimeParseException) {
    null
}
