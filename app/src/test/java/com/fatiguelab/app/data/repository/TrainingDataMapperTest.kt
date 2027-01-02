package com.fatiguelab.app.data.repository

import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.engine.MuscleAssignment
import com.fatiguelab.app.domain.engine.MuscleGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingDataMapperTest {

    private fun sessionEntity(id: Long = 1L, date: Long = 1_000L) = WorkoutSessionEntity(
        id = id,
        remoteId = "remote-$id",
        dateEpochMillis = date,
        phase = 2,
        week = 5,
        day = 4,
        dayName = "Alt & Üst Vücut Hipertrofi",
        label = "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
        totalTonnageKg = 0.0,
        notes = null,
        isDemoData = true,
    )

    private fun setEntity(
        sessionId: Long = 1L,
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        openGymId: String? = "0025",
        timestamp: Long = 1_500L,
        setOrder: Int = 0,
    ) = CompletedSetEntity(
        id = 0L,
        sessionId = sessionId,
        exerciseName = name,
        openGymId = openGymId,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        estimated1RmKg = null,
        timestampEpochMillis = timestamp,
        setOrder = setOrder,
    )

    @Test
    fun mapSession_preservesFieldsAndUsesInjectedMuscleLookup() {
        val mapper = TrainingDataMapper { openGymId, exerciseName ->
            if (openGymId == "0025") {
                MuscleAssignment(MuscleGroups.CHEST, listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS))
            } else {
                MuscleGroups.classifyName(exerciseName)
            }
        }
        val session = sessionEntity(id = 7, date = 10_000L)
        val sets = listOf(
            setEntity(sessionId = 7, setOrder = 0, timestamp = 12_000L),
            setEntity(
                sessionId = 7,
                name = "Assisted Pull-Up",
                openGymId = "9999",
                weightKg = 20.0,
                reps = 8,
                rpe = null,
                timestamp = 0L,
                setOrder = 1,
            ),
        )

        val mapped = mapper.mapSession(session, sets)
        assertEquals(7L, mapped.sessionId)
        assertEquals(10_000L, mapped.dateEpochMillis)
        assertNull(mapped.durationSeconds)
        assertNull(mapped.sessionRpe)
        assertEquals(2, mapped.sets.size)

        val bench = mapped.sets[0]
        assertEquals("Bench Press", bench.exerciseName)
        assertEquals(100.0, bench.weightKg, 1e-9)
        assertEquals(5, bench.reps)
        assertEquals(8.0, bench.rpe!!, 1e-9)
        assertFalse(bench.isWarmup)
        assertFalse(bench.isAssisted)
        assertTrue(bench.isCompleted)
        assertEquals(12_000L, bench.timestampEpochMillis)
        assertEquals(0, bench.setOrder)
        assertEquals(MuscleGroups.CHEST, bench.muscleGroup)
        assertEquals(listOf(MuscleGroups.ARMS, MuscleGroups.SHOULDERS), bench.secondaryMuscleGroups)
        assertNull(bench.exerciseType)
        assertEquals("0025", bench.openGymId)

        val assisted = mapped.sets[1]
        assertEquals("Assisted Pull-Up", assisted.exerciseName)
        assertTrue("Adında assisted geçen set işaretlenmeli", assisted.isAssisted)
        assertNull(assisted.rpe)
        assertEquals("Zaman damgası yoksa oturum tarihine düşer", 10_000L, assisted.timestampEpochMillis)
        assertEquals(MuscleGroups.BACK, assisted.muscleGroup) // isim tahmini: Pull-Up -> Back
        assertEquals("9999", assisted.openGymId)
        assertEquals(1, assisted.setOrder)
    }

    @Test
    fun mapSessions_defaultLookupFallsBackToNameClassificationAndMissingSets() {
        val mapper = TrainingDataMapper()
        val sessions = listOf(
            sessionEntity(id = 1, date = 100L),
            sessionEntity(id = 2, date = 200L),
            sessionEntity(id = 3, date = 300L),
        )
        val setsBySession = mapOf(
            1L to listOf(setEntity(sessionId = 1, name = "Back Squat", openGymId = null, setOrder = 0)),
            2L to listOf(setEntity(sessionId = 2, name = "Overhead Press", openGymId = null, setOrder = 0)),
        )
        val mapped = mapper.mapSessions(sessions, setsBySession)
        assertEquals(listOf(1L, 2L, 3L), mapped.map { it.sessionId })
        assertEquals(MuscleGroups.LEGS, mapped[0].sets.single().muscleGroup)
        assertEquals(MuscleGroups.SHOULDERS, mapped[1].sets.single().muscleGroup)
        assertTrue(mapped[2].sets.isEmpty())
    }

    @Test
    fun persistedRoomSetsAreWorkingSetsOnly_soIsWarmupIsAlwaysFalse() {
        // Room CompletedSetEntity şemasında ısınma sütunu yoktur; uzak depo
        // ısınma setlerini senkronizasyonda atar. Bu yüzden mapper'ın tüm
        // kalıcı setler için isWarmup=false üretmesi beklenen davranıştır.
        val mapper = TrainingDataMapper()
        val sessions = listOf(sessionEntity(id = 1, date = 100L))
        val sets = listOf(
            setEntity(sessionId = 1, name = "Squat", setOrder = 0),
            setEntity(sessionId = 1, name = "Squat", setOrder = 1),
            setEntity(sessionId = 1, name = "Bench Press", setOrder = 2),
        )
        val mapped = mapper.mapSessions(sessions, mapOf(1L to sets))
        val mappedSets = mapped.single().sets
        assertEquals(3, mappedSets.size)
        assertTrue(
            "Room'dan gelen tüm setler çalışma seti olarak işaretlenmeli",
            mappedSets.all { !it.isWarmup && it.isCompleted },
        )
        val entityPropertyNames = CompletedSetEntity::class.java.declaredFields.map { it.name }
        assertFalse(
            "Room CompletedSetEntity'de warmup alanı bulunmamalı; eklenirse mapper güncellenmeli",
            "isWarmup" in entityPropertyNames,
        )
    }
}
