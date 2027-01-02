package com.fatiguelab.app.data.importer

import com.fatiguelab.app.domain.conditioning.ConditioningDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class LiftosaurJsonParserTest {

    private fun parsed(text: String): List<ParsedLiftosaurRecord> {
        val result = LiftosaurJsonParser.parse(text)
        assertTrue("Geçerli JSON ayrıştırılmalı, sonuç: $result", result is LiftosaurJsonParseResult.Parsed)
        return (result as LiftosaurJsonParseResult.Parsed).records
    }

    @Test
    fun validHistory_parsesRecordMetadataExercisesSetsWarmupAndCompletedPriority() {
        val json = """
            {
              "history": [
                {
                  "id": "hist-1",
                  "date": "2026-05-01T10:00:00Z",
                  "programName": "5/3/1",
                  "dayName": "Squat Day",
                  "week": 2,
                  "dayInWeek": 3,
                  "startTime": "2026-05-01T10:00:00Z",
                  "endTime": "2026-05-01T11:00:00Z",
                  "entries": [
                    {
                      "exercise": { "id": "squat", "name": "Squat", "equipment": "barbell" },
                      "sets": [
                        {
                          "reps": 5,
                          "completedReps": 3,
                          "weight": { "value": 80, "unit": "kg" },
                          "completedWeight": { "value": 100, "unit": "kg" },
                          "rpe": 7,
                          "completedRpe": 9
                        },
                        { "reps": 6, "weight": { "value": 70, "unit": "kg" }, "rpe": 8 },
                        { "reps": 4, "weight": { "value": 60, "unit": "kg" }, "isCompleted": false },
                        {
                          "reps": 5,
                          "weight": { "value": 50, "unit": "kg" },
                          "isUnilateral": true,
                          "completedReps": 6,
                          "completedRepsLeft": 6
                        },
                        {
                          "reps": 5,
                          "weight": { "value": 50, "unit": "kg" },
                          "isUnilateral": true,
                          "completedRepsLeft": 4
                        },
                        { "weight": { "value": 50, "unit": "kg" } }
                      ],
                      "warmupSets": [
                        { "reps": 10, "weight": { "value": 40, "unit": "kg" } }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val records = parsed(json)
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals("hist-1", record.id)
        assertEquals(Instant.parse("2026-05-01T10:00:00Z").toEpochMilli(), record.dateEpochMillis)
        assertEquals("5/3/1", record.programName)
        assertEquals("Squat Day", record.dayName)
        assertEquals(2, record.week)
        assertEquals(3, record.dayInWeek)
        assertEquals(3600L, record.durationSeconds)

        val exercise = record.exercises.single()
        assertEquals("Squat", exercise.name)
        assertEquals("Barbell", exercise.equipment)
        assertEquals(4, exercise.sets.size)

        // completedReps / completedWeight / completedRpe önceliği
        val first = exercise.sets[0]
        assertEquals(3, first.reps)
        assertEquals(100.0, first.weightKg, 1e-6)
        assertEquals(9.0, first.rpe!!, 1e-6)

        // completed* yoksa planlanan değerlere düşer.
        val second = exercise.sets[1]
        assertEquals(6, second.reps)
        assertEquals(70.0, second.weightKg, 1e-6)
        assertEquals(8.0, second.rpe!!, 1e-6)

        val withTargets = parsed(
            """
            {
              "history": [
                {
                  "date": "2026-05-01T10:00:00Z",
                  "entries": [
                    {
                      "exercise": { "id": "squat", "name": "Squat" },
                      "sets": [
                        {
                          "reps": 5,
                          "targetReps": 99,
                          "completedReps": 3,
                          "weight": { "value": 80, "unit": "kg" },
                          "targetWeight": { "value": 200, "unit": "kg" },
                          "completedWeight": { "value": 100, "unit": "kg" },
                          "rpe": 7,
                          "targetRpe": 4,
                          "completedRpe": 9
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        ).single().exercises.single().sets.single()
        assertEquals(3, withTargets.reps)
        assertEquals(100.0, withTargets.weightKg, 1e-6)
        assertEquals(9.0, withTargets.rpe!!, 1e-6)

        // Unilateral: completedReps + completedRepsLeft
        assertEquals(12, exercise.sets[2].reps)
        assertEquals(4, exercise.sets[3].reps)

        val warmup = exercise.warmupSets.single()
        assertTrue(warmup.isWarmup)
        assertEquals(10, warmup.reps)
        assertEquals(40.0, warmup.weightKg, 1e-6)
    }

    @Test
    fun recordsAliasAndBareArray_areAcceptedAndDefaultUnitIsPounds() {
        val entry = """
            {
              "date": "2026-05-02",
              "entries": [
                {
                  "exercise": { "id": "benchPress" },
                  "sets": [
                    { "reps": 5, "weight": { "value": 100 } },
                    { "reps": 5, "weight": { "value": 100, "unit": "kg" } },
                    {
                      "reps": 5,
                      "weight": { "value": 100, "unit": "kg" },
                      "completedWeight": { "value": 225, "unit": "lb" }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val viaRecords = parsed("""{ "records": [ $entry ] }""")
        val viaArray = parsed("""[ $entry ]""")
        assertEquals(1, viaRecords.size)
        assertEquals(1, viaArray.size)

        val exercise = viaRecords.single().exercises.single()
        assertEquals("Bench Press", exercise.name)
        assertEquals(ConditioningDate.parseToEpochMillis("2026-05-02"), viaRecords.single().dateEpochMillis)
        assertEquals(45.36, exercise.sets[0].weightKg, 1e-6)
        assertEquals(100.0, exercise.sets[1].weightKg, 1e-6)
        assertEquals(102.06, exercise.sets[2].weightKg, 1e-6)
        assertEquals(3, viaArray.single().exercises.single().sets.size)
    }

    @Test
    fun nestedStorageWithCustomExerciseSettings_exposesNameMetaMusclesAndOverrides() {
        val json = """
            {
              "storage": {
                "records": [
                  {
                    "date": 1770000000000,
                    "dayName": "Kondisyon",
                    "entries": [
                      {
                        "exercise": { "id": "xwjkbkwg", "vtype": "custom_exercise" },
                        "sets": [ { "reps": 10, "weight": { "value": 20, "unit": "kg" } } ]
                      }
                    ]
                  }
                ],
                "settings": {
                  "units": "kg",
                  "exercises": {
                    "xwjkbkwg": {
                      "name": "Sled Push",
                      "meta": {
                        "targetMuscles": ["Quadriceps", "Gluteus Maximus"],
                        "synergistMuscles": ["Rectus Abdominis"]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val record = parsed(json).single()
        assertEquals(1770000000000L, record.dateEpochMillis)
        assertEquals("Kondisyon", record.dayName)
        val exercise = record.exercises.single()
        assertEquals("Sled Push", exercise.name)
        assertEquals("Legs", exercise.muscleGroup)
        assertEquals(listOf("Core"), exercise.secondaryMuscleGroups)
        assertEquals(1.0, exercise.muscleOverrides["Quadriceps"]!!, 1e-9)
        assertEquals(0.5, exercise.muscleOverrides["Rectus Abdominis"]!!, 1e-9)
        assertEquals(20.0, exercise.sets.single().weightKg, 1e-6)
    }

    @Test
    fun rootSettingsKgAndCustomNamePriority_areApplied() {
        val json = """
            {
              "settings": {
                "units": "kg",
                "exercises": { "abc": { "name": "Kanonik Ad" } }
              },
              "history": [
                {
                  "date": "2026-05-03T08:00:00",
                  "entries": [
                    {
                      "exercise": { "id": "abc", "name": "Girdi Adı" },
                      "sets": [ { "reps": 8, "weight": { "value": 75 } } ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val exercise = parsed(json).single().exercises.single()
        assertEquals("Kanonik Ad", exercise.name)
        assertEquals(75.0, exercise.sets.single().weightKg, 1e-6)
    }

    @Test
    fun unilateralWithoutCompletedRepsLeftAndMissingPlannedValues_areHandledSafely() {
        val json = """
            {
              "history": [
                {
                  "date": "2026-05-04",
                  "entries": [
                    {
                      "exercise": { "id": "opaqueid" },
                      "sets": [
                        {
                          "reps": 5,
                          "isUnilateral": true,
                          "completedReps": 7,
                          "weight": { "value": 30, "unit": "kg" }
                        },
                        { "completedReps": 4, "weight": { "value": 10, "unit": "kg" } }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val exercise = parsed(json).single().exercises.single()
        assertEquals("Custom exercise", exercise.name)
        assertEquals(7, exercise.sets[0].reps)
        assertEquals(4, exercise.sets[1].reps)
        assertNull(exercise.muscleGroup)
    }

    @Test
    fun muscleMeta_mapsAnatomicMusclesToGroupsAndIgnoresUnknown() {
        fun meta(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

        assertNull(LiftosaurMuscleMeta.muscleFromMeta(null))
        assertNull(LiftosaurMuscleMeta.muscleFromMeta(meta("""{}""")))
        assertNull(LiftosaurMuscleMeta.muscleFromMeta(meta("""{"targetMuscles":["Bilinmeyen Kas"]}""")))

        val result = LiftosaurMuscleMeta.muscleFromMeta(
            meta(
                """
                {
                  "targetMuscles": ["Quadriceps", "Gluteus Maximus", "Pectoralis Major Sternal Head"],
                  "synergistMuscles": ["Triceps Brachii", "Quadriceps", "Bilinmeyen"]
                }
                """.trimIndent(),
            ),
        )
        assertNotNull(result)
        assertEquals("Legs", result!!.primary)
        assertEquals(listOf("Chest", "Arms"), result.secondaryGroups)

        val overrides = LiftosaurMuscleMeta.muscleOverrides(
            meta("""{"targetMuscles":["Biceps Brachii"],"synergistMuscles":["Biceps Brachii","Rectus Abdominis"]}"""),
        )
        assertEquals(1.0, overrides["Biceps Brachii"]!!, 1e-9)
        assertEquals(0.5, overrides["Rectus Abdominis"]!!, 1e-9)
        assertTrue(LiftosaurMuscleMeta.muscleOverrides(null).isEmpty())
        assertEquals("Chest", LiftosaurMuscleMeta.MUSCLE_TO_GROUP["Pectoralis Major Clavicular Head"])
        assertEquals("Back", LiftosaurMuscleMeta.MUSCLE_TO_GROUP["Latissimus Dorsi"])
        assertEquals("Core", LiftosaurMuscleMeta.MUSCLE_TO_GROUP["Obliques"])
    }

    @Test
    fun missingDateOrEntriesAreSkipped_whileValidRecordsRemain() {
        val json = """
            {
              "history": [
                { "entries": [ { "exercise": { "id": "squat" }, "sets": [ { "reps": 5 } ] } ] },
                { "date": "gecersiz-tarih", "entries": [ { "exercise": { "id": "squat" }, "sets": [ { "reps": 5 } ] } ] },
                { "date": "2026-05-05", "entries": [] },
                {
                  "date": "2026-05-05",
                  "entries": [
                    { "exercise": { "id": "squat" }, "sets": [] },
                    { "exercise": { "id": "squat" }, "sets": [ { "reps": 5, "weight": { "value": 60, "unit": "kg" } } ] }
                  ]
                }
              ]
            }
        """.trimIndent()
        val records = parsed(json)
        assertEquals(1, records.size)
        assertEquals(1, records.single().exercises.size)
        assertNull(records.single().programName)
        assertNull(records.single().dayName)
        assertNull(records.single().week)
        assertNull(records.single().dayInWeek)
    }

    @Test
    fun invalidEmptyOversizedAndIncompleteJson_returnTurkishErrors() {
        fun invalid(text: String): String {
            val result = LiftosaurJsonParser.parse(text)
            assertTrue("Hata bekleniyordu, sonuç: $result", result is LiftosaurJsonParseResult.Invalid)
            return (result as LiftosaurJsonParseResult.Invalid).messageTr
        }

        assertEquals(LiftosaurJsonParser.ERR_EMPTY, invalid("   "))
        assertEquals(LiftosaurJsonParser.ERR_INVALID_JSON, invalid("{bozuk"))
        assertEquals(LiftosaurJsonParser.ERR_INVALID_JSON, invalid("""{"history": ["""))
        assertEquals(LiftosaurJsonParser.ERR_NO_RECORDS, invalid("[]"))
        assertEquals(LiftosaurJsonParser.ERR_NO_RECORDS, invalid("{}"))
        assertEquals(LiftosaurJsonParser.ERR_NO_RECORDS, invalid("""{"history": []}"""))
        assertEquals(LiftosaurJsonParser.ERR_NO_RECORDS, invalid("""{"history": null}"""))
        assertEquals(LiftosaurJsonParser.ERR_UNRECOGNIZED, invalid("42"))
        assertEquals(LiftosaurJsonParser.ERR_UNRECOGNIZED, invalid("\"metin\""))
        assertEquals(LiftosaurJsonParser.ERR_NO_VALID_DATA, invalid("[1, 2, 3]"))
        assertEquals(
            LiftosaurJsonParser.ERR_NO_VALID_DATA,
            invalid("""{"history":[{"date":"2026-01-01","entries":[]}]}"""),
        )
        assertEquals(
            LiftosaurJsonParser.ERR_NO_VALID_DATA,
            invalid("""{"records":[{"entries":[{"exercise":{"id":"squat"},"sets":[{"isCompleted":false,"reps":5}]}]}]}"""),
        )

        val oversized = "x".repeat(LiftosaurJsonParser.MAX_JSON_BYTES + 1)
        assertEquals(LiftosaurJsonParser.ERR_TOO_LARGE, invalid(oversized))
        assertFalse(LiftosaurJsonParser.ERR_TOO_LARGE.contains("Exception"))
    }

    @Test
    fun recordIds_useExplicitIdOrDeterministicCompositeKey() {
        val withId = ParsedLiftosaurRecord(id = "  hist-9 ", dateEpochMillis = 1_770_000_000_000L)
        assertEquals("hist-9", LiftosaurRecordIds.dedupeId(withId))

        val withoutId = ParsedLiftosaurRecord(
            id = "   ",
            dateEpochMillis = Instant.parse("2026-05-01T10:00:00Z").toEpochMilli(),
            programName = "5/3/1",
            dayName = "Squat Day",
        )
        val key = LiftosaurRecordIds.dedupeId(withoutId)
        assertEquals("json|2026-05-01T10:00:00|Squat Day|5/3/1", key)
        assertEquals(key, LiftosaurRecordIds.dedupeId(withoutId.copy(id = null)))
        assertTrue(LiftosaurRecordIds.dedupeId(withoutId.copy(dayName = null)).contains("||5/3/1"))
    }

    @Test
    fun builtInSingleWordIds_resolveToReadableNamesWithoutOverridingExplicitNames() {
        val json = """
            {
              "history": [
                {
                  "date": "2026-05-03",
                  "entries": [
                    { "exercise": { "id": "squat" }, "sets": [ { "reps": 5 } ] },
                    { "exercise": { "id": "deadlift" }, "sets": [ { "reps": 3 } ] },
                    { "exercise": { "id": "benchPress" }, "sets": [ { "reps": 5 } ] },
                    { "exercise": { "id": "barbellRow" }, "sets": [ { "reps": 8 } ] },
                    { "exercise": { "id": "dip" }, "sets": [ { "reps": 10 } ] },
                    { "exercise": { "id": "opaqueid" }, "sets": [ { "reps": 12 } ] },
                    {
                      "exercise": { "id": "squat", "name": "Barbell Squat (API)" },
                      "sets": [ { "reps": 5 } ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val exercises = parsed(json).single().exercises
        assertEquals(
            listOf(
                "Squat",
                "Deadlift",
                "Bench Press",
                "Barbell Row",
                "Dip",
                "Custom exercise",
                "Barbell Squat (API)",
            ),
            exercises.map { it.name },
        )
    }

    @Test
    fun customSettingsName_takesPrecedenceOverBuiltInIdMapping() {
        val json = """
            {
              "settings": {
                "exercises": {
                  "squat": { "name": "Bacak Günü Squat" }
                }
              },
              "history": [
                {
                  "date": "2026-05-04",
                  "entries": [
                    { "exercise": { "id": "squat" }, "sets": [ { "reps": 5 } ] }
                  ]
                }
              ]
            }
        """.trimIndent()
        val exercise = parsed(json).single().exercises.single()
        assertEquals("Bacak Günü Squat", exercise.name)
    }
}
