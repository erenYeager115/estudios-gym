package com.estudiosgym.app.data.training

import androidx.room.withTransaction
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.db.BodyWeightEntity
import com.estudiosgym.app.data.db.ExerciseRatingEntity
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
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.Performance
import com.estudiosgym.app.domain.training.PlannedSet
import com.estudiosgym.app.domain.training.RATING_STARS
import com.estudiosgym.app.domain.training.RepScheme
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineDay
import com.estudiosgym.app.domain.training.RoutineExercise
import com.estudiosgym.app.domain.training.WorkoutClock
import com.estudiosgym.app.domain.training.adaptedScheme
import com.estudiosgym.app.domain.training.appendRoutines
import com.estudiosgym.app.domain.training.cleanNote
import com.estudiosgym.app.domain.training.withOrphanNotes
import com.estudiosgym.app.domain.training.find
import com.estudiosgym.app.domain.training.indexOf
import com.estudiosgym.app.domain.training.plannedSets
import com.estudiosgym.app.domain.training.setPlanned
import com.estudiosgym.app.domain.training.withIds
import com.estudiosgym.app.domain.training.SetLog
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.Suggestion
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.stampedAt
import com.estudiosgym.app.domain.training.isRecord
import com.estudiosgym.app.domain.training.keptZones
import com.estudiosgym.app.domain.training.repScheme
import com.estudiosgym.app.domain.training.suggest
import com.estudiosgym.app.domain.training.roundedToPlates
import com.estudiosgym.app.domain.training.withDefaultRest
import com.estudiosgym.app.domain.training.volumeKg
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val DEFAULT_INCREMENT = 2.5
private const val HISTORY_FOR_SUGGESTION = 20
private const val DEFAULT_BODY_KG = 70.0
private const val ADDED_SETS = 3
const val FREE_SESSION_NAME = "Entreno libre"
/** Un entreno abierto desde hace más de esto se le pregunta al usuario qué hacer (si no cambia el ajuste). */
const val STALE_SESSION_MS = 3L * 60 * 60 * 1000
val BODY_WEIGHT_RANGE = 20.0..300.0

/**
 * Ejecuta [block] y se traga sus fallos (una escritura secundaria que no debe romper un flujo), pero nunca la cancelación.
 * Sin sellar, el perfil sigue válido y se reintenta en la siguiente lectura.
 */
internal suspend fun ignoringFailures(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Ignorado a propósito.
    }
}

/** Lo que se saca del historial para un ejercicio del entreno en curso. */
private data class FromHistory(val suggestion: Suggestion?, val previousBestKg: Double?, val increment: Double)

// El disco mínimo forma parte de la clave: si se cambia en mitad del entreno, las sugerencias se recalculan.
private data class HistoryKey(
    val exerciseId: String, val repMin: Int, val repMax: Int, val sets: Int, val plateKg: Double, val barKg: Double,
    val adapted: Boolean,
)

/** Punto único de acceso a los datos de entreno del usuario. */
class TrainingRepository(
    private val db: AppDatabase,
    private val catalog: ExerciseCatalog,
    private val clock: Clock = Clock.systemUTC(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val settings: SettingsStore = InMemorySettingsStore(),
) : RoutineStore, QuestionnaireStore, WorkoutStore {
    private val dao = db.training()
    private val json = Json { ignoreUnknownKeys = true }

    // Apuntar series no cambia lo que dice el historial: se calcula una vez por ejercicio.
    private val computed = ConcurrentHashMap<HistoryKey, FromHistory>()

    override val profile: Flow<UserProfile?> = dao.profile().map(::decodeProfile)
        // Un perfil de antes de guardar la fecha de la respuesta la recibe en su primera lectura (y se guarda).
        .onEach { if (it != null && it.ageAnsweredAt == null) stampStoredProfileSafely() }
        .flowOn(io)
    val routine: Flow<Routine?> = dao.routine().map(::decodeRoutine).flowOn(io)
    /** Las rutinas del usuario; vacío si aún no hay ninguna. */
    override val routines: Flow<Routine> = routine.map { it ?: Routine(emptyList()) }
    // Las sugerencias dependen de los ajustes: quitarlas o cambiar el disco mínimo se nota al momento, sin tocar las series ya creadas.
    // Lo adaptado se deduce de la rutina: también se nota si cambia a mitad del entreno.
    override val activeSession: Flow<SessionDetail?> = combine(dao.activeSession(), dao.routine(), settings.training) { session, _, prefs ->
        session?.let { detail(it, suggestions = true, showSuggestion = prefs.showSuggestions) }
    }.flowOn(io)
    /** Para saber si hay un entreno en curso sin cargarlo entero. */
    override val activeHeader: Flow<SessionHeader?> = dao.activeHeader().map { it?.let(::header) }
    /** El cronómetro del entreno en curso; el tiempo se calcula con `WorkoutClock`. */
    override val activeClock: Flow<ActiveClock?> = dao.activeHeader()
        .map { it?.let { s -> ActiveClock(s.id, s.startedAt, s.pausedAt, s.pausedMs, s.dayName) } }
        .distinctUntilChanged()
    override val history: Flow<List<SessionHeader>> = dao.history().map { list -> list.map(::header) }
    val historyEntries: Flow<List<HistoryEntry>> =
        dao.historyWithCounts().map { list -> list.map { HistoryEntry(header(it.session), it.workingSets) } }
    override val bodyWeights: Flow<List<BodyWeight>> =
        dao.bodyWeights().map { list -> list.map { BodyWeight(it.id, Instant.ofEpochMilli(it.at), it.kg) } }
    /** Las series hechas de los entrenos terminados. Apuntar series del entreno en curso no lo cambia. */
    override val trainingLog: Flow<TrainingLog> = combine(dao.finishedSessions(), bodyWeights, profile) { sessions, weights, profile ->
        TrainingLog(sessions.flatMap { logged(it, weights, profile?.weightKg) }, weights, profile)
    }.distinctUntilChanged().flowOn(io)

    /** Todos los entrenos terminados con sus series, del más antiguo al más reciente (para las estadísticas por franja). */
    val finishedSessions: Flow<List<SessionDetail>> =
        dao.finishedSessions().map { list -> list.map { detail(it, suggestions = false) } }.flowOn(io)

    // ── Notas de los ejercicios ──────────────────────────────────────────────

    /** Las estrellas puestas por el usuario, por id de ejercicio. */
    val ratings: Flow<Map<String, Int>> =
        dao.ratings().map { list -> list.associate { it.exerciseId to it.stars } }.distinctUntilChanged().flowOn(io)

    /** Pone las estrellas de un ejercicio; null las quita. */
    suspend fun setRating(exerciseId: String, stars: Int?) {
        require(stars == null || stars in RATING_STARS) { "nota fuera de rango" }
        write {
            if (stars == null) dao.deleteRating(exerciseId)
            else dao.setRating(ExerciseRatingEntity(exerciseId, stars, clock.millis()))
        }
    }

    // ── Perfil y rutina ──────────────────────────────────────────────────────

    suspend fun saveProfileAndRoutine(profile: UserProfile, routine: Routine) = write {
        require(!routine.isEmpty) { "la rutina no tiene ejercicios" }
        // El cuestionario no pregunta la tabla de comparación: se conserva la ya elegida.
        val compareAs = profile.compareAs ?: decodeProfile(dao.profileJson())?.compareAs
        dao.setProfile(ProfileEntity(1, json.encodeToString(profile.copy(compareAs = compareAs).stampedAt(today(), force = true))))
        dao.setRoutine(RoutineEntity(1, json.encodeToString(routine.withIds())))
        if (dao.bodyWeightList().firstOrNull()?.kg != profile.weightKg) {
            dao.insertBodyWeight(BodyWeightEntity(at = clock.millis(), kg = profile.weightKg))
        }
    }

    /**
     * «Proponme una rutina»: guarda el perfil y **añade** las rutinas generadas (solo las que tienen
     * ejercicios) a las que ya hay, sin tocarlas.
     */
    override suspend fun saveProfileAndAppendRoutines(profile: UserProfile, generated: List<RoutineDay>) = write {
        val days = generated.filter { it.exercises.isNotEmpty() }
        require(days.isNotEmpty()) { "la rutina no tiene ejercicios" }
        storeProfile(profile)
        val current = decodeRoutine(dao.routineJson()) ?: Routine(emptyList())
        dao.setRoutine(RoutineEntity(1, json.encodeToString(current.appendRoutines(days).withIds())))
    }

    override suspend fun saveProfileOnly(profile: UserProfile) = write { storeProfile(profile) }

    /** Perfil (conservando la tabla de comparación ya elegida) y peso corporal si cambió. */
    private suspend fun storeProfile(profile: UserProfile) {
        val compareAs = profile.compareAs ?: decodeProfile(dao.profileJson())?.compareAs
        dao.setProfile(ProfileEntity(1, json.encodeToString(profile.copy(compareAs = compareAs).stampedAt(today(), force = true))))
        if (dao.bodyWeightList().firstOrNull()?.kg != profile.weightKg) {
            dao.insertBodyWeight(BodyWeightEntity(at = clock.millis(), kg = profile.weightKg))
        }
    }

    private fun today(): LocalDate = LocalDate.ofInstant(clock.instant(), zone)

    /** Pone la fecha de la respuesta a un perfil guardado sin ella (la edad pasa a avanzar desde hoy). */
    private suspend fun stampStoredProfile() = write {
        decodeProfile(dao.profileJson())?.takeIf { it.ageAnsweredAt == null }
            ?.let { dao.setProfile(ProfileEntity(1, json.encodeToString(it.stampedAt(today())))) }
        Unit
    }

    /** Sellar la edad es secundario: si el disco falla, el perfil se sigue leyendo (se reintenta en la siguiente lectura). */
    private suspend fun stampStoredProfileSafely() = ignoringFailures { stampStoredProfile() }

    suspend fun setCompareAs(sex: Sex) = write {
        require(sex == Sex.MALE || sex == Sex.FEMALE) { "hay que elegir una tabla" }
        decodeProfile(dao.profileJson())?.let { dao.setProfile(ProfileEntity(1, json.encodeToString(it.copy(compareAs = sex)))) }
        Unit
    }

    suspend fun saveRoutine(routine: Routine) = write { dao.setRoutine(RoutineEntity(1, json.encodeToString(routine.withIds()))) }

    /** Cambia la rutina guardada en una sola operación, sin pisar un cambio anterior. */
    override suspend fun editRoutine(change: (Routine) -> Routine) = write {
        val current = decodeRoutine(dao.routineJson()) ?: Routine(emptyList())
        dao.setRoutine(RoutineEntity(1, json.encodeToString(change(current).withIds())))
    }

    // ── Entreno en curso ─────────────────────────────────────────────────────

    /**
     * Empieza un entreno con una rutina. Cada serie sale con lo previsto en la rutina (peso y repeticiones);
     * si no hay peso previsto, con la sugerencia actual. `dayIndex` guarda la posición actual de la rutina.
     */
    override suspend fun startSession(routineId: Long): Long = write {
        dao.activeSessionId()?.let { return@write it }
        // La sugerencia depende de la fecha: cada entreno la calcula de nuevo.
        computed.clear()
        val routine = requireNotNull(decodeRoutine(dao.routineJson())) { "no hay rutina" }
        val day = requireNotNull(routine.find(routineId)) { "no hay esa rutina" }
        require(day.exercises.isNotEmpty()) { "la rutina no tiene ejercicios" }
        val sessionId = dao.insertSession(
            SessionEntity(
                startedAt = clock.millis(), endedAt = null, dayIndex = routine.indexOf(routineId), dayName = day.name,
                bodyWeightKg = dao.bodyWeightList().firstOrNull()?.kg, routineId = routineId,
            ),
        )
        day.exercises.forEachIndexed { position, entry -> insertExercise(sessionId, position, entry) }
        sessionId
    }

    /** Un entreno sin ejercicios ni rutina; los ejercicios se añaden sobre la marcha. */
    override suspend fun startFreeSession(): Long = write {
        dao.activeSessionId()?.let { return@write it }
        computed.clear()
        dao.insertSession(
            SessionEntity(
                startedAt = clock.millis(), endedAt = null, dayIndex = 0, dayName = FREE_SESSION_NAME,
                bodyWeightKg = dao.bodyWeightList().firstOrNull()?.kg, routineId = null,
            ),
        )
    }

    /** Añade al final un ejercicio del catálogo con series por defecto. Devuelve el id de su fila. */
    override suspend fun addExerciseToSession(sessionId: Long, exerciseId: String): Long = write {
        require(dao.isFinished(sessionId) == false) { "el entreno no está en curso" }
        val exercise = requireNotNull(catalog.find(exerciseId)) { "ejercicio desconocido" }
        val goal = decodeProfile(dao.profileJson())?.goal ?: Goal.MUSCLE
        val scheme = repScheme(goal, exercise.compound, exercise.measure).withDefaultRest(settings.current.newExerciseRestSeconds)
        val entry = RoutineExercise(exerciseId, ADDED_SETS, scheme.repMin, scheme.repMax, scheme.restSeconds)
        insertExercise(sessionId, dao.lastExercisePosition(sessionId) + 1, entry)
    }

    /** Quita un ejercicio, con sus series, de un entreno en curso. */
    override suspend fun removeExerciseFromSession(sessionExerciseId: Long) = write {
        val exercise = dao.exercise(sessionExerciseId) ?: return@write
        if (dao.isFinished(exercise.sessionId) == false) dao.deleteExercise(sessionExerciseId)
    }

    /** Para el cronómetro. Si ya estaba en pausa o el entreno terminó, no hace nada. */
    override suspend fun pause(sessionId: Long) = write { dao.pause(sessionId, clock.millis()) }

    /** Reanuda el cronómetro y suma la pausa a las anteriores. */
    override suspend fun resume(sessionId: Long) = write { dao.resume(sessionId, clock.millis()) }

    /**
     * El entreno sin actividad (inicio o última serie) desde hace más de [thresholdMs], para preguntar al usuario. Si hubiera varios
     * abiertos (datos antiguos) los más viejos se cierran en su última serie. Nunca cierra el más reciente.
     */
    override suspend fun staleSession(now: Long, thresholdMs: Long): StaleSession? = write {
        val open = dao.openSessions()
        val newest = open.firstOrNull() ?: return@write null
        open.drop(1).forEach { finish(it.id, endedAtLastSet(it)) }
        val lastSetAt = dao.lastDoneAt(newest.id)
        // Se mira desde la última actividad: un entreno largo pero activo no pregunta nada.
        val idleMs = now - maxOf(newest.startedAt, lastSetAt ?: 0L)
        if (idleMs <= thresholdMs) return@write null
        StaleSession(newest.id, newest.dayName, newest.startedAt, lastSetAt, now - newest.startedAt, idleMs)
    }

    /** Termina un entreno olvidado con la hora de su última serie marcada. Sin series, no guarda nada. */
    override suspend fun closeAtLastSet(sessionId: Long): SessionSummary? = write {
        val session = dao.sessionRow(sessionId) ?: return@write null
        finish(sessionId, endedAtLastSet(session))
    }

    private suspend fun endedAtLastSet(session: SessionEntity): Long =
        maxOf(dao.lastDoneAt(session.id) ?: session.startedAt, session.startedAt)

    /**
     * Copia las repeticiones y el peso de las series de trabajo hechas a las series previstas de la rutina,
     * para que la próxima vez salgan los de hoy. Devuelve si la rutina cambió.
     */
    override suspend fun saveWeightsToRoutine(sessionId: Long): Boolean = write {
        val session = dao.session(sessionId) ?: return@write false
        val routineId = session.session.routineId ?: return@write false
        val stored = decodeRoutine(dao.routineJson()) ?: return@write false
        val day = stored.find(routineId) ?: return@write false
        var updated = stored
        val used = mutableSetOf<Int>()
        session.exercises.sortedBy { it.exercise.position }.forEach { row ->
            val done = row.sets.filter { it.doneAt != null && !it.warmup }.sortedBy { it.position }
            if (done.isEmpty()) return@forEach
            // Cada ejercicio de la sesión se empareja con el primero libre de la rutina que sea el mismo.
            val index = day.exercises.indices.firstOrNull { it !in used && day.exercises[it].exerciseId == row.exercise.exerciseId }
                ?: return@forEach
            used += index
            updated = updated.setPlanned(routineId, index, done.map { PlannedSet(it.reps, it.weightKg) })
        }
        if (updated == stored) return@write false
        dao.setRoutine(RoutineEntity(1, json.encodeToString(updated.withIds())))
        true
    }

    private suspend fun insertExercise(sessionId: Long, position: Int, entry: RoutineExercise): Long {
        val count = entry.plannedSets().size
        val measure = catalog.find(entry.exerciseId)?.measure ?: Measure.REPS
        val id = dao.insertExercise(
            SessionExerciseEntity(
                sessionId = sessionId, exerciseId = entry.exerciseId, position = position, measure = measure.name,
                repMin = entry.repMin, repMax = entry.repMax, plannedSets = count,
                restSeconds = entry.restSeconds, effort = null, skipped = false,
            ),
        )
        insertPlannedSets(id, entry, count, firstPosition = 0)
        return id
    }

    /** Peso y repeticiones de cada serie: lo previsto si existe; si no, la sugerencia; si no, el mínimo del rango. */
    private suspend fun insertPlannedSets(exerciseRowId: Long, entry: RoutineExercise, count: Int, firstPosition: Int) {
        // Sin sugerencias, la serie sale con lo previsto en la rutina o vacía (el peso lo pone el usuario).
        val suggestion = if (!settings.current.showSuggestions) null
        else fromHistory(entry.exerciseId, entry.repMin, entry.repMax, entry.sets, entry.adaptedFor.isNotEmpty()).suggestion
        repeat(count) { i ->
            val planned = entry.planned.getOrNull(i)
            dao.insertSet(
                SetEntity(
                    sessionExerciseId = exerciseRowId, position = firstPosition + i,
                    weightKg = planned?.weightKg ?: suggestion?.weightKg,
                    reps = planned?.reps ?: suggestion?.reps?.getOrNull(i) ?: entry.repMin,
                    warmup = false, doneAt = null,
                ),
            )
        }
    }

    override suspend fun updateSet(setId: Long, weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean) = write {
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

    override suspend fun addSet(sessionExerciseId: Long) = write {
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
    override suspend fun removeSet(setId: Long) = write {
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
    override suspend fun swapExercise(sessionExerciseId: Long, exerciseId: String) = write {
        val old = dao.exercise(sessionExerciseId) ?: return@write
        val replacement = catalog.find(exerciseId) ?: return@write
        // Antes de tocar nada: lo adaptado se deduce de la fila tal como estaba.
        val entries = routineEntries(dao.sessionRow(old.sessionId)?.routineId)
        val oldZones = adaptedZonesOf(old, entries)
        // Si la rutina ya lo trae suave (p. ej. al deshacer un cambio), vuelve tal como estaba en ella.
        val own = entries.firstOrNull { it.exerciseId == exerciseId && it.adaptedFor.isNotEmpty() }
        val zones = own?.adaptedFor ?: keptZones(oldZones, replacement)
        val sets = dao.setsOf(sessionExerciseId)
        val done = sets.count { it.doneAt != null }
        sets.filter { it.doneAt == null }.forEach { dao.deleteSet(it.id) }

        val sameKind = catalog.find(old.exerciseId)?.compound == replacement.compound && old.measure == replacement.measure.name
        val goal = decodeProfile(dao.profileJson())?.goal ?: Goal.MUSCLE
        val scheme = when {
            own != null -> RepScheme(own.repMin, own.repMax, own.restSeconds)
            zones.isNotEmpty() -> adaptedScheme(replacement.compound, replacement.measure)
            // El rango suave de uno adaptado no pasa al normal que entra en su lugar.
            sameKind && oldZones.isEmpty() -> RepScheme(old.repMin, old.repMax, old.restSeconds)
            else -> repScheme(goal, replacement.compound, replacement.measure)
                .withDefaultRest(settings.current.newExerciseRestSeconds)
        }
        val entry = RoutineExercise(
            exerciseId, (old.plannedSets - done).coerceAtLeast(1), scheme.repMin, scheme.repMax, scheme.restSeconds,
            adaptedFor = zones,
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
            insertExercise(old.sessionId, old.position + 1, entry)
        }
    }

    override suspend fun setSkipped(sessionExerciseId: Long, skipped: Boolean) = write {
        dao.exercise(sessionExerciseId)?.let { dao.updateExercise(it.copy(skipped = skipped)) }
        Unit
    }

    override suspend fun setSessionNote(sessionId: Long, note: String?) = write { dao.setSessionNote(sessionId, cleanNote(note)) }

    override suspend fun setExerciseNote(sessionExerciseId: Long, note: String?) = write {
        dao.setExerciseNote(sessionExerciseId, cleanNote(note))
    }

    override suspend fun setEffort(sessionExerciseId: Long, effort: Effort) = write {
        dao.exercise(sessionExerciseId)?.let { dao.updateExercise(it.copy(effort = effort.name)) }
        Unit
    }

    /** Termina el entreno ahora. Sin ninguna serie hecha no se guarda nada y devuelve null. */
    override suspend fun finishSession(id: Long): SessionSummary? = write { finish(id, clock.millis()) }

    /** Cierra el entreno con `endedAt`; una pausa en curso se suma a las anteriores hasta ese momento. */
    private suspend fun finish(id: Long, endedAt: Long): SessionSummary? {
        val session = dao.session(id) ?: return null
        if (session.session.endedAt != null) return null
        val done = session.exercises.sortedBy { it.exercise.position }
            .map { it to it.sets.filter { set -> set.doneAt != null } }
        if (done.all { it.second.isEmpty() }) {
            dao.deleteSession(id)
            return null
        }
        // Las marcas se comparan con lo anterior, antes de dar este entreno por terminado.
        val records = done.filter { it.second.isNotEmpty() }.groupBy { it.first.exercise.exerciseId }.filter { (exerciseId, rows) ->
            val exercise = catalog.find(exerciseId) ?: return@filter false
            val before = performances(exerciseId, limit = -1).flatMap { it.sets }
            isRecord(exercise.measure, exercise.load, rows.flatMap { row -> row.second.map(::log) }, before)
        }.keys.toList()

        // Un ejercicio sin series hechas se borra: su nota no se pierde, pasa a la del entreno («Press banca: …»).
        val orphanNotes = done.filter { it.second.isEmpty() }
            .mapNotNull { (row, _) -> row.exercise.note?.let { catalog.name(row.exercise.exerciseId) to it } }
        if (orphanNotes.isNotEmpty()) {
            dao.setSessionNote(id, withOrphanNotes(session.session.note, orphanNotes))
        }
        done.forEach { (row, sets) ->
            if (sets.isEmpty()) dao.deleteExercise(row.exercise.id)
            else row.sets.filter { it.doneAt == null }.forEach { dao.deleteSet(it.id) }
        }
        val start = session.session
        // Cerrar en la última serie puede dejar pausas posteriores: nunca más que la duración.
        val pausedMs = (start.pausedMs + (start.pausedAt?.let { (endedAt - it).coerceAtLeast(0L) } ?: 0L))
            .coerceIn(0L, (endedAt - start.startedAt).coerceAtLeast(0L))
        dao.endSession(id, endedAt, pausedMs)
        computed.clear()

        val working = done.sumOf { (_, sets) -> sets.count { !it.warmup } }
        val volume = done.sumOf { (row, sets) ->
            val load = catalog.find(row.exercise.exerciseId)?.load ?: LoadType.BARBELL
            volumeKg(Measure.valueOf(row.exercise.measure), load, sets.map(::log))
        }
        // El tiempo en el gimnasio: los descansos cuentan, solo la pausa explícita se descuenta.
        val minutes = Duration.ofMillis(WorkoutClock.elapsedMs(start.startedAt, null, pausedMs, endedAt)).toMinutes().toInt()
        return SessionSummary(minutes, working, volume, records, id)
    }

    /** El entreno terminado anterior de la misma rutina (por id, no por nombre), o null si no lo hay. */
    override suspend fun previousSessionOf(routineId: Long, before: Long): Long? = withContext(io) { dao.previousSessionOf(routineId, before) }

    override suspend fun discardSession(id: Long) = write { dao.deleteSession(id) }

    suspend fun deleteSession(id: Long) = write {
        dao.deleteSession(id)
        computed.clear()
    }

    // ── Historial ────────────────────────────────────────────────────────────

    override suspend fun session(id: Long): SessionDetail? = withContext(io) { dao.session(id)?.let { detail(it, suggestions = false) } }

    fun sessionUpdates(id: Long): Flow<SessionDetail?> =
        dao.sessionFlow(id).map { it?.let { s -> detail(s, suggestions = false) } }.flowOn(io)

    /** Lo hecho en un ejercicio, lo más reciente primero. Solo con la forma de medirlo actual. */
    override suspend fun performances(exerciseId: String, limit: Int): List<Performance> = withContext(io) {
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

    override suspend fun increment(exerciseId: String): Double = withContext(io) {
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
                trainingSettings = settings.current,
                exerciseRatings = dao.ratingList().associate { it.exerciseId to it.stars },
            ),
        )
    }

    /**
     * Sustituye los datos de entreno del usuario; si algo falla, no cambia nada. Los análisis de técnica
     * no se borran: se añaden los que no existan (mismo ejercicio y fecha), sin vídeo.
     */
    suspend fun import(backup: Backup) = write {
        deleteTraining()
        backup.profile?.let { dao.setProfile(ProfileEntity(1, json.encodeToString(it.stampedAt(today())))) }
        backup.routine?.let { dao.setRoutine(RoutineEntity(1, json.encodeToString(it.withIds()))) }
        backup.sessions.forEach { insertSession(it) }
        backup.bodyWeights.forEach { dao.insertBodyWeight(BodyWeightEntity(at = millis(it.at), kg = it.kg)) }
        backup.increments.forEach { (id, kg) -> dao.setIncrement(IncrementEntity(id, kg)) }
        db.dao().deleteAllSaved()
        // La lista viene de la más reciente a la más antigua: se conserva ese orden.
        val now = clock.millis()
        backup.savedStudies.forEachIndexed { i, id -> db.dao().insertSaved(SavedEntity(id, now - i)) }
        backup.techniqueAnalyses.forEach { insertAnalysis(it) }
        // Las notas solo se sustituyen si la copia las trae (formato 5 en adelante).
        backup.exerciseRatings?.let { saved ->
            dao.deleteRatings()
            importableRatings(saved) { catalog.find(it) != null }
                .forEach { (id, stars) -> dao.setRating(ExerciseRatingEntity(id, stars, now)) }
        }
    }.also {
        // Los ajustes solo se pisan si la copia los trae (las anteriores al formato 4 no); ya vienen corregidos.
        // Lo mismo dentro de ellos con el aspecto del cuerpo: una copia que no lo conocía no cambia el elegido.
        backup.trainingSettings?.let { saved ->
            settings.update { if (backup.format < FIRST_FORMAT_WITH_BODY_LOOK) saved.copy(bodyLook = it.bodyLook) else saved }
        }
    }

    /** Borra los datos de entreno y las notas. Los estudios guardados y los análisis de técnica no se tocan. */
    suspend fun clearTraining() = write {
        deleteTraining()
        dao.deleteRatings()
    }

    /** También lo usa la importación, antes de meter los datos nuevos (las notas van aparte). */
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
                    note = e.note,
                )
            },
            routineId = session.routineId, pausedMs = session.pausedMs, note = session.note,
        )
    }

    private suspend fun insertSession(session: BackupSession) {
        val endedAt = millis(session.endedAt)
        val sessionId = dao.insertSession(
            SessionEntity(
                startedAt = millis(session.startedAt), endedAt = endedAt, dayIndex = session.dayIndex,
                dayName = session.dayName, bodyWeightKg = session.bodyWeightKg,
                routineId = session.routineId, pausedMs = session.pausedMs, note = session.note,
            ),
        )
        session.exercises.forEachIndexed { position, e ->
            val exerciseRow = dao.insertExercise(
                SessionExerciseEntity(
                    sessionId = sessionId, exerciseId = e.exerciseId, position = position, measure = e.measure.name,
                    repMin = e.repMin, repMax = e.repMax, plannedSets = e.plannedSets, restSeconds = e.restSeconds,
                    effort = e.effort?.name, skipped = e.skipped, note = e.note,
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

    private suspend fun fromHistory(exerciseId: String, repMin: Int, repMax: Int, sets: Int, adapted: Boolean): FromHistory {
        val step = increment(exerciseId)
        val exercise = catalog.find(exerciseId) ?: return FromHistory(null, null, step)
        val past = performances(exerciseId, HISTORY_FOR_SUGGESTION)
        var suggestion = suggest(
            exercise, step, past, repMin, repMax, sets,
            clock.instant().atZone(zone).toLocalDate(), exercise.harder?.let(catalog::find)?.name, adapted,
        )
        // Barra: se redondea a lo que se puede cargar con el disco mínimo, salvo que el usuario haya fijado su propio incremento.
        // El remo en barra T se carga de un solo lado: ni la barra ni el paso de dos discos valen.
        if (exercise.load == LoadType.BARBELL && exerciseId != "remo-t" && dao.increment(exerciseId) == null) {
            val lastKg = past.firstOrNull()?.sets?.filter { !it.warmup }?.maxOfOrNull { it.weightKg }
            // Se redondea lo que va en los discos (peso − barra): la barra no se puede partir.
            suggestion = suggestion.roundedToPlates(lastKg, settings.current.smallestAvailableKg, settings.current.barKg)
        }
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
                LoggedExercise(
                    session.id, date, exercise.exerciseId, Measure.valueOf(exercise.measure), bodyKg, done,
                    sessionBodyKg = session.bodyWeightKg, startedAt = startedAt,
                )
            }
        }
    }

    private fun header(session: SessionEntity) = SessionHeader(
        session.id, Instant.ofEpochMilli(session.startedAt), session.endedAt?.let(Instant::ofEpochMilli),
        session.dayIndex, session.dayName, session.bodyWeightKg, session.routineId, session.pausedAt, session.pausedMs,
        session.note,
    )

    private suspend fun detail(session: SessionWithExercises, suggestions: Boolean, showSuggestion: Boolean = true): SessionDetail {
        // Solo el entreno en curso enseña lo adaptado.
        val entries = routineEntries(session.session.routineId.takeIf { suggestions })
        return SessionDetail(
            header(session.session),
            session.exercises.sortedBy { it.exercise.position }.map { row ->
                exercise(row, suggestions, showSuggestion, adaptedZonesOf(row.exercise, entries))
            },
        )
    }

    /** Los ejercicios de la rutina de origen; vacío en un entreno libre o si ya se borró. */
    private suspend fun routineEntries(routineId: Long?): List<RoutineExercise> =
        routineId?.let { decodeRoutine(dao.routineJson())?.find(it) }?.exercises.orEmpty()

    /**
     * Las zonas por las que va adaptado un ejercicio del entreno (Room no lo guarda): las de su entrada en la
     * rutina de origen, con el mismo rango. Si no está (se cambió a mitad del entreno), cuenta como adaptado
     * cuando lleva el rango suave y [keptZones] lo da por adaptado en el sitio de alguno de esa rutina.
     */
    private fun adaptedZonesOf(row: SessionExerciseEntity, entries: List<RoutineExercise>): Set<PainZone> {
        entries.firstOrNull { it.exerciseId == row.exerciseId && it.repMin == row.repMin && it.repMax == row.repMax }
            ?.let { return it.adaptedFor }
        val exercise = catalog.find(row.exerciseId) ?: return emptySet()
        val scheme = adaptedScheme(exercise.compound, exercise.measure)
        if (row.repMin != scheme.repMin || row.repMax != scheme.repMax) return emptySet()
        return entries.flatMap { keptZones(it.adaptedFor, exercise) }.toSet()
    }

    /** [showSuggestion] false: se calcula igual (el incremento y la mejor marca hacen falta) pero no se enseña la sugerencia. */
    private suspend fun exercise(
        row: SessionExerciseWithSets, suggestions: Boolean, showSuggestion: Boolean, adaptedFor: Set<PainZone>,
    ): SessionExercise {
        val e = row.exercise
        val past = if (!suggestions) null else {
            val adapted = adaptedFor.isNotEmpty()
            val key = HistoryKey(e.exerciseId, e.repMin, e.repMax, e.plannedSets, settings.current.smallestAvailableKg, settings.current.barKg, adapted)
            computed[key] ?: fromHistory(e.exerciseId, e.repMin, e.repMax, e.plannedSets, adapted).also { computed[key] = it }
        }
        return SessionExercise(
            e.id, e.exerciseId, Measure.valueOf(e.measure), e.repMin, e.repMax, e.plannedSets, e.restSeconds,
            e.effort?.let(Effort::valueOf), e.skipped, past?.suggestion?.takeIf { showSuggestion },
            row.sets.sortedBy { it.position }.map { SessionSet(it.id, it.weightKg, it.reps, it.warmup, it.doneAt != null) },
            past?.previousBestKg, past?.increment ?: 0.0, e.note, adaptedFor,
        )
    }

    private fun log(set: SetEntity) = SetLog(set.weightKg ?: 0.0, set.reps, set.warmup)
}
