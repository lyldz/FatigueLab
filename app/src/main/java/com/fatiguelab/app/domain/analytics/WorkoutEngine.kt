package com.fatiguelab.app.domain.analytics

import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import com.fatiguelab.app.domain.engine.EffortEngine
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import com.fatiguelab.app.domain.model.Exercise
import java.util.Locale
import kotlin.math.round

/** Tüm Antrenmanlar ekranının tarih filtresi. */
enum class WorkoutDateFilter(val labelTr: String, val days: Int?) {
    ALL("Tümü", null),
    DAYS_7("7 gün", 7),
    DAYS_28("28 gün", 28),
    DAYS_84("84 gün", 84),
}

/** Arama + tarih + kas filtresi. */
data class WorkoutFilter(
    val query: String = "",
    val dateFilter: WorkoutDateFilter = WorkoutDateFilter.ALL,
    val muscleGroup: String? = null,
)

/** Egzersiz adı çifti: Türkçe ana ad + özgün (Liftosaur) İngilizce ad. */
data class WorkoutExerciseName(
    val nameTr: String,
    val nameEn: String,
)

/** Oturum listesindeki tek satır özeti. */
data class WorkoutSessionSummary(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val label: String,
    val dayName: String?,
    val totalVolumeKg: Double,
    val workingSetCount: Int,
    val exerciseCount: Int,
    val muscleGroups: Set<String>,
    val effortScore: Int?,
    val effortLoad: Int?,
    val effortIntensityCr10: Double?,
    val exerciseNames: List<WorkoutExerciseName> = emptyList(),
    val notes: String? = null,
)

/** Oturum detayındaki tek set. */
data class WorkoutSetRow(
    val setOrder: Int,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?,
    val volumeKg: Double,
    val e1RmKg: Double?,
)

/**
 * Aynı egzersizin önceki oturumla kıyası.
 *
 * [volumeDeltaKg] toplam çalışma hacmi, [bestSetWeightDeltaKg] en iyi setin
 * ağırlığı, [bestSetE1RmDeltaKg] en iyi setin tahmini 1RM'i, [e1RmDeltaKg] ise
 * oturumun en yüksek e1RM'si farkıdır. Yüzdeler `previous > 0` iken gerçek
 * orandır; önceki değer 0 ise güvenli `0`/`100` kuralı uygulanır.
 */
data class ExerciseComparison(
    val previousSessionId: Long,
    val previousDateEpochMillis: Long,
    val previousVolumeKg: Double,
    val previousBestSetWeightKg: Double,
    val previousBestSetE1RmKg: Double?,
    val volumeDeltaKg: Double,
    val volumePercent: Double,
    val bestSetWeightDeltaKg: Double,
    val bestSetWeightPercent: Double,
    val bestSetE1RmDeltaKg: Double?,
    val e1RmDeltaKg: Double?,
    val e1RmPercent: Double,
)

/** Oturum detayındaki tek egzersiz (tüm setleri ve önceki kıyasıyla). */
data class WorkoutExerciseDetail(
    /** Antrenman kaydındaki özgün ad; hiçbir zaman değiştirilmez. */
    val rawName: String,
    val nameTr: String,
    /** Alt satırda küçük gösterilen orijinal İngilizce (Liftosaur) ad. */
    val nameEn: String,
    val openGymId: String?,
    val muscleGroup: String,
    val sets: List<WorkoutSetRow>,
    val totalVolumeKg: Double,
    val bestSetWeightKg: Double,
    val bestSetE1RmKg: Double?,
    val comparison: ExerciseComparison?,
)

/** Oturum detay ekranının tam modeli. */
data class WorkoutSessionDetail(
    val summary: WorkoutSessionSummary,
    val exercises: List<WorkoutExerciseDetail>,
)

/**
 * Tüm Antrenmanlar listesi ve oturum detayı için saf hesaplama motoru.
 *
 * - Arama; oturum etiketi, gün adı, notlar ve egzersizlerin özgün + Türkçe +
 *   İngilizce adlarında (NFC + küçük harf) eşleşir.
 * - Tarih filtresi UTC gün penceresine göre çalışır (7/28/84 gün).
 * - Kas filtresi, openGym kataloğu üzerinden çözülen ana/ikincil kas
 *   gruplarına bakar.
 * - Detayda her egzersiz için **önceki aynı egzersiz oturumu** bulunur;
 *   takma ad bağlantıları yalnızca eşleştirmede kullanılır, gösterilen ad
 *   özgün kalır.
 */
class WorkoutEngine(
    catalog: List<Exercise>,
    private val aliases: List<ExerciseAlias> = emptyList(),
    private val effortEngine: EffortEngine = EffortEngine(),
) {
    private val catalogById: Map<String, Exercise> = catalog.associateBy { it.id }
    private val catalogByName: Map<String, Exercise> = LinkedHashMap<String, Exercise>().apply {
        for (exercise in catalog.sortedWith(compareBy<Exercise> { if (it.variantOf == null) 0 else 1 }.thenBy { it.id })) {
            val en = normalizeName(exercise.nameEn)
            if (en.isNotEmpty()) putIfAbsent(en, exercise)
            val tr = normalizeName(exercise.nameTr)
            if (tr.isNotEmpty()) putIfAbsent(tr, exercise)
        }
    }

    /**
     * Oturumları filtreli, en yeniden eskiye sıralı özet listesine çevirir.
     */
    fun listSessions(
        sessions: List<WorkoutSessionEntity>,
        setsBySession: Map<Long, List<CompletedSetEntity>>,
        filter: WorkoutFilter = WorkoutFilter(),
        nowEpochMillis: Long = 0L,
    ): List<WorkoutSessionSummary> {
        val queryTokens = ExerciseAliases.nfc(filter.query)
            .trim()
            .lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val minDay = filter.dateFilter.days?.let { days ->
            OverviewEngine.utcDayIndex(nowEpochMillis.coerceAtLeast(0L)) - days + 1L
        }
        val effortBySession = effortEngine.scoreAll(
            sessions.map { it.toTrainingInput(setsBySession[it.id].orEmpty()) },
        ).bySessionId

        return sessions
            .asSequence()
            .filter { session ->
                minDay == null || OverviewEngine.utcDayIndex(session.dateEpochMillis) >= minDay
            }
            .mapNotNull { session ->
                val sets = setsBySession[session.id].orEmpty()
                val summary = buildSummary(session, sets, effortBySession[session.id])
                summary to sets
            }
            .filter { (summary, sets) ->
                val matchesMuscle = filter.muscleGroup.isNullOrBlank() ||
                    summary.muscleGroups.any { it.equals(filter.muscleGroup, ignoreCase = true) }
                val matchesQuery = queryTokens.isEmpty() || run {
                    val haystack = buildSearchText(summary, sets)
                    queryTokens.all { haystack.contains(it) }
                }
                matchesMuscle && matchesQuery
            }
            .map { it.first }
            .sortedWith(
                compareByDescending<WorkoutSessionSummary> { it.dateEpochMillis }
                    .thenByDescending { it.sessionId },
            )
            .toList()
    }

    /** Tek oturumun tüm egzersizlerini, setlerini ve önceki kıyasını üretir. */
    fun sessionDetail(
        session: WorkoutSessionEntity,
        sessions: List<WorkoutSessionEntity>,
        setsBySession: Map<Long, List<CompletedSetEntity>>,
    ): WorkoutSessionDetail {
        val allEfforts = effortEngine.scoreAll(
            sessions.map { it.toTrainingInput(setsBySession[it.id].orEmpty()) },
        ).bySessionId
        val sets = setsBySession[session.id].orEmpty()
        val summary = buildSummary(session, sets, allEfforts[session.id])
        val grouped = groupExercises(sets)

        // Önceki oturumlar: aynı gün daha küçük id veya daha eski tarih.
        val previousSessions = sessions
            .filter { previous ->
                previous.id != session.id &&
                    (
                        previous.dateEpochMillis < session.dateEpochMillis ||
                            (previous.dateEpochMillis == session.dateEpochMillis && previous.id < session.id)
                        )
            }
            .sortedWith(
                compareByDescending<WorkoutSessionEntity> { it.dateEpochMillis }
                    .thenByDescending { it.id },
            )
        val previousAggregates = previousSessions.associate { previous ->
            previous.id to groupExercises(setsBySession[previous.id].orEmpty())
        }

        val exerciseDetails = grouped.map { current ->
            val comparison = findPreviousAggregate(
                current = current,
                previousSessions = previousSessions,
                previousAggregates = previousAggregates,
            )?.let { (previousSession, previousAggregate) ->
                buildComparison(current, previousSession, previousAggregate)
            }
            WorkoutExerciseDetail(
                rawName = current.rawName,
                nameTr = current.nameTr,
                nameEn = current.nameEn,
                openGymId = current.openGymId,
                muscleGroup = current.muscleGroup,
                sets = current.sets.map { set ->
                    WorkoutSetRow(
                        setOrder = set.setOrder,
                        weightKg = set.weightKg,
                        reps = set.reps,
                        rpe = set.rpe,
                        volumeKg = round2(setVolume(set)),
                        e1RmKg = estimateE1Rm(set),
                    )
                },
                totalVolumeKg = current.totalVolumeKg,
                bestSetWeightKg = current.bestSetWeightKg,
                bestSetE1RmKg = current.bestSetE1RmKg,
                comparison = comparison,
            )
        }
        return WorkoutSessionDetail(
            summary = summary,
            exercises = exerciseDetails,
        )
    }

    private fun buildSummary(
        session: WorkoutSessionEntity,
        sets: List<CompletedSetEntity>,
        effort: com.fatiguelab.app.domain.engine.SessionEffort?,
    ): WorkoutSessionSummary {
        val working = sets.filter(::isWorkingSet)
        val volume = round2(working.sumOf(::setVolume))
        val names = ArrayList<WorkoutExerciseName>()
        val muscles = LinkedHashSet<String>()
        val seenExerciseKeys = HashSet<String>()
        for (set in working) {
            val key = ExerciseAliases.normalizedKey(set.exerciseName)
            val exercise = resolveCatalogExercise(set.openGymId, set.exerciseName)
            if (seenExerciseKeys.add(key)) {
                names.add(
                    WorkoutExerciseName(
                        nameTr = exercise?.displayName ?: set.exerciseName,
                        nameEn = set.exerciseName,
                    ),
                )
            }
            muscles.addAll(muscleGroupsFor(exercise, set.exerciseName))
        }
        return WorkoutSessionSummary(
            sessionId = session.id,
            dateEpochMillis = session.dateEpochMillis,
            label = session.label,
            dayName = session.dayName,
            totalVolumeKg = volume,
            workingSetCount = working.size,
            exerciseCount = seenExerciseKeys.size,
            muscleGroups = muscles,
            effortScore = effort?.score,
            effortLoad = effort?.load,
            effortIntensityCr10 = effort?.intensityCr10,
            exerciseNames = names,
            notes = session.notes,
        )
    }

    private fun buildSearchText(
        summary: WorkoutSessionSummary,
        sets: List<CompletedSetEntity>,
    ): String {
        val builder = StringBuilder()
        builder.append(summary.label).append(' ')
        summary.dayName?.let { builder.append(it).append(' ') }
        summary.notes?.let { builder.append(it).append(' ') }
        for (name in summary.exerciseNames) {
            builder.append(name.nameTr).append(' ').append(name.nameEn).append(' ')
        }
        for (set in sets) {
            builder.append(set.exerciseName).append(' ')
            resolveCatalogExercise(set.openGymId, set.exerciseName)?.let { exercise ->
                builder.append(exercise.nameEn).append(' ').append(exercise.nameTr).append(' ')
            }
        }
        return ExerciseAliases.nfc(builder.toString()).lowercase(Locale.ROOT)
    }

    private data class ExerciseAggregate(
        val rawName: String,
        val nameTr: String,
        val nameEn: String,
        val openGymId: String?,
        val muscleGroup: String,
        val sets: List<CompletedSetEntity>,
        val totalVolumeKg: Double,
        val bestSetWeightKg: Double,
        val bestSetE1RmKg: Double?,
        val analysisKey: String,
    )

    private fun groupExercises(sets: List<CompletedSetEntity>): List<ExerciseAggregate> {
        val working = sets
            .filter(::isWorkingSet)
            .sortedWith(compareBy<CompletedSetEntity> { it.setOrder }.thenBy { it.id })
        val grouped = LinkedHashMap<String, MutableList<CompletedSetEntity>>()
        for (set in working) {
            val key = ExerciseAliases.identity(set.exerciseName)
            grouped.getOrPut(key) { ArrayList() }.add(set)
        }
        return grouped.map { (_, groupSets) ->
            val first = groupSets.first()
            val catalogExercise = resolveCatalogExercise(first.openGymId, first.exerciseName)
            val bestE1Rm = groupSets.mapNotNull(::estimateE1Rm).maxOrNull()
            val bestWeightSet = groupSets.maxWithOrNull(
                compareBy<CompletedSetEntity> { it.weightKg }.thenBy { it.reps },
            )
            ExerciseAggregate(
                rawName = first.exerciseName,
                nameTr = catalogExercise?.displayName ?: first.exerciseName,
                nameEn = first.exerciseName,
                openGymId = first.openGymId ?: catalogExercise?.id,
                muscleGroup = muscleGroupsFor(catalogExercise, first.exerciseName).firstOrNull()
                    ?: MuscleGroups.OTHER,
                sets = groupSets,
                totalVolumeKg = round2(groupSets.sumOf(::setVolume)),
                bestSetWeightKg = round2(bestWeightSet?.weightKg ?: 0.0),
                bestSetE1RmKg = bestE1Rm?.let(::round2),
                analysisKey = ExerciseAliases.analysisKey(first.exerciseName, aliases),
            )
        }
    }

    private fun findPreviousAggregate(
        current: ExerciseAggregate,
        previousSessions: List<WorkoutSessionEntity>,
        previousAggregates: Map<Long, List<ExerciseAggregate>>,
    ): Pair<WorkoutSessionEntity, ExerciseAggregate>? {
        for (previousSession in previousSessions) {
            val aggregates = previousAggregates[previousSession.id].orEmpty()
            val match = aggregates.firstOrNull { it.analysisKey == current.analysisKey }
                ?: aggregates.firstOrNull { previous ->
                    val previousId = previous.openGymId
                    val currentId = current.openGymId
                    previousId != null && currentId != null && previousId == currentId
                }
            if (match != null) return previousSession to match
        }
        return null
    }

    private fun buildComparison(
        current: ExerciseAggregate,
        previousSession: WorkoutSessionEntity,
        previous: ExerciseAggregate,
    ): ExerciseComparison {
        val volumeDelta = current.totalVolumeKg - previous.totalVolumeKg
        val weightDelta = current.bestSetWeightKg - previous.bestSetWeightKg
        val e1RmDelta = if (current.bestSetE1RmKg != null && previous.bestSetE1RmKg != null) {
            current.bestSetE1RmKg - previous.bestSetE1RmKg
        } else {
            null
        }
        return ExerciseComparison(
            previousSessionId = previousSession.id,
            previousDateEpochMillis = previousSession.dateEpochMillis,
            previousVolumeKg = previous.totalVolumeKg,
            previousBestSetWeightKg = previous.bestSetWeightKg,
            previousBestSetE1RmKg = previous.bestSetE1RmKg,
            volumeDeltaKg = round2(volumeDelta),
            volumePercent = round2(
                PersonalRecordEngine.percentageChange(current.totalVolumeKg, previous.totalVolumeKg),
            ),
            bestSetWeightDeltaKg = round2(weightDelta),
            bestSetWeightPercent = round2(
                PersonalRecordEngine.percentageChange(current.bestSetWeightKg, previous.bestSetWeightKg),
            ),
            bestSetE1RmDeltaKg = e1RmDelta?.let(::round2),
            e1RmDeltaKg = e1RmDelta?.let(::round2),
            e1RmPercent = round2(
                PersonalRecordEngine.percentageChange(
                    current.bestSetE1RmKg ?: 0.0,
                    previous.bestSetE1RmKg ?: 0.0,
                ),
            ),
        )
    }

    private fun resolveCatalogExercise(openGymId: String?, rawName: String): Exercise? {
        val id = openGymId?.trim().orEmpty()
        if (id.isNotEmpty()) catalogById[id]?.let { return it }
        return catalogByName[normalizeName(rawName)]
    }

    private fun muscleGroupsFor(exercise: Exercise?, rawName: String): List<String> {
        if (exercise == null) return listOf(MuscleGroups.classifyName(rawName).primary)
        val assignment = MuscleGroups.fromCatalogMuscles(
            primaryMuscles = exercise.primaryMuscles,
            secondaryMuscles = exercise.secondaryMuscles,
            fallbackExerciseName = rawName,
        )
        return listOf(assignment.primary) + assignment.secondary
    }

    private fun estimateE1Rm(set: CompletedSetEntity): Double? {
        if (!isWorkingSet(set)) return null
        effortEngineEstimate(set)?.let { return it }
        val stored = set.estimated1RmKg
        return stored?.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun effortEngineEstimate(set: CompletedSetEntity): Double? =
        effortEngine.estimateE1RmKg(set.weightKg, set.reps, set.rpe)

    private fun isWorkingSet(set: CompletedSetEntity): Boolean {
        if (!set.weightKg.isFinite() || set.weightKg < 0.0) return false
        if (set.reps < 0) return false
        return set.reps > 0 || set.weightKg > 0.0
    }

    private fun setVolume(set: CompletedSetEntity): Double {
        if (!isWorkingSet(set)) return 0.0
        val weight = if (set.weightKg.isFinite() && set.weightKg > 0.0) set.weightKg else 0.0
        return weight * set.reps.coerceAtLeast(0)
    }

    private fun WorkoutSessionEntity.toTrainingInput(
        sets: List<CompletedSetEntity>,
    ): TrainingSessionInput = TrainingSessionInput(
        sessionId = id,
        dateEpochMillis = dateEpochMillis,
        sets = sets.map { set ->
            TrainingSetInput(
                exerciseName = set.exerciseName,
                weightKg = set.weightKg,
                reps = set.reps,
                rpe = set.rpe,
                isCompleted = true,
                timestampEpochMillis = set.timestampEpochMillis,
                setOrder = set.setOrder,
                openGymId = set.openGymId,
            )
        },
    )

    companion object {
        fun normalizeName(raw: String): String =
            ExerciseAliases.nfc(raw)
                .trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        private fun round2(value: Double): Double =
            if (!value.isFinite()) 0.0 else round(value * 100.0) / 100.0
    }
}
