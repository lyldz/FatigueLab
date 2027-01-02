package com.fatiguelab.app.domain.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StrengthStandardsEngineTest {

    private lateinit var context: Context
    private lateinit var engine: StrengthStandardsEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        engine = StrengthStandardsEngine.fromAsset(context)
    }

    @Test
    fun assetMetadata_andLicenseAttribution_matchBarbellisticsV0218() {
        val metadata = engine.metadata
        assertEquals("marceauboul/barbellistics", metadata.source)
        assertEquals("https://github.com/marceauboul/barbellistics", metadata.sourceUrl)
        assertEquals("v0.2.18", metadata.sourceVersion)
        assertEquals("MIT", metadata.license)
        assertEquals("Copyright (c) 2026 Barbellistics contributors", metadata.copyright)
        assertEquals("kg", metadata.unit)
        assertFalse(metadata.p100AgeAdjusted)
        assertEquals(
            listOf(
                "supabase/migrations/008_strength_standards.sql",
                "supabase/migrations/012_adjust_strength_standards.sql",
            ),
            metadata.sourceFiles,
        )
        assertTrue(metadata.notice.contains("v0.2.18"))
    }

    @Test
    fun assetContainsAllNineteenLiftsAnd304Rows() {
        assertEquals(19, engine.liftCount)
        assertEquals(304, engine.rowCount)
        val lifts = engine.availableLifts()
        assertEquals(19, lifts.size)
        assertEquals(19, lifts.toSet().size)
        assertEquals("Back Squat", lifts.first())
        assertTrue(lifts.containsAll(listOf("Bench Press", "Deadlift", "Weighted Pull-Up", "Weighted Dip")))

        // Tüm 19 hareket × 2 cinsiyet × 8 kilo sınıfı = 304 satır,
        // her satırda P25 <= P50 <= P75 <= P100 ve pozitif değerler.
        for (sex in Sex.entries) {
            val classWeights = if (sex == Sex.MALE) {
                listOf(59.0, 66.0, 74.0, 83.0, 93.0, 105.0, 120.0, 121.0)
            } else {
                listOf(47.0, 52.0, 57.0, 63.0, 69.0, 76.0, 84.0, 85.0)
            }
            for (lift in lifts) {
                for (weight in classWeights) {
                    val thresholds = engine.adjustedThresholds(lift, sex, age = 25, bodyWeightKg = weight)
                    assertNotNull("$lift/$sex/$weight standart bulunmalı", thresholds)
                    assertTrue(thresholds!!.p25 > 0)
                    assertTrue(thresholds.p25 <= thresholds.p50)
                    assertTrue(thresholds.p50 <= thresholds.p75)
                    assertTrue(thresholds.p75 <= thresholds.p100!!)
                }
            }
        }
    }

    @Test
    fun ageMultipliers_matchSeedValues() {
        val male = engine.ageMultipliers.getValue("male")
        assertEquals(1.0, male.getValue("20-29"), 0.0)
        assertEquals(1.0, male.getValue("30-39"), 0.0)
        assertEquals(0.95, male.getValue("40-49"), 0.0)
        assertEquals(0.85, male.getValue("50-59"), 0.0)
        assertEquals(0.72, male.getValue("60-69"), 0.0)
        assertEquals(0.58, male.getValue("70+"), 0.0)

        val female = engine.ageMultipliers.getValue("female")
        assertEquals(1.0, female.getValue("20-29"), 0.0)
        assertEquals(1.0, female.getValue("30-39"), 0.0)
        assertEquals(0.95, female.getValue("40-49"), 0.0)
        assertEquals(0.86, female.getValue("50-59"), 0.0)
        assertEquals(0.74, female.getValue("60-69"), 0.0)
        assertEquals(0.60, female.getValue("70+"), 0.0)

        assertEquals(0.95, engine.ageMultiplierFor(Sex.MALE, "40-49"), 0.0)
        assertEquals(0.86, engine.ageMultiplierFor(Sex.FEMALE, "50-59"), 0.0)
        assertEquals(1.0, engine.ageMultiplierFor(Sex.MALE, "unknown-band"), 0.0)
    }

    @Test
    fun rawTables_mergeMigration012Adjustments() {
        fun thresholds(lift: String, sex: Sex, weight: Double, age: Int = 25) =
            engine.adjustedThresholds(lift, sex, age, weight)!!

        // 012 sonrası değerler (008 üzerine UPDATE uygulanmış hâli).
        assertEquals(StrengthThresholds(102, 135, 171, 222), thresholds("Back Squat", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(77, 97, 131, 170), thresholds("Bench Press", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(121, 156, 198, 257), thresholds("Deadlift", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(125, 161, 204, 265), thresholds("Sumo Deadlift", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(61, 88, 119, 155), thresholds("Sumo Deadlift", Sex.FEMALE, 63.0))
        assertEquals(StrengthThresholds(87, 112, 143, 179), thresholds("Romanian Deadlift", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(60, 76, 102, 128), thresholds("Incline Bench Press", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(96, 116, 143, 179), thresholds("Weighted Dip", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(42, 49, 56, 70), thresholds("Weighted Dip", Sex.FEMALE, 47.0))
        assertEquals(StrengthThresholds(87, 100, 125, 156), thresholds("Weighted Pull-Up", Sex.MALE, 83.0))
        assertEquals(StrengthThresholds(37, 57, 82, 107), thresholds("Back Squat", Sex.FEMALE, 47.0))
        assertEquals(StrengthThresholds(16, 24, 35, 44), thresholds("Overhead Press", Sex.FEMALE, 47.0))
    }

    @Test
    fun resolveLiftName_mapsAliasesCaseInsensitivelyAndUnknownToNull() {
        assertEquals("Back Squat", engine.resolveLiftName("Squat"))
        assertEquals("Back Squat", engine.resolveLiftName("  squat "))
        assertEquals("Back Squat", engine.resolveLiftName("Barbell Back Squat"))
        assertEquals("Bench Press", engine.resolveLiftName("barbell bench press"))
        assertEquals("Bench Press", engine.resolveLiftName("Bench Press, Barbell"))
        assertEquals("Overhead Press", engine.resolveLiftName("OHP"))
        assertEquals("Overhead Press", engine.resolveLiftName("Shoulder Press"))
        assertEquals("Romanian Deadlift", engine.resolveLiftName("RDL"))
        assertEquals("Weighted Pull-Up", engine.resolveLiftName("Pull Up"))
        assertEquals("Weighted Pull-Up", engine.resolveLiftName("Chin Up"))
        assertEquals("Weighted Dip", engine.resolveLiftName("Dips"))
        assertEquals("Close-Grip Bench Press", engine.resolveLiftName("Close Grip Bench Press"))
        assertEquals("Dumbbell Shoulder Press", engine.resolveLiftName("Seated Dumbbell Shoulder Press"))
        assertNull(engine.resolveLiftName("Nordic Curl"))
        assertNull(engine.resolveLiftName(""))
        assertNull(engine.resolveLiftName("   "))
    }

    @Test
    fun ageBandFor_handlesBoundariesAndNull() {
        assertEquals("20-29", engine.ageBandFor(null))
        assertEquals("20-29", engine.ageBandFor(15))
        assertEquals("20-29", engine.ageBandFor(20))
        assertEquals("20-29", engine.ageBandFor(29))
        assertEquals("30-39", engine.ageBandFor(30))
        assertEquals("30-39", engine.ageBandFor(39))
        assertEquals("40-49", engine.ageBandFor(40))
        assertEquals("50-59", engine.ageBandFor(50))
        assertEquals("60-69", engine.ageBandFor(60))
        assertEquals("60-69", engine.ageBandFor(69))
        assertEquals("70+", engine.ageBandFor(70))
        assertEquals("70+", engine.ageBandFor(95))
    }

    @Test
    fun weightClassFor_usesBodyweightBracketsAndClampsHeavyLifters() {
        assertEquals(59, engine.weightClassFor(Sex.MALE, 40.0))
        assertEquals(59, engine.weightClassFor(Sex.MALE, 59.0))
        assertEquals(66, engine.weightClassFor(Sex.MALE, 59.01))
        assertEquals(83, engine.weightClassFor(Sex.MALE, 83.0))
        assertEquals(93, engine.weightClassFor(Sex.MALE, 83.1))
        assertEquals(121, engine.weightClassFor(Sex.MALE, 121.0))
        assertEquals(121, engine.weightClassFor(Sex.MALE, 200.0))
        assertEquals(47, engine.weightClassFor(Sex.FEMALE, 30.0))
        assertEquals(47, engine.weightClassFor(Sex.FEMALE, 47.0))
        assertEquals(52, engine.weightClassFor(Sex.FEMALE, 47.5))
        assertEquals(63, engine.weightClassFor(Sex.FEMALE, 63.0))
        assertEquals(85, engine.weightClassFor(Sex.FEMALE, 85.0))
        assertEquals(85, engine.weightClassFor(Sex.FEMALE, 120.0))

        assertNull(engine.weightClassFor(Sex.MALE, 0.0))
        assertNull(engine.weightClassFor(Sex.MALE, -80.0))
        assertNull(engine.weightClassFor(Sex.MALE, Double.NaN))
        assertNull(engine.weightClassFor(Sex.MALE, Double.POSITIVE_INFINITY))
    }

    @Test
    fun adjustedThresholds_applyAgeMultiplierToP25P50P75ButNotP100() {
        // Erkek 45 yaş (40-49 -> 0.95), 83 kg Back Squat: [102,135,171,222] * 0.95
        val male45 = engine.adjustedThresholds("Back Squat", Sex.MALE, age = 45, bodyWeightKg = 83.0)!!
        assertEquals(97, male45.p25) // 96.9
        assertEquals(128, male45.p50) // 128.25
        assertEquals(162, male45.p75) // 162.45
        assertEquals(222, male45.p100) // P100 yaş katsayısından bağımsız

        // Erkek 70 yaş (0.58), 83 kg Back Squat
        val male70 = engine.adjustedThresholds("Back Squat", Sex.MALE, age = 70, bodyWeightKg = 83.0)!!
        assertEquals(59, male70.p25) // 59.16
        assertEquals(78, male70.p50) // 78.3
        assertEquals(99, male70.p75) // 99.18
        assertEquals(222, male70.p100)

        // Kadın 55 yaş (50-59 -> 0.86), 63 kg Back Squat: [49,72,100,130]
        val female55 = engine.adjustedThresholds("Back Squat", Sex.FEMALE, age = 55, bodyWeightKg = 63.0)!!
        assertEquals(42, female55.p25) // 42.14
        assertEquals(62, female55.p50) // 61.92
        assertEquals(86, female55.p75) // 86.0
        assertEquals(130, female55.p100)

        // 29 yaş ve 30-39 yaş çarpanı 1.0 -> ham tablo
        assertEquals(
            StrengthThresholds(102, 135, 171, 222),
            engine.adjustedThresholds("Back Squat", Sex.MALE, age = 29, bodyWeightKg = 83.0),
        )
    }

    @Test
    fun evaluate_reportsLevelBoundariesAndNextLevelProgress() {
        // Erkek 30 yaş 83 kg Back Squat eşikleri: 102 / 135 / 171 / 222
        fun eval(e1rm: Double) = engine.evaluate(
            exerciseName = "Back Squat",
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            e1rmKg = e1rm,
        )!!

        val beginner = eval(101.9)
        assertEquals("Back Squat", beginner.exercise)
        assertEquals("Back Squat", beginner.requestedExerciseName)
        assertEquals(Sex.MALE, beginner.sex)
        assertEquals("30-39", beginner.ageBand)
        assertEquals(83, beginner.weightClassKg)
        assertEquals(1.0, beginner.ageMultiplier, 0.0)
        assertEquals(101.9, beginner.e1rmKg, 1e-9)
        assertEquals(101.9, beginner.adjustedE1rmKg, 1e-9)
        assertEquals(StrengthLevel.BEGINNER, beginner.level)
        assertEquals(StrengthLevel.NOVICE, beginner.nextLevel)
        assertEquals(0.1, beginner.kgToNextLevel!!, 1e-9)
        assertEquals(101.9 / 102.0 * 100.0, beginner.progressToNextLevelPercent, 1e-9)
        assertEquals(101.9 / 222.0 * 100.0, beginner.barPositionPercent, 1e-9)

        val atNovice = eval(102.0)
        assertEquals(StrengthLevel.NOVICE, atNovice.level)
        assertEquals(StrengthLevel.INTERMEDIATE, atNovice.nextLevel)
        assertEquals(33.0, atNovice.kgToNextLevel!!, 1e-9)
        assertEquals(0.0, atNovice.progressToNextLevelPercent, 1e-9)
        assertEquals(102.0 / 222.0 * 100.0, atNovice.barPositionPercent, 1e-9)

        val lateNovice = eval(134.9)
        assertEquals(StrengthLevel.NOVICE, lateNovice.level)
        assertEquals((134.9 - 102.0) / 33.0 * 100.0, lateNovice.progressToNextLevelPercent, 1e-9)

        val atIntermediate = eval(135.0)
        assertEquals(StrengthLevel.INTERMEDIATE, atIntermediate.level)
        assertEquals(StrengthLevel.ADVANCED, atIntermediate.nextLevel)
        assertEquals(36.0, atIntermediate.kgToNextLevel!!, 1e-9)
        assertEquals(0.0, atIntermediate.progressToNextLevelPercent, 1e-9)

        val lateIntermediate = eval(170.0)
        assertEquals(StrengthLevel.INTERMEDIATE, lateIntermediate.level)
        assertEquals((170.0 - 135.0) / 36.0 * 100.0, lateIntermediate.progressToNextLevelPercent, 1e-9)

        val atAdvanced = eval(171.0)
        assertEquals(StrengthLevel.ADVANCED, atAdvanced.level)
        assertEquals(StrengthLevel.ELITE, atAdvanced.nextLevel)
        assertEquals(51.0, atAdvanced.kgToNextLevel!!, 1e-9)
        assertEquals(0.0, atAdvanced.progressToNextLevelPercent, 1e-9)

        val lateAdvanced = eval(221.9)
        assertEquals(StrengthLevel.ADVANCED, lateAdvanced.level)
        assertEquals((221.9 - 171.0) / 51.0 * 100.0, lateAdvanced.progressToNextLevelPercent, 1e-9)

        val atElite = eval(222.0)
        assertEquals(StrengthLevel.ELITE, atElite.level)
        assertNull(atElite.nextLevel)
        assertNull(atElite.kgToNextLevel)
        assertEquals(100.0, atElite.progressToNextLevelPercent, 1e-9)
        assertEquals(100.0, atElite.barPositionPercent, 1e-9)

        val beyondElite = eval(300.0)
        assertEquals(StrengthLevel.ELITE, beyondElite.level)
        assertNull(beyondElite.nextLevel)
        assertEquals(100.0, beyondElite.progressToNextLevelPercent, 1e-9)
        assertEquals(100.0, beyondElite.barPositionPercent, 1e-9)
    }

    @Test
    fun evaluate_usesAliasesAgeMultiplierAndWeightClasses() {
        // "Squat" -> Back Squat; 45 yaş 83 kg eşikleri [97,128,162,222]
        val result = engine.evaluate(
            exerciseName = "Squat",
            sex = Sex.MALE,
            age = 45,
            bodyWeightKg = 83.0,
            e1rmKg = 130.0,
        )!!
        assertEquals("Back Squat", result.exercise)
        assertEquals("Squat", result.requestedExerciseName)
        assertEquals(StrengthThresholds(97, 128, 162, 222), result.thresholds)
        assertEquals(0.95, result.ageMultiplier, 0.0)
        assertEquals(StrengthLevel.INTERMEDIATE, result.level)
        assertEquals(StrengthLevel.ADVANCED, result.nextLevel)
        assertEquals(32.0, result.kgToNextLevel!!, 1e-9)
        assertEquals((130.0 - 128.0) / (162.0 - 128.0) * 100.0, result.progressToNextLevelPercent, 1e-9)

        // Kadın 55 yaş 63 kg Back Squat: eşikler [42,62,86,130]; 70 kg Intermediate.
        val female = engine.evaluate(
            exerciseName = "Back Squat",
            sex = Sex.FEMALE,
            age = 55,
            bodyWeightKg = 63.0,
            e1rmKg = 70.0,
        )!!
        assertEquals("50-59", female.ageBand)
        assertEquals(StrengthThresholds(42, 62, 86, 130), female.thresholds)
        assertEquals(StrengthLevel.INTERMEDIATE, female.level)
        assertEquals(StrengthLevel.ADVANCED, female.nextLevel)
        assertEquals(16.0, female.kgToNextLevel!!, 1e-9)
        assertEquals((70.0 - 62.0) / (86.0 - 62.0) * 100.0, female.progressToNextLevelPercent, 1e-9)
    }

    @Test
    fun evaluate_weightedPullUpAndDip_addBodyweightToE1Rm() {
        // 83 kg erkek Weighted Pull-Up eşikleri: 87/100/125/156
        val withBodyweight = engine.evaluate(
            exerciseName = "Weighted Pull-Up",
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            e1rmKg = 20.0,
        )!!
        assertEquals(20.0, withBodyweight.e1rmKg, 1e-9)
        assertEquals(103.0, withBodyweight.adjustedE1rmKg, 1e-9)
        assertEquals(StrengthLevel.INTERMEDIATE, withBodyweight.level)
        assertEquals(StrengthLevel.ADVANCED, withBodyweight.nextLevel)
        assertEquals(22.0, withBodyweight.kgToNextLevel!!, 1e-9)
        assertEquals((103.0 - 100.0) / 25.0 * 100.0, withBodyweight.progressToNextLevelPercent, 1e-9)

        val withoutBodyweight = engine.evaluate(
            exerciseName = "Weighted Pull-Up",
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            e1rmKg = 20.0,
            includeBodyweight = false,
        )!!
        assertEquals(20.0, withoutBodyweight.adjustedE1rmKg, 1e-9)
        assertEquals(StrengthLevel.BEGINNER, withoutBodyweight.level)
        assertEquals(StrengthLevel.NOVICE, withoutBodyweight.nextLevel)
        assertEquals(67.0, withoutBodyweight.kgToNextLevel!!, 1e-9)

        // 47 kg kadın Weighted Dip eşikleri (012): 42/49/56/70; 5 kg ek + 47 = 52.
        val dip = engine.evaluate(
            exerciseName = "Dips",
            sex = Sex.FEMALE,
            age = 30,
            bodyWeightKg = 47.0,
            e1rmKg = 5.0,
        )!!
        assertEquals("Weighted Dip", dip.exercise)
        assertEquals(52.0, dip.adjustedE1rmKg, 1e-9)
        assertEquals(StrengthLevel.INTERMEDIATE, dip.level)
        assertEquals(StrengthLevel.ADVANCED, dip.nextLevel)
        assertEquals(4.0, dip.kgToNextLevel!!, 1e-9)
    }

    @Test
    fun evaluate_invalidInputsReturnNull() {
        assertNull(engine.evaluate("Nordic Curl", Sex.MALE, 30, 83.0, 100.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, 0.0, 100.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, -10.0, 100.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, Double.NaN, 100.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, 0.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, -5.0))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, Double.NaN))
        assertNull(engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, Double.POSITIVE_INFINITY))
        assertNull(engine.adjustedThresholds("Nordic Curl", Sex.MALE, 30, 83.0))
        assertNull(engine.adjustedThresholds("Back Squat", Sex.MALE, 30, 0.0))
    }

    @Test
    fun evaluateBig3Total_sumsThresholdsAndValuesWithAgeAdjustment() {
        val result = engine.evaluateBig3Total(
            sex = Sex.MALE,
            age = 30,
            bodyWeightKg = 83.0,
            squatE1RmKg = 150.0,
            benchPressE1RmKg = 120.0,
            deadliftE1RmKg = 180.0,
        )!!
        assertEquals("Big 3 Total", result.exercise)
        assertEquals("Big 3 Total", result.requestedExerciseName)
        assertEquals(450.0, result.adjustedE1rmKg, 1e-9)
        // 102+77+121 / 135+97+156 / 171+131+198 / 222+170+257
        assertEquals(StrengthThresholds(300, 388, 500, 649), result.thresholds)
        assertEquals(StrengthLevel.INTERMEDIATE, result.level)
        assertEquals(StrengthLevel.ADVANCED, result.nextLevel)
        assertEquals(50.0, result.kgToNextLevel!!, 1e-9)
        assertEquals((450.0 - 388.0) / (500.0 - 388.0) * 100.0, result.progressToNextLevelPercent, 1e-9)

        // Yaş 45: P25/P50/P75 katsayılı, P100 ham.
        val aged = engine.evaluateBig3Total(
            sex = Sex.MALE,
            age = 45,
            bodyWeightKg = 83.0,
            squatE1RmKg = 150.0,
            benchPressE1RmKg = 120.0,
            deadliftE1RmKg = 180.0,
        )!!
        assertEquals(StrengthThresholds(285, 368, 474, 649), aged.thresholds)
        assertEquals(0.95, aged.ageMultiplier, 0.0)
        assertEquals(StrengthLevel.INTERMEDIATE, aged.level)

        assertNull(
            engine.evaluateBig3Total(Sex.MALE, 30, 83.0, 0.0, 100.0, 100.0),
        )
        assertNull(
            engine.evaluateBig3Total(Sex.MALE, 30, 0.0, 100.0, 100.0, 100.0),
        )
    }

    @Test
    fun sexParsing_supportsCanonicalAndTurkishAliases() {
        assertEquals(Sex.MALE, Sex.fromString("male"))
        assertEquals(Sex.MALE, Sex.fromString("MALE"))
        assertEquals(Sex.MALE, Sex.fromString(" erkek "))
        assertEquals(Sex.FEMALE, Sex.fromString("female"))
        assertEquals(Sex.FEMALE, Sex.fromString("F"))
        assertEquals(Sex.FEMALE, Sex.fromString("kadın"))
        assertNull(Sex.fromString(null))
        assertNull(Sex.fromString(""))
        assertNull(Sex.fromString("other"))
        assertEquals("male", Sex.MALE.key)
        assertEquals("female", Sex.FEMALE.key)
    }

    @Test
    fun fromJson_parsesRealAssetDirectlyAndKeepsMetadata() {
        val json = context.assets.open(StrengthStandardsEngine.ASSET_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val parsed = StrengthStandardsEngine.fromJson(json)
        assertEquals(engine.metadata, parsed.metadata)
        assertEquals(engine.ageMultipliers, parsed.ageMultipliers)
        assertEquals(19, parsed.liftCount)
        assertEquals(304, parsed.rowCount)
        assertEquals(
            engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, 135.0),
            parsed.evaluate("Back Squat", Sex.MALE, 30, 83.0, 135.0),
        )
    }

    @Test
    fun fromJsonOrEmpty_handlesCorruptMissingAndEmptyJsonWithoutThrowing() {
        val corrupt = StrengthStandardsEngine.fromJsonOrEmpty("{bozuk json")
        assertEquals(0, corrupt.liftCount)
        assertEquals(0, corrupt.rowCount)
        assertNull(corrupt.evaluate("Back Squat", Sex.MALE, 30, 83.0, 135.0))
        assertNull(corrupt.adjustedThresholds("Back Squat", Sex.MALE, 30, 83.0))

        val emptyObject = StrengthStandardsEngine.fromJsonOrEmpty("{}")
        assertEquals(0, emptyObject.liftCount)
        assertNull(emptyObject.evaluate("Back Squat", Sex.MALE, -5, 83.0, 135.0))

        val blank = StrengthStandardsEngine.fromJsonOrEmpty("   ")
        assertEquals(0, blank.liftCount)
        assertNull(blank.weightClassFor(Sex.FEMALE, Double.NaN))

        val real = context.assets.open(StrengthStandardsEngine.ASSET_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val parsed = StrengthStandardsEngine.fromJsonOrEmpty(real)
        assertEquals(19, parsed.liftCount)
        assertEquals(304, parsed.rowCount)
        assertEquals(
            engine.evaluate("Back Squat", Sex.MALE, 30, 83.0, 135.0),
            parsed.evaluate("Back Squat", Sex.MALE, 30, 83.0, 135.0),
        )
    }
}
