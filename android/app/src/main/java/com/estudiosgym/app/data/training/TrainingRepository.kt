package com.estudiosgym.app.data.training

import androidx.room.withTransaction
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.db.BodyWeightEntity
import com.estudiosgym.app.data.db.IncrementEntity
import com.estudiosgym.app.data.db.ProfileEntity
import com.estudiosgym.app.data.db.RoutineEntity
import com.estudiosgym.app.data.db.SavedEntity
import com.estudiosgym.app.data.db.SessionEntity
import com.estudiosgym.app.data.db.SessionExerciseEntity
import com.estudiosgym.app.data.db.SessionExerciseWithSets
import com.estudiosgym.app.data.db.SessionWithExercises
import com.estudiosgym.app.data.db.SetEntity
import com.estudiosgym.app.data.technique.AnalysisEntity
import com.estudiosgym.app.data.technique.AnalysisWithMarkers
import com.estudiosgym.app.data.technique.MarkerEntity
import com.estudiosgym.app.domain.progress.LoggedExercise
import com.estudiosgym.app.domain.training.Effort
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.MAX_REPS
import com.estudiosgym.app.domain.training.MAX_SECONDS
import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.indexOf
import com.estudiosgym.app.domain.training.withIds
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.Suggestion
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.isRecord
import com.estudiosgym.app.domain.training.repScheme
import com.estudiosgym.app.domain.training.suggest
import com.estudiosgym.app.domain.training.volumeKg
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val DEFAULT_INCREMENT = 2.5
private const val HISTORY_FOR_SUGGESTION = 20
private const val DEFAULT_BODY_KG = 70.0
val BODY_WEIGHT_RANGE = 20.0..300.0

/** Lo que se saca del historial para un ejercicio del entreno en curso. */
private data class FromHistory(val suggestion: Suggestion?, val previousBestKg: Double?, val increment: Double)

private data class HistoryKey(val exerciseId: String, val repMin: Int, val repMax: Int, val sets: Int)

/** Punto único de acceso a los datos de entreno del usuario. */
class TrainingRepository(
    private val db: AppDatabase,
    private val catalog: ExerciseCatalog,
    private val clock: Clock = Clock.systemUTC(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val dao = db.training()
    private val json = Json { ignoreUnknownKeys = true }

    // Apuntar series no cambia lo que dice el historial: se calcula una vez por ejercicio.
    private val computed = ConcurrentHashMap<HistoryKey, FromHistory>()

    val profile: Flow<UserProfile?> = dao.profile().map(::decodeProfile).flowOn(io)
    val routine: Flow<Routine?> = dao.routine().map(::decodeRoutine).flowOn(io)
    val activeSession: Flow<SessionDetail?> = dao.activeSession().map { it?.let { s -> detail(s, suggestions = true) } }.flowOn(io)
    /** Para saber si hay un entreno en curso sin cargarlo entero. */
    val activeHeader: Flow<SessionHeader?> = dao.activeHeader().map { it?.let(::header) }
    val history: Flow<List<SessionHeader>> = dao.history().map { list -> list.map(::header) }
    val historyEntries: Flow<List<HistoryEntry>> =
        dao.historyWithCounts().map { list -> list.map { HistoryEntry(header(it.session), it.workingSets) } }
    val bodyWeights: Flow<List<BodyWeight>> =
        dao.bodyWeights().map { list -> list.map { BodyWeight(it.id, Instant.ofEpochMilli(it.at), it.kg) } }
    /** Las series hechas de los entrenos terminados. Apuntar series del entreno en curso no lo cambia. */
    val trainingLog: Flow<TrainingLog> = combine(dao.finishedSessions(), bodyWeights, profile) { sessions, weights, profile ->
        TrainingLog(sessions.flatMap { logged(it, weights, profile?.weightKg) }, weights, profile)
    }.distinctUntilChanged().flowOn(io)

    // ── Perfil y rutina ──────────────────────────────────────────────────────

    suspend fun saveProfileAndRoutine(profile: UserProfile, routine: Routine) = write {
        require(!routine.isEmpty) { "la rutina no tiene ejercicios" }
        // El cuestionario no pregunta la tabla de comparación: se conserva la ya elegida.
        val compareAs = profile.compareAs ?: decodeProfile(dao.profileJson())?.compareAs
        dao.setProfile(ProfileEntity(1, json.encodeToString(profile.copy(compareAs = compareAs))))
        dao.setRoutine(RoutineEntity(1, json.encodeToString(routine.withIds())))
        if (dao.bodyWeightList().firstOrNull()?.kg != profile.weightKg) {
            dao.insertBodyWeight(BodyWeightEntity(at = clock.millis(), kg = profile.weightKg))
        }
    }

    suspend fun setCompareAs(sex: Sex) = write {
        require(sex == Sex.MALE || sex == Sex.FEMALE) { "hay que elegir una tabla" }
        decodeProfile(dao.profileJson())?.let { dao.setProfile(ProfileEntity(1, json.encodeToString(it.copy(compareAs = sex)))) }
        Unit
    }

    suspend fun saveRoutine(routine: Routine) = write { dao.setRoutine(RoutineEntity(1, json.encodeToString(routine.withIds()))) }

    /** Cambia la rutina guardada en una sola operación, sin pisar un cambio anterior. */
    suspend fun editRoutine(change: (Routine) -> Routine) = write {
        decodeRoutine(dao.routineJson())?.let { dao.setRoutine(RoutineEntity(1, json.encodeToString(change(it).withIds()))) }
        Unit
    }

    /** El día que sigue al último entrenado, saltando los que no tienen ejercicios. */
    suspend fun nextDayIndex(): Int = withContext(io) {
        val days = decodeRoutine(dao.routineJson())?.days.orEmpty()
        if (days.isEmpty()) return@withContext 0
        val start = dao.lastDayIndex()?.let { (it + 1) % days.size } ?: 0
        days.indices.map { (start + it) % days.size }.firstOrNull { days[it].exercises.isNotEmpty() } ?: start
    }

    // ── Entreno en curso ─────────────────────────────────────────────────────

    /** Hasta la migración de sesiones (tarea 4) la sesión sigue guardando la posición de la rutina. */
    suspend fun startSession(routineId: Long): Long = write {
        dao.activeSessionId()?.let { return@write it }
        // La sugerencia depende de la fecha: cada entreno la calcula de nuevo.
        computed.clear()
        val routine = requireNotNull(decodeRoutine(dao.routineJson())) { "no hay rutina" }
        val dayIndex = routine.indexOf(routineId)
        val day = requireNotNull(routine.days.getOrNull(dayIndex)) { "no hay ese día" }
        require(day.exercises.isNotEmpty()) { "el día no tiene ejercicios" }
        val sessionId = dao.insertSession(
            SessionEntity(
                startedAt = clock.millis(), endedAt = null, dayIndex = dayIndex, dayName = day.name,
                bodyWeightKg = dao.bodyWeightList().firstOrNull()?.kg,
            ),
        )
        day.exercises.forEachIndexed { position, entry -> insertExercise(sessionId, position, entry, entry.sets) }
        sessionId
    }

    private suspend fun insertExercise(sessionId: Long, position: Int, entry: RoutineExercise, count: Int) {
        val measure = catalog.find(entry.exerciseId)?.measure ?: Measure.REPS
        val id = dao.insertExercise(
            SessionExerciseEntity(
                sessionId = sessionId, exerciseId = entry.exerciseId, position = position, measure = measure.name,
                repMin = entry.repMin, repMax = entry.repMax, plannedSets = entry.sets,
                restSeconds = entry.restSeconds, effort = null, skipped = false,
            ),
        )
        insertPlannedSets(id, entry, count, firstPosition = 0)
    }

    private suspend fun insertPlannedSets(exerciseRowId: Long, entry: RoutineExercise, count: Int, firstPosition: Int) {
        val suggestion = fromHistory(entry.exerciseId, entry.repMin, entry.repMax, entry.sets).suggestion
        repeat(count) { i ->
            dao.insertSet(
                SetEntity(
                    sessionExerciseId = exerciseRowId, position = firstPosition + i,
                    weightKg = suggestion?.weightKg, reps = suggestion?.reps?.getOrNull(i) ?: entry.repMin,
                    warmup = false, doneAt = null,
                ),
            )
        }
    }

    suspend fun updateSet(setId: Long, weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean) = write {
        val set = dao.set(setId) ?: return@write
        val exercise = dao.exercise(set.sessionExerciseId)
        val measure = exercise?.measure
        val maxReps = if (measure == Measure.SECONDS.name) MAX_SECONDS else MAX_REPS
        require(weightKg == null || weightKg in 0.0..MAX_WEIGHT_KG) { "peso fuera de rango" }
        require(reps in 0..maxReps) { "repeticiones fuera de rango" }
        require(!done || weightKg != null) { "falta el peso" }
        dao.updateSet(
            set.copy(weightKg = weightKg, reps = reps, warmup = warmup, doneAt = if (done) set.doneAt ?: clock.millis() else null),
        )
        if (exercise != null && dao.isFinished(exercise.sessionId) == true) computed.clear()
    }

    suspend fun addSet(sessionExerciseId: Long) = write {
        val exercise = dao.exercise(sessionExerciseId) ?: return@write
        val last = dao.setsOf(sessionExerciseId).lastOrNull()
        dao.insertSet(
            SetEntity(
                sessionExerciseId = sessionExerciseId, position = (last?.position ?: -1) + 1,
                weightKg = last?.weightKg, reps = last?.reps ?: exercise.repMin, warmup = false, doneAt = null,
            ),
        )
        Unit
    }

    /** En un entreno ya terminado, quedarse sin series borra el ejercicio y, si no queda ninguno, el entreno. */
    suspend fun removeSet(setId: Long) = write {
        val exercise = dao.set(setId)?.let { dao.exercise(it.sessionExerciseId) }
        dao.deleteSet(setId)
        if (exercise != null && dao.isFinished(exercise.sessionId) == true) {
            computed.clear()
            if (dao.setsOf(exercise.id).isEmpty()) {
                dao.deleteExercise(exercise.id)
                if (dao.exerciseCount(exercise.sessionId) == 0) dao.deleteSession(exercise.sessionId)
            }
        }
    }

    /**
     * Cambia un ejercicio solo en este entreno. Las series ya hechas se quedan con el ejercicio
     * con el que se hicieron y el nuevo se añade a continuación.
     */
    suspend fun swapExercise(sessionExerciseId: Long, exerciseId: String) = write {
        val old = dao.exercise(sessionExerciseId) ?: return@write
        val replacement = catalog.find(exerciseId) ?: return@write
        val sets = dao.setsOf(sessionExerciseId)
        val done = sets.count { it.doneAt != null }
        sets.filter { it.doneAt == null }.forEach { dao.deleteSet(it.id) }

        val sameKind = catalog.find(old.exerciseId)?.compound == replacement.compound && old.measure == replacement.measure.name
        val goal = decodeProfile(dao.profileJson())?.goal ?: Goal.MUSCLE
        val scheme = repScheme(goal, replacement.compound, replacement.measure)
        val entry = RoutineExercise(
            exerciseId,
            sets = (old.plannedSets - done).coerceAtLeast(1),
            repMin = if (sameKind) old.repMin else scheme.repMin,
            repMax = if (sameKind) old.repMax else scheme.repMax,
            restSeconds = if (sameKind) old.restSeconds else scheme.restSeconds,
        )
        if (done == 0) {
            dao.updateExercise(
                old.copy(
                    exerciseId = exerciseId, measure = replacement.measure.name, repMin = entry.repMin,
                    repMax = entry.repMax, plannedSets = entry.sets, restSeconds = entry.restSeconds,
                    effort = null, skipped = false,
                ),
            )
            insertPlannedSets(sessionExerciseId, entry, entry.sets, firstPosition = 0)
        } else {
            dao.updateExercise(old.copy(plannedSets = done))
            dao.shiftExercises(old.sessionId, old.position)
            insertExercise(old.sessionId, old.position + 1, entry, entry.sets)
        }
    }

    suspend fun setSkipped(sessionExerciseId: Long, skipped: Boolean) = write {
        dao.exercise(sessionExerciseId)?.let { dao.updateExercise(it.copy(skipped = skipped)) }
        Unit
    }

    suspend fun setEffort(sessionExerciseId: Long, effort: Effort) = write {
        dao.exercise(sessionExerciseId)?.let { dao.updateExercise(it.copy(effort = effort.name)) }
        Unit
    }

    /** Termina el entreno. Sin ninguna serie hecha no se guarda nada y devuelve null. */
    suspend fun finishSession(id: Long): SessionSummary? = write {
        val session = dao.session(id) ?: return@write null
        val done = session.exercises.sortedBy { it.exercise.position }
            .map { it to it.sets.filter { set -> set.doneAt != null } }
        if (done.all { it.second.isEmpty() }) {
            dao.deleteSession(id)
            return@write null
        }
        // Las marcas se comparan con lo anterior, antes de dar este entreno por terminado.
        val records = done.filter { it.second.isNotEmpty() }.groupBy { it.first.exercise.exerciseId }.filter { (exerciseId, rows) ->
            val exercise = catalog.find(exerciseId) ?: return@filter false
            val before = performances(exerciseId, limit = -1).flatMap { it.sets }
            isRecord(exercise.measure, exercise.load, rows.flatMap { row -> row.second.map(::log) }, before)
        }.keys.toList()

        done.forEach { (row, sets) ->
            if (sets.isEmpty()) dao.deleteExercise(row.exercise.id)
            else row.sets.filter { it.doneAt == null }.forEach { dao.deleteSet(it.id) }
        }
        val now = clock.millis()
        dao.endSession(id, now)
        computed.clear()

        val working = done.sumOf { (_, sets) -> sets.count { !it.warmup } }
        val volume = done.sumOf { (row, sets) ->
            val load = catalog.find(row.exercise.exerciseId)?.load ?: LoadType.BARBELL
            volumeKg(Measure.valueOf(row.exercise.measure), load, sets.map(::log))
        }
        val minutes = Duration.ofMillis(now - session.session.startedAt).toMinutes().toInt()
        SessionSummary(minutes, working, volume, records)
    }

    suspend fun discardSession(id: Long) = write { dao.deleteSession(id) }

    suspend fun deleteSession(id: Long) = write {
        dao.deleteSession(id)
        computed.clear()
    }

    // ── Historial ────────────────────────────────────────────────────────────

    suspend fun session(id: Long): SessionDetail? = withContext(io) { dao.session(id)?.let { detail(it, suggestions = false) } }

    fun sessionUpdates(id: Long): Flow<SessionDetail?> =
        dao.sessionFlow(id).map { it?.let { s -> detail(s, suggestions = false) } }.flowOn(io)

    /** Lo hecho en un ejercicio, lo más reciente primero. Solo con la forma de medirlo actual. */
    suspend fun performances(exerciseId: String, limit: Int = -1): List<Performance> = withContext(io) {
        val measure = catalog.find(exerciseId)?.measure
        dao.sessionsWith(exerciseId, limit).flatMap { session ->
            val date = Instant.ofEpochMilli(session.session.startedAt).atZone(zone).toLocalDate()
            session.exercises
                .filter { it.exercise.exerciseId == exerciseId && (measure == null || it.exercise.measure == measure.name) }
                .sortedByDescending { it.exercise.position }
                .mapNotNull { row ->
                    val sets = row.sets.filter { it.doneAt != null }.sortedBy { it.position }.map(::log)
                    if (sets.isEmpty()) null else Performance(
                        date, row.exercise.repMin, row.exercise.repMax, row.exercise.plannedSets, sets,
                        row.exercise.effort?.let(Effort::valueOf),
                    )
                }
        }
    }

    suspend fun increment(exerciseId: String): Double = withContext(io) {
        dao.increment(exerciseId) ?: catalog.find(exerciseId)?.increment ?: DEFAULT_INCREMENT
    }

    suspend fun setIncrement(exerciseId: String, kg: Double) = write {
        require(kg > 0 && kg <= 100) { "incremento fuera de rango" }
        dao.setIncrement(IncrementEntity(exerciseId, kg))
        computed.clear()
    }

    suspend fun addBodyWeight(kg: Double) = write {
        require(kg in BODY_WEIGHT_RANGE) { "peso fuera de rango" }
        dao.insertBodyWeight(BodyWeightEntity(at = clock.millis(), kg = kg))
    }

    suspend fun deleteBodyWeight(id: Long) = write { dao.deleteBodyWeight(id) }

    // ── Copia de seguridad ───────────────────────────────────────────────────

    /** Todo lo del usuario, en texto. El entreno en curso no entra. */
    suspend fun export(): String = write {
        encodeBackup(
            Backup(
                exportedAt = clock.instant().toString(),
                profile = decodeProfile(dao.profileJson()),
                routine = decodeRoutine(dao.routineJson()),
                sessions = dao.allSessions().mapNotNull(::backupSession),
                bodyWeights = dao.bodyWeightList().map { BackupWeight(Instant.ofEpochMilli(it.at).toString(), it.kg) },
                increments = dao.increments().associate { it.exerciseId to it.kg },
                savedStudies = db.dao().savedIdList(),
                techniqueAnalyses = db.technique().allWithMarkers().map(::backupAnalysis),
            ),
        )
    }

    /**
     * Sustituye los datos de entreno del usuario; si algo falla, no cambia nada. Los análisis de técnica
     * no se borran: se añaden los que no existan (mismo ejercicio y fecha), sin vídeo.
     */
    suspend fun import(backup: Backup) = write {
        deleteTraining()
        backup.profile?.let { dao.setProfile(ProfileEntity(1, json.encodeToString(it))) }
        backup.routine?.let { dao.setRoutine(RoutineEntity(1, json.encodeToString(it.withIds()))) }
        backup.sessions.forEach { insertSession(it) }
        backup.bodyWeights.forEach { dao.insertBodyWeight(BodyWeightEntity(at = millis(it.at), kg = it.kg)) }
        backup.increments.forEach { (id, kg) -> dao.setIncrement(IncrementEntity(id, kg)) }
        db.dao().deleteAllSaved()
        // La lista viene de la más reciente a la más antigua: se conserva ese orden.
        val now = clock.millis()
        backup.savedStudies.forEachIndexed { i, id -> db.dao().insertSaved(SavedEntity(id, now - i)) }
        backup.techniqueAnalyses.forEach { insertAnalysis(it) }
    }

    /** Borra los datos de entreno. Los estudios guardados y los análisis de técnica no se tocan. */
    suspend fun clearTraining() = write { deleteTraining() }

    /** También lo usa la importación, antes de meter los datos nuevos. */
    private suspend fun deleteTraining() {
        computed.clear()
        dao.deleteSessions()
        dao.deleteProfile()
        dao.deleteRoutine()
        dao.deleteBodyWeights()
        dao.deleteIncrements()
    }

    private fun millis(text: String) = Instant.parse(text).toEpochMilli()

    private fun backupAnalysis(row: AnalysisWithMarkers): BackupAnalysis {
        val a = row.analysis
        return BackupAnalysis(
            a.exerciseId, Instant.ofEpochMilli(a.createdAt).toString(), a.durationMs, a.repCount, a.score, a.reliable,
            row.markers.sortedBy { it.timeMs }.map { m ->
                BackupMarker(
                    m.code, m.verdict, m.severity, m.rep, m.frameIndex, m.timeMs,
                    m.alsoInReps.split(',').mapNotNull { it.trim().toIntOrNull() },
                )
            },
            a.side, a.view, a.unseenFraction, a.rulesVersion,
        )
    }

    /** Un análisis importado solo trae el resumen (hasMedia = false). Si ya existe, no se toca. */
    private suspend fun insertAnalysis(a: BackupAnalysis) {
        val technique = db.technique()
        val createdAt = millis(a.createdAt)
        if (technique.countSame(a.exerciseId, createdAt) > 0) return
        technique.insertWithMarkers(
            AnalysisEntity(
                exerciseId = a.exerciseId, createdAt = createdAt, durationMs = a.durationMs, repCount = a.repCount,
                score = a.score, reliable = a.reliable, side = a.side, view = a.view,
                unseenFraction = a.unseenFraction, rulesVersion = a.rulesVersion, videoBytes = 0, hasMedia = false,
            ),
            a.markers.map {
                MarkerEntity(
                    analysisId = 0, code = it.code, verdict = it.verdict, severity = it.severity, rep = it.rep,
                    frameIndex = it.frameIndex, timeMs = it.timeMs, alsoInReps = it.alsoInReps.joinToString(","),
                )
            },
        )
    }

    private fun backupSession(row: SessionWithExercises): BackupSession? {
        val session = row.session
        val endedAt = session.endedAt ?: return null
        return BackupSession(
            Instant.ofEpochMilli(session.startedAt).toString(), Instant.ofEpochMilli(endedAt).toString(),
            session.dayIndex, session.dayName, session.bodyWeightKg,
            row.exercises.sortedBy { it.exercise.position }.map { (e, sets) ->
                BackupExercise(
                    e.exerciseId, Measure.valueOf(e.measure), e.repMin, e.repMax, e.plannedSets, e.restSeconds,
                    e.effort?.let(Effort::valueOf), e.skipped,
                    sets.filter { it.doneAt != null }.sortedBy { it.position }
                        .map { BackupSet(it.weightKg ?: 0.0, it.reps, it.warmup) },
                )
            },
        )
    }

    private suspend fun insertSession(session: BackupSession) {
        val endedAt = millis(session.endedAt)
        val sessionId = dao.insertSession(
            SessionEntity(
                startedAt = millis(session.startedAt), endedAt = endedAt, dayIndex = session.dayIndex,
                dayName = session.dayName, bodyWeightKg = session.bodyWeightKg,
            ),
        )
        session.exercises.forEachIndexed { position, e ->
            val exerciseRow = dao.insertExercise(
                SessionExerciseEntity(
                    sessionId = sessionId, exerciseId = e.exerciseId, position = position, measure = e.measure.name,
                    repMin = e.repMin, repMax = e.repMax, plannedSets = e.plannedSets, restSeconds = e.restSeconds,
                    effort = e.effort?.name, skipped = e.skipped,
                ),
            )
            e.sets.forEachIndexed { i, set ->
                dao.insertSet(
                    SetEntity(
                        sessionExerciseId = exerciseRow, position = i, weightKg = set.weightKg, reps = set.reps,
                        warmup = set.warmup, doneAt = endedAt,
                    ),
                )
            }
        }
    }

    // ── Interno ──────────────────────────────────────────────────────────────

    private suspend fun <T> write(block: suspend () -> T): T = withContext(io) { db.withTransaction { block() } }

    private fun decodeProfile(text: String?): UserProfile? =
        text?.let { runCatching { json.decodeFromString<UserProfile>(it) }.getOrNull() }

    private fun decodeRoutine(text: String?): Routine? =
        text?.let { runCatching { json.decodeFromString<Routine>(it).withIds() }.getOrNull() }

    private suspend fun fromHistory(exerciseId: String, repMin: Int, repMax: Int, sets: Int): FromHistory {
        val step = increment(exerciseId)
        val exercise = catalog.find(exerciseId) ?: return FromHistory(null, null, step)
        val past = performances(exerciseId, HISTORY_FOR_SUGGESTION)
        val suggestion = suggest(
            exercise, step, past, repMin, repMax, sets,
            clock.instant().atZone(zone).toLocalDate(), exercise.harder?.let(catalog::find)?.name,
        )
        val weights = past.flatMap { it.sets }.filter { !it.warmup }.map { it.weightKg }
        val best = if (exercise.load == LoadType.ASSISTED) weights.minOrNull() else weights.maxOrNull()
        return FromHistory(suggestion, best, step)
    }

    private fun logged(row: SessionWithExercises, weights: List<BodyWeight>, profileKg: Double?): List<LoggedExercise> {
        val session = row.session
        val startedAt = Instant.ofEpochMilli(session.startedAt)
        val date = startedAt.atZone(zone).toLocalDate()
        // El peso del entreno; si no, el apuntado más cercano en fecha; si no, el del perfil.
        val bodyKg = session.bodyWeightKg
            ?: weights.minByOrNull { Duration.between(it.at, startedAt).abs() }?.kg
            ?: profileKg
            ?: DEFAULT_BODY_KG
        return row.exercises.sortedBy { it.exercise.position }.mapNotNull { (exercise, sets) ->
            val done = sets.filter { it.doneAt != null }.sortedBy { it.position }.map(::log)
            if (done.isEmpty()) null else {
                LoggedExercise(session.id, date, exercise.exerciseId, Measure.valueOf(exercise.measure), bodyKg, done)
            }
        }
    }

    private fun header(session: SessionEntity) = SessionHeader(
        session.id, Instant.ofEpochMilli(session.startedAt), session.endedAt?.let(Instant::ofEpochMilli),
        session.dayIndex, session.dayName, session.bodyWeightKg,
    )

    private suspend fun detail(session: SessionWithExercises, suggestions: Boolean) = SessionDetail(
        header(session.session),
        session.exercises.sortedBy { it.exercise.position }.map { exercise(it, suggestions) },
    )

    private suspend fun exercise(row: SessionExerciseWithSets, suggestions: Boolean): SessionExercise {
        val e = row.exercise
        val past = if (!suggestions) null else {
            val key = HistoryKey(e.exerciseId, e.repMin, e.repMax, e.plannedSets)
            computed[key] ?: fromHistory(e.exerciseId, e.repMin, e.repMax, e.plannedSets).also { computed[key] = it }
        }
        return SessionExercise(
            e.id, e.exerciseId, Measure.valueOf(e.measure), e.repMin, e.repMax, e.plannedSets, e.restSeconds,
            e.effort?.let(Effort::valueOf), e.skipped, past?.suggestion,
            row.sets.sortedBy { it.position }.map { SessionSet(it.id, it.weightKg, it.reps, it.warmup, it.doneAt != null) },
            past?.previousBestKg, past?.increment ?: 0.0,
        )
    }

    private fun log(set: SetEntity) = SetLog(set.weightKg ?: 0.0, set.reps, set.warmup)
}
