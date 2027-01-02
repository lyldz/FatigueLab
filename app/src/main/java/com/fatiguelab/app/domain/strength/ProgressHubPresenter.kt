package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.analytics.TrainingLoadEngine
import com.fatiguelab.app.domain.analytics.TrainingLoadWindow
import com.fatiguelab.app.domain.engine.DateRange
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.Sex
import com.fatiguelab.app.domain.engine.StrengthLevel
import com.fatiguelab.app.domain.engine.StrengthStandardsEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine
import com.fatiguelab.app.domain.model.Exercise

/** Gelişim sekmesindeki Hacim & Frekans canlı özeti. */
data class VolumeHubSummary(
    val windowDays: Int,
    val workingSetCount: Int,
    val sessionCount: Int,
    val activeDays: Int,
    val optimalMuscleCount: Int,
    val belowMevCount: Int,
    val aboveMrvCount: Int,
    val pplPercentages: Map<String, Double>,
    val hasData: Boolean,
)

/** Gelişim sekmesindeki Kişisel Rekorlar canlı özeti. */
data class RecordsHubSummary(
    val exerciseCount: Int,
    val topExerciseNameTr: String?,
    val topE1RmKg: Double?,
    val hasData: Boolean,
)

/** Gelişim sekmesindeki Kuvvet Gelişimi canlı özeti. */
data class ProgressStrengthHubSummary(
    val trackedExerciseCount: Int,
    val latestSessionDateEpochMillis: Long?,
    val totalWorkingSets: Int,
    val hasData: Boolean,
)

/** Gelişim sekmesindeki Kuvvet Standartları canlı özeti. */
data class StandardsHubSummary(
    val profileComplete: Boolean,
    val missingFieldLabels: List<String>,
    val evaluatedLiftCount: Int,
    val bestLevel: StrengthLevel?,
    val bestLevelLabelTr: String?,
    val sex: Sex?,
    val age: Int?,
    val bodyWeightKg: Double?,
)

/** Gelişim sekmesindeki Dönem vs Dönem kısayol özeti. */
data class PeriodHubSummary(
    val windowDays: Int,
    val currentSessions: Int,
    val currentVolumeKg: Double,
    val volumeDeltaPercent: Double,
    val hasData: Boolean,
)

/** Gelişim sekmesindeki Antrenman Yükü kısayol özeti. */
data class LoadHubSummary(
    val windowDays: Int,
    val totalLoad: Int,
    val averageWeeklyLoad: Double,
    val averageIntensityCr10: Double?,
    val hasData: Boolean,
)

/** Gelişim (ProgressHub) ekranının tek seferde hesaplanan özeti. */
data class ProgressHubSummary(
    val volume: VolumeHubSummary,
    val records: RecordsHubSummary,
    val progress: ProgressStrengthHubSummary,
    val standards: StandardsHubSummary,
    val period: PeriodHubSummary,
    val load: LoadHubSummary,
    val hasData: Boolean,
)

/**
 * Alt çubuktaki `Gelişim` sekmesinin canlı özet kartlarını üreten saf motor.
 *
 * Dört kuvvet ekranının özetleri mevcut Aşama 3–5 motorlarından türetilir;
 * ekranlar arası aynı veri/hesap kuralları korunur (28 günlük pencere, UTC gün
 * hizalaması, MEV/MRV kullanıcı tercihleri, profil eksikliği).
 */
class ProgressHubPresenter(
    private val volumePresenter: VolumeFrequencyPresenter = VolumeFrequencyPresenter(),
    private val volumeEngine: VolumeAnalyticsEngine = VolumeAnalyticsEngine(),
    private val recordEngine: PersonalRecordEngine = PersonalRecordEngine(),
    private val progressEngine: StrengthProgressEngine = StrengthProgressEngine(),
    private val standardsPresenter: StrengthStandardsPresenter = StrengthStandardsPresenter(),
    private val loadEngine: TrainingLoadEngine = TrainingLoadEngine(),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        catalog: List<Exercise> = emptyList(),
        mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
        mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
        sex: Sex? = null,
        age: Int? = null,
        bodyWeightKg: Double? = null,
        standardsEngine: StrengthStandardsEngine? = null,
    ): ProgressHubSummary {
        val volume = volumeSummary(sessions, nowEpochMillis, mev, mrv)
        val records = recordsSummary(sessions, nowEpochMillis, catalog)
        val progress = progressSummary(sessions, catalog)
        val standards = standardsSummary(
            sessions = sessions,
            nowEpochMillis = nowEpochMillis,
            sex = sex,
            age = age,
            bodyWeightKg = bodyWeightKg,
            standardsEngine = standardsEngine,
        )
        val period = periodSummary(sessions, nowEpochMillis)
        val load = loadSummary(sessions, nowEpochMillis)
        return ProgressHubSummary(
            volume = volume,
            records = records,
            progress = progress,
            standards = standards,
            period = period,
            load = load,
            hasData = sessions.any { session ->
                session.sets.any { it.isCompleted && !it.isWarmup }
            },
        )
    }

    private fun volumeSummary(
        sessions: List<TrainingSessionInput>,
        now: Long,
        mev: Int,
        mrv: Int,
    ): VolumeHubSummary {
        val window = VolumeWindow.DAYS_28
        val summary = volumePresenter.build(sessions, now, window, mev, mrv)
        return VolumeHubSummary(
            windowDays = window.days,
            workingSetCount = summary.workingSetCount,
            sessionCount = summary.sessionCount,
            activeDays = summary.activeDays,
            optimalMuscleCount = summary.muscles.count {
                it.status == com.fatiguelab.app.domain.engine.VolumeStatus.OPTIMAL
            },
            belowMevCount = summary.muscles.count {
                it.status == com.fatiguelab.app.domain.engine.VolumeStatus.BELOW_MEV
            },
            aboveMrvCount = summary.muscles.count {
                it.status == com.fatiguelab.app.domain.engine.VolumeStatus.ABOVE_MRV
            },
            pplPercentages = summary.ppl.associate { it.category.name to it.percent },
            hasData = summary.hasData,
        )
    }

    private fun recordsSummary(
        sessions: List<TrainingSessionInput>,
        now: Long,
        catalog: List<Exercise>,
    ): RecordsHubSummary {
        val records = recordEngine.analyze(
            sessions = sessions,
            nowEpochMillis = now,
            trendWeeks = PersonalRecordEngine.DEFAULT_TREND_WEEKS,
        )
        val top = records.maxByOrNull { it.bestE1RmKg ?: it.bestWeightKg }
        val directory = ExerciseNameDirectory(catalog)
        val topNameTr = top?.let { record ->
            val openGymId = sessions.asSequence()
                .flatMap { session -> session.sets.asSequence() }
                .firstOrNull { set ->
                    PersonalRecordEngine.exerciseKey(set.exerciseName) == record.exerciseKey &&
                        !set.openGymId.isNullOrBlank()
                }
                ?.openGymId
            directory.displayInfo(
                openGymId = openGymId,
                analysisName = record.exerciseName,
            ).nameTr
        }
        return RecordsHubSummary(
            exerciseCount = records.size,
            topExerciseNameTr = topNameTr,
            topE1RmKg = top?.bestE1RmKg,
            hasData = records.isNotEmpty(),
        )
    }

    private fun progressSummary(
        sessions: List<TrainingSessionInput>,
        catalog: List<Exercise>,
    ): ProgressStrengthHubSummary {
        val selector = progressEngine.buildSelector(sessions, catalog)
        val latestDate = sessions
            .filter { session ->
                session.sets.any { it.isCompleted && !it.isWarmup }
            }
            .maxOfOrNull { it.dateEpochMillis }
        val totalWorkingSets = sessions.sumOf { session ->
            session.sets.count { it.isCompleted && !it.isWarmup }
        }
        val tracked = selector.count { it.hasData }
        return ProgressStrengthHubSummary(
            trackedExerciseCount = tracked,
            latestSessionDateEpochMillis = latestDate,
            totalWorkingSets = totalWorkingSets,
            hasData = tracked > 0,
        )
    }

    private fun standardsSummary(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        sex: Sex?,
        age: Int?,
        bodyWeightKg: Double?,
        standardsEngine: StrengthStandardsEngine?,
    ): StandardsHubSummary {
        val check = StrengthProfileCheck.from(sex, age, bodyWeightKg)
        if (!check.isComplete) {
            return StandardsHubSummary(
                profileComplete = false,
                missingFieldLabels = check.missingFieldLabels,
                evaluatedLiftCount = 0,
                bestLevel = null,
                bestLevelLabelTr = null,
                sex = sex,
                age = age,
                bodyWeightKg = bodyWeightKg,
            )
        }
        val evaluated = if (standardsEngine != null) {
            standardsPresenter.build(
                sessions = sessions,
                nowEpochMillis = nowEpochMillis,
                sex = sex,
                age = age,
                bodyWeightKg = bodyWeightKg,
                engine = standardsEngine,
            )
        } else {
            null
        }
        val items = evaluated?.items.orEmpty()
        val bestLevel = items.mapNotNull { it.level }.maxByOrNull { it.ordinal }
        return StandardsHubSummary(
            profileComplete = true,
            missingFieldLabels = emptyList(),
            evaluatedLiftCount = items.count { it.hasData },
            bestLevel = bestLevel,
            bestLevelLabelTr = bestLevel?.let(StrengthStandardsPresenter::levelLabelTr),
            sex = sex,
            age = age,
            bodyWeightKg = bodyWeightKg,
        )
    }

    private fun periodSummary(
        sessions: List<TrainingSessionInput>,
        now: Long,
    ): PeriodHubSummary {
        val windowDays = VolumeWindow.DAYS_28.days
        val range: DateRange = VolumeFrequencyPresenter.rangeFor(now, windowDays)
        val comparison = volumeEngine.comparePreviousPeriod(sessions, range)
        return PeriodHubSummary(
            windowDays = windowDays,
            currentSessions = comparison.current.sessionCount,
            currentVolumeKg = comparison.current.totalVolumeKg,
            volumeDeltaPercent = comparison.volume.percent.takeIf { it.isFinite() } ?: 0.0,
            hasData = comparison.current.workingSetCount > 0 ||
                comparison.previous.workingSetCount > 0,
        )
    }

    private fun loadSummary(
        sessions: List<TrainingSessionInput>,
        now: Long,
    ): LoadHubSummary {
        val window = TrainingLoadWindow.DAYS_28
        val summary = loadEngine.build(sessions, now, window)
        return LoadHubSummary(
            windowDays = window.days,
            totalLoad = summary.totalLoad,
            averageWeeklyLoad = summary.averageWeeklyLoad,
            averageIntensityCr10 = summary.averageIntensityCr10,
            hasData = summary.hasData,
        )
    }
}
