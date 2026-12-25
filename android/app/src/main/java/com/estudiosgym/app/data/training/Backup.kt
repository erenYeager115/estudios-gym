package com.estudiosgym.app.data.training

import com.estudiosgym.app.domain.training.AGES
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.HEIGHTS_CM
import com.estudiosgym.app.domain.training.MAX_REPS
import com.estudiosgym.app.domain.training.MAX_SECONDS
import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.RATING_STARS
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.TrainingSettings
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.cleanNote
import com.estudiosgym.app.domain.training.withIds
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val APP = "estudios-gym"
private const val FORMAT = 5

/** Las notas de los ejercicios van desde este formato. */
private const val FIRST_FORMAT_WITH_RATINGS = 5

/** El aspecto del cuerpo («Animación» o «Anatomía») va en los ajustes desde este formato. */
internal const val FIRST_FORMAT_WITH_BODY_LOOK = 5

/** Hasta el formato 2 la rutina no tenía ids y los entrenos solo `dayIndex`. */
private const val LAST_FORMAT_WITHOUT_ROUTINE_IDS = 2

/** Copia de seguridad que el usuario guarda donde quiera. Las fechas van en ISO-8601. */
@Serializable
data class Backup(
    val app: String = APP,
    val format: Int = FORMAT,
    val exportedAt: String,
    val profile: UserProfile?,
    val routine: Routine?,
    val sessions: List<BackupSession>,
    val bodyWeights: List<BackupWeight>,
    val increments: Map<String, Double>,
    val savedStudies: List<String>,
    /** Solo el resumen de cada análisis de técnica: ni vídeos ni puntos. Las copias del formato 1 no lo traen. */
    val techniqueAnalyses: List<BackupAnalysis> = emptyList(),
    /** Los ajustes de entreno. Las copias anteriores al formato 4 no los traen: al importar se conservan los actuales. */
    val trainingSettings: TrainingSettings? = null,
    /** Estrellas por id de ejercicio. null en las copias anteriores al formato 5: al importar se conservan las actuales. */
    val exerciseRatings: Map<String, Int>? = null,
)

@Serializable
data class BackupSession(
    val startedAt: String,
    val endedAt: String,
    val dayIndex: Int,
    val dayName: String,
    val bodyWeightKg: Double?,
    val exercises: List<BackupExercise>,
    /** La rutina con la que se hizo; null en un entreno libre. Las copias 1 y 2 no lo traen: se deduce de `dayIndex`. */
    val routineId: Long? = null,
    /** Milisegundos en pausa explícita del cronómetro (se descuentan del tiempo de entreno). */
    val pausedMs: Long = 0,
    /** Nota del usuario sobre el entreno. Las copias anteriores al formato 4 no la traen. */
    val note: String? = null,
)

@Serializable
data class BackupExercise(
    val exerciseId: String,
    val measure: Measure,
    val repMin: Int,
    val repMax: Int,
    val plannedSets: Int,
    val restSeconds: Int,
    val effort: Effort?,
    val skipped: Boolean,
    val sets: List<BackupSet>,
    /** Nota del usuario sobre el ejercicio en ese entreno. Las copias anteriores al formato 4 no la traen. */
    val note: String? = null,
)

@Serializable
data class BackupSet(val weightKg: Double, val reps: Int, val warmup: Boolean)

@Serializable
data class BackupWeight(val at: String, val kg: Double)

/**
 * Resumen de un análisis de técnica. [side], [view], [unseenFraction] y [rulesVersion] son opcionales
 * para leer copias que no los traigan.
 */
@Serializable
data class BackupAnalysis(
    val exerciseId: String,
    val createdAt: String,
    val durationMs: Long,
    val repCount: Int,
    /** 1 a 10; 0 = sin nota (no se vio lo bastante del cuerpo para puntuar). */
    val score: Int,
    val reliable: Boolean,
    val markers: List<BackupMarker>,
    val side: String = "RIGHT",
    val view: String = "SIDE",
    val unseenFraction: Float = 0f,
    val rulesVersion: Int = 0,
)

@Serializable
data class BackupMarker(
    val code: String,
    val verdict: String,
    val severity: Int,
    val rep: Int,
    val frameIndex: Int,
    val timeMs: Long,
    val alsoInReps: List<Int> = emptyList(),
)

sealed interface BackupResult {
    data class Ok(val backup: Backup) : BackupResult
    data object NotABackup : BackupResult
    data object TooNew : BackupResult
}

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun encodeBackup(backup: Backup): String = json.encodeToString(backup)

/** Lee un fichero elegido por el usuario. Ante cualquier duda, no vale: importar sustituye todo. */
fun decodeBackup(text: String): BackupResult = runCatching {
    val root = json.parseToJsonElement(text).jsonObject
    if (root["app"]?.jsonPrimitive?.content != APP) return BackupResult.NotABackup
    // La versión se mira antes que el resto: una copia más nueva puede tener otra forma.
    if (root.getValue("format").jsonPrimitive.int > FORMAT) return BackupResult.TooNew
    val backup = upgraded(json.decodeFromString<Backup>(text))
    if (valid(backup)) BackupResult.Ok(backup) else BackupResult.NotABackup
}.getOrDefault(BackupResult.NotABackup)

/**
 * Las copias 1 y 2 traen la rutina como días sin id y los entrenos solo con `dayIndex`: se les da la misma
 * conversión que hace la migración de la base de datos (ids 1..n por posición, `routineId = dayIndex + 1`).
 * Las notas se limpian y los ajustes se llevan a opciones válidas: un valor raro nunca rompe nada.
 */
private fun upgraded(backup: Backup): Backup {
    val old = backup.format <= LAST_FORMAT_WITHOUT_ROUTINE_IDS
    return backup.copy(
        trainingSettings = backup.trainingSettings?.sanitized(),
        // Una nota fuera de rango se descarta sola: no invalida la copia.
        exerciseRatings = backup.exerciseRatings?.takeIf { backup.format >= FIRST_FORMAT_WITH_RATINGS }
            ?.filterValues { it in RATING_STARS },
        routine = if (old) backup.routine?.withIds() else backup.routine,
        sessions = backup.sessions.map { session ->
            // Las pausas no pueden pasar de la duración: un cierre en la última serie puede dejar pausas posteriores.
            val duration = Instant.parse(session.endedAt).toEpochMilli() - Instant.parse(session.startedAt).toEpochMilli()
            val paused = if (duration >= 0) session.pausedMs.coerceIn(0, duration) else session.pausedMs
            session.copy(
                routineId = if (old && session.routineId == null) session.dayIndex + 1L else session.routineId,
                pausedMs = paused,
                note = cleanNote(session.note),
                exercises = session.exercises.map { it.copy(note = cleanNote(it.note)) },
            )
        },
    )
}

/** Las notas que se guardan al importar: estrellas válidas de ejercicios que existen. */
fun importableRatings(saved: Map<String, Int>, known: (String) -> Boolean): Map<String, Int> =
    saved.filter { (id, stars) -> stars in RATING_STARS && known(id) }

/** Sin límite práctico de rutinas; este tope solo evita copias absurdas. */
private const val MAX_ROUTINES = 500
private const val MAX_PLANNED = 20

/** Los valores fuera de rango romperían pantallas o cálculos. Instant.parse lanza si la fecha está mal. */
private fun valid(backup: Backup): Boolean {
    val profileOk = backup.profile?.let {
        it.age in AGES && it.heightCm in HEIGHTS_CM && it.weightKg in BODY_WEIGHT_RANGE &&
            it.targetWeightKg in BODY_WEIGHT_RANGE && it.daysPerWeek in 2..6 && it.minutesPerSession in 15..240
    } ?: true
    val routineOk = backup.routine?.days?.let { days ->
        days.size <= MAX_ROUTINES &&
            days.all { it.id > 0 } && days.map { it.id }.toSet().size == days.size && days.all { day ->
            day.exercises.all {
                it.sets in 1..20 && it.repMin in 0..MAX_SECONDS && it.repMax in it.repMin..MAX_SECONDS &&
                    it.restSeconds in 0..MAX_SECONDS &&
                    it.planned.size <= MAX_PLANNED &&
                    (it.planned.isEmpty() || it.sets == it.planned.size) &&
                    it.planned.all { p -> p.reps in 0..MAX_SECONDS && (p.weightKg ?: 0.0).let { w -> w.isFinite() && w in 0.0..MAX_WEIGHT_KG } }
            }
        }
    } ?: true
    val sessionsOk = backup.sessions.all { session ->
        Instant.parse(session.endedAt) >= Instant.parse(session.startedAt) &&
            session.dayIndex >= 0 &&
            (session.routineId == null || session.routineId > 0) &&
            (session.bodyWeightKg == null || session.bodyWeightKg in BODY_WEIGHT_RANGE) &&
            session.exercises.all { exercise ->
                val maxReps = if (exercise.measure == Measure.SECONDS) MAX_SECONDS else MAX_REPS
                exercise.repMin >= 0 && exercise.repMax >= exercise.repMin && exercise.plannedSets >= 0 &&
                    exercise.restSeconds >= 0 &&
                    exercise.sets.all { it.weightKg in 0.0..MAX_WEIGHT_KG && it.reps in 0..maxReps }
            }
    }
    val weightsOk = backup.bodyWeights.all { Instant.parse(it.at) != null && it.kg in BODY_WEIGHT_RANGE }
    return profileOk && routineOk && sessionsOk && weightsOk && backup.techniqueAnalyses.all(::analysisOk) &&
        backup.increments.values.all { it > 0 && it <= 100 }
}

private const val MAX_CODE = 64
private const val MAX_ANALYSIS_MS = 24L * 60 * 60 * 1000

private fun analysisOk(a: BackupAnalysis): Boolean {
    Instant.parse(a.createdAt)
    return a.exerciseId.length in 1..MAX_CODE && a.durationMs in 0..MAX_ANALYSIS_MS && a.repCount in 1..MAX_REPS &&
        a.score in 0..10 && a.side in listOf("LEFT", "RIGHT") && a.view in listOf("SIDE", "OBLIQUE", "FRONTAL") &&
        a.unseenFraction in 0f..1f && a.rulesVersion >= 0 && a.markers.size <= 100 &&
        a.markers.all { m ->
            m.code.length in 1..MAX_CODE && m.verdict in listOf("GOOD", "FAULT") && m.severity in 0..3 &&
                m.rep >= 1 && m.frameIndex >= 0 && m.timeMs >= 0 && m.alsoInReps.size <= MAX_REPS && m.alsoInReps.all { it >= 1 }
        }
}
