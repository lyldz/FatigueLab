package com.fatiguelab.app.ui.screens.musclemap

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.repository.SyncResult
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleMapAggregator
import com.fatiguelab.app.domain.musclemap.MuscleMapData
import com.fatiguelab.app.domain.musclemap.MuscleMapPaths
import com.fatiguelab.app.domain.musclemap.MuscleMapPathsParser
import com.fatiguelab.app.domain.musclemap.MuscleMapViewKey
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import com.fatiguelab.app.domain.musclemap.MuscleRegionDetail
import com.fatiguelab.app.domain.musclemap.MuscleViewGeometry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** ViewModel'in veri yükleyicisine verdiği ham antrenman girdisi. */
data class MuscleMapLoadInput(
    val sessions: List<TrainingSessionInput>,
    val recoverySpeedMultiplier: Float = 1f,
    val mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
    val mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
)

/** Kas haritası ekranının tek, immutable UI durumu. */
data class MuscleMapUiState(
    val isLoading: Boolean = true,
    val paths: MuscleMapPaths? = null,
    val selectedView: MuscleMapViewKey = MuscleMapViewKey(),
    val colorMode: MuscleColorMode = MuscleColorMode.FATIGUE,
    val selectedRegion: MuscleRegion? = null,
    val data: MuscleMapData = MuscleMapData.empty(),
    val isSeedingDemoData: Boolean = false,
    val errorMessage: String? = null,
) {
    val currentViewGeometry: MuscleViewGeometry?
        get() = paths?.viewFor(selectedView)

    /** Geçerli görünümde çizilebilen bölgeler (erişilebilir kas listesi). */
    val availableRegions: List<MuscleRegion>
        get() = currentViewGeometry?.regions.orEmpty()

    val selectedDetail: MuscleRegionDetail?
        get() = selectedRegion?.let { region ->
            if (paths == null || currentViewGeometry?.containsRegion(region) == true) {
                data.detailFor(region)
            } else {
                null
            }
        }

    val hasTrainingData: Boolean get() = data.hasTrainingData
}

/**
 * Kas haritası ekranının durum tutucusu.
 *
 * Asset (`muscle_map_paths.json`), antrenman oturumları ve openGym kataloğu
 * enjekte edilebilir lambdalar üzerinden yüklenir; böylece JVM birim
 * testlerinde Android bağımlılığı olmadan doğrudan test edilebilir.
 */
class MuscleMapViewModel(
    private val loadAsset: suspend () -> String,
    private val loadTrainingInput: suspend () -> MuscleMapLoadInput,
    private val loadCatalog: suspend () -> List<Exercise>,
    private val seedDemoData: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val aggregator: MuscleMapAggregator = MuscleMapAggregator(),
    dataRevisionFlow: Flow<Int> = emptyFlow(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(MuscleMapUiState())
    val uiState: StateFlow<MuscleMapUiState> = _uiState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            dataRevisionFlow.drop(1).collect { refresh() }
        }
    }

    /** Asset, antrenman verisi ve detayları yeniden yükler. */
    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                val paths = _uiState.value.paths ?: MuscleMapPathsParser.parse(loadAsset())
                val input = loadTrainingInput()
                val catalog = loadCatalog()
                val now = clock()
                val data = aggregator.build(
                    sessions = input.sessions,
                    catalog = catalog,
                    nowEpochMillis = now,
                    recoverySpeedMultiplier = input.recoverySpeedMultiplier,
                    mev = input.mev,
                    mrv = input.mrv,
                )
                paths to data
            }.onSuccess { (paths, data) ->
                _uiState.update { current ->
                    val selected = current.selectedRegion?.takeIf { region ->
                        paths.viewFor(current.selectedView)?.containsRegion(region) == true
                    }
                    current.copy(
                        isLoading = false,
                        paths = paths,
                        selectedRegion = selected,
                        data = data,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Kas haritası verisi yüklenemedi.",
                    )
                }
            }
        }
    }

    /** Erkek/kadın veya ön/arka görünüm seçimi. */
    fun selectView(view: MuscleMapViewKey) {
        _uiState.update { current ->
            val available = current.paths?.viewFor(view)?.regions
            val selected = current.selectedRegion?.takeIf { region ->
                available == null || region in available
            }
            current.copy(selectedView = view, selectedRegion = selected)
        }
    }

    fun selectColorMode(mode: MuscleColorMode) {
        _uiState.update { it.copy(colorMode = mode) }
    }

    /** Kas seçimi; `null` seçimi temizler. Geçerli görünümde olmayan kas yok sayılır. */
    fun selectRegion(region: MuscleRegion?) {
        _uiState.update { current ->
            if (region == null) {
                current.copy(selectedRegion = null)
            } else {
                val view = current.paths?.viewFor(current.selectedView)
                if (view != null && !view.containsRegion(region)) {
                    current
                } else {
                    current.copy(selectedRegion = region)
                }
            }
        }
    }

    /** Boş veri durumundaki yönlendirme: demo geçmişini yükleyip haritayı yeniler. */
    fun loadDemoData() {
        if (_uiState.value.isSeedingDemoData) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSeedingDemoData = true, errorMessage = null) }
            val failure = runCatching { seedDemoData() }.exceptionOrNull()
            _uiState.update {
                it.copy(
                    isSeedingDemoData = false,
                    errorMessage = failure?.message,
                )
            }
            if (failure == null) refresh()
        }
    }

    companion object {
        const val ASSET_NAME = "muscle_map_paths.json"

        /**
         * Üretim fabrikası: [FatigueLabContainer] üzerinden varlık, tercih ve
         * antrenman verisini bağlar. Aşama 5 Drawer navigasyonu bu fabrikayı
         * doğrudan kullanabilir.
         */
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val container = FatigueLabContainer.getInstance(appContext)
                    return MuscleMapViewModel(
                        loadAsset = {
                            appContext.assets.open(ASSET_NAME)
                                .bufferedReader(Charsets.UTF_8)
                                .use { it.readText() }
                        },
                        loadTrainingInput = { loadProductionInput(container) },
                        loadCatalog = { container.catalog },
                        seedDemoData = {
                            val result = container.mockRepository.seedDemoData()
                            if (result is SyncResult.Failure) {
                                throw IllegalStateException(result.message)
                            }
                            runCatching { container.refreshFatigueSnapshotLocally() }
                            container.notifyDataChanged()
                        },
                        clock = System::currentTimeMillis,
                        dataRevisionFlow = container.dataRevision,
                    ) as T
                }
            }
        }

        suspend fun loadProductionInput(container: FatigueLabContainer): MuscleMapLoadInput {
            val preferences = container.appPreferencesStore.current()
            val repository = if (preferences.demoModeEnabled) {
                container.mockRepository
            } else {
                container.remoteRepository
            }
            val sessions = repository.getSessions()
            val setsBySession = HashMap<Long, List<CompletedSetEntity>>(sessions.size)
            for (session in sessions) {
                setsBySession[session.id] = repository.getSetsForSession(session.id)
            }
            val mapped = container.trainingDataMapper.mapSessions(sessions, setsBySession)
            val aliases = container.exerciseAliasStore.load()
            return MuscleMapLoadInput(
                sessions = ExerciseAliases.applyToSessions(mapped, aliases),
                recoverySpeedMultiplier = preferences.recoverySpeedMultiplier,
                mev = preferences.mev,
                mrv = preferences.mrv,
            )
        }
    }
}
