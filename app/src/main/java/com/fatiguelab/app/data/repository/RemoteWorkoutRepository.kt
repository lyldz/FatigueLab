package com.fatiguelab.app.data.repository

import androidx.room.withTransaction
import com.fatiguelab.app.data.local.CompletedSetDao
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.ProgramStateDao
import com.fatiguelab.app.data.local.ProgramStateEntity
import com.fatiguelab.app.data.local.WorkoutSessionDao
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.remote.ApiResult
import com.fatiguelab.app.data.remote.LiftosaurApiClient
import com.fatiguelab.app.data.remote.LiftosaurHistoryParser
import com.fatiguelab.app.data.remote.LiftosaurProgramParser
import com.fatiguelab.app.data.security.AppPreferencesStore
import com.fatiguelab.app.data.security.SecureTokenStore
import com.fatiguelab.app.domain.model.LiftosaurExerciseData
import com.fatiguelab.app.domain.model.LiftosaurProgram
import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WeightMath
import com.fatiguelab.app.domain.model.WorkoutPositionHint
import kotlinx.coroutines.flow.Flow

/**
 * Gerçek Liftosaur REST API'sinden salt-okunur veri çekip Room'a yazan
 * [WorkoutRepository] uygulaması.
 *
 * - API anahtarı yalnızca [SecureTokenStore]'dan okunur; bu sınıfta saklanmaz.
 * - Program konumu `/programs/current` metni + `/workout/next` konum ipucu
 *   [LiftosaurProgramParser] ile çıkarılır.
 * - Geçmiş kayıtları tüm sayfalarıyla (`getAllHistory`) alınır, Liftoscript
 *   Workouts metni [LiftosaurHistoryParser] ile ayrıştırılır.
 * - Egzersizler [ExerciseMapper] (manuel override → statik harita → doğrudan
 *   ad → Liftosaur `muscleMultipliers`) ile openGym kimliklerine eşlenir.
 * - Senkronizasyon idempotenttir: mevcut `remoteId` kayıtları güncellenir,
 *   demo verileri temizlenir.
 */
class RemoteWorkoutRepository(
    private val database: FatigueLabDatabase,
    private val tokenStore: SecureTokenStore,
    private val apiClient: LiftosaurApiClient,
    private val exerciseMapper: ExerciseMapper,
    private val appPreferencesStore: AppPreferencesStore? = null,
    private val programParser: LiftosaurProgramParser = LiftosaurProgramParser(),
    private val historyParser: LiftosaurHistoryParser = LiftosaurHistoryParser(),
    private val clock: () -> Long = System::currentTimeMillis,
) : WorkoutRepository {
    private val programStateDao: ProgramStateDao = database.programStateDao()
    private val sessionDao: WorkoutSessionDao = database.workoutSessionDao()
    private val setDao: CompletedSetDao = database.completedSetDao()

    override val programState: Flow<ProgramStateEntity?> = programStateDao.observe()
    override val sessions: Flow<List<WorkoutSessionEntity>> = sessionDao.observeAll()

    override suspend fun getProgramState(): ProgramStateEntity? = programStateDao.get()

    override suspend fun getSessions(): List<WorkoutSessionEntity> = sessionDao.getAll()

    override suspend fun getSessionsBetween(
        startEpochMillis: Long,
        endEpochMillis: Long,
    ): List<WorkoutSessionEntity> = sessionDao.getBetween(startEpochMillis, endEpochMillis)

    override suspend fun getSetsForSession(sessionId: Long): List<CompletedSetEntity> =
        setDao.getForSession(sessionId)

    override suspend fun sync(): SyncResult {
        val apiKey = tokenStore.getToken() ?: return SyncResult.Failure(
            reason = SyncFailureReason.NOT_CONFIGURED,
            message = "Liftosaur API anahtarı ayarlanmamış. Ayarlar ekranından anahtarınızı girin veya demo modunu açın.",
        )

        val program: LiftosaurProgram = when (val result = apiClient.getCurrentProgram(apiKey)) {
            is ApiResult.Success -> result.data
            else -> return result.toSyncFailure()
        }

        val nextHint: WorkoutPositionHint? = when (val result = apiClient.getNextWorkout(apiKey)) {
            is ApiResult.Success -> result.data?.let { next ->
                WorkoutPositionHint(
                    programName = next.programName,
                    week = next.week,
                    dayInWeek = next.dayInWeek,
                    dayName = next.dayName,
                    phase = null,
                )
            }

            is ApiResult.Unauthorized -> return result.toSyncFailure()
            is ApiResult.RateLimited -> return result.toSyncFailure()
            is ApiResult.NetworkError -> return result.toSyncFailure()
            is ApiResult.ParseError -> null
            is ApiResult.HttpError -> if (result.statusCode == 404) null else return result.toSyncFailure()
        }

        val position = programParser.parsePosition(
            programText = program.text,
            programName = program.name.takeIf { it.isNotBlank() },
            latestWorkout = nextHint,
        )

        val exerciseData: List<LiftosaurExerciseData> = when (val result = apiClient.getExerciseData(apiKey)) {
            is ApiResult.Success -> result.data
            is ApiResult.HttpError -> if (result.statusCode == 404) emptyList() else return result.toSyncFailure()
            else -> return result.toSyncFailure()
        }

        val historyRecords = when (val result = apiClient.getAllHistory(apiKey)) {
            is ApiResult.Success -> result.data
            else -> return result.toSyncFailure()
        }

        val muscleOverridesByName = buildMuscleOverridesIndex(exerciseData)
        val parsedRecords = historyRecords.map { historyParser.parse(it) }
        val now = clock()

        var sessionsSynced = 0
        var setsSynced = 0

        database.withTransaction {
            // Demo verileri gerçek veriyle değiştirilir; eski demo oturumları cascade ile temizlenir.
            sessionDao.deleteDemoSessions()

            for (record in parsedRecords) {
                val remoteId = record.remoteId.ifBlank { "history-${record.dateEpochMillis}" }
                val date = record.dateEpochMillis.takeIf { it > 0L } ?: now
                val hasOwnPosition = record.week != null || record.dayInWeek != null
                val week = record.week ?: position.week
                val day = record.dayInWeek ?: position.day
                val phase = ProgramPosition.phaseForWeek(week)
                val dayName = record.dayName ?: if (hasOwnPosition) null else position.dayName
                val label = ProgramPosition.formatLabel(phase, week, day, dayName)
                val tonnage = WeightMath.round2(record.totalTonnageKg)

                val existing = sessionDao.getByRemoteId(remoteId)
                val sessionId: Long
                if (existing != null) {
                    setDao.deleteForSession(existing.id)
                    sessionDao.update(
                        existing.copy(
                            dateEpochMillis = date,
                            phase = phase,
                            week = week,
                            day = day,
                            dayName = dayName,
                            label = label,
                            totalTonnageKg = tonnage,
                            isDemoData = false,
                        ),
                    )
                    sessionId = existing.id
                } else {
                    sessionId = sessionDao.insert(
                        WorkoutSessionEntity(
                            remoteId = remoteId,
                            dateEpochMillis = date,
                            phase = phase,
                            week = week,
                            day = day,
                            dayName = dayName,
                            label = label,
                            totalTonnageKg = tonnage,
                            notes = null,
                            isDemoData = false,
                        ),
                    )
                }

                var setOrder = 0
                val setEntities = ArrayList<CompletedSetEntity>()
                for (exercise in record.exercises) {
                    val overrides = muscleOverridesByName[ExerciseMapper.normalizeExerciseName(exercise.name)]
                    val mapping = exerciseMapper.map(exercise.name, overrides)
                    val openGymId = mapping.openGymIdOrNull

                    for (set in exercise.sets) {
                        if (set.isWarmup) continue
                        if (set.reps <= 0 && set.weightKg <= 0.0) continue
                        setEntities.add(
                            CompletedSetEntity(
                                sessionId = sessionId,
                                exerciseName = exercise.name,
                                openGymId = openGymId,
                                weightKg = set.weightKg,
                                reps = set.reps,
                                rpe = set.rpe,
                                estimated1RmKg = WeightMath.estimateOneRepMaxKg(set.weightKg, set.reps),
                                timestampEpochMillis = date + setOrder * REMOTE_SET_ORDER_SPACING_MILLIS,
                                setOrder = setOrder,
                            ),
                        )
                        setOrder++
                    }
                }
                if (setEntities.isNotEmpty()) {
                    setDao.insertAll(setEntities)
                }
                sessionsSynced++
                setsSynced += setEntities.size
            }

            programStateDao.upsert(
                ProgramStateEntity(
                    id = ProgramStateEntity.SINGLETON_ID,
                    activeProgramName = position.programName,
                    phase = position.phase,
                    week = position.week,
                    day = position.day,
                    rawLabel = position.rawLabel,
                    lastSyncEpochMillis = now,
                    isDemoData = false,
                ),
            )
        }

        appPreferencesStore?.let { prefs ->
            prefs.setLastSyncEpochMillis(now)
            prefs.setDemoModeEnabled(false)
        }

        return SyncResult.Success(
            syncedAtEpochMillis = now,
            sessionsSynced = sessionsSynced,
            setsSynced = setsSynced,
            programPosition = position,
            isDemoData = false,
        )
    }

    override suspend fun seedDemoData(): SyncResult = SyncResult.Failure(
        reason = SyncFailureReason.NOT_CONFIGURED,
        message = "Demo verisi yalnızca MockLiftosaurRepository üzerinden yüklenebilir.",
    )

    override suspend fun clearDemoData() {
        database.withTransaction {
            sessionDao.deleteDemoSessions()
            val state = programStateDao.get()
            if (state?.isDemoData == true) {
                programStateDao.deleteAll()
            }
        }
    }

    private fun buildMuscleOverridesIndex(
        exerciseData: List<LiftosaurExerciseData>,
    ): Map<String, Map<String, Double>> {
        val index = HashMap<String, Map<String, Double>>()
        for (entry in exerciseData) {
            if (entry.muscleMultipliers.isEmpty()) continue
            val byName = ExerciseMapper.normalizeExerciseName(entry.exerciseName)
            if (byName.isNotEmpty()) index.putIfAbsent(byName, entry.muscleMultipliers)
            val keyPrefix = entry.key.substringBefore('_')
            if (keyPrefix.isNotBlank()) {
                val byKey = ExerciseMapper.normalizeExerciseName(keyPrefix)
                if (byKey.isNotEmpty()) index.putIfAbsent(byKey, entry.muscleMultipliers)
            }
        }
        return index
    }

    private fun ApiResult<*>.toSyncFailure(): SyncResult.Failure = when (this) {
        is ApiResult.Success -> SyncResult.Failure(
            reason = SyncFailureReason.UNKNOWN,
            message = "Beklenmeyen senkronizasyon durumu.",
        )

        is ApiResult.Unauthorized -> SyncResult.Failure(
            reason = SyncFailureReason.UNAUTHORIZED,
            message = message ?: "Liftosaur API anahtarı geçersiz veya yetkisiz.",
            httpStatus = statusCode,
        )

        is ApiResult.RateLimited -> SyncResult.Failure(
            reason = SyncFailureReason.RATE_LIMITED,
            message = message ?: "Liftosaur API istek sınırı aşıldı. Lütfen biraz sonra tekrar deneyin.",
            retryAfterSeconds = retryAfterSeconds,
        )

        is ApiResult.NetworkError -> SyncResult.Failure(
            reason = SyncFailureReason.NETWORK_ERROR,
            message = message,
            cause = cause,
        )

        is ApiResult.ParseError -> SyncResult.Failure(
            reason = SyncFailureReason.PARSE_ERROR,
            message = message,
            cause = cause,
        )

        is ApiResult.HttpError -> SyncResult.Failure(
            reason = SyncFailureReason.HTTP_ERROR,
            message = message ?: "Liftosaur API hatası (HTTP $statusCode).",
            httpStatus = statusCode,
        )
    }

    override fun toString(): String = "RemoteWorkoutRepository"

    companion object {
        private const val REMOTE_SET_ORDER_SPACING_MILLIS = 1000L
    }
}
