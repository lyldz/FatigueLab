package com.fatiguelab.app.domain.engine

import kotlin.math.max

/** Kapalı uçlu [startEpochMillis]..[endEpochMillis] tarih aralığı. */
data class DateRange(
    val startEpochMillis: Long,
    val endEpochMillis: Long,
) {
    val isValid: Boolean get() = endEpochMillis >= startEpochMillis

    operator fun contains(epochMillis: Long): Boolean =
        isValid && epochMillis in startEpochMillis..endEpochMillis
}

enum class VolumeStatus {
    BELOW_MEV,
    OPTIMAL,
    ABOVE_MRV,
}

enum class FrequencyStatus {
    LOW,
    MAINTENANCE,
    OPTIMAL,
}

/** Tek bir kas grubunun haftalık set/hacim ve frekans özeti. */
data class MuscleVolumeStat(
    val muscleGroup: String,
    /** Dönemdeki ağırlıklı set toplamı (ikincil kaslar %50). */
    val totalSets: Double,
    val weeklySets: Double,
    /** Kas grubunu içeren farklı oturum sayısı. */
    val totalSessions: Int,
    val weeklyFrequency: Double,
    val status: VolumeStatus,
    val frequencyStatus: FrequencyStatus,
)

/** İtiş / çekiş / bacak dengesi (set kredisi bazında). */
data class PplBalance(
    val setsByCategory: Map<PplCategory, Double>,
    val percentages: Map<PplCategory, Double>,
    val totalSets: Double,
)

data class VolumeAnalytics(
    val range: DateRange,
    val weeks: Double,
    val sessionCount: Int,
    val workingSetCount: Int,
    val muscles: List<MuscleVolumeStat>,
    val pplBalance: PplBalance,
    val mev: Int,
    val mrv: Int,
) {
    fun forMuscle(muscleGroup: String): MuscleVolumeStat? =
        muscles.firstOrNull { it.muscleGroup.equals(muscleGroup, ignoreCase = true) }
}

data class PeriodMetrics(
    val sessionCount: Int,
    val workingSetCount: Int,
    val totalReps: Int,
    val totalVolumeKg: Double,
    val activeDays: Int,
    /** Oturum efor skorlarının (0..100) toplamı. */
    val totalEffortScore: Int,
    /** Foster oturum yüklerinin toplamı (dakika × CR-10). */
    val totalEffortLoad: Int,
    val averageIntensityCr10: Double,
)

data class MetricComparison(
    val current: Double,
    val previous: Double,
    val delta: Double,
    /** `previous > 0` ise yüzde değişim; `previous == 0 && current > 0` ise 100; aksi hâlde 0. */
    val percent: Double,
)

data class PeriodComparison(
    val currentRange: DateRange,
    val previousRange: DateRange,
    val current: PeriodMetrics,
    val previous: PeriodMetrics,
    val volume: MetricComparison,
    val sets: MetricComparison,
    val sessions: MetricComparison,
    val effort: MetricComparison,
    val activeDays: MetricComparison,
    val reps: MetricComparison,
    val effortLoad: MetricComparison,
    val averageIntensity: MetricComparison,
)

/**
 * Hacim, MEV/MRV, kas grubu frekansı, itiş/çekiş/bacak dengesi ve
 * Dönem vs Dönem (Period vs Period) karşılaştırma motoru.
 *
 * MEV/MRV varsayılanları Barbellistics `010_add_mev_mrv.sql` ile uyumludur:
 * haftalık **10** (MEV) ve **20** (MRV) set. Haftalık değerler, tarih
 * aralığındaki gün sayısı / 7 (en az 1 hafta) ile normalize edilir.
 * İkincil kaslar hacim, frekans ve PPL'de `0.5` katsayısıyla sayılır.
 */
class VolumeAnalyticsEngine(
    private val effortEngine: EffortEngine = EffortEngine(),
) {

    fun analyzeVolume(
        sessions: List<TrainingSessionInput>,
        range: DateRange,
        mev: Int = DEFAULT_MEV,
        mrv: Int = DEFAULT_MRV,
        includeSecondary: Boolean = true,
    ): VolumeAnalytics {
        val weeks = weeksInRange(range)
        val sessionsInRange = sessions.filter { it.dateEpochMillis in range }
        val setsByMuscle = LinkedHashMap<String, Double>()
        MuscleGroups.ALL.forEach { setsByMuscle[it] = 0.0 }
        val sessionsByMuscle = LinkedHashMap<String, MutableSet<Long>>()
        val pplSets = LinkedHashMap<PplCategory, Double>()
        PplCategory.entries.forEach { pplSets[it] = 0.0 }
        var workingSetCount = 0

        for (session in sessionsInRange) {
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                workingSetCount++
                val primary = resolveGroup(set.muscleGroup)
                    ?: MuscleGroups.classifyName(set.exerciseName).primary
                val secondary = if (includeSecondary) {
                    set.secondaryMuscleGroups
                        .mapNotNull(::resolveGroup)
                        .filter { it != primary }
                        .distinct()
                } else {
                    emptyList()
                }

                addMuscleContribution(
                    setsByMuscle,
                    sessionsByMuscle,
                    pplSets,
                    primary,
                    session.sessionId,
                    set.exerciseName,
                    1.0,
                )
                for (group in secondary) {
                    addMuscleContribution(
                        setsByMuscle,
                        sessionsByMuscle,
                        pplSets,
                        group,
                        session.sessionId,
                        set.exerciseName,
                        MuscleGroups.SECONDARY_FACTOR,
                    )
                }
            }
        }

        val extraGroups = setsByMuscle.keys.filter { it !in MuscleGroups.ALL }.sorted()
        val orderedGroups = MuscleGroups.ALL + extraGroups
        val muscles = orderedGroups.map { group ->
            val totalSets = setsByMuscle[group] ?: 0.0
            val weeklySets = totalSets / weeks
            val totalSessions = sessionsByMuscle[group]?.size ?: 0
            val weeklyFrequency = totalSessions / weeks
            MuscleVolumeStat(
                muscleGroup = group,
                totalSets = totalSets,
                weeklySets = weeklySets,
                totalSessions = totalSessions,
                weeklyFrequency = weeklyFrequency,
                status = when {
                    weeklySets < mev.toDouble() -> VolumeStatus.BELOW_MEV
                    weeklySets > mrv.toDouble() -> VolumeStatus.ABOVE_MRV
                    else -> VolumeStatus.OPTIMAL
                },
                frequencyStatus = when {
                    weeklyFrequency >= OPTIMAL_FREQUENCY_PER_WEEK -> FrequencyStatus.OPTIMAL
                    weeklyFrequency >= MAINTENANCE_FREQUENCY_PER_WEEK -> FrequencyStatus.MAINTENANCE
                    else -> FrequencyStatus.LOW
                },
            )
        }
        val orderedCategories = PplCategory.entries
        val pplMap = LinkedHashMap<PplCategory, Double>()
        orderedCategories.forEach { pplMap[it] = pplSets[it] ?: 0.0 }
        val pplTotal = pplMap.values.sum()
        val pplPercentages = LinkedHashMap<PplCategory, Double>()
        orderedCategories.forEach { category ->
            val value = pplMap[category] ?: 0.0
            pplPercentages[category] = if (pplTotal > 0.0) value / pplTotal * 100.0 else 0.0
        }
        return VolumeAnalytics(
            range = range,
            weeks = weeks,
            sessionCount = sessionsInRange.size,
            workingSetCount = workingSetCount,
            muscles = muscles,
            pplBalance = PplBalance(
                setsByCategory = pplMap,
                percentages = pplPercentages,
                totalSets = pplTotal,
            ),
            mev = mev,
            mrv = mrv,
        )
    }

    /**
     * İki tarih aralığını toplam hacim, set, oturum, efor, aktif gün, tekrar
     * ve Foster yükü açısından karşılaştırır. Boş dönemde tüm metrikler 0,
     * yüzdeler güvenli biçimde 0/100 döner (NaN/∞ üretilmez).
     */
    fun comparePeriods(
        sessions: List<TrainingSessionInput>,
        currentRange: DateRange,
        previousRange: DateRange,
    ): PeriodComparison {
        val effortBySession = effortEngine.scoreAll(sessions).bySessionId
        val current = metricsFor(sessions, currentRange, effortBySession)
        val previous = metricsFor(sessions, previousRange, effortBySession)
        return PeriodComparison(
            currentRange = currentRange,
            previousRange = previousRange,
            current = current,
            previous = previous,
            volume = metricComparison(current.totalVolumeKg, previous.totalVolumeKg),
            sets = metricComparison(
                current.workingSetCount.toDouble(),
                previous.workingSetCount.toDouble(),
            ),
            sessions = metricComparison(
                current.sessionCount.toDouble(),
                previous.sessionCount.toDouble(),
            ),
            effort = metricComparison(
                current.totalEffortScore.toDouble(),
                previous.totalEffortScore.toDouble(),
            ),
            activeDays = metricComparison(
                current.activeDays.toDouble(),
                previous.activeDays.toDouble(),
            ),
            reps = metricComparison(
                current.totalReps.toDouble(),
                previous.totalReps.toDouble(),
            ),
            effortLoad = metricComparison(
                current.totalEffortLoad.toDouble(),
                previous.totalEffortLoad.toDouble(),
            ),
            averageIntensity = metricComparison(
                current.averageIntensityCr10,
                previous.averageIntensityCr10,
            ),
        )
    }

    /** Aynı uzunluktaki hemen önceki bitişik dönemi döndürür. */
    fun previousRangeFor(range: DateRange): DateRange {
        if (!range.isValid) {
            return DateRange(range.startEpochMillis, range.startEpochMillis - 1L)
        }
        val length = range.endEpochMillis - range.startEpochMillis + 1L
        val previousEnd = range.startEpochMillis - 1L
        return DateRange(
            startEpochMillis = previousEnd - length + 1L,
            endEpochMillis = previousEnd,
        )
    }

    /** Geçerli dönemi hemen önceki eş uzunluktaki dönemle karşılaştırır. */
    fun comparePreviousPeriod(
        sessions: List<TrainingSessionInput>,
        currentRange: DateRange,
    ): PeriodComparison = comparePeriods(sessions, currentRange, previousRangeFor(currentRange))

    fun weeksInRange(range: DateRange): Double {
        if (!range.isValid) return 1.0
        val days = max(1L, (range.endEpochMillis - range.startEpochMillis) / DAY_MILLIS + 1L)
        return max(1.0, days.toDouble() / 7.0)
    }

    private fun metricsFor(
        allSessions: List<TrainingSessionInput>,
        range: DateRange,
        effortBySession: Map<Long, SessionEffort>,
    ): PeriodMetrics {
        val sessions = allSessions.filter { it.dateEpochMillis in range }
        if (sessions.isEmpty()) return EMPTY_PERIOD_METRICS

        var volume = 0.0
        var workingSets = 0
        var totalReps = 0
        for (session in sessions) {
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                workingSets++
                val reps = set.reps.coerceAtLeast(0)
                totalReps += reps
                val weight = if (set.weightKg.isFinite() && set.weightKg > 0.0) set.weightKg else 0.0
                volume += weight * reps
            }
        }
        val activeDays = sessions
            .map { PersonalRecordEngine.utcDayIndex(it.dateEpochMillis) }
            .distinct()
            .size
        var effortScore = 0
        var effortLoad = 0
        var intensitySum = 0.0
        for (session in sessions) {
            val effort = effortBySession[session.sessionId]
                ?: effortEngine.scoreSession(session)
            effortScore += effort.score
            effortLoad += effort.load ?: 0
            intensitySum += effort.intensityCr10
        }
        return PeriodMetrics(
            sessionCount = sessions.size,
            workingSetCount = workingSets,
            totalReps = totalReps,
            totalVolumeKg = EffortEngine.round2(volume),
            activeDays = activeDays,
            totalEffortScore = effortScore,
            totalEffortLoad = effortLoad,
            averageIntensityCr10 = intensitySum / sessions.size,
        )
    }

    private fun addMuscleContribution(
        setsByMuscle: MutableMap<String, Double>,
        sessionsByMuscle: MutableMap<String, MutableSet<Long>>,
        pplSets: MutableMap<PplCategory, Double>,
        muscleGroup: String,
        sessionId: Long,
        exerciseName: String,
        weight: Double,
    ) {
        setsByMuscle[muscleGroup] = (setsByMuscle[muscleGroup] ?: 0.0) + weight
        sessionsByMuscle.getOrPut(muscleGroup) { LinkedHashSet() }.add(sessionId)
        val category = MuscleGroups.pplCategoryFor(muscleGroup, exerciseName)
        pplSets[category] = (pplSets[category] ?: 0.0) + weight
    }

    private fun resolveGroup(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return MuscleGroups.ALL.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    private fun metricComparison(current: Double, previous: Double): MetricComparison =
        MetricComparison(
            current = current,
            previous = previous,
            delta = current - previous,
            percent = PersonalRecordEngine.percentageChange(current, previous),
        )

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

        /** Barbellistics `010_add_mev_mrv.sql` varsayılanları. */
        const val DEFAULT_MEV: Int = 10
        const val DEFAULT_MRV: Int = 20

        /** Haftada en az 2 oturum hedefi (Barbellistics frekans grafiği). */
        const val OPTIMAL_FREQUENCY_PER_WEEK: Double = 2.0
        const val MAINTENANCE_FREQUENCY_PER_WEEK: Double = 1.0

        private val EMPTY_PERIOD_METRICS = PeriodMetrics(
            sessionCount = 0,
            workingSetCount = 0,
            totalReps = 0,
            totalVolumeKg = 0.0,
            activeDays = 0,
            totalEffortScore = 0,
            totalEffortLoad = 0,
            averageIntensityCr10 = 0.0,
        )
    }
}
