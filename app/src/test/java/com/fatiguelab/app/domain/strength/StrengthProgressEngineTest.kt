package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthProgressEngineTest {

    private val day = 24L * 60L * 60L * 1000L
    private val engine = StrengthProgressEngine()

    private fun set(
        name: String = "Bench Press",
        weightKg: Double = 100.0,
        reps: Int = 5,
        rpe: Double? = 8.0,
        isWarmup: Boolean = false,
        isCompleted: Boolean = true,
        setOrder: Int = 0,
    ) = TrainingSetInput(
        exerciseName = name,
        weightKg = weightKg,
        reps = reps,
        rpe = rpe,
        isWarmup = isWarmup,
        isCompleted = isCompleted,
        setOrder = setOrder,
    )

    private fun session(
        id: Long,
        dayIndex: Long,
        sets: List<TrainingSetInput>,
    ) = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = dayIndex * day + 12L * 3_600_000L,
        sets = sets,
    )

    @Test
    fun allFiveMetricSeries_areComputedPerSession() {
        val sessions = listOf(
            session(
                id = 1L,
                dayIndex = 10L,
                sets = listOf(
                    set(weightKg = 100.0, reps = 5, rpe = 8.0),
                    set(weightKg = 90.0, reps = 8, rpe = 8.0),
                ),
            ),
            session(
                id = 2L,
                dayIndex = 20L,
                sets = listOf(set(weightKg = 110.0, reps = 3, rpe = 9.0)),
            ),
            session(
                id = 3L,
                dayIndex = 30L,
                sets = listOf(set(weightKg = 105.0, reps = 5, rpe = null)),
            ),
        )

        val e1rm = engine.series(sessions, "Bench Press", StrengthMetric.E1RM)
        assertEquals(listOf(1L, 2L, 3L), e1rm.points.map { it.sessionId })
        assertEquals(123.33, e1rm.points[0].value, 0.01)
        assertEquals(124.67, e1rm.points[1].value, 0.01)
        assertEquals(129.5, e1rm.points[2].value, 0.01)
        assertEquals(123.33, e1rm.minValue!!, 0.01)
        assertEquals(129.5, e1rm.maxValue!!, 0.01)
        assertEquals(129.5, e1rm.currentValue!!, 0.01)
        assertEquals(6.17, e1rm.delta!!, 0.01)
        assertTrue(e1rm.deltaPercent!! > 0.0)
        assertEquals(2, e1rm.points[0].setCount)

        val maxWeight = engine.series(sessions, "Bench Press", StrengthMetric.MAX_WEIGHT)
        assertEquals(listOf(100.0, 110.0, 105.0), maxWeight.points.map { it.value })
        assertEquals(100.0, maxWeight.minValue!!, 1e-9)
        assertEquals(110.0, maxWeight.maxValue!!, 1e-9)
        assertEquals(105.0, maxWeight.currentValue!!, 1e-9)
        assertEquals(5.0, maxWeight.delta!!, 1e-9)

        val volume = engine.series(sessions, "Bench Press", StrengthMetric.VOLUME)
        assertEquals(listOf(1220.0, 330.0, 525.0), volume.points.map { it.value })
        assertEquals(-695.0, volume.delta!!, 1e-9)

        val reps = engine.series(sessions, "Bench Press", StrengthMetric.REPS)
        assertEquals(listOf(13.0, 3.0, 5.0), reps.points.map { it.value })
        assertEquals(-8.0, reps.delta!!, 1e-9)

        // RPE: 3. oturumda geçerli RPE yok → nokta atlanır.
        val rpe = engine.series(sessions, "Bench Press", StrengthMetric.RPE)
        assertEquals(listOf(1L, 2L), rpe.points.map { it.sessionId })
        assertEquals(8.0, rpe.points[0].value, 1e-9)
        assertEquals(9.0, rpe.points[1].value, 1e-9)
        assertEquals(1.0, rpe.delta!!, 1e-9)
        assertEquals(12.5, rpe.deltaPercent!!, 1e-9)

        val all = engine.seriesByMetric(sessions, "Bench Press")
        assertEquals(StrengthMetric.entries.toSet(), all.keys)
        assertEquals(e1rm, all.getValue(StrengthMetric.E1RM))
    }

    @Test
    fun nonFiniteAndMissingRpe_areProtected() {
        val sessions = listOf(
            session(
                id = 1L,
                dayIndex = 10L,
                sets = listOf(
                    set(weightKg = Double.NaN, reps = 5, rpe = Double.NaN),
                    set(weightKg = Double.POSITIVE_INFINITY, reps = 5, rpe = 11.0),
                    set(weightKg = 100.0, reps = 5, rpe = 0.0),
                    set(weightKg = 100.0, reps = 5, rpe = null),
                ),
            ),
        )
        val rpe = engine.series(sessions, "Bench Press", StrengthMetric.RPE)
        assertFalse(rpe.hasData)
        assertTrue(rpe.points.isEmpty())
        assertNull(rpe.minValue)
        assertNull(rpe.delta)

        val maxWeight = engine.series(sessions, "Bench Press", StrengthMetric.MAX_WEIGHT)
        assertEquals(listOf(100.0), maxWeight.points.map { it.value })

        val volume = engine.series(sessions, "Bench Press", StrengthMetric.VOLUME)
        assertEquals(listOf(1000.0), volume.points.map { it.value })

        val e1rm = engine.series(sessions, "Bench Press", StrengthMetric.E1RM)
        assertTrue(e1rm.points.all { it.value.isFinite() && it.value > 0.0 })
        assertEquals(123.33, e1rm.points.single().value, 0.01)

        val reps = engine.series(sessions, "Bench Press", StrengthMetric.REPS)
        assertEquals(20.0, reps.points.single().value, 1e-9)
    }

    @Test
    fun invalidSetsSkippedAndNon12PlusRepsHaveNoE1Rm() {
        val sessions = listOf(
            session(
                id = 1L,
                dayIndex = 10L,
                sets = listOf(
                    set(weightKg = 200.0, reps = 5, isWarmup = true),
                    set(weightKg = 300.0, reps = 5, isCompleted = false),
                    set(weightKg = 100.0, reps = 15, rpe = 8.0),
                ),
            ),
        )
        assertEquals(0, engine.series(sessions, "Bench Press", StrengthMetric.E1RM).points.size)
        assertEquals(
            listOf(100.0),
            engine.series(sessions, "Bench Press", StrengthMetric.MAX_WEIGHT).points.map { it.value },
        )
        assertEquals(
            listOf(1500.0),
            engine.series(sessions, "Bench Press", StrengthMetric.VOLUME).points.map { it.value },
        )
        val reps = engine.series(sessions, "Bench Press", StrengthMetric.REPS)
        assertEquals(listOf(15.0), reps.points.map { it.value })
    }

    @Test
    fun singlePointSeries_hasZeroSafeSummary() {
        val sessions = listOf(
            session(1L, 10L, listOf(set(weightKg = 100.0, reps = 5))),
        )
        val series = engine.series(sessions, "Bench Press", StrengthMetric.E1RM)
        assertEquals(1, series.points.size)
        assertEquals(series.firstValue, series.currentValue)
        assertEquals(0.0, series.delta!!, 1e-9)
        assertEquals(0.0, series.deltaPercent!!, 1e-9)

        val empty = engine.series(emptyList(), "Bench Press", StrengthMetric.E1RM)
        assertFalse(empty.hasData)
        assertNull(empty.delta)
        assertNull(empty.deltaPercent)
        assertNull(empty.currentValue)
    }

    @Test
    fun selector_putsDataBearingExercisesFirstAndSupportsTurkishSearch() {
        val catalog = listOf(
            Exercise(
                id = "pull",
                nameEn = "Pull Up",
                nameTr = "Barfiks",
                bodyPart = "back",
                equipment = "body weight",
                category = "strength",
                primaryMuscles = listOf("lats"),
                secondaryMuscles = emptyList(),
                instructionsTr = emptyList(),
            ),
            Exercise(
                id = "squat",
                nameEn = "Back Squat",
                nameTr = "Arka Squat",
                bodyPart = "legs",
                equipment = "barbell",
                category = "strength",
                primaryMuscles = listOf("quadriceps"),
                secondaryMuscles = emptyList(),
                instructionsTr = emptyList(),
            ),
        )
        val sessions = listOf(
            session(
                id = 1L,
                dayIndex = 10L,
                sets = listOf(
                    set(name = "Back Squat", weightKg = 120.0, reps = 5, isWarmup = true),
                    setWithOpenGymId(name = "Pull Up", weightKg = 10.0, reps = 5, openGymId = "pull"),
                ),
            ),
        )
        val selector = engine.buildSelector(sessions, catalog)
        assertEquals(2, selector.size)
        assertTrue("Veri olan hareket önce gelmeli", selector.first().hasData)
        assertEquals("pull up", selector.first().exerciseKey)
        assertEquals("Barfiks", selector.first().nameTr)
        assertEquals("Pull Up", selector.first().nameEn)
        assertFalse(selector.last().hasData)
        assertEquals("back squat", selector.last().exerciseKey)

        assertEquals(
            listOf("pull up"),
            engine.filterSelector(selector, "barfiks").map { it.exerciseKey },
        )
        assertEquals(
            listOf("back squat"),
            engine.filterSelector(selector, "squat").map { it.exerciseKey },
        )
        assertTrue(engine.filterSelector(selector, "yok").isEmpty())
    }

    @Test
    fun selector_resolvesTurkishCatalogNameFromOpenGymIdWhenLiftosaurNameDiffers() {
        val catalog = listOf(
            Exercise(
                id = "0025",
                nameEn = "barbell bench press",
                nameTr = "halter bench press",
                bodyPart = "chest",
                equipment = "barbell",
                category = "strength",
                primaryMuscles = listOf("chest"),
                secondaryMuscles = emptyList(),
                instructionsTr = emptyList(),
            ),
        )
        val sessions = listOf(
            session(
                id = 1L,
                dayIndex = 10L,
                sets = listOf(
                    setWithOpenGymId(
                        name = "Bench Press",
                        weightKg = 100.0,
                        reps = 5,
                        openGymId = "0025",
                    ),
                ),
            ),
        )
        val item = engine.buildSelector(sessions, catalog).single()
        assertEquals("halter bench press", item.nameTr)
        assertEquals("Bench Press", item.nameEn)
        assertEquals(
            listOf("bench press"),
            engine.filterSelector(listOf(item), "halter").map { it.exerciseKey },
        )
    }

    private fun setWithOpenGymId(
        name: String,
        weightKg: Double,
        reps: Int,
        openGymId: String?,
    ): TrainingSetInput = set(
        name = name,
        weightKg = weightKg,
        reps = reps,
    ).copy(openGymId = openGymId)
}
