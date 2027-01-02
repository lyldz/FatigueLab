package com.fatiguelab.app.domain.engine

import com.fatiguelab.app.domain.model.WeightMath
import com.fatiguelab.app.domain.model.WeightUnit
import java.util.Locale
import kotlin.math.abs

/** PR trendinin hangi karşılaştırma yöntemiyle hesaplandığı. */
enum class PrTrendBasis {
    LAST_4_WEEKS_VS_FIRST_4_WEEKS,
    SECOND_HALF_VS_FIRST_HALF,
    LAST_VS_FIRST_SESSION,
}

/** PR trend serisinde kullanılacak metrik. */
enum class PrTrendMetric {
    /** RPE/RIR düzeltmeli Epley e1RM (EffortEngine). */
    E1RM,

    /** En ağır kaldırılan ağırlık (kg). */
    MAX_WEIGHT,
}

/**
 * Kişisel rekor değerlendirmesine uygun tek bir set kaydı.
 * Isınma, assisted ve tamamlanmamış setler buraya hiç girmez.
 */
data class RecordEntry(
    val exerciseKey: String,
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?,
    val dateEpochMillis: Long,
    val dayIndex: Long,
    val sessionId: Long,
    val setOrder: Int,
    val source: TrainingSetInput,
)

data class TrendPoint(
    val dateEpochMillis: Long,
    val valueKg: Double,
)

/**
 * 52 haftalık (veya istenen pencere) PR trendi.
 * [points] mini trend serisidir; [percentage] iki noktadan az veri varsa `null`.
 */
data class PrTrend(
    val metric: PrTrendMetric,
    val windowWeeks: Int,
    val points: List<TrendPoint>,
    val percentage: Double?,
    val fromKg: Double?,
    val toKg: Double?,
    val deltaKg: Double?,
    val basis: PrTrendBasis?,
)

data class RepRecord(
    val reps: Int,
    val weightKg: Double,
    val achievedAtEpochMillis: Long,
    val sessionId: Long,
    val entry: RecordEntry,
)

/** Bir egzersizin tüm zamanların rekorları + 52 haftalık trendi. */
data class ExerciseRecords(
    val exerciseKey: String,
    val exerciseName: String,
    val bestE1RmKg: Double?,
    val bestE1RmEntry: RecordEntry?,
    val bestWeightKg: Double,
    val bestWeightEntry: RecordEntry,
    val repRecords: List<RepRecord>,
    val trend52Weeks: PrTrend?,
)

/** Yeni bir PR'ın aynı oturumdaki önceki rekoru ve kendisi. */
data class PrImprovement(
    val record: RecordEntry,
    val previous: RecordEntry,
)

/**
 * Kişisel rekor algılama motoru.
 *
 * Barbellistics `js/local-records.js` (MIT, v0.2.18) kurallarının FatigueLab
 * uyarlamasıdır:
 *
 * - Isınma (`isWarmup`), `assisted` ve tamamlanmamış (`isCompleted == false`)
 *   setler dışlanır; ağırlık/tekrar geçersiz setler sayılmaz.
 * - Ağırlık karşılaştırmalarında lb↔kg yuvarlama farkını tolere etmek için
 *   **0,005 kg** eşitlik toleransı kullanılır.
 * - Eşitlikte **ilk** ulaşılan kayıt korunur (sonraki aynı performans yeni PR
 *   sayılmaz).
 * - 52 haftalık değişim, ilk ve son oturumu değil, başlangıç ve bitişteki
 *   4 haftalık medyanları karşılaştırır (kısa pencerede yarılar, çok az
 *   oturumda ilk vs son); mini trend serisi oturum başına en iyi değerleri
 *   içerir.
 */
class PersonalRecordEngine(
    private val effortEngine: EffortEngine = EffortEngine(),
) {

    /**
     * Geçerli kayıtları toplar. [days] > 0 ise yalnızca son [days] gün;
     * [nowEpochMillis] gelecekteki kayıtları dışlar. Sonuç tarihe göre artan
     * sıralıdır (eşit tarihte giriş sırası korunur).
     */
    fun collect(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        days: Int = 0,
    ): List<RecordEntry> {
        val startEpochMillis = if (days > 0) {
            nowEpochMillis - days.toLong() * DAY_MILLIS
        } else {
            Long.MIN_VALUE
        }
        val todayIndex = utcDayIndex(nowEpochMillis)
        val result = ArrayList<RecordEntry>()

        for (session in sessions) {
            val time = session.dateEpochMillis
            if (time < startEpochMillis || time > nowEpochMillis) continue
            val day = utcDayIndex(time)
            if (day > todayIndex) continue

            for (set in session.sets) {
                if (set.exerciseName.isBlank()) continue
                if (isAssisted(set)) continue
                if (set.isWarmup || !set.isCompleted) continue
                val weight = set.weightKg
                if (!weight.isFinite() || weight <= 0.0) continue
                if (set.reps <= 0) continue
                val key = exerciseKey(set.exerciseName)
                if (key.isEmpty()) continue
                result.add(
                    RecordEntry(
                        exerciseKey = key,
                        exerciseName = set.exerciseName.trim(),
                        weightKg = weight,
                        reps = set.reps,
                        rpe = set.rpe,
                        dateEpochMillis = time,
                        dayIndex = day,
                        sessionId = session.sessionId,
                        setOrder = set.setOrder,
                        source = set,
                    ),
                )
            }
        }
        return result.sortedBy { it.dateEpochMillis }
    }

    /**
     * Belirli tekrar sayısında en ağır kaydı döndürür.
     * 0,005 kg toleransı içindeki eşitlikte ilk kayıt korunur.
     */
    fun bestForReps(records: List<RecordEntry>, reps: Int): RecordEntry? {
        var best: RecordEntry? = null
        for (record in records) {
            if (record.reps != reps) continue
            val current = best
            if (current == null || record.weightKg > current.weightKg + LOAD_TOLERANCE_KG) {
                best = record
            }
        }
        return best
    }

    /**
     * Verilen yükte (0,005 kg toleransıyla aynı yük) en çok tekrarı döndürür.
     * Tekrar eşitliğinde ilk kayıt korunur.
     */
    fun bestAtWeight(records: List<RecordEntry>, weightKg: Double): RecordEntry? {
        var best: RecordEntry? = null
        for (record in records) {
            if (!sameLoad(record.weightKg, weightKg)) continue
            val current = best
            if (current == null || record.reps > current.reps) {
                best = record
            }
        }
        return best
    }

    /** Tolerans içinde birbirine denk yüklerden ilkini tutarak artan sıralar. */
    fun loads(records: List<RecordEntry>): List<Double> {
        val result = ArrayList<Double>()
        for (record in records) {
            if (result.none { sameLoad(it, record.weightKg) }) result.add(record.weightKg)
        }
        return result.sorted()
    }

    /**
     * Kaydedilen [current] oturumun, [history] geçmişine göre ürettiği yeni PR'lar.
     * Yalnızca bugünkü (UTC) setler değerlendirilir; ilk oturumda kutlama
     * üretilmez ve `history` içinde aynı oturum kimliği varsa yok sayılır.
     */
    fun improvements(
        current: TrainingSessionInput,
        history: List<TrainingSessionInput>,
        nowEpochMillis: Long,
    ): List<PrImprovement> {
        val todayIndex = utcDayIndex(nowEpochMillis)
        val currentRecords = collect(listOf(current), nowEpochMillis)
            .filter { it.dayIndex == todayIndex }
        if (currentRecords.isEmpty()) return emptyList()

        val previousRecords = collect(history, nowEpochMillis)
            .filter { it.sessionId != current.sessionId || it.dateEpochMillis != current.dateEpochMillis }
        val currentByKey = currentRecords.groupBy { it.exerciseKey }
        val previousByKey = previousRecords.groupBy { it.exerciseKey }

        val achievements = LinkedHashMap<RecordEntry, RecordEntry>()
        for ((key, currentForKey) in currentByKey) {
            val previousForKey = previousByKey[key].orEmpty()
            val earlier = previousForKey.filter { it.dayIndex < todayIndex }
            if (earlier.isEmpty()) continue

            for (reps in currentForKey.map { it.reps }.distinct()) {
                val best = bestForReps(currentForKey, reps) ?: continue
                val prior = bestForReps(previousForKey, reps) ?: continue
                if (best.weightKg > prior.weightKg + LOAD_TOLERANCE_KG &&
                    bestForReps(earlier, reps) != null
                ) {
                    achievements[best] = prior
                }
            }

            for (load in loads(currentForKey)) {
                val best = bestAtWeight(currentForKey, load) ?: continue
                val prior = bestAtWeight(previousForKey, load) ?: continue
                if (best.reps > prior.reps &&
                    bestAtWeight(earlier, load) != null &&
                    !achievements.containsKey(best)
                ) {
                    achievements[best] = prior
                }
            }
        }
        return achievements.map { (record, previous) -> PrImprovement(record, previous) }
    }

    /**
     * Tüm oturumlardan egzersiz bazlı rekorları ve varsayılan 52 haftalık
     * trend/delta bilgisini hesaplar. Sonuç en iyi e1RM'e göre azalan sıralıdır.
     */
    fun analyze(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        trendWeeks: Int = DEFAULT_TREND_WEEKS,
        trendMetric: PrTrendMetric = PrTrendMetric.E1RM,
    ): List<ExerciseRecords> {
        val allRecords = collect(sessions, nowEpochMillis)
        if (allRecords.isEmpty()) return emptyList()

        val records = ArrayList<ExerciseRecords>()
        for ((key, group) in allRecords.groupBy { it.exerciseKey }) {
            var bestE1RmKg: Double? = null
            var bestE1RmEntry: RecordEntry? = null
            var bestWeightKg = 0.0
            var bestWeightEntry: RecordEntry? = null
            for (entry in group) {
                val value = effortEngine.estimateE1RmKg(entry.weightKg, entry.reps, entry.rpe)
                if (value != null) {
                    val current = bestE1RmKg
                    if (current == null || value > current + LOAD_TOLERANCE_KG) {
                        bestE1RmKg = value
                        bestE1RmEntry = entry
                    }
                }
                val weightCurrent = bestWeightEntry
                if (weightCurrent == null || entry.weightKg > bestWeightKg + LOAD_TOLERANCE_KG) {
                    bestWeightKg = entry.weightKg
                    bestWeightEntry = entry
                }
            }
            val weightEntry = bestWeightEntry ?: continue
            val repRecords = group.map { it.reps }.distinct().sorted().mapNotNull { reps ->
                val best = bestForReps(group, reps) ?: return@mapNotNull null
                RepRecord(
                    reps = reps,
                    weightKg = best.weightKg,
                    achievedAtEpochMillis = best.dateEpochMillis,
                    sessionId = best.sessionId,
                    entry = best,
                )
            }
            records.add(
                ExerciseRecords(
                    exerciseKey = key,
                    exerciseName = bestE1RmEntry?.exerciseName ?: weightEntry.exerciseName,
                    bestE1RmKg = bestE1RmKg,
                    bestE1RmEntry = bestE1RmEntry,
                    bestWeightKg = bestWeightKg,
                    bestWeightEntry = weightEntry,
                    repRecords = repRecords,
                    trend52Weeks = trendFor(
                        sessions = sessions,
                        exerciseName = weightEntry.exerciseName,
                        nowEpochMillis = nowEpochMillis,
                        trendWeeks = trendWeeks,
                        metric = trendMetric,
                    ),
                ),
            )
        }
        return records.sortedWith(
            compareByDescending<ExerciseRecords> { it.bestE1RmKg ?: it.bestWeightKg }
                .thenBy { it.exerciseKey },
        )
    }

    /**
     * Tek bir egzersiz için son [trendWeeks] haftalık mini trend serisi ve
     * yüzdelik değişimi üretir. Pencere içinde veri yoksa `null`; tek noktada
     * yüzde/baz `null` döner.
     */
    fun trendFor(
        sessions: List<TrainingSessionInput>,
        exerciseName: String,
        nowEpochMillis: Long,
        trendWeeks: Int = DEFAULT_TREND_WEEKS,
        metric: PrTrendMetric = PrTrendMetric.E1RM,
    ): PrTrend? {
        val key = exerciseKey(exerciseName)
        val start = if (trendWeeks > 0) {
            nowEpochMillis - trendWeeks.toLong() * 7L * DAY_MILLIS
        } else {
            Long.MIN_VALUE
        }
        val records = collect(sessions, nowEpochMillis)
            .filter { it.exerciseKey == key && it.dateEpochMillis >= start }
        if (records.isEmpty()) return null

        val bestBySession = LinkedHashMap<Long, TrendPoint>()
        for (entry in records) {
            val value = when (metric) {
                PrTrendMetric.E1RM -> effortEngine.estimateE1RmKg(entry.weightKg, entry.reps, entry.rpe)
                PrTrendMetric.MAX_WEIGHT -> entry.weightKg
            } ?: continue
            val existing = bestBySession[entry.sessionId]
            if (existing == null || value > existing.valueKg) {
                bestBySession[entry.sessionId] = TrendPoint(entry.dateEpochMillis, value)
            }
        }
        val points = bestBySession.values.sortedBy { it.dateEpochMillis }
        if (points.isEmpty()) return null
        if (points.size < 2) {
            return PrTrend(
                metric = metric,
                windowWeeks = trendWeeks,
                points = points,
                percentage = null,
                fromKg = null,
                toKg = null,
                deltaKg = null,
                basis = null,
            )
        }

        val first = points.first().dateEpochMillis
        val last = points.last().dateEpochMillis
        val trendWindowMillis = TREND_WINDOW_DAYS * DAY_MILLIS
        val early: List<TrendPoint>
        val late: List<TrendPoint>
        val basis: PrTrendBasis
        when {
            last - first >= 2 * trendWindowMillis -> {
                early = points.filter { it.dateEpochMillis < first + trendWindowMillis }
                late = points.filter { it.dateEpochMillis > last - trendWindowMillis }
                basis = PrTrendBasis.LAST_4_WEEKS_VS_FIRST_4_WEEKS
            }

            points.size >= 4 -> {
                val half = points.size / 2
                early = points.take(half)
                late = points.takeLast(half)
                basis = PrTrendBasis.SECOND_HALF_VS_FIRST_HALF
            }

            else -> {
                early = listOf(points.first())
                late = listOf(points.last())
                basis = PrTrendBasis.LAST_VS_FIRST_SESSION
            }
        }
        val from = median(early.map { it.valueKg })
        val to = median(late.map { it.valueKg })
        val percentage = if (from > 0.0) ((to - from) / from) * 100.0 else null
        return PrTrend(
            metric = metric,
            windowWeeks = trendWeeks,
            points = points,
            percentage = percentage,
            fromKg = from,
            toKg = to,
            deltaKg = to - from,
            basis = basis,
        )
    }

    /** Aynı egzersizin tüm kayıtlarından 52 haftalık trendiyle PR hesabı yapar. */
    fun computeRecords(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
    ): List<ExerciseRecords> = analyze(sessions, nowEpochMillis, trendWeeks = DEFAULT_TREND_WEEKS)

    private fun isAssisted(set: TrainingSetInput): Boolean {
        if (set.isAssisted) return true
        if (set.exerciseType?.contains("assisted", ignoreCase = true) == true) return true
        return ASSISTED_REGEX.containsMatchIn(set.exerciseName)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
    }

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

        /** lb↔kg iki ondalığa yuvarlama farkı için yük eşitliği toleransı. */
        const val LOAD_TOLERANCE_KG: Double = 0.005

        /** Varsayılan PR trend penceresi (52 hafta). */
        const val DEFAULT_TREND_WEEKS: Int = 52

        /** Trend medyan karşılaştırma penceresi (4 hafta). */
        const val TREND_WINDOW_DAYS: Int = 28

        private val ASSISTED_REGEX = Regex("""\bassisted\b|assisted""", RegexOption.IGNORE_CASE)

        fun exerciseKey(exerciseName: String): String =
            exerciseName.trim().lowercase(Locale.ROOT)

        fun sameLoad(aKg: Double, bKg: Double): Boolean =
            aKg.isFinite() && bKg.isFinite() && abs(aKg - bKg) <= LOAD_TOLERANCE_KG

        fun utcDayIndex(epochMillis: Long): Long = Math.floorDiv(epochMillis, DAY_MILLIS)

        fun kgFromPounds(pounds: Double): Double =
            WeightMath.toKg(pounds, WeightUnit.LB)

        fun poundsFromKg(kg: Double): Double = kg / WeightMath.LB_TO_KG

        fun weightInUnit(weightKg: Double, unit: WeightUnit): Double = when (unit) {
            WeightUnit.KG -> weightKg
            WeightUnit.LB -> poundsFromKg(weightKg)
        }

        fun percentageChange(current: Double, previous: Double): Double = when {
            previous > 0.0 -> ((current - previous) / previous) * 100.0
            current > 0.0 -> 100.0
            else -> 0.0
        }

    }
}
