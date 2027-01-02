package com.fatiguelab.app.ui.screens.musclemap

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.musclemap.MuscleColorMode
import com.fatiguelab.app.domain.musclemap.MuscleMapGender
import com.fatiguelab.app.domain.musclemap.MuscleMapPathsParser
import com.fatiguelab.app.domain.musclemap.MuscleMapSide
import com.fatiguelab.app.domain.musclemap.MuscleMapTestFixtures
import com.fatiguelab.app.domain.musclemap.MuscleMapViewKey
import com.fatiguelab.app.domain.musclemap.MuscleRegion
import com.fatiguelab.app.domain.model.Exercise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MuscleMapViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = 1_800_000_000_000L
    private val hour = 60L * 60L * 1000L
    private val assetJson = MuscleMapTestFixtures.muscleMapJson()
    private val catalog = listOf(
        Exercise(
            id = "e1",
            nameEn = "Barbell Bench Press",
            nameTr = "Barbel Göğüs Presi",
            bodyPart = "chest",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("chest"),
            secondaryMuscles = listOf("triceps"),
            instructionsTr = listOf("Adım"),
        ),
    )

    private fun chestSession(): TrainingSessionInput = TrainingSessionInput(
        sessionId = 1L,
        dateEpochMillis = now - hour,
        sets = listOf(
            TrainingSetInput(
                exerciseName = "Barbell Bench Press",
                weightKg = 100.0,
                reps = 5,
                rpe = 8.0,
                muscleGroup = MuscleGroups.CHEST,
                openGymId = "e1",
                timestampEpochMillis = now - hour,
            ),
        ),
    )

    private fun viewModel(
        sessions: () -> List<TrainingSessionInput> = { emptyList() },
        seed: suspend () -> Unit = {},
        failAsset: Boolean = false,
    ) = MuscleMapViewModel(
        loadAsset = {
            if (failAsset) throw IllegalStateException("asset bozuk")
            assetJson
        },
        loadTrainingInput = { MuscleMapLoadInput(sessions()) },
        loadCatalog = { catalog },
        seedDemoData = seed,
        clock = { now },
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialLoad_populatesPathsViewAndRegions_withEmptyDataState() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertNotNull(state.paths)
        assertEquals(MuscleMapPathsParser.parse(assetJson).totalMusclePaths, state.paths!!.totalMusclePaths)
        assertEquals(MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.FRONT), state.selectedView)
        assertEquals(MuscleColorMode.FATIGUE, state.colorMode)
        assertNull(state.selectedRegion)
        assertFalse(state.hasTrainingData)
        assertEquals(13, state.availableRegions.size)
        assertTrue(MuscleRegion.CHEST in state.availableRegions)
        assertTrue(MuscleRegion.GLUTES !in state.availableRegions)
        assertNotNull(state.currentViewGeometry)
        assertNull(state.selectedDetail)
    }

    @Test
    fun viewAndRegionSelection_respectsAvailableMusclesAndClearsWhenUnavailable() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        vm.selectRegion(MuscleRegion.CHEST)
        assertEquals(MuscleRegion.CHEST, vm.uiState.value.selectedRegion)
        val chestDetail = vm.uiState.value.selectedDetail
        assertNotNull(chestDetail)
        assertEquals("Göğüs", chestDetail!!.region.displayNameTr)

        // Aynı görünümde bulunan başka bir kas seçilebilir.
        vm.selectRegion(MuscleRegion.QUADS)
        assertEquals(MuscleRegion.QUADS, vm.uiState.value.selectedRegion)

        // Arka görünüme geçince ön görünüme özgü QUADS seçimi temizlenir.
        vm.selectView(MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.BACK))
        assertEquals(MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.BACK), vm.uiState.value.selectedView)
        assertNull(vm.uiState.value.selectedRegion)
        assertTrue(MuscleRegion.LATS in vm.uiState.value.availableRegions)
        assertTrue(MuscleRegion.CHEST !in vm.uiState.value.availableRegions)

        // Arka görünümde olmayan kas seçimi yok sayılır.
        vm.selectRegion(MuscleRegion.CHEST)
        assertNull(vm.uiState.value.selectedRegion)

        // Arka görünümde bulunan LATS seçilebilir ve kadın/arka görünüme geçişte korunur.
        vm.selectRegion(MuscleRegion.LATS)
        assertEquals(MuscleRegion.LATS, vm.uiState.value.selectedRegion)
        vm.selectView(MuscleMapViewKey(MuscleMapGender.FEMALE, MuscleMapSide.BACK))
        assertEquals(MuscleRegion.LATS, vm.uiState.value.selectedRegion)
        assertEquals(MuscleMapGender.FEMALE, vm.uiState.value.selectedView.gender)

        // Ön görünüme geçerken LATS yoksa seçim temizlenir.
        vm.selectView(MuscleMapViewKey(MuscleMapGender.FEMALE, MuscleMapSide.FRONT))
        assertNull(vm.uiState.value.selectedRegion)

        vm.selectRegion(MuscleRegion.CORE)
        assertEquals(MuscleRegion.CORE, vm.uiState.value.selectedRegion)
        vm.selectRegion(null)
        assertNull(vm.uiState.value.selectedRegion)
    }

    @Test
    fun colorModeSwitch_updatesStateForBothModes() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.selectColorMode(MuscleColorMode.VOLUME)
        assertEquals(MuscleColorMode.VOLUME, vm.uiState.value.colorMode)
        vm.selectColorMode(MuscleColorMode.FATIGUE)
        assertEquals(MuscleColorMode.FATIGUE, vm.uiState.value.colorMode)
    }

    @Test
    fun loadTrainingData_aggregatesDetailAndExercises() = runTest(dispatcher) {
        val vm = viewModel(sessions = { listOf(chestSession()) })
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state.hasTrainingData)
        assertEquals(1, state.data.workingSetCount)
        vm.selectRegion(MuscleRegion.CHEST)
        val detail = vm.uiState.value.selectedDetail!!
        assertTrue(detail.fatiguePercent > 0f)
        assertEquals(100f - detail.fatiguePercent, detail.recoveryPercent, 1e-4f)
        assertEquals(1.0, detail.weeklySets, 1e-6)
        assertEquals(now - hour, detail.lastTrainedEpochMillis)
        assertEquals("Barbel Göğüs Presi", detail.exercises.first().nameTr)
        assertEquals("Barbell Bench Press", detail.exercises.first().nameEn)
        assertEquals(com.fatiguelab.app.domain.musclemap.MuscleExerciseSource.RECENT_WORKOUT, detail.exercises.first().source)
    }

    @Test
    fun loadDemoData_seedsThenRefreshesAndClearsSeedingFlag() = runTest(dispatcher) {
        var sessions = emptyList<TrainingSessionInput>()
        var seeded = false
        val vm = viewModel(
            sessions = { sessions },
            seed = {
                seeded = true
                sessions = listOf(chestSession())
            },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hasTrainingData)

        vm.loadDemoData()
        advanceUntilIdle()
        assertTrue(seeded)
        assertFalse(vm.uiState.value.isSeedingDemoData)
        assertNull(vm.uiState.value.errorMessage)
        // refresh çağrısı ayrı bir coroutine başlatır; ikinci advanceUntilIdle
        // gerekmeden tamamlanması için bekle.
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasTrainingData)
        assertTrue(vm.uiState.value.data.workingSetCount > 0)
    }

    @Test
    fun loadFailure_surfacesErrorWithoutCrashing() = runTest(dispatcher) {
        val vm = viewModel(failAsset = true)
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertNull(state.paths)
        assertEquals("asset bozuk", state.errorMessage)
    }
    @Test
    fun viewAndColorTransitions_stayWithinThreeHundredMillis() {
        assertTrue(VIEW_TRANSITION_MS in 1..300)
        assertTrue(COLOR_TRANSITION_MS in 1..300)
        assertEquals(12, HIT_TOLERANCE_DP)
    }

}
