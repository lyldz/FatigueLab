package com.fatiguelab.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleGroupsTest {

    @Test
    fun guessGroup_classifiesCommonLiftsIntoSevenGroups() {
        val expectations = mapOf(
            "Back Squat" to MuscleGroups.LEGS,
            "Romanian Deadlift" to MuscleGroups.LEGS,
            "Leg Press" to MuscleGroups.LEGS,
            "Hip Thrust" to MuscleGroups.LEGS,
            "Calf Raise" to MuscleGroups.LEGS,
            "Bench Press" to MuscleGroups.CHEST,
            "Incline Bench Press" to MuscleGroups.CHEST,
            "Chest Fly" to MuscleGroups.CHEST,
            "Overhead Press" to MuscleGroups.SHOULDERS,
            "Lateral Raise" to MuscleGroups.SHOULDERS,
            "Face Pull" to MuscleGroups.SHOULDERS,
            "Barbell Row" to MuscleGroups.BACK,
            "Lat Pulldown" to MuscleGroups.BACK,
            "Pull-Up" to MuscleGroups.BACK,
            "Shrug" to MuscleGroups.BACK,
            "Bicep Curl" to MuscleGroups.ARMS,
            "Triceps Pushdown" to MuscleGroups.ARMS,
            "Hammer Curl" to MuscleGroups.ARMS,
            "Hanging Knee Raise" to MuscleGroups.CORE,
            "Plank" to MuscleGroups.CORE,
            "Cable Crunch" to MuscleGroups.CORE,
            "Mystery Movement" to MuscleGroups.OTHER,
            "" to MuscleGroups.OTHER,
        )
        for ((name, expected) in expectations) {
            assertEquals("$name -> $expected", expected, MuscleGroups.guessGroup(name))
        }
        // Back regex'i Chest'ten önce çalışır: "Chest Supported Row" Back'e düşer.
        assertEquals(MuscleGroups.BACK, MuscleGroups.guessGroup("Chest Supported Row"))
        // "Leg Raise" Legs kuralına ("leg ") takılır (Barbellistics sırası).
        assertEquals(MuscleGroups.LEGS, MuscleGroups.guessGroup("Leg Raise"))
    }

    @Test
    fun fromCatalogMuscles_mapsPrimaryAndSecondaryToMajorGroups() {
        val bench = MuscleGroups.fromCatalogMuscles(
            primaryMuscles = listOf("chest"),
            secondaryMuscles = listOf("triceps", "front delts"),
        )
        assertEquals(MuscleGroups.CHEST, bench.primary)
        assertEquals(listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS), bench.secondary)

        val squat = MuscleGroups.fromCatalogMuscles(
            primaryMuscles = listOf("quadriceps", "glutes"),
            secondaryMuscles = listOf("hamstrings", "calves"),
        )
        assertEquals(MuscleGroups.LEGS, squat.primary)
        assertTrue("Aynı ana gruba eşlenen ikincil kaslar tekrarlanmamalı", squat.secondary.isEmpty())

        val fallback = MuscleGroups.fromCatalogMuscles(
            primaryMuscles = listOf("bilinmeyen kas"),
            secondaryMuscles = listOf("obliques"),
            fallbackExerciseName = "Bicep Curl",
        )
        assertEquals(MuscleGroups.ARMS, fallback.primary)
        assertEquals(listOf(MuscleGroups.CORE), fallback.secondary)

        val empty = MuscleGroups.fromCatalogMuscles(emptyList(), emptyList(), "unknown thing")
        assertEquals(MuscleGroups.OTHER, empty.primary)
        assertTrue(empty.secondary.isEmpty())

        val catalogMaps = mapOf(
            "lats" to MuscleGroups.BACK,
            "trapezius" to MuscleGroups.BACK,
            "rear delts" to MuscleGroups.SHOULDERS,
            "biceps" to MuscleGroups.ARMS,
            "calves" to MuscleGroups.LEGS,
            "abdominals" to MuscleGroups.CORE,
            "serratus anterior" to MuscleGroups.CORE,
            "brachialis" to MuscleGroups.ARMS,
            "tibialis anterior" to MuscleGroups.LEGS,
        )
        for ((raw, expected) in catalogMaps) {
            assertEquals("$raw", expected, MuscleGroups.fromCatalogMuscle(raw))
        }
    }

    @Test
    fun pplClassification_matchesReferenceRules() {
        val cases = listOf(
            Triple(MuscleGroups.CHEST, "Bench Press", PplCategory.PUSH),
            Triple(MuscleGroups.BACK, "Barbell Row", PplCategory.PULL),
            Triple(MuscleGroups.LEGS, "Squat", PplCategory.LEGS),
            Triple(MuscleGroups.CORE, "Plank", PplCategory.CORE),
            Triple(MuscleGroups.OTHER, "Mystery", PplCategory.OTHER),
            Triple(MuscleGroups.ARMS, "Triceps Pushdown", PplCategory.PUSH),
            Triple(MuscleGroups.ARMS, "Dips", PplCategory.PUSH),
            Triple(MuscleGroups.ARMS, "Bicep Curl", PplCategory.PULL),
            Triple(MuscleGroups.ARMS, "Preacher Curl", PplCategory.PULL),
            Triple(MuscleGroups.ARMS, "Unknown Arm Move", PplCategory.PULL),
            Triple(MuscleGroups.SHOULDERS, "Overhead Press", PplCategory.PUSH),
            Triple(MuscleGroups.SHOULDERS, "Lateral Raise", PplCategory.PUSH),
            Triple(MuscleGroups.SHOULDERS, "Face Pull", PplCategory.PULL),
            Triple(MuscleGroups.SHOULDERS, "Rear Delt Fly", PplCategory.PULL),
            Triple(MuscleGroups.SHOULDERS, "Upright Row", PplCategory.PULL),
        )
        for ((group, name, expected) in cases) {
            assertEquals("$group / $name", expected, MuscleGroups.pplCategoryFor(group, name))
        }
    }
}
