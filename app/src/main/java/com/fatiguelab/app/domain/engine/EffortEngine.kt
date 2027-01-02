package com.fatiguelab.app.domain.engine

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt

/** Oturum eforunun kaynağı. */
enum class EffortSource {
    /** Kullanıcının tüm oturum için verdiği CR-10 puanı. */
    RATED,

    /** Set RPE'leri veya önceki e1RM referansından ölçülen efor. */
    MEASURED,

    /** Güvenli varsayılan / kaba tahmin. */
    ROUGH,
}

/** Oturum efor modelinde kullanılan kanıt türü. */
enum class EffortEvidence {
    SETS,
    ROUGH,
}

enum class EffortDurationSource {
    RECORDED,
    ESTIMATED_FROM_SETS,
}

/** Efor hesabında kullanıcıya gösterilebilecek tek bir girdi/ipucu. */
data class EffortInputFactor(
    val label: String,
    val value: String,
    val note: String = "",
)

/**
 * Tek bir oturumun Foster CR-10 efor sonucu.
 *
 * - [intensityCr10]: 0..10 arası oturum zorluk derecesi.
 * - [score]: 0..100 arası efor skoru (`intensityCr10 * 10`).
 * - [load]: Foster oturum yükü = `round(dakika × intensityCr10)`; süre yoksa `null`.
 */
data class SessionEffort(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val intensityCr10: Double,
    val score: Int,
    val load: Int?,
    val minutes: Double?,
    val durationSource: EffortDurationSource?,
    val source: EffortSource,
    val evidence: EffortEvidence,
    val modelIntensityCr10: Double,
    val uncalibratedIntensityCr10: Double,
    val inputs: List<EffortInputFactor> = emptyList(),
)

/** Bir egzersizin belirli bir oturumdaki en iyi e1RM noktası. */
data class E1RmPoint(
    val dateEpochMillis: Long,
    val valueKg: Double,
)

data class EffortAnalysis(
    val results: List<SessionEffort>,
    val bySessionId: Map<Long, SessionEffort>,
    val e1rmHistory: Map<String, List<E1RmPoint>>,
)

/**
 * Foster CR-10 oturum eforu ve RPE/RIR düzeltmeli Epley e1RM motoru.
 *
 * Barbellistics `js/local-effort.js` (MIT, v0.2.18) mantığının FatigueLab
 * domain modeline uyarlamasıdır:
 *
 * - **Set e1RM:** `weight × (1 + (reps + RIR) / 30)`; RPE varsa `RIR = 10 - RPE`,
 *   yoksa varsayılan 2 RIR. 12 tekrar üstü setler e1RM hesabına girmez.
 * - **Referans penceresi:** RPE'siz setlerin RIR tahmininde yalnızca son
 *   **180 gün** içindeki aynı egzersizin geçmiş e1RM'leri kullanılır.
 * - **Oturum eforu:** Set RPE'leri (veya e1RM referansından çıkarılan RIR)
 *   "en sert setlerin yarısı" ve "sert set sayısı" ile CR-10'a çevrilir;
 *   yeterli ölçüm yoksa veya hiç set yoksa güvenli kaba tahmine düşülür.
 * - **Süre:** Kayıtlı süre varsa kullanılır; yoksa set başına 2,5 dakika
 *   (`MINUTES_PER_SET`) ile tahmin edilir.
 * - Kullanıcı tüm oturum için CR-10 puanı verdiyse ([TrainingSessionInput.sessionRpe])
 *   hesaplanan model yerine bu puan kullanılır (`source = RATED`).
 */
class EffortEngine {

    /**
     * RPE/RIR düzeltmeli Epley e1RM'i (kg) döndürür.
     *
     * @param rpe 1..10 arası set RPE'si; `null` veya aralık dışıysa 2 RIR varsayılır.
     * @return ağırlık/tekrar geçersizse veya tekrar 12'den büyükse `null`.
     */
    fun estimateE1RmKg(weightKg: Double, reps: Int, rpe: Double? = null): Double? {
        if (!weightKg.isFinite() || weightKg <= 0.0) return null
        if (reps < 1 || reps > MAX_E1RM_REPS) return null
        val reserve = reserveFor(rpe)
        return round2(weightKg * (1.0 + (reps + reserve) / 30.0))
    }

    /** Set RPE'sinden rezerv tekrar (RIR) sayısı; geçersiz RPE'de varsayılan 2 RIR. */
    fun reserveFor(rpe: Double?): Double {
        val valid = validRpe(rpe)
        return if (valid != null) 10.0 - valid else ASSUMED_RIR
    }

    /** 1..10 aralığındaki geçerli RPE'yi döndürür; değilse `null`. */
    fun validRpe(rpe: Double?): Double? =
        rpe?.takeIf { it.isFinite() && it >= 1.0 && it <= 10.0 }

    /**
     * Tüm oturumlardan egzersiz bazlı e1RM geçmişi üretir.
     * Anahtar normalize egzersiz adıdır (küçük harf, kırpılmış); her oturumdan
     * en iyi çalışma seti alınır ve zaman sırasına göre sıralanır.
     */
    fun e1rmHistory(sessions: List<TrainingSessionInput>): Map<String, List<E1RmPoint>> {
        val history = LinkedHashMap<String, MutableList<E1RmPoint>>()
        for (session in sessions) {
            val bestByExercise = LinkedHashMap<String, Double>()
            for (set in session.sets) {
                if (!isWorkingSet(set)) continue
                val key = exerciseKey(set.exerciseName)
                if (key.isEmpty()) continue
                val value = estimateE1RmKg(set.weightKg, set.reps, set.rpe) ?: continue
                if (value > (bestByExercise[key] ?: 0.0)) bestByExercise[key] = value
            }
            for ((key, value) in bestByExercise) {
                history.getOrPut(key) { ArrayList() }
                    .add(E1RmPoint(session.dateEpochMillis, value))
            }
        }
        for (points in history.values) points.sortBy { it.dateEpochMillis }
        return history
    }

    /**
     * [atEpochMillis] anından önceki son 180 gün içindeki en iyi e1RM'i döndürür.
     * Geçmiş yoksa `0.0`. Aynı zamandaki (veya sonraki) noktalar referans sayılmaz.
     */
    fun priorBest(
        history: Map<String, List<E1RmPoint>>,
        exerciseKey: String,
        atEpochMillis: Long,
    ): Double {
        val cutoff = atEpochMillis - E1RM_WINDOW_DAYS * DAY_MILLIS
        var best = 0.0
        for (entry in history[exerciseKey].orEmpty()) {
            if (entry.dateEpochMillis < atEpochMillis && entry.dateEpochMillis >= cutoff) {
                best = max(best, entry.valueKg)
            }
        }
        return best
    }

    /**
     * Tüm oturumları tek geçişte puanlar. e1RM geçmişi tüm oturumlardan bir kez
     * kurulur; böylece bir oturumun RPE'siz setleri önceki oturumların e1RM'ine
     * göre yorumlanabilir.
     */
    fun scoreAll(sessions: List<TrainingSessionInput>): EffortAnalysis {
        val history = e1rmHistory(sessions)
        val results = sessions.map { scoreSession(it, history) }
        return EffortAnalysis(
            results = results,
            bySessionId = results.associateBy { it.sessionId },
            e1rmHistory = history,
        )
    }

    /** Tek bir oturumu verilen e1RM geçmişiyle puanlar. */
    fun scoreSession(
        session: TrainingSessionInput,
        history: Map<String, List<E1RmPoint>> = emptyMap(),
    ): SessionEffort {
        val rated = validSessionRating(session.sessionRpe)
        val recordedMinutes = recordedMinutes(session)
        val workingSets = session.sets.filter(::isWorkingSet)
        val total = workingSets.size

        if (total == 0) {
            return scoreRoughWithoutSets(session, rated, recordedMinutes)
        }

        val sessionBest = HashMap<String, Double>()
        for (set in workingSets) {
            val key = exerciseKey(set.exerciseName)
            val value = estimateE1RmKg(set.weightKg, set.reps, set.rpe) ?: continue
            if (key.isNotEmpty() && value > (sessionBest[key] ?: 0.0)) sessionBest[key] = value
        }

        val efforts = ArrayList<Double>(total)
        var logged = 0
        var inferred = 0
        for (set in workingSets) {
            val rpe = validRpe(set.rpe)
            if (rpe != null) {
                efforts.add(rpe)
                logged++
                continue
            }
            val key = exerciseKey(set.exerciseName)
            val weight = set.weightKg
            val reps = set.reps
            if (!weight.isFinite() || weight <= 0.0 || reps < 1) continue
            val prior = priorBest(history, key, session.dateEpochMillis)
            if (prior <= 0.0) continue // İlk oturumda referans yok.
            val reference = max(prior, sessionBest[key] ?: 0.0)
            val repsInReserve = max(0.0, 30.0 * (reference / weight - 1.0) - reps)
            efforts.add(clamp(10.0 - repsInReserve, 4.0, 10.0))
            inferred++
        }

        val measured = efforts.size
        val minutes = recordedMinutes ?: (total * MINUTES_PER_SET)
        val durationSource = if (recordedMinutes != null) {
            EffortDurationSource.RECORDED
        } else {
            EffortDurationSource.ESTIMATED_FROM_SETS
        }

        // Ölçüm yoksa veya kısmi resim yeterince güvenilir değilse (3'ten az ölçüm
        // ya da oturumun üçte birinden azı) kaba tahmine düş.
        val partialAndUnreliable = measured < total &&
            (measured < MIN_PARTIAL_MEASURED_SETS || measured.toDouble() / total < MIN_MEASURED_FRACTION)
        if (measured == 0 || partialAndUnreliable) {
            val intensity = liftingIntensity(ROUGH_SET_EFFORT, total.toDouble())
            val note = if (measured > 0) {
                "$measured with a known effort, too few to measure"
            } else {
                "no set had a known effort"
            }
            return finalize(
                session = session,
                rated = rated,
                modelIntensity = intensity,
                evidence = EffortEvidence.ROUGH,
                minutes = minutes,
                durationSource = durationSource,
                inputs = listOf(
                    EffortInputFactor("Working sets", total.toString(), note),
                    EffortInputFactor("Assumed set effort", "7.5 / 10", "typical working set"),
                ),
            )
        }

        val sorted = efforts.sortedDescending()
        val topCount = ceil(sorted.size / 2.0).toInt().coerceAtLeast(1)
        val hardHalf = sorted.take(topCount).average()
        val hardSets = efforts.count { it >= HARD_SET_RPE } * (total.toDouble() / measured)
        val intensity = liftingIntensity(hardHalf, hardSets)
        val rpeNote = when {
            logged > 0 && inferred > 0 -> "$logged logged RPE, $inferred from your e1RM"
            logged > 0 -> "from logged set RPE"
            else -> "reps left vs your e1RM (unrated sets assumed ~2 in reserve)"
        }
        val inputs = listOf(
            EffortInputFactor("Hardest half of sets", "${round1(hardHalf)} / 10", rpeNote),
            EffortInputFactor("Hard sets", round(hardSets).toInt().toString(), "RPE 7 or harder"),
            EffortInputFactor(
                "Sets measured",
                "$measured of $total",
                if (measured < total) "others have no reference yet" else "all sets",
            ),
        )
        return finalize(
            session = session,
            rated = rated,
            modelIntensity = intensity,
            evidence = EffortEvidence.SETS,
            minutes = minutes,
            durationSource = durationSource,
            inputs = inputs,
        )
    }

    /**
     * Barbellistics `liftingIntensity`: sert setlerin yarısının ortalama RPE'si
     * + sert set sayısının 8'e göre log2 düzeltmesi (8 set nötr).
     */
    fun liftingIntensity(hardHalf: Double, hardSets: Double): Double {
        val setsTerm = clamp(log2(max(hardSets, 1.0) / 8.0), -1.0, 1.5)
        return clamp(0.8 * hardHalf + 0.8 * setsTerm, 0.0, 10.0)
    }

    /** Süre düzeltmesi: 60 dakika nötr, 30 dk −0.5, 120 dk +0.5, üst sınır +1. */
    fun durationAdjustment(minutes: Double?): Double {
        if (minutes == null || !minutes.isFinite() || minutes <= 0.0) return 0.0
        return clamp(0.5 * log2(minutes / 60.0), -0.5, 1.0)
    }

    /** Foster oturum yükü: `round(dakika × CR-10 yoğunluk)`. */
    fun fosterLoad(intensityCr10: Double, minutes: Double): Int {
        if (!intensityCr10.isFinite() || !minutes.isFinite() || minutes <= 0.0) return 0
        return round(clamp(intensityCr10, 0.0, 10.0) * minutes).toInt()
    }

    private fun scoreRoughWithoutSets(
        session: TrainingSessionInput,
        rated: Double?,
        recordedMinutes: Double?,
    ): SessionEffort {
        val adjustment = durationAdjustment(recordedMinutes)
        val model = clamp(STRENGTH_PRIOR + adjustment, 0.0, 10.0)
        val inputs = buildList {
            add(EffortInputFactor("Typical effort", "${round1(STRENGTH_PRIOR)} / 10", "for strength sessions"))
            if (recordedMinutes != null && adjustment != 0.0) {
                val sign = if (adjustment > 0.0) "+" else ""
                add(
                    EffortInputFactor(
                        "Duration",
                        "${round(recordedMinutes).toInt()} min",
                        "$sign${round1(adjustment)} for length",
                    ),
                )
            }
        }
        return finalize(
            session = session,
            rated = rated,
            modelIntensity = model,
            evidence = EffortEvidence.ROUGH,
            minutes = recordedMinutes,
            durationSource = recordedMinutes?.let { EffortDurationSource.RECORDED },
            inputs = inputs,
        )
    }

    private fun finalize(
        session: TrainingSessionInput,
        rated: Double?,
        modelIntensity: Double,
        evidence: EffortEvidence,
        minutes: Double?,
        durationSource: EffortDurationSource?,
        inputs: List<EffortInputFactor>,
    ): SessionEffort {
        val modelled = clamp(modelIntensity, 0.0, 10.0)
        val intensity = if (rated != null) rated else round1(modelled)
        val source = when {
            rated != null -> EffortSource.RATED
            evidence == EffortEvidence.ROUGH -> EffortSource.ROUGH
            else -> EffortSource.MEASURED
        }
        val score = (intensity * 10.0).roundToInt()
        val load = minutes?.takeIf { it > 0.0 }?.let { round(it * intensity).toInt() }
        return SessionEffort(
            sessionId = session.sessionId,
            dateEpochMillis = session.dateEpochMillis,
            intensityCr10 = intensity,
            score = score,
            load = load,
            minutes = minutes,
            durationSource = durationSource,
            source = source,
            evidence = evidence,
            modelIntensityCr10 = round1(modelled),
            uncalibratedIntensityCr10 = round1(modelIntensity),
            inputs = inputs,
        )
    }

    private fun validSessionRating(rating: Double?): Double? =
        rating?.takeIf { it.isFinite() && it >= 0.0 && it <= 10.0 }?.let { round1(it) }

    private fun recordedMinutes(session: TrainingSessionInput): Double? =
        session.durationSeconds
            ?.takeIf { it > 0L }
            ?.let { it / 60.0 }

    companion object {
        const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

        /** e1RM referans penceresi (gün). */
        const val E1RM_WINDOW_DAYS: Long = 180L

        /** Rep-max formüllerinin güvenilirliğini yitirdiği tekrar üst sınırı. */
        const val MAX_E1RM_REPS: Int = 12

        /** Kayıtlı süre yoksa set başına tahmini dakika. */
        const val MINUTES_PER_SET: Double = 2.5

        /** RPE'siz çalışma setlerinde varsayılan rezerv tekrar. */
        const val ASSUMED_RIR: Double = 2.0

        /** Kısmi ölçümün güvenilir sayılması için gereken en az set sayısı. */
        const val MIN_PARTIAL_MEASURED_SETS: Int = 3

        /** Kısmi ölçümün güvenilir sayılması için gereken en az oran. */
        const val MIN_MEASURED_FRACTION: Double = 1.0 / 3.0

        private const val STRENGTH_PRIOR = 6.0
        private const val ROUGH_SET_EFFORT = 7.5
        private const val HARD_SET_RPE = 7.0

        fun exerciseKey(exerciseName: String): String =
            exerciseName.trim().lowercase(Locale.ROOT)

        fun isWorkingSet(set: TrainingSetInput): Boolean =
            set.isCompleted && !set.isWarmup

        fun clamp(value: Double, min: Double, max: Double): Double =
            value.coerceIn(min, max)

        fun round1(value: Double): Double = round(value * 10.0) / 10.0

        fun round2(value: Double): Double = round(value * 100.0) / 100.0

        private fun log2(value: Double): Double = ln(value) / ln(2.0)
    }
}
