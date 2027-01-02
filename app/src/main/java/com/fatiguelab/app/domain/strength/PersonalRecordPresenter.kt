package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.domain.aliases.ExerciseAlias
import com.fatiguelab.app.domain.aliases.ExerciseAliases
import com.fatiguelab.app.domain.engine.ExerciseRecords
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.engine.PersonalRecordEngine
import com.fatiguelab.app.domain.engine.PrTrend
import com.fatiguelab.app.domain.engine.PrTrendMetric
import com.fatiguelab.app.domain.engine.RecordEntry
import com.fatiguelab.app.domain.engine.RepRecord
import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.model.Exercise
import java.util.Locale

/** Kişisel Rekorlar ekranındaki tek hareket satırı. */
data class PersonalRecordItem(
    val exerciseKey: String,
    val nameTr: String,
    /** Alt satırda küçük gösterilen orijinal İngilizce (Liftosaur) ad. */
    val nameEn: String,
    val muscleGroup: String,
    val muscleGroupTr: String,
    val bestE1RmKg: Double?,
    val bestE1RmEntry: RecordEntry?,
    val bestWeightKg: Double,
    val bestWeightEntry: RecordEntry,
    val repRecords: List<RepRecord>,
    val trend52Weeks: PrTrend?,
    /** 52 haftalık trend yüzdesi; yeterli veri yoksa `null`. */
    val deltaPercent: Double?,
    val deltaKg: Double?,
    /** Mini sparkline için trend noktası değerleri (kg). */
    val trendValues: List<Double>,
)

/** Kişisel Rekorlar ekranının hesaplanmış verisi. */
data class PersonalRecordsData(
    val items: List<PersonalRecordItem>,
    val availableMuscles: List<String> = MuscleGroups.ALL,
)

/**
 * Kişisel Rekorlar ekranının saf sunum motoru.
 *
 * - Takma adlar yalnızca analiz kopyasına uygulanır
 *   ([ExerciseAliases.applyToSessions]); antrenman kayıtları ve özgün adlar
 *   asla değiştirilmez.
 * - 52 haftalık değişim/trend [PersonalRecordEngine] tarafından hesaplanır.
 * - Türkçe ad openGym kataloğundan çözülür; altında orijinal İngilizce ad
 *   ([ExerciseDisplayInfo.nameEn]) saklanır.
 */
class PersonalRecordPresenter(
    private val recordEngine: PersonalRecordEngine = PersonalRecordEngine(),
) {

    fun build(
        sessions: List<TrainingSessionInput>,
        nowEpochMillis: Long,
        catalog: List<Exercise> = emptyList(),
        aliases: List<ExerciseAlias> = emptyList(),
        trendWeeks: Int = PersonalRecordEngine.DEFAULT_TREND_WEEKS,
    ): PersonalRecordsData {
        val directory = ExerciseNameDirectory(catalog)
        val analysisSessions = ExerciseAliases.applyToSessions(sessions, aliases)
        val displayByKey = displayInfoByKey(
            sessions = sessions,
            aliases = aliases,
            directory = directory,
        )
        val parsed = recordEngine.analyze(
            sessions = analysisSessions,
            nowEpochMillis = nowEpochMillis,
            trendWeeks = trendWeeks,
            trendMetric = PrTrendMetric.E1RM,
        )
        val items = parsed.map { records ->
            val info = displayByKey[records.exerciseKey]
                ?: directory.displayInfo(
                    openGymId = null,
                    analysisName = records.exerciseName,
                )
            itemFrom(
                records = records,
                info = info,
            )
        }
        val muscles = MuscleGroups.ALL.filter { group ->
            items.any { it.muscleGroup == group }
        }.let { present ->
            if (present.isEmpty()) MuscleGroups.ALL else present
        }
        return PersonalRecordsData(items = items, availableMuscles = muscles)
    }

    private fun displayInfoByKey(
        sessions: List<TrainingSessionInput>,
        aliases: List<ExerciseAlias>,
        directory: ExerciseNameDirectory,
    ): Map<String, ExerciseDisplayInfo> {
        val result = LinkedHashMap<String, ExerciseDisplayInfo>()
        for (session in sessions) {
            for (set in session.sets) {
                val raw = set.exerciseName.trim()
                if (raw.isEmpty()) continue
                val analysisName = ExerciseAliases.resolveForAnalysis(raw, aliases).trim()
                val key = PersonalRecordEngine.exerciseKey(analysisName)
                if (key.isEmpty() || result.containsKey(key)) continue
                result[key] = directory.displayInfo(
                    openGymId = set.openGymId,
                    analysisName = analysisName,
                    originalName = raw,
                )
            }
        }
        return result
    }

    private fun itemFrom(
        records: ExerciseRecords,
        info: ExerciseDisplayInfo,
    ): PersonalRecordItem {
        val trend = records.trend52Weeks
        return PersonalRecordItem(
            exerciseKey = records.exerciseKey,
            nameTr = info.nameTr,
            nameEn = records.exerciseName,
            muscleGroup = info.muscleGroup,
            muscleGroupTr = info.muscleGroupTr,
            bestE1RmKg = records.bestE1RmKg,
            bestE1RmEntry = records.bestE1RmEntry,
            bestWeightKg = records.bestWeightKg,
            bestWeightEntry = records.bestWeightEntry,
            repRecords = records.repRecords,
            trend52Weeks = trend,
            deltaPercent = trend?.percentage?.takeIf { it.isFinite() },
            deltaKg = trend?.deltaKg?.takeIf { it.isFinite() },
            trendValues = trend?.points?.map { it.valueKg }?.filter { it.isFinite() }.orEmpty(),
        )
    }

    fun filter(
        items: List<PersonalRecordItem>,
        query: String,
        muscleGroup: String?,
    ): List<PersonalRecordItem> {
        val tokens = ExerciseNameDirectory.queryTokens(query)
        return items.filter { item ->
            val matchesMuscle = muscleGroup.isNullOrBlank() ||
                item.muscleGroup.equals(muscleGroup, ignoreCase = true)
            if (!matchesMuscle) return@filter false
            if (tokens.isEmpty()) return@filter true
            val haystack = ExerciseAliases.nfc(
                "${item.nameTr} ${item.nameEn} ${item.muscleGroupTr}",
            ).lowercase(Locale.ROOT)
            tokens.all { haystack.contains(it) }
        }
    }
}
