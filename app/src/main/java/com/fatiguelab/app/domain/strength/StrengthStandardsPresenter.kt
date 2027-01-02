package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.engine.StrengthStandardResult
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.StrengthThresholds
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlin.math.max

/** Ayarlar'dan okunan kuvvet standartları profili. */
data class StrengthProfile(
    val sex: Sex,
    val age: Int,
    val bodyWeightKg: Double,
)

/** Profil alanlarının eksik/geçerli kontrolü. */
data class StrengthProfileCheck(
    val sex: Sex?,
    val age: Int?,
    val bodyWeightKg: Double?,
    val missingFieldLabels: List<String>,
) {
    val isComplete: Boolean get() = missingFieldLabels.isEmpty()

    val profile: StrengthProfile?
        get() {
            if (!isComplete) return null
            return StrengthProfile(
                sex = sex ?: return null,
                age = age ?: return null,
                bodyWeightKg = bodyWeightKg ?: return null,
            )
        }

    companion object {
        fun from(
            sex: Sex?,
            age: Int?,
            bodyWeightKg: Double?,
        ): StrengthProfileCheck {
            val missing = ArrayList<String>(3)
            if (sex == null) missing.add("Cinsiyet")
            if (age == null || age <= 0) missing.add("Yaş")
            if (bodyWeightKg == null || !bodyWeightKg.isFinite() || bodyWeightKg <= 0.0) {
                missing.add("Vücut ağırlığı")
            }
            return StrengthProfileCheck(
                sex = sex,
                age = age,
                bodyWeightKg = bodyWeightKg,
                missingFieldLabels = missing,
            )
        }
    }
}

/** Seviye çubuğundaki P25/P50/P75/P100 işaretçisi. */
data class StandardThresholdMarker(
    val label: String,
    val fraction: Float,
)

/** Kuvvet Standartları listesindeki tek hareket. */
data class StrengthStandardItem(
    val lift: String,
    val liftNameTr: String,
    val e1RmKg: Double?,
    val adjustedE1rmKg: Double?,
    val thresholds: StrengthThresholds,
    val level: StrengthLevel?,
    val levelLabelTr: String,
    val nextLevel: StrengthLevel?,
    val nextLevelLabelTr: String?,
    val kgToNextLevel: Double?,
    val progressPercent: Double?,
    /** Sonraki seviyeye kalan yüzde (mevcut bant içinde). */
    val remainingPercent: Double?,
    val bodyWeightRatio: Double?,
    val valueFraction: Float,
    val markers: List<StandardThresholdMarker>,
) {
    val hasData: Boolean get() = e1RmKg != null && level != null
}

/** Kuvvet Standartları ekranının hesaplanmış modeli. */
data class StrengthStandardsData(
    val profileCheck: StrengthProfileCheck,
    val profile: StrengthProfile?,
    val ageBand: String?,
    val weightClassKg: Int?,
    val ageMultiplier: Double?,
    val items: List<StrengthStandardItem>,
    val evaluatedCount: Int,
    val hasTrainingData: Boolean,
)

/**
 * Kuvvet Standartları ekranının saf sunum motoru.
 *
 * [StrengthStandardsEngine] üzerinden 19 hareketin yaş katsayılı P25/P50/P75/
 * P100 eşiklerini ve kullanıcının en iyi e1RM'sini değerlendirir. Profil
 * eksikse liste boş döner ve eksik alanlar raporlanır.
 */
class StrengthStandardsPresenter(
    private val effortEngine: EffortEngine = EffortEngine(),
    private val recordEngine: PersonalRecordEngine = PersonalRecordEngine(effortEngine),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        sex: Sex?,
        age: Int?,
        bodyWeightKg: Double?,
        engine: StrengthStandardsEngine,
    ): StrengthStandardsData {
        val check = StrengthProfileCheck.from(sex, age, bodyWeightKg)
        val profile = check.profile
        if (!check.isComplete || profile == null) {
            return StrengthStandardsData(
                profileCheck = check,
                profile = null,
                ageBand = null,
                weightClassKg = null,
                ageMultiplier = null,
                items = emptyList(),
                evaluatedCount = 0,
                hasTrainingData = false,
            )
        }
        val records = recordEngine.collect(sessions, nowEpochMillis)
        val bestByLift = HashMap<String, Double>()
        for (record in records) {
            val lift = engine.resolveLiftName(record.exerciseName) ?: continue
            val e1rm = effortEngine.estimateE1RmKg(record.weightKg, record.reps, record.rpe)
                ?: continue
            if (!e1rm.isFinite() || e1rm <= 0.0) continue
            val current = bestByLift[lift]
            if (current == null || e1rm > current) bestByLift[lift] = e1rm
        }
        val ageBand = engine.ageBandFor(profile.age)
        val weightClass = engine.weightClassFor(profile.sex, profile.bodyWeightKg)
        val multiplier = engine.ageMultiplierFor(profile.sex, ageBand)
        val items = engine.availableLifts().map { lift ->
            val thresholds = engine.adjustedThresholds(
                exerciseName = lift,
                sex = profile.sex,
                age = profile.age,
                bodyWeightKg = profile.bodyWeightKg,
            ) ?: StrengthThresholds(p25 = 0, p50 = 0, p75 = 0, p100 = null)
            val bestE1Rm = bestByLift[lift]
            val result = bestE1Rm?.let { value ->
                engine.evaluate(
                    exerciseName = lift,
                    sex = profile.sex,
                    age = profile.age,
                    bodyWeightKg = profile.bodyWeightKg,
                    e1rmKg = value,
                )
            }
            itemFor(
                lift = lift,
                thresholds = thresholds,
                result = result,
                bodyWeightKg = profile.bodyWeightKg,
            )
        }
        val evaluated = items.count { it.hasData }
        return StrengthStandardsData(
            profileCheck = check,
            profile = profile,
            ageBand = ageBand,
            weightClassKg = weightClass,
            ageMultiplier = multiplier,
            items = items,
            evaluatedCount = evaluated,
            hasTrainingData = evaluated > 0,
        )
    }

    private fun itemFor(
        lift: String,
        thresholds: StrengthThresholds,
        result: StrengthStandardResult?,
        bodyWeightKg: Double,
    ): StrengthStandardItem {
        val barMax = max(
            thresholds.p100?.toDouble() ?: (thresholds.p75 * 1.35),
            max(result?.adjustedE1rmKg ?: 0.0, 1.0),
        )
        val markers = buildList {
            add(StandardThresholdMarker("P25", markerFraction(thresholds.p25.toDouble(), barMax)))
            add(StandardThresholdMarker("P50", markerFraction(thresholds.p50.toDouble(), barMax)))
            add(StandardThresholdMarker("P75", markerFraction(thresholds.p75.toDouble(), barMax)))
            thresholds.p100?.let {
                add(StandardThresholdMarker("P100", markerFraction(it.toDouble(), barMax)))
            }
        }
        val adjusted = result?.adjustedE1rmKg
        val ratio = adjusted?.let { value ->
            if (bodyWeightKg > 0.0 && value.isFinite()) value / bodyWeightKg else null
        }
        val remaining = result?.let { standard ->
            if (standard.nextLevel == null) {
                0.0
            } else {
                (100.0 - standard.progressToNextLevelPercent).coerceIn(0.0, 100.0)
            }
        }
        return StrengthStandardItem(
            lift = lift,
            liftNameTr = liftNameTr(lift),
            e1RmKg = result?.e1rmKg,
            adjustedE1rmKg = adjusted,
            thresholds = thresholds,
            level = result?.level,
            levelLabelTr = levelLabelTr(result?.level),
            nextLevel = result?.nextLevel,
            nextLevelLabelTr = result?.nextLevel?.let(::levelLabelTr),
            kgToNextLevel = result?.kgToNextLevel,
            progressPercent = result?.progressToNextLevelPercent,
            remainingPercent = remaining,
            bodyWeightRatio = ratio,
            valueFraction = result?.barPositionPercent?.div(100.0)?.toFloat()?.coerceIn(0f, 1f) ?: 0f,
            markers = markers,
        )
    }

    private fun markerFraction(value: Double, scale: Double): Float {
        if (!value.isFinite() || !scale.isFinite() || scale <= 0.0) return 0f
        return (value / scale).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        fun levelLabelTr(level: StrengthLevel?): String = when (level) {
            StrengthLevel.BEGINNER -> "Başlangıç"
            StrengthLevel.NOVICE -> "Acemi"
            StrengthLevel.INTERMEDIATE -> "Orta"
            StrengthLevel.ADVANCED -> "İleri"
            StrengthLevel.ELITE -> "Elit"
            null -> "Veri yok"
        }

        fun liftNameTr(lift: String): String = when (lift) {
            "Back Squat" -> "Arka Squat"
            "Bench Press" -> "Bench Press"
            "Deadlift" -> "Deadlift"
            "Front Squat" -> "Ön Squat"
            "Leg Press" -> "Bacak Presi"
            "Hip Thrust" -> "Kalça İtişi"
            "Sumo Deadlift" -> "Sumo Deadlift"
            "Romanian Deadlift" -> "Romen Deadlift"
            "Incline Bench Press" -> "Eğimli Bench Press"
            "Close-Grip Bench Press" -> "Dar Tutuş Bench Press"
            "Dumbbell Bench Press" -> "Dambıl Bench Press"
            "Barbell Row" -> "Bar Kürek Çekişi"
            "Pendlay Row" -> "Pendlay Kürek Çekişi"
            "Lat Pulldown" -> "Lat Çekiş"
            "Weighted Pull-Up" -> "Ağırlıklı Barfiks"
            "Overhead Press" -> "Baş Üstü Pres"
            "Dumbbell Shoulder Press" -> "Dambıl Omuz Presi"
            "Barbell Curl" -> "Bar Ön Kol Bükme"
            "Weighted Dip" -> "Ağırlıklı Dip"
            StrengthStandardsEngine.BIG3_TOTAL_LABEL -> "Üç Büyük Toplam"
            else -> lift
        }
    }
}
