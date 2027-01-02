package com.fatiguelab.app.domain.settings

import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine
import java.util.Locale

/** Liftosaur API anahtarı doğrulama sonucu. */
sealed interface ApiKeyValidation {
    data class Valid(val trimmedKey: String) : ApiKeyValidation
    data class Invalid(val messageTr: String) : ApiKeyValidation
}

/**
 * Liftosaur API anahtarı biçim doğrulaması: boş olamaz, `lftsk_` önekiyle
 * başlamalı, boşluk içermemeli ve önekten sonra en az bir karakter olmalı.
 * Gerçek anahtar hiçbir zaman loglanmaz; yalnızca kırpılmış hâli döner.
 */
object LiftosaurApiKeyValidator {
    const val PREFIX: String = "lftsk_"

    fun validate(raw: String): ApiKeyValidation {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ApiKeyValidation.Invalid("Liftosaur API anahtarı boş olamaz.")
        }
        if (!trimmed.startsWith(PREFIX)) {
            return ApiKeyValidation.Invalid(
                "Liftosaur API anahtarı '$PREFIX' ile başlamalıdır.",
            )
        }
        if (trimmed.any { it.isWhitespace() }) {
            return ApiKeyValidation.Invalid("API anahtarı boşluk içermemelidir.")
        }
        if (trimmed.length <= PREFIX.length) {
            return ApiKeyValidation.Invalid("API anahtarı çok kısa görünüyor.")
        }
        return ApiKeyValidation.Valid(trimmed)
    }

    fun isValid(raw: String): Boolean = validate(raw) is ApiKeyValidation.Valid
}

/** Profil doğrulamasından geçmiş güvenli değerler. */
data class ProfileInput(
    val sex: Sex,
    val age: Int,
    val bodyWeightKg: Double,
)

sealed interface ProfileValidation {
    data class Valid(val profile: ProfileInput) : ProfileValidation
    data class Invalid(val messageTr: String) : ProfileValidation
}

/**
 * Profil alanlarının güvenli sınırları ve doğrulaması. Değerler
 * [com.fatiguelab.app.domain.engine.StrengthStandardsEngine] için hazırdır.
 */
object ProfileValidator {
    const val MIN_AGE: Int = 13
    const val MAX_AGE: Int = 100
    const val MIN_BODY_WEIGHT_KG: Double = 30.0
    const val MAX_BODY_WEIGHT_KG: Double = 300.0

    fun isValidAge(age: Int): Boolean = age in MIN_AGE..MAX_AGE

    fun isValidBodyWeight(bodyWeightKg: Double): Boolean =
        bodyWeightKg.isFinite() && bodyWeightKg in MIN_BODY_WEIGHT_KG..MAX_BODY_WEIGHT_KG

    fun clampAge(age: Int): Int = age.coerceIn(MIN_AGE, MAX_AGE)

    fun clampBodyWeight(bodyWeightKg: Double): Double {
        if (!bodyWeightKg.isFinite()) return MIN_BODY_WEIGHT_KG
        return bodyWeightKg.coerceIn(MIN_BODY_WEIGHT_KG, MAX_BODY_WEIGHT_KG)
    }

    fun validate(
        sex: Sex?,
        ageText: String,
        bodyWeightText: String,
    ): ProfileValidation {
        if (sex == null) {
            return ProfileValidation.Invalid("Lütfen cinsiyet seçin.")
        }
        val normalizedAge = ageText.trim()
        val age = normalizedAge.toIntOrNull()
            ?: return ProfileValidation.Invalid(
                "Yaş $MIN_AGE–$MAX_AGE arasında bir tam sayı olmalı.",
            )
        if (!isValidAge(age)) {
            return ProfileValidation.Invalid(
                "Yaş $MIN_AGE–$MAX_AGE arasında olmalı.",
            )
        }
        val normalizedWeight = bodyWeightText.trim().replace(',', '.')
        val weight = normalizedWeight.toDoubleOrNull()
            ?: return ProfileValidation.Invalid(
                "Vücut ağırlığı $MIN_BODY_WEIGHT_KG–$MAX_BODY_WEIGHT_KG kg arasında sayı olmalı.",
            )
        if (!isValidBodyWeight(weight)) {
            return ProfileValidation.Invalid(
                "Vücut ağırlığı $MIN_BODY_WEIGHT_KG–$MAX_BODY_WEIGHT_KG kg arasında olmalı.",
            )
        }
        return ProfileValidation.Valid(
            ProfileInput(
                sex = sex,
                age = age,
                bodyWeightKg = weight,
            ),
        )
    }

    fun formatBodyWeight(bodyWeightKg: Double): String =
        if (bodyWeightKg == bodyWeightKg.toLong().toDouble()) {
            bodyWeightKg.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", bodyWeightKg).replace('.', ',')
        }
}

/** Haftalık MEV / MRV set eşikleri. */
data class MevMrvThresholds(
    val mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
    val mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
)

sealed interface ThresholdValidation {
    data class Valid(val thresholds: MevMrvThresholds) : ThresholdValidation
    data class Invalid(val messageTr: String) : ThresholdValidation
}

/**
 * Haftalık MEV/MRV eşiklerinin güvenli sınırları.
 *
 * Varsayılan 10/20 (Barbellistics `010_add_mev_mrv.sql`). MEV 1–40, MRV 2–60
 * aralığındadır ve MRV her zaman MEV'den büyük olmalıdır.
 */
object TrainingThresholds {
    const val DEFAULT_MEV: Int = VolumeAnalyticsEngine.DEFAULT_MEV
    const val DEFAULT_MRV: Int = VolumeAnalyticsEngine.DEFAULT_MRV
    const val MIN_MEV: Int = 1
    const val MAX_MEV: Int = 40
    const val MIN_MRV: Int = 2
    const val MAX_MRV: Int = 60

    fun isValid(mev: Int, mrv: Int): Boolean =
        mev in MIN_MEV..MAX_MEV &&
            mrv in MIN_MRV..MAX_MRV &&
            mrv > mev

    /**
     * Depolama öncesi güvenli kırpma: MEV 1–40'a; MRV en az `mev + 1`, en çok
     * 60'a çekilir. Böylece kayıtlı eşikler her zaman geçerlidir.
     */
    fun sanitize(mev: Int, mrv: Int): MevMrvThresholds {
        val safeMev = mev.coerceIn(MIN_MEV, MAX_MEV)
        val minMrv = maxOf(MIN_MRV, safeMev + 1)
        val safeMrv = mrv.coerceIn(minMrv, MAX_MRV)
        return MevMrvThresholds(mev = safeMev, mrv = safeMrv)
    }

    fun validate(mevText: String, mrvText: String): ThresholdValidation {
        val mev = mevText.trim().toIntOrNull()
            ?: return ThresholdValidation.Invalid(
                "MEV $MIN_MEV–$MAX_MEV arasında bir tam sayı olmalı.",
            )
        val mrv = mrvText.trim().toIntOrNull()
            ?: return ThresholdValidation.Invalid(
                "MRV $MIN_MRV–$MAX_MRV arasında bir tam sayı olmalı.",
            )
        if (mev !in MIN_MEV..MAX_MEV) {
            return ThresholdValidation.Invalid(
                "MEV $MIN_MEV–$MAX_MEV arasında olmalı.",
            )
        }
        if (mrv !in MIN_MRV..MAX_MRV) {
            return ThresholdValidation.Invalid(
                "MRV $MIN_MRV–$MAX_MRV arasında olmalı.",
            )
        }
        if (mrv <= mev) {
            return ThresholdValidation.Invalid(
                "MRV, MEV'den büyük olmalıdır (MEV $mev, MRV $mrv).",
            )
        }
        return ThresholdValidation.Valid(MevMrvThresholds(mev = mev, mrv = mrv))
    }
}
