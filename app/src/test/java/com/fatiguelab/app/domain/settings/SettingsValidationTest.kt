package com.fatiguelab.app.domain.settings

import com.fatiguelab.app.domain.engine.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsValidationTest {

    @Test
    fun liftosaurApiKeyValidator_requiresLftskPrefixAndValidFormat() {
        assertTrue(LiftosaurApiKeyValidator.validate("") is ApiKeyValidation.Invalid)
        assertTrue(LiftosaurApiKeyValidator.validate("   ") is ApiKeyValidation.Invalid)
        assertTrue(LiftosaurApiKeyValidator.validate("sk_wrong_prefix") is ApiKeyValidation.Invalid)
        assertTrue(LiftosaurApiKeyValidator.validate("lftsk_") is ApiKeyValidation.Invalid)
        assertTrue(LiftosaurApiKeyValidator.validate("lftsk_abc def") is ApiKeyValidation.Invalid)
        assertEquals(
            "API anahtarı boşluk içermemelidir.",
            (LiftosaurApiKeyValidator.validate("lftsk_abc def") as ApiKeyValidation.Invalid).messageTr,
        )
        assertTrue(
            (LiftosaurApiKeyValidator.validate("nope") as ApiKeyValidation.Invalid)
                .messageTr.contains("lftsk_"),
        )

        val valid = LiftosaurApiKeyValidator.validate("  lftsk_live_abc123  ")
        assertTrue(valid is ApiKeyValidation.Valid)
        assertEquals("lftsk_live_abc123", (valid as ApiKeyValidation.Valid).trimmedKey)
        assertTrue(LiftosaurApiKeyValidator.isValid("lftsk_live_abc123"))
        assertFalse(LiftosaurApiKeyValidator.isValid("lftsk_"))
    }

    @Test
    fun profileValidator_acceptsValidValuesAndTurkishDecimalComma() {
        val valid = ProfileValidator.validate(Sex.MALE, " 30 ", "82,5")
        assertTrue(valid is ProfileValidation.Valid)
        val profile = (valid as ProfileValidation.Valid).profile
        assertEquals(Sex.MALE, profile.sex)
        assertEquals(30, profile.age)
        assertEquals(82.5, profile.bodyWeightKg, 1e-9)

        val female = ProfileValidator.validate(Sex.FEMALE, "13", "30")
        assertTrue(female is ProfileValidation.Valid)
        val oldest = ProfileValidator.validate(Sex.FEMALE, "100", "300")
        assertTrue(oldest is ProfileValidation.Valid)
        assertEquals("82,5", ProfileValidator.formatBodyWeight(82.5))
        assertEquals("80", ProfileValidator.formatBodyWeight(80.0))
    }

    @Test
    fun profileValidator_rejectsMissingOrOutOfRangeFields() {
        assertTrue(ProfileValidator.validate(null, "30", "80") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "", "80") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "abc", "80") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "12", "80") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "101", "80") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "30", "") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "30", "abc") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "30", "29.9") is ProfileValidation.Invalid)
        assertTrue(ProfileValidator.validate(Sex.MALE, "30", "300.1") is ProfileValidation.Invalid)
        assertFalse(ProfileValidator.isValidAge(12))
        assertTrue(ProfileValidator.isValidAge(100))
        assertFalse(ProfileValidator.isValidBodyWeight(Double.NaN))
        assertFalse(ProfileValidator.isValidBodyWeight(Double.POSITIVE_INFINITY))
        assertEquals(13, ProfileValidator.clampAge(-5))
        assertEquals(100, ProfileValidator.clampAge(500))
        assertEquals(30.0, ProfileValidator.clampBodyWeight(10.0), 1e-9)
        assertEquals(300.0, ProfileValidator.clampBodyWeight(500.0), 1e-9)
    }

    @Test
    fun thresholdValidator_enforcesSafeBoundsAndMrvGreaterThanMev() {
        val defaults = TrainingThresholds.validate("10", "20")
        assertTrue(defaults is ThresholdValidation.Valid)
        assertEquals(
            MevMrvThresholds(mev = 10, mrv = 20),
            (defaults as ThresholdValidation.Valid).thresholds,
        )
        assertEquals(TrainingThresholds.DEFAULT_MEV, 10)
        assertEquals(TrainingThresholds.DEFAULT_MRV, 20)

        assertTrue(TrainingThresholds.validate("", "20") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("10", "x") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("0", "20") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("41", "50") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("10", "1") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("10", "61") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("20", "20") is ThresholdValidation.Invalid)
        assertTrue(TrainingThresholds.validate("21", "20") is ThresholdValidation.Invalid)

        assertTrue(TrainingThresholds.validate("1", "2") is ThresholdValidation.Valid)
        assertTrue(TrainingThresholds.validate("40", "60") is ThresholdValidation.Valid)
        assertTrue(TrainingThresholds.isValid(10, 20))
        assertFalse(TrainingThresholds.isValid(20, 20))
    }

    @Test
    fun thresholdSanitize_clampsValuesIntoValidRange() {
        assertEquals(MevMrvThresholds(10, 20), TrainingThresholds.sanitize(10, 20))
        assertEquals(MevMrvThresholds(1, 2), TrainingThresholds.sanitize(0, 1))
        assertEquals(MevMrvThresholds(10, 11), TrainingThresholds.sanitize(10, 5))
        assertEquals(MevMrvThresholds(20, 21), TrainingThresholds.sanitize(20, 20))
        assertEquals(MevMrvThresholds(40, 41), TrainingThresholds.sanitize(99, 20))
        assertEquals(MevMrvThresholds(10, 60), TrainingThresholds.sanitize(10, 100))
        for (mev in listOf(-10, 0, 1, 10, 40, 41, 100)) {
            for (mrv in listOf(-1, 0, 1, 2, 10, 20, 60, 61, 100)) {
                val safe = TrainingThresholds.sanitize(mev, mrv)
                assertTrue(
                    "Kırpılmış eşikler geçerli olmalı: $safe",
                    TrainingThresholds.isValid(safe.mev, safe.mrv),
                )
            }
        }
    }
}
