package com.fatiguelab.app.domain.musclemap

import com.fatiguelab.app.domain.engine.FatigueEngine
import com.fatiguelab.app.domain.engine.MuscleFatigue
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.VolumeAnalyticsEngine
import com.fatiguelab.app.domain.engine.VolumeStatus
import com.fatiguelab.app.domain.model.Exercise
import java.util.Locale
import kotlin.math.max

/** Kas haritası renk modu. */
enum class MuscleColorMode(val labelTr: String) {
    /** Termal yorgunluk skalası: hazır/yeşil → turuncu → yorgun/kırmızı. */
    FATIGUE("Yorgunluk"),

    /** Haftalık efektif set yoğunluğu (MRV'ye göre normalize). */
    VOLUME("Hacim / Set"),
}

/** Kas detayındaki egzersiz kaydının kaynağı. */
enum class MuscleExerciseSource {
    /** Kullanıcının son antrenmanlarındaki setlerden. */
    RECENT_WORKOUT,

    /** openGym katalogundan öneri. */
    OPEN_GYM_CATALOG,
}

/** Seçili kası çalıştıran egzersiz (Türkçe ad + orijinal İngilizce ad). */
data class MuscleExerciseItem(
    val openGymId: String?,
    val nameTr: String,
    val nameEn: String,
    val source: MuscleExerciseSource,
    val lastPerformedEpochMillis: Long? = null,
    val workingSetCount: Int = 0,
    val isPrimary: Boolean = true,
)

/** Tek bir anatomik kas bölgesinin detay istatistikleri. */
data class MuscleRegionDetail(
    val region: MuscleRegion,
    val muscleGroup: String,
    /** 0f..1f arası yorgunluk; NaN/∞ durumunda 0f. */
    val fatigue: Float,
    /** 0f..100f arası yorgunluk yüzdesi. */
    val fatiguePercent: Float,
    /** 0f..100f arası toparlanma yüzdesi (`100 - fatiguePercent`). */
    val recoveryPercent: Float,
    val recovered: Boolean,
    val estimatedRecoveryHours: Double,
    val lastTrainedEpochMillis: Long?,
    val weeklySets: Double,
    val totalSets: Double,
    val mev: Int,
    val mrv: Int,
    val volumeStatus: VolumeStatus,
    /** 0f..1f arası haftalık set yoğunluğu (`weeklySets / mrv`). */
    val volumeDensity: Float,
    val exercises: List<MuscleExerciseItem>,
)

/** Tüm kas haritasına ait hesaplanmış veri. */
data class MuscleMapData(
    val computedAtEpochMillis: Long,
    val hasTrainingData: Boolean,
    val sessionCount: Int,
    val workingSetCount: Int,
    val mev: Int,
    val mrv: Int,
    val regions: Map<MuscleRegion, MuscleRegionDetail>,
) {
    fun detailFor(region: MuscleRegion): MuscleRegionDetail =
        regions[region] ?: emptyDetail(region, computedAtEpochMillis, mev, mrv)

    val hottestRegion: MuscleRegionDetail?
        get() = regions.values.maxByOrNull { it.fatiguePercent }

    companion object {
        fun empty(
            nowEpochMillis: Long = 0L,
            mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
            mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
        ): MuscleMapData {
            val safeMev = if (mev >= 0) mev else VolumeAnalyticsEngine.DEFAULT_MEV
            val safeMrv = if (mrv > safeMev) mrv else max(safeMev + 1, VolumeAnalyticsEngine.DEFAULT_MRV)
            return MuscleMapData(
                computedAtEpochMillis = nowEpochMillis,
                hasTrainingData = false,
                sessionCount = 0,
                workingSetCount = 0,
                mev = safeMev,
                mrv = safeMrv,
                regions = MuscleRegion.entries.associateWith { region ->
                    emptyDetail(region, nowEpochMillis, safeMev, safeMrv)
                },
            )
        }

        private fun emptyDetail(
            region: MuscleRegion,
            nowEpochMillis: Long,
            mev: Int,
            mrv: Int,
        ) = MuscleRegionDetail(
            region = region,
            muscleGroup = region.muscleGroup,
            fatigue = 0f,
            fatiguePercent = 0f,
            recoveryPercent = 100f,
            recovered = true,
            estimatedRecoveryHours = 0.0,
            lastTrainedEpochMillis = null,
            weeklySets = 0.0,
            totalSets = 0.0,
            mev = mev,
            mrv = mrv,
            volumeStatus = VolumeStatus.BELOW_MEV,
            volumeDensity = 0f,
            exercises = emptyList(),
        )
    }
}

/**
 * Kas haritası ekranının saf veri toplayıcısı.
 *
 * - Yorgunluk: [FatigueEngine] çıktısındaki kas grubu değerleri (anatomik
 *   bölge → `MuscleGroup` eşlemesi üzerinden).
 * - Hacim: [VolumeAnalyticsEngine] ile son 7 günlük (tam 1 hafta) efektif set
 *   sayısı; MEV/MRV varsayılanları 10/20.
 * - Egzersizler: son antrenman setleri + openGym kataloğu; Türkçe ad ana,
 *   İngilizce ad alt satır.
 *
 * Tüm sayısal alanlar NaN/∞ ve negatif değerlere karşı temizlenir.
 */
class MuscleMapAggregator(
    private val fatigueEngine: FatigueEngine = FatigueEngine(),
    private val volumeEngine: VolumeAnalyticsEngine = VolumeAnalyticsEngine(),
    private val maxExercisesPerRegion: Int = MAX_EXERCISES,
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        catalog: List<Exercise>,
        nowEpochMillis: Long,
        recoverySpeedMultiplier: Float = 1f,
        mev: Int = VolumeAnalyticsEngine.DEFAULT_MEV,
        mrv: Int = VolumeAnalyticsEngine.DEFAULT_MRV,
    ): MuscleMapData {
        val safeMev = if (mev >= 0) mev else VolumeAnalyticsEngine.DEFAULT_MEV
        val safeMrv = if (mrv > safeMev) mrv else max(safeMev + 1, VolumeAnalyticsEngine.DEFAULT_MRV)
        val safeMultiplier = if (recoverySpeedMultiplier.isFinite() && recoverySpeedMultiplier > 0f) {
            recoverySpeedMultiplier
        } else {
            1f
        }
        val snapshot = fatigueEngine.computeSnapshot(
            sessions = sessions,
            nowEpochMillis = nowEpochMillis,
            recoverySpeedMultiplier = safeMultiplier,
        )
        val range = rollingWeekRange(nowEpochMillis)
        val volume = volumeEngine.analyzeVolume(
            sessions = sessions,
            range = range,
            mev = safeMev,
            mrv = safeMrv,
            includeSecondary = true,
        )
        val workingSetCount = countWorkingSets(sessions, nowEpochMillis)
        val sessionCount = sessions.count { session ->
            session.sets.any { set ->
                set.isCompleted && !set.isWarmup && set.reps > 0 &&
                    effectiveTimestamp(set.timestampEpochMillis, session.dateEpochMillis) <= nowEpochMillis
            }
        }
        val exerciseIndex = ExerciseIndex(catalog)
        val recentByRegion = collectRecentExercises(sessions, exerciseIndex, nowEpochMillis)
        val regions = LinkedHashMap<MuscleRegion, MuscleRegionDetail>(MuscleRegion.entries.size)
        for (region in MuscleRegion.entries) {
            val muscle = snapshot.forMuscle(region.muscleGroup)
            val volumeStat = volume.forMuscle(region.muscleGroup)
            val fatigue = sanitizeUnit(muscle?.fatigue)
            val fatiguePercent = (fatigue * 100f).coerceIn(0f, 100f)
            val weeklySets = sanitizeNonNegative(volumeStat?.weeklySets)
            val totalSets = sanitizeNonNegative(volumeStat?.totalSets)
            val density = volumeDensity(weeklySets, safeMrv)
            val status = volumeStatusFor(weeklySets, safeMev, safeMrv)
            regions[region] = MuscleRegionDetail(
                region = region,
                muscleGroup = region.muscleGroup,
                fatigue = fatigue,
                fatiguePercent = if (fatiguePercent.isFinite()) fatiguePercent else 0f,
                recoveryPercent = (100f - fatiguePercent).coerceIn(0f, 100f),
                recovered = muscle?.recovered ?: (fatigue <= 0f),
                estimatedRecoveryHours = sanitizeNonNegative(muscle?.estimatedRecoveryHours),
                lastTrainedEpochMillis = muscle?.lastTrainedEpochMillis?.takeIf { it > 0L },
                weeklySets = weeklySets,
                totalSets = totalSets,
                mev = safeMev,
                mrv = safeMrv,
                volumeStatus = status,
                volumeDensity = density,
                exercises = buildExerciseList(
                    region = region,
                    recent = recentByRegion[region].orEmpty(),
                    exerciseIndex = exerciseIndex,
                    limit = maxExercisesPerRegion.coerceAtLeast(0),
                ),
            )
        }
        return MuscleMapData(
            computedAtEpochMillis = nowEpochMillis,
            hasTrainingData = workingSetCount > 0,
            sessionCount = sessionCount,
            workingSetCount = workingSetCount,
            mev = safeMev,
            mrv = safeMrv,
            regions = regions,
        )
    }

    private fun countWorkingSets(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
    ): Int {
        var count = 0
        for (session in sessions) {
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                if (set.reps <= 0) continue
                val timestamp = effectiveTimestamp(set.timestampEpochMillis, session.dateEpochMillis)
                if (timestamp > nowEpochMillis) continue
                count++
            }
        }
        return count
    }

    private fun collectRecentExercises(
        sessions: List<TrainingSessionInput>,
        exerciseIndex: ExerciseIndex,
        nowEpochMillis: Long,
    ): Map<MuscleRegion, List<MuscleExerciseItem>> {
        data class RecentAccumulator(
            val item: MuscleExerciseItem,
            val lastPerformedEpochMillis: Long,
            val workingSetCount: Int,
            val isPrimary: Boolean,
        )

        val accumulators = HashMap<MuscleRegion, LinkedHashMap<String, RecentAccumulator>>()
        for (session in sessions) {
            for (set in session.sets) {
                if (!set.isCompleted || set.isWarmup) continue
                val timestamp = effectiveTimestamp(set.timestampEpochMillis, session.dateEpochMillis)
                if (timestamp > nowEpochMillis) continue
                val rawName = set.exerciseName.trim()
                if (rawName.isEmpty()) continue
                val catalogExercise = exerciseIndex.find(set.openGymId, rawName)
                val matched = LinkedHashMap<MuscleRegion, Boolean>()
                if (catalogExercise != null) {
                    val primaryRegions = MuscleRegion.forCatalogMuscles(catalogExercise.primaryMuscles)
                    val secondaryRegions = MuscleRegion.forCatalogMuscles(catalogExercise.secondaryMuscles)
                    primaryRegions.forEach { matched[it] = true }
                    secondaryRegions.forEach { if (it !in matched) matched[it] = false }
                } else {
                    val group = set.muscleGroup?.trim().orEmpty()
                    if (group.isNotEmpty()) {
                        MuscleRegion.forMuscleGroup(group).forEach { matched[it] = true }
                    }
                    val secondaryGroups = set.secondaryMuscleGroups
                    secondaryGroups.map { it.trim() }.filter { it.isNotEmpty() }.forEach { secondary ->
                        MuscleRegion.forMuscleGroup(secondary).forEach { region ->
                            if (region !in matched) matched[region] = false
                        }
                    }
                }
                if (matched.isEmpty()) continue
                for ((region, isPrimary) in matched) {
                    val key = catalogExercise?.id ?: "name:${ExerciseIndex.normalizeName(rawName)}"
                    val byKey = accumulators.getOrPut(region) { LinkedHashMap() }
                    val previous = byKey[key]
                    val nameTr = catalogExercise?.displayName ?: rawName
                    val nameEn = catalogExercise?.nameEn ?: rawName
                    byKey[key] = if (previous == null) {
                        RecentAccumulator(
                            item = MuscleExerciseItem(
                                openGymId = catalogExercise?.id ?: set.openGymId,
                                nameTr = nameTr,
                                nameEn = nameEn,
                                source = MuscleExerciseSource.RECENT_WORKOUT,
                                isPrimary = isPrimary,
                            ),
                            lastPerformedEpochMillis = timestamp,
                            workingSetCount = 1,
                            isPrimary = isPrimary,
                        )
                    } else {
                        RecentAccumulator(
                            item = previous.item.copy(isPrimary = previous.isPrimary || isPrimary),
                            lastPerformedEpochMillis = max(previous.lastPerformedEpochMillis, timestamp),
                            workingSetCount = previous.workingSetCount + 1,
                            isPrimary = previous.isPrimary || isPrimary,
                        )
                    }
                }
            }
        }
        return accumulators.mapValues { (_, byKey) ->
            byKey.values
                .sortedWith(
                    compareByDescending<RecentAccumulator> { it.isPrimary }
                        .thenByDescending { it.lastPerformedEpochMillis }
                        .thenByDescending { it.workingSetCount }
                        .thenBy { it.item.nameTr.lowercase(Locale.ROOT) },
                )
                .map { accumulator ->
                    accumulator.item.copy(
                        lastPerformedEpochMillis = accumulator.lastPerformedEpochMillis,
                        workingSetCount = accumulator.workingSetCount,
                        isPrimary = accumulator.isPrimary,
                    )
                }
        }
    }

    private fun buildExerciseList(
        region: MuscleRegion,
        recent: List<MuscleExerciseItem>,
        exerciseIndex: ExerciseIndex,
        limit: Int,
    ): List<MuscleExerciseItem> {
        if (limit <= 0) return emptyList()
        val result = ArrayList<MuscleExerciseItem>(limit)
        val seenIds = HashSet<String>()
        for (item in recent) {
            if (result.size >= limit) break
            val key = item.openGymId ?: "name:${ExerciseIndex.normalizeName(item.nameEn)}"
            if (seenIds.add(key)) result.add(item)
        }
        if (result.size >= limit) return result
        for (exercise in exerciseIndex.orderedCatalog) {
            if (result.size >= limit) break
            if (!exercise.primaryMuscles.any { region in MuscleRegion.forCatalogMuscle(it) }) continue
            if (!seenIds.add(exercise.id)) continue
            result.add(
                MuscleExerciseItem(
                    openGymId = exercise.id,
                    nameTr = exercise.displayName,
                    nameEn = exercise.nameEn,
                    source = MuscleExerciseSource.OPEN_GYM_CATALOG,
                    isPrimary = true,
                ),
            )
        }
        return result
    }

    private fun effectiveTimestamp(setTimestamp: Long, sessionDate: Long): Long =
        if (setTimestamp > 0L) setTimestamp else sessionDate

    private fun sanitizeUnit(value: Float?): Float {
        if (value == null || !value.isFinite()) return 0f
        return value.coerceIn(0f, 1f)
    }

    private fun sanitizeNonNegative(value: Double?): Double {
        if (value == null || !value.isFinite()) return 0.0
        return value.coerceAtLeast(0.0)
    }

    private class ExerciseIndex(catalog: List<Exercise>) {
        val orderedCatalog: List<Exercise> = catalog.sortedWith(
            compareBy<Exercise> { if (it.variantOf == null) 0 else 1 }
                .thenBy { it.id.toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.id },
        )
        private val byId: Map<String, Exercise> = catalog.associateBy { it.id }
        private val byName: Map<String, Exercise> = LinkedHashMap<String, Exercise>().apply {
            for (exercise in orderedCatalog) {
                val en = normalizeName(exercise.nameEn)
                if (en.isNotEmpty()) putIfAbsent(en, exercise)
                val tr = normalizeName(exercise.nameTr)
                if (tr.isNotEmpty()) putIfAbsent(tr, exercise)
            }
        }

        fun find(openGymId: String?, name: String): Exercise? {
            val id = openGymId?.trim().orEmpty()
            if (id.isNotEmpty()) {
                byId[id]?.let { return it }
            }
            return byName[normalizeName(name)]
        }

        companion object {
            fun normalizeName(raw: String): String =
                raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        }
    }

    companion object {
        const val WINDOW_DAYS: Long = 7L
        const val MAX_EXERCISES: Int = 12
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

        /** Şu anı kapsayan tam 7 günlük (1 hafta) geriye dönük aralık. */
        fun rollingWeekRange(nowEpochMillis: Long): com.fatiguelab.app.domain.engine.DateRange {
            val end = nowEpochMillis.coerceAtLeast(0L)
            val start = (end - WINDOW_DAYS * DAY_MILLIS + 1L).coerceAtLeast(0L)
            return com.fatiguelab.app.domain.engine.DateRange(start, end)
        }

        /** Haftalık set yoğunluğunu MRV'ye göre 0f..1f aralığına indirger. */
        fun volumeDensity(weeklySets: Double, mrv: Int): Float {
            if (!weeklySets.isFinite() || weeklySets <= 0.0) return 0f
            if (mrv <= 0) return 0f
            return (weeklySets / mrv.toDouble()).coerceIn(0.0, 1.0).toFloat().let {
                if (it.isFinite()) it else 0f
            }
        }

        fun volumeStatusFor(weeklySets: Double, mev: Int, mrv: Int): VolumeStatus {
            if (!weeklySets.isFinite() || weeklySets <= 0.0) return VolumeStatus.BELOW_MEV
            return when {
                weeklySets < mev.toDouble() -> VolumeStatus.BELOW_MEV
                weeklySets > mrv.toDouble() -> VolumeStatus.ABOVE_MRV
                else -> VolumeStatus.OPTIMAL
            }
        }
    }
}
