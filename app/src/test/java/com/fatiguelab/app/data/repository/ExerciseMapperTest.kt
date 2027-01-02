package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.ExerciseMappingOverrideEntity
import com.fatiguelab.app.domain.model.Exercise
import com.fatiguelab.app.domain.model.ExerciseMappingResult
import com.fatiguelab.app.domain.model.MappingSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseMapperTest {

    private val catalog = listOf(
        Exercise(
            id = "0043",
            nameEn = "barbell full squat",
            nameTr = "halter tam squat",
            bodyPart = "upper legs",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("quads", "glutes"),
            secondaryMuscles = listOf("hamstrings", "lower back"),
            instructionsTr = listOf("Ayakta durun."),
        ),
        Exercise(
            id = "0025",
            nameEn = "barbell bench press",
            nameTr = "halter bench press",
            bodyPart = "chest",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("chest"),
            secondaryMuscles = listOf("triceps", "front delts"),
            instructionsTr = listOf("Bankta uzanın."),
        ),
        Exercise(
            id = "0085",
            nameEn = "barbell romanian deadlift",
            nameTr = "halter romen deadlift",
            bodyPart = "upper legs",
            equipment = "barbell",
            category = "strength",
            primaryMuscles = listOf("hamstrings", "glutes"),
            secondaryMuscles = listOf("lower back"),
            instructionsTr = listOf("Kalçayı geriye itin."),
        ),
        Exercise(
            id = "0175",
            nameEn = "cable kneeling crunch",
            nameTr = "kablo dizüstü mekik",
            bodyPart = "waist",
            equipment = "cable",
            category = "strength",
            primaryMuscles = listOf("abdominals"),
            secondaryMuscles = listOf("obliques"),
            instructionsTr = listOf("Dizlerinizin üzerine çökün."),
        ),
        Exercise(
            id = "0999",
            nameEn = "stretching hamstring pose",
            nameTr = "hamstring esneme pozu",
            bodyPart = "upper legs",
            equipment = "body weight",
            category = "stretching",
            primaryMuscles = listOf("hamstrings"),
            secondaryMuscles = emptyList(),
            instructionsTr = listOf("Gerin."),
        ),
        Exercise(
            id = "0777",
            nameEn = "paused hamstring curl",
            nameTr = "duraklamalı hamstring curl",
            bodyPart = "upper legs",
            equipment = "dumbbell",
            category = "strength",
            primaryMuscles = listOf("hamstrings"),
            secondaryMuscles = emptyList(),
            instructionsTr = listOf("Kıvırın."),
            variantOf = "0085",
        ),
    )

    private val staticMappings = mapOf(
        "Squat" to "0043",
        "Bench Press" to "0025",
        "My Custom Lift" to "0175",
    )

    private fun mapper(
        overrideLookup: suspend (String) -> ExerciseMappingOverrideEntity? = { null },
    ) = ExerciseMapper(catalog, staticMappings, overrideLookup)

    @Test
    fun manualOverride_hasHighestPriority_overStaticMapDirectNameAndMuscles() = runTest {
        val override = ExerciseMappingOverrideEntity(
            liftosaurName = "squat",
            originalLiftosaurName = "Squat",
            openGymId = "0025",
            updatedAtEpochMillis = 123L,
        )
        val result = mapper(overrideLookup = { key -> override.takeIf { it.liftosaurName == key } })
            .map("Squat", muscleOverrides = mapOf("quads" to 1.0))

        assertTrue(result is ExerciseMappingResult.Mapped)
        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0025", mapped.openGymId)
        assertEquals(MappingSource.MANUAL_OVERRIDE, mapped.source)
        assertEquals("barbell bench press", mapped.exercise.nameEn)
    }

    @Test
    fun staticMap_hasPriority_overDirectCatalogNameAndMuscles() = runTest {
        val staticKeyed = ExerciseMapper(
            catalog = catalog,
            staticMappings = mapOf("Bench Press" to "0043"), // statik harita bilinçli farklı
        )
        val result = staticKeyed.map("bench press", muscleOverrides = mapOf("chest" to 1.0))

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0043", mapped.openGymId)
        assertEquals(MappingSource.STATIC_MAP, mapped.source)
    }

    @Test
    fun staticMap_isCaseInsensitiveAndNormalized() = runTest {
        val result = mapper().map("  BENCH-PRESS  ")

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0025", mapped.openGymId)
        assertEquals(MappingSource.STATIC_MAP, mapped.source)
    }

    @Test
    fun directNameMatch_matchesNameEnCaseInsensitivelyWhenNoStaticEntry() = runTest {
        val result = mapper().map("  Barbell Full SQUAT ")

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0043", mapped.openGymId)
        assertEquals(MappingSource.DIRECT_NAME, mapped.source)
    }

    @Test
    fun directNameMatch_matchesTurkishNameTrWhenNameEnDoesNotMatch() = runTest {
        val result = mapper().map("kablo dizüstü mekik")

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0175", mapped.openGymId)
        assertEquals(MappingSource.DIRECT_NAME, mapped.source)
    }

    @Test
    fun directNameMatch_prefersCanonicalExerciseOverVariant() = runTest {
        val result = mapper().map("Paused Hamstring Curl")

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0777", mapped.openGymId)
    }

    @Test
    fun muscleOverridesFallback_usedWhenNoOverrideStaticOrDirectMatch() = runTest {
        val result = mapper().map(
            liftosaurName = "Bilinmeyen Göğüs Hareketi",
            muscleOverrides = mapOf("chest" to 1.0, "triceps" to 0.5),
        )

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0025", mapped.openGymId)
        assertEquals(MappingSource.LIFTOSAUR_MUSCLE_OVERRIDE, mapped.source)
    }

    @Test
    fun muscleOverridesFallback_prefersStrengthOverStretchingForSameMuscle() = runTest {
        // hamstrings: 0999 (stretching) ve 0777 (strength, varyant); kas çarpanı ile
        // güç egzersizi esnemeye tercih edilir; aynı puanlı iki güç egzersizinde
        // kanonik olmayan varyant değil, kanonik olan kazanır.
        val strengthOnly = listOf(catalog[2], catalog[5])
        val tightMapper = ExerciseMapper(strengthOnly, emptyMap())
        val result = tightMapper.map(
            liftosaurName = "Hamstring Movement",
            muscleOverrides = mapOf("hamstrings" to 1.0),
        )

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0085", mapped.openGymId)
        assertEquals(MappingSource.LIFTOSAUR_MUSCLE_OVERRIDE, mapped.source)
    }

    @Test
    fun muscleOverridesFallback_mapsLiftosaurAnatomicalMuscleNames() = runTest {
        val result = mapper().map(
            liftosaurName = "Özel Göğüs Hareketi",
            muscleOverrides = mapOf(
                "Pectoralis Major Sternal Head" to 1.0,
                "Triceps Brachii" to 0.5,
            ),
        )

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0025", mapped.openGymId)
        assertEquals(MappingSource.LIFTOSAUR_MUSCLE_OVERRIDE, mapped.source)
    }

    @Test
    fun muscleOverridesFallback_handlesShoulderAlias() = runTest {
        val result = mapper().map(
            liftosaurName = "Shoulder Something",
            muscleOverrides = mapOf("shoulders" to 1.0),
        )

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0025", mapped.openGymId)
        assertEquals(MappingSource.LIFTOSAUR_MUSCLE_OVERRIDE, mapped.source)
    }

    @Test
    fun unmapped_isReturnedSafelyWhenNothingMatches() = runTest {
        val result = mapper().map(
            liftosaurName = "Tamamen Bilinmeyen Egzersiz",
            muscleOverrides = mapOf("chest" to 1.0).let { emptyMap() },
        )

        assertTrue(result is ExerciseMappingResult.Unmapped)
        val unmapped = result as ExerciseMappingResult.Unmapped
        assertEquals("Tamamen Bilinmeyen Egzersiz", unmapped.liftosaurName)
        assertTrue(unmapped.reason.isNotBlank())
        assertEquals(null, result.openGymIdOrNull)
    }

    @Test
    fun unmapped_whenMuscleOverridesDoNotOverlapAnyExercise() = runTest {
        val result = mapper().map(
            liftosaurName = "Bilinmeyen",
            muscleOverrides = mapOf("calves" to 1.0),
        )

        assertTrue("Katalogda calves kası yok; Unmapped dönmeli", result is ExerciseMappingResult.Unmapped)
    }

    @Test
    fun manualOverride_pointingToMissingCatalogId_fallsThroughToNextPriority() = runTest {
        val brokenOverride = ExerciseMappingOverrideEntity(
            liftosaurName = "squat",
            originalLiftosaurName = "Squat",
            openGymId = "99999",
            updatedAtEpochMillis = 1L,
        )
        val result = mapper(overrideLookup = { brokenOverride }).map("Squat")

        val mapped = result as ExerciseMappingResult.Mapped
        assertEquals("0043", mapped.openGymId)
        assertEquals(MappingSource.STATIC_MAP, mapped.source)
    }

    @Test
    fun blankName_returnsUnmapped() = runTest {
        val result = mapper().map("   ")
        assertTrue(result is ExerciseMappingResult.Unmapped)
    }
}
