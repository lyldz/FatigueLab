package com.fatiguelab.app.data

import android.content.Context
import com.fatiguelab.app.data.aliases.ExerciseAliasStore
import com.fatiguelab.app.data.cache.FatigueSnapshotCache
import com.fatiguelab.app.data.cache.FatigueSnapshotPublisher
import com.fatiguelab.app.data.local.CatalogSeeder
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.OpenGymCatalogParser
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.importer.LiftosaurJsonImporter
import com.fatiguelab.app.data.remote.LiftosaurApiClient
import com.fatiguelab.app.data.repository.DemoWorkoutDataProvider
import com.fatiguelab.app.data.repository.ExerciseMapParser
import com.fatiguelab.app.data.repository.ExerciseMapper
import com.fatiguelab.app.data.repository.MockLiftosaurRepository
import com.fatiguelab.app.data.repository.RemoteWorkoutRepository
import com.fatiguelab.app.data.repository.TrainingDataMapper
import com.fatiguelab.app.data.repository.WorkoutRepository
import com.fatiguelab.app.data.security.AppPreferencesStore
import com.fatiguelab.app.data.security.SecureTokenStore
import com.fatiguelab.app.data.security.SecurityFactory
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.navigation.ModuleRecordFlags
import com.fatiguelab.app.widget.WidgetFatigueSnapshotPublisher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Aşama 2 veri katmanının üretim bağlaması (manuel DI).
 *
 * Aşama 3 (`FatigueSyncWorker`, `FatigueEngine`) ve Aşama 5 (ViewModels) bu
 * konteyner üzerinden [mockRepository] / [remoteRepository], [exerciseMapper],
 * [tokenStore] ve [appPreferencesStore] örneklerine erişebilir.
 */
class FatigueLabContainer private constructor(context: Context) {
    private val appContext: Context = context.applicationContext

    val database: FatigueLabDatabase = FatigueLabDatabase.getInstance(appContext)

    val catalogSeeder: CatalogSeeder = CatalogSeeder.fromContext(appContext, database)

    val appPreferencesStore: AppPreferencesStore = SecurityFactory.createAppPreferencesStore(appContext)

    val tokenStore: SecureTokenStore = SecurityFactory.createTokenStore(appContext)

    val apiClient: LiftosaurApiClient by lazy { LiftosaurApiClient.createDefault() }

    val staticMappings: Map<String, String> by lazy {
        ExerciseMapParser.parse(readAsset(ExerciseMapParser.ASSET_NAME))
    }

    val catalog: List<Exercise> by lazy {
        OpenGymCatalogParser.parseDomainExercises(readAsset(CatalogSeeder.ASSET_NAME))
    }

    val exerciseMapper: ExerciseMapper by lazy {
        ExerciseMapper(
            catalog = catalog,
            staticMappings = staticMappings,
            overrideLookup = { normalizedName ->
                database.exerciseMappingOverrideDao().getByNormalizedName(normalizedName)
            },
        )
    }

    val demoProvider: DemoWorkoutDataProvider by lazy { DemoWorkoutDataProvider(exerciseMapper) }

    val mockRepository: WorkoutRepository by lazy {
        MockLiftosaurRepository(
            database = database,
            provider = demoProvider,
            appPreferencesStore = appPreferencesStore,
        )
    }

    val remoteRepository: WorkoutRepository by lazy {
        RemoteWorkoutRepository(
            database = database,
            tokenStore = tokenStore,
            apiClient = apiClient,
            exerciseMapper = exerciseMapper,
            appPreferencesStore = appPreferencesStore,
        )
    }

    val fatigueSnapshotCache: FatigueSnapshotCache =
        SecurityFactory.createFatigueSnapshotCache(appContext)

    val widgetSnapshotPublisher: FatigueSnapshotPublisher =
        WidgetFatigueSnapshotPublisher(appContext)

    val exerciseAliasStore: ExerciseAliasStore =
        SecurityFactory.createExerciseAliasStore(appContext)

    val strengthStandardsEngine: StrengthStandardsEngine by lazy {
        StrengthStandardsEngine.fromAsset(appContext)
    }

    /** Çevrimdışı Liftosaur JSON yedeği içe aktarıcısı (SAF dosya seçici ile). */
    val jsonImporter: LiftosaurJsonImporter by lazy {
        LiftosaurJsonImporter(
            database = database,
            exerciseMapper = exerciseMapper,
        )
    }

    private val _dataRevision = MutableStateFlow(0)

    /**
     * Antrenman/yarış/HIIT verisi değiştiğinde artan sürüm sinyali. Ekranlar ve
     * `AppShellViewModel` bu akışı dinleyerek modül bayraklarını ve özetleri
     * otomatik tazeler.
     */
    val dataRevision: StateFlow<Int> = _dataRevision.asStateFlow()

    fun notifyDataChanged() {
        _dataRevision.update { it + 1 }
    }

    /**
     * Room/demo setlerini motor girdilerine çevirir; kas grupları openGym
     * kataloğundan çözülür, eşleşme yoksa ad tahminine düşülür.
     */
    val trainingDataMapper: TrainingDataMapper by lazy {
        TrainingDataMapper { openGymId, exerciseName ->
            val exercise = openGymId?.let { exerciseMapper.exerciseById(it) }
            if (exercise != null) {
                MuscleGroups.fromCatalogMuscles(
                    primaryMuscles = exercise.primaryMuscles,
                    secondaryMuscles = exercise.secondaryMuscles,
                    fallbackExerciseName = exerciseName,
                )
            } else {
                MuscleGroups.classifyName(exerciseName)
            }
        }
    }

    /** İlk açılışta openGym kataloğunu veritabanına seed eder (idempotent). */
    suspend fun ensureCatalogSeeded(): Int = catalogSeeder.seedIfNeeded()

    /** Aktif tercihlere göre (Demo ↔ Liftosaur API) seçili depoyu döndürür. */
    suspend fun currentRepository(): WorkoutRepository =
        if (appPreferencesStore.current().demoModeEnabled) mockRepository else remoteRepository

    /** Tüm oturumları ve her oturumun setlerini tek çağrıda yükler. */
    suspend fun loadSessionDataSet(): SessionDataSet {
        val repository = currentRepository()
        val sessions = repository.getSessions()
        val setsBySession = HashMap<Long, List<CompletedSetEntity>>(sessions.size)
        for (session in sessions) {
            setsBySession[session.id] = repository.getSetsForSession(session.id)
        }
        return SessionDataSet(sessions = sessions, setsBySession = setsBySession)
    }

    /** Motorlar için eğitim girdileri; takma adlar analiz kopyasına uygulanır. */
    suspend fun loadAnalysisSessions(): List<TrainingSessionInput> {
        val mapped = loadRawSessions()
        val aliases = exerciseAliasStore.load()
        return ExerciseAliases.applyToSessions(mapped, aliases)
    }

    /**
     * Takma ad uygulanmamış ham eğitim girdileri. Antrenman kayıtlarındaki
     * özgün adlar korunur; ekranlar takma adları yalnızca analiz kopyasında
     * uygular.
     */
    suspend fun loadRawSessions(): List<TrainingSessionInput> {
        val data = loadSessionDataSet()
        return trainingDataMapper.mapSessions(data.sessions, data.setsBySession)
    }

    /**
     * Aşama 7 modüllerinin otomatik görünürlüğü için gerçek Room kayıt
     * sayılarına bakar (`race_records`, `hiit_sessions`). Oturum metni sezgisi
     * kullanılmaz.
     */
    suspend fun loadModuleRecordFlags(): ModuleRecordFlags = loadModuleRecordFlags(database)

    /**
     * Yorgunluk anlık görüntüsünü ağ kullanmadan yalnızca cihazdaki mevcut
     * oturum/setlerden yeniden hesaplayıp önbelleğe yazar (JSON içe aktarma
     * sonrası gibi çevrimdışı veri değişimlerinde kullanılır).
     */
    suspend fun refreshFatigueSnapshotLocally(nowEpochMillis: Long = System.currentTimeMillis()) {
        val sessions = database.workoutSessionDao().getAll()
        val setsBySession = HashMap<Long, List<CompletedSetEntity>>(sessions.size)
        for (session in sessions) {
            setsBySession[session.id] = database.completedSetDao().getForSession(session.id)
        }
        val inputs = trainingDataMapper.mapSessions(sessions, setsBySession)
        val preferences = appPreferencesStore.current()
        val snapshot = FatigueEngine().computeSnapshot(
            sessions = inputs,
            nowEpochMillis = nowEpochMillis,
            recoverySpeedMultiplier = preferences.recoverySpeedMultiplier,
        )
        fatigueSnapshotCache.save(snapshot, nowEpochMillis)
        try {
            widgetSnapshotPublisher.publish(snapshot, nowEpochMillis)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Widget güncellemesi ana veri/yorgunluk akışını düşürmemeli.
        }
    }

    private fun readAsset(name: String): String =
        appContext.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    companion object {
        @Volatile
        private var instance: FatigueLabContainer? = null

        fun getInstance(context: Context): FatigueLabContainer =
            instance ?: synchronized(this) {
                instance ?: FatigueLabContainer(context).also { instance = it }
            }

        fun resetForTesting() {
            synchronized(this) { instance = null }
        }
    }
}

/** Bir veri kaynağından yüklenen oturum + set anlık görüntüsü. */
data class SessionDataSet(
    val sessions: List<WorkoutSessionEntity>,
    val setsBySession: Map<Long, List<CompletedSetEntity>>,
)
