package com.fatiguelab.app.domain.musclemap

import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.data.local.OpenGymCatalogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleRegionTest {

    private val paths = MuscleMapTestFixtures.muscleMapPaths()

    @Test
    fun everyAssetMuscleId_mapsToMuscleRegion_andEveryRegionIsCovered() {
        val assetIds = paths.views.values.flatMap { view -> view.muscles.map { it.svgId } }.toSet()
        assertEquals(19, assetIds.size)
        assertEquals(MuscleRegion.entries.map { it.svgId }.toSet(), assetIds)
        for (id in assetIds) {
            val region = MuscleRegion.fromSvgId(id)
            assertNotNull("SVG kimliği eşlenmeli: $id", region)
            assertEquals(id, region!!.svgId)
        }
        assertNull(MuscleRegion.fromSvgId("BILINMEYEN"))
        assertNull(MuscleRegion.fromSvgId(""))
        // Upstream veri yazımı birebir korunur.
        assertEquals(MuscleRegion.FOREARS, MuscleRegion.fromSvgId("forearms"))
    }

    @Test
    fun everyRegion_mapsToExistingNonOtherMuscleGroup_andAllRealGroupsAreCovered() {
        val coveredGroups = HashSet<String>()
        for (region in MuscleRegion.entries) {
            assertTrue(
                "${region.name} geçerli MuscleGroup olmalı: ${region.muscleGroup}",
                region.muscleGroup in MuscleGroups.ALL,
            )
            assertFalse(
                "${region.name} Other grubuna eşlenmemeli",
                region.muscleGroup == MuscleGroups.OTHER,
            )
            assertTrue("${region.name} Türkçe adı boş olamaz", region.displayNameTr.isNotBlank())
            assertTrue("${region.name} İngilizce adı boş olamaz", region.displayNameEn.isNotBlank())
            coveredGroups.add(region.muscleGroup)
        }
        val realGroups = MuscleGroups.ALL.filter { it != MuscleGroups.OTHER }.toSet()
        assertEquals("Tüm gerçek kas grupları kapsanmalı", realGroups, coveredGroups)
        assertTrue(MuscleRegion.forMuscleGroup(MuscleGroups.OTHER).isEmpty())
    }

    @Test
    fun regionCountsPerGroup_andCatalogMuscleMapping_areComplete() {
        val expectedByGroup = mapOf(
            MuscleGroups.CHEST to listOf(MuscleRegion.CHEST),
            MuscleGroups.BACK to listOf(
                MuscleRegion.TRAPEZIUS,
                MuscleRegion.RHOMBOIDS,
                MuscleRegion.LATS,
                MuscleRegion.BACK_LOWER,
            ),
            MuscleGroups.SHOULDERS to listOf(
                MuscleRegion.SHOULDERS_FRONT,
                MuscleRegion.SHOULDERS_SIDE,
                MuscleRegion.SHOULDERS_REAR,
            ),
            MuscleGroups.ARMS to listOf(
                MuscleRegion.BICEPS,
                MuscleRegion.TRICEPS,
                MuscleRegion.FOREARS,
            ),
            MuscleGroups.CORE to listOf(MuscleRegion.OBLIQUES, MuscleRegion.CORE),
            MuscleGroups.LEGS to listOf(
                MuscleRegion.ADDUCTORS,
                MuscleRegion.QUADS,
                MuscleRegion.ABDUCTORS,
                MuscleRegion.CALVES,
                MuscleRegion.GLUTES,
                MuscleRegion.HAMSTRINGS,
            ),
        )
        for ((group, regions) in expectedByGroup) {
            assertEquals(group, regions, MuscleRegion.forMuscleGroup(group))
        }

        val catalog = OpenGymCatalogParser.parseCatalog(MuscleMapTestFixtures.catalogJson())
        val unmappedPrimary = LinkedHashSet<String>()
        for (exercise in catalog.exercises) {
            for (muscle in exercise.primaryMuscles) {
                val key = MuscleRegion.normalizeCatalogMuscle(muscle)
                if (key == "cardiovascular system") continue
                if (MuscleRegion.forCatalogMuscle(muscle).isEmpty()) unmappedPrimary.add(key)
            }
        }
        assertTrue("Eşlenmeyen openGym kası kalmamalı: $unmappedPrimary", unmappedPrimary.isEmpty())

        assertEquals(
            setOf(MuscleRegion.TRAPEZIUS, MuscleRegion.RHOMBOIDS),
            MuscleRegion.forCatalogMuscle("upper back"),
        )
        assertEquals(
            setOf(
                MuscleRegion.SHOULDERS_FRONT,
                MuscleRegion.SHOULDERS_SIDE,
                MuscleRegion.SHOULDERS_REAR,
            ),
            MuscleRegion.forCatalogMuscle("shoulders"),
        )
        assertTrue(MuscleRegion.forCatalogMuscle("").isEmpty())
        assertTrue(MuscleRegion.forCatalogMuscle("bilinmeyen kas").isEmpty())
    }

    @Test
    fun viewSpecificRegions_matchAnatomicalExpectations() {
        val frontRegions = setOf(
            MuscleRegion.CHEST,
            MuscleRegion.TRAPEZIUS,
            MuscleRegion.SHOULDERS_FRONT,
            MuscleRegion.SHOULDERS_SIDE,
            MuscleRegion.BICEPS,
            MuscleRegion.TRICEPS,
            MuscleRegion.FOREARS,
            MuscleRegion.OBLIQUES,
            MuscleRegion.CORE,
            MuscleRegion.ADDUCTORS,
            MuscleRegion.QUADS,
            MuscleRegion.ABDUCTORS,
            MuscleRegion.CALVES,
        )
        val backRegions = setOf(
            MuscleRegion.TRAPEZIUS,
            MuscleRegion.SHOULDERS_REAR,
            MuscleRegion.SHOULDERS_SIDE,
            MuscleRegion.TRICEPS,
            MuscleRegion.FOREARS,
            MuscleRegion.RHOMBOIDS,
            MuscleRegion.LATS,
            MuscleRegion.BACK_LOWER,
            MuscleRegion.OBLIQUES,
            MuscleRegion.GLUTES,
            MuscleRegion.ABDUCTORS,
            MuscleRegion.ADDUCTORS,
            MuscleRegion.HAMSTRINGS,
            MuscleRegion.CALVES,
        )
        assertEquals(frontRegions, paths.viewFor(MuscleMapGender.MALE, MuscleMapSide.FRONT)!!.regions.toSet())
        assertEquals(backRegions, paths.viewFor(MuscleMapGender.MALE, MuscleMapSide.BACK)!!.regions.toSet())
        assertEquals(frontRegions, paths.viewFor(MuscleMapGender.FEMALE, MuscleMapSide.FRONT)!!.regions.toSet())
        assertEquals(backRegions, paths.viewFor(MuscleMapGender.FEMALE, MuscleMapSide.BACK)!!.regions.toSet())
    }
}
