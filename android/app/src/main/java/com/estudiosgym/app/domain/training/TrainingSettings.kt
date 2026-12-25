package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.anatomy.BodyLook
import java.time.DayOfWeek
import kotlinx.serialization.Serializable

/** Descanso por defecto de fábrica (solo cuenta si el usuario desmarca «según mi objetivo»). */
const val DEFAULT_REST_SECONDS = 120

/** Opciones de cada ajuste de la pantalla Ajustes › Entreno. */
val REST_SECONDS_OPTIONS = 60..300
const val REST_SECONDS_STEP = 15
val PLATE_OPTIONS_KG = listOf(0.5, 1.0, 1.25, 2.5)
val STALE_HOURS_OPTIONS = listOf(2, 3, 4, 6)

/** Barras que se pueden elegir en las herramientas (la olímpica de 20 kg es la de fábrica). */
val BAR_OPTIONS_KG = listOf(10.0, 15.0, 20.0)
const val DEFAULT_BAR_KG = 20.0

/**
 * Preferencias de entreno del usuario. Se guardan en el móvil y entran en la copia de seguridad.
 * Cada valor se corrige a una opción válida con [sanitized]: un valor raro (copia manipulada, versión futura) nunca rompe nada.
 */
@Serializable
data class TrainingSettings(
    /** Descanso de los ejercicios nuevos (60–300 s); solo se usa con [restFollowsGoal] desactivado. */
    val defaultRestSeconds: Int = DEFAULT_REST_SECONDS,
    /** Los ejercicios nuevos descansan lo que corresponde a su objetivo (por defecto); si no, [defaultRestSeconds] tal cual. */
    val restFollowsGoal: Boolean = true,
    /** Empezar el descanso solo al marcar una serie. */
    val autoStartRest: Boolean = true,
    val restVibrate: Boolean = true,
    /** Tono de notificación del sistema al acabar el descanso. */
    val restSound: Boolean = false,
    val keepScreenOn: Boolean = true,
    val showSuggestions: Boolean = true,
    /** El disco más pequeño disponible: las sugerencias de barra se redondean a múltiplos de dos discos (uno por lado). */
    val smallestPlateKg: Double = 1.25,
    /** El peso de la barra (10, 15 o 20 kg): lo usan la calculadora de discos, los porcentajes y el redondeo de sugerencias. */
    val barKg: Double = DEFAULT_BAR_KG,
    /** Los discos que tiene el usuario (de mayor a menor): los que usa la calculadora de discos. */
    val availablePlates: List<Double> = DEFAULT_PLATES_KG,
    /** Horas sin actividad a partir de las cuales se pregunta por un entreno olvidado. */
    val staleHours: Int = 3,
    val weekStartsMonday: Boolean = true,
    /** El aspecto del cuerpo 3D, uno para toda la app (no es de entreno, pero se guarda y se copia con los demás ajustes). */
    val bodyLook: BodyLook = BodyLook.MUSCLES,
) {
    /** El primer día de la semana en las estadísticas. */
    val firstDayOfWeek: DayOfWeek get() = if (weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY

    /** El descanso literal de los ejercicios nuevos; null = el que corresponde al objetivo. */
    val newExerciseRestSeconds: Int? get() = if (restFollowsGoal) null else defaultRestSeconds

    /** El umbral del aviso de entreno olvidado en milisegundos. */
    val staleMs: Long get() = staleHours * 60L * 60 * 1000

    /** Lo que se carga como mínimo en una barra: un disco a cada lado. */
    val barbellStepKg: Double get() = 2 * smallestAvailableKg

    /** El disco más pequeño de los que se tienen: una sola fuente para el redondeo y los porcentajes. */
    val smallestAvailableKg: Double get() = availablePlates.lastOrNull() ?: smallestPlateKg

    /** Lleva cada valor a una opción válida (el descanso al múltiplo de 15 s más cercano dentro del rango). */
    fun sanitized(): TrainingSettings {
        val validSmallest = PLATE_OPTIONS_KG.firstOrNull { it == smallestPlateKg } ?: TrainingSettings().smallestPlateKg
        val cleaned = PLATE_CHOICES_KG.filter { it in availablePlates }.ifEmpty { DEFAULT_PLATES_KG }
        // Ajustes antiguos (o una copia vieja) solo traían el disco más pequeño: con los discos de fábrica se parte de él.
        val plates = if (cleaned == DEFAULT_PLATES_KG && validSmallest != TrainingSettings().smallestPlateKg) {
            PLATE_CHOICES_KG.filter { it == validSmallest || (it in DEFAULT_PLATES_KG && it >= validSmallest) }
        } else cleaned
        return copy(
            defaultRestSeconds = (Math.round(defaultRestSeconds.toDouble() / REST_SECONDS_STEP).toInt() * REST_SECONDS_STEP)
                .coerceIn(REST_SECONDS_OPTIONS),
            // El disco de ajuste sigue siempre al más pequeño que se tiene (si es de los que admite).
            smallestPlateKg = plates.last().takeIf { it in PLATE_OPTIONS_KG } ?: validSmallest,
            barKg = BAR_OPTIONS_KG.firstOrNull { it == barKg } ?: DEFAULT_BAR_KG,
            availablePlates = plates,
            staleHours = if (staleHours in STALE_HOURS_OPTIONS) staleHours else TrainingSettings().staleHours,
        )
    }
}

/** El descanso de un ejercicio nuevo: [restSeconds] tal cual si hay uno elegido; con null, el del objetivo. */
fun RepScheme.withDefaultRest(restSeconds: Int?): RepScheme =
    if (restSeconds == null) this else copy(restSeconds = restSeconds)
