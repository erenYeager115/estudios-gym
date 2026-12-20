package com.estudiosgym.app.domain.training

import java.time.DayOfWeek
import kotlinx.serialization.Serializable

/** Descanso de fábrica: con él se conserva el descanso según el objetivo del usuario (ver [RepScheme.withDefaultRest]). */
const val DEFAULT_REST_SECONDS = 120

/** Opciones de cada ajuste de la pantalla Ajustes › Entreno. */
val REST_SECONDS_OPTIONS = 60..300
const val REST_SECONDS_STEP = 15
val PLATE_OPTIONS_KG = listOf(0.5, 1.0, 1.25, 2.5)
val STALE_HOURS_OPTIONS = listOf(2, 3, 4, 6)

/**
 * Preferencias de entreno del usuario. Se guardan en el móvil y entran en la copia de seguridad.
 * Cada valor se corrige a una opción válida con [sanitized]: un valor raro (copia manipulada, versión futura) nunca rompe nada.
 */
@Serializable
data class TrainingSettings(
    /** Descanso de los ejercicios nuevos (60–300 s). */
    val defaultRestSeconds: Int = DEFAULT_REST_SECONDS,
    /** Empezar el descanso solo al marcar una serie. */
    val autoStartRest: Boolean = true,
    val restVibrate: Boolean = true,
    /** Tono de notificación del sistema al acabar el descanso. */
    val restSound: Boolean = false,
    val keepScreenOn: Boolean = true,
    val showSuggestions: Boolean = true,
    /** El disco más pequeño disponible: las sugerencias de barra se redondean a múltiplos de dos discos (uno por lado). */
    val smallestPlateKg: Double = 1.25,
    /** Horas sin actividad a partir de las cuales se pregunta por un entreno olvidado. */
    val staleHours: Int = 3,
    val weekStartsMonday: Boolean = true,
) {
    /** El primer día de la semana en las estadísticas. */
    val firstDayOfWeek: DayOfWeek get() = if (weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY

    /** El umbral del aviso de entreno olvidado en milisegundos. */
    val staleMs: Long get() = staleHours * 60L * 60 * 1000

    /** Lo que se carga como mínimo en una barra: un disco a cada lado. */
    val barbellStepKg: Double get() = 2 * smallestPlateKg

    /** Lleva cada valor a una opción válida (el descanso al múltiplo de 15 s más cercano dentro del rango). */
    fun sanitized(): TrainingSettings = copy(
        defaultRestSeconds = (Math.round(defaultRestSeconds.toDouble() / REST_SECONDS_STEP).toInt() * REST_SECONDS_STEP)
            .coerceIn(REST_SECONDS_OPTIONS),
        smallestPlateKg = PLATE_OPTIONS_KG.firstOrNull { it == smallestPlateKg } ?: TrainingSettings().smallestPlateKg,
        staleHours = if (staleHours in STALE_HOURS_OPTIONS) staleHours else TrainingSettings().staleHours,
    )
}

/** El descanso de un ejercicio nuevo: el elegido por el usuario; con el de fábrica se conserva el del objetivo. */
fun RepScheme.withDefaultRest(defaultRestSeconds: Int): RepScheme =
    if (defaultRestSeconds == DEFAULT_REST_SECONDS) this else copy(restSeconds = defaultRestSeconds)
