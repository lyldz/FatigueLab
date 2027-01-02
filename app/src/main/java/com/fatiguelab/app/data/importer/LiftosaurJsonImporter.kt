package com.fatiguelab.app.data.importer

import androidx.room.withTransaction
import com.fatiguelab.app.data.local.CompletedSetEntity
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.WorkoutSessionEntity
import com.fatiguelab.app.data.repository.ExerciseMapper
import com.fatiguelab.app.domain.model.ProgramPosition
import com.fatiguelab.app.domain.model.WeightMath
import kotlinx.coroutines.CancellationException

/** Liftosaur JSON içe aktarma sonucu; [message] kullanıcıya gösterilecek Türkçe özettir. */
sealed interface LiftosaurImportResult {
    val message: String

    data class Success(
        val addedSessions: Int,
        val skippedDuplicates: Int,
        val addedSets: Int,
        override val message: String,
    ) : LiftosaurImportResult

    data class Failure(
        override val message: String,
    ) : LiftosaurImportResult
}

/**
 * Çevrimdışı Liftosaur JSON yedeğini Room'a içe aktarır.
 *
 * - Ayrıştırma tamamen bellek içinde tamamlanır; bozuk/boş/aşırı büyük dosyalarda
 *   veritabanına hiç yazılmaz ve mevcut veriler korunur.
 * - Yazma tek bir Room transaction'ında yapılır; beklenmedik DB hatasında geri
 *   alınır.
 * - `remoteId` tekilleştirmesi hem aynı dosya içinde hem Room'da zaten kayıtlı
 *   antrenmanlarla yapılır (`X yeni antrenman eklendi, Y mükerrer atlandı`).
 * - `program_state` tablosuna ve Tresim/Liftosaur program adlarına dokunulmaz.
 */
class LiftosaurJsonImporter(
    private val database: FatigueLabDatabase,
    private val exerciseMapper: ExerciseMapper? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val parser: LiftosaurJsonParser = LiftosaurJsonParser,
) {
    private val sessionDao = database.workoutSessionDao()
    private val setDao = database.completedSetDao()

    suspend fun importText(text: String): LiftosaurImportResult {
        val parsed = try {
            when (val result = parser.parse(text)) {
                is LiftosaurJsonParseResult.Invalid -> return LiftosaurImportResult.Failure(result.messageTr)
                is LiftosaurJsonParseResult.Parsed -> result.records
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return LiftosaurImportResult.Failure(LiftosaurJsonParser.ERR_INVALID_JSON)
        }
        return importRecords(parsed)
    }

    suspend fun importRecords(records: List<ParsedLiftosaurRecord>): LiftosaurImportResult {
        if (records.isEmpty()) {
            return LiftosaurImportResult.Failure(LiftosaurJsonParser.ERR_NO_RECORDS)
        }
        return try {
            // Eşleştirme (openGym id + manuel override sorgusu) transaction dışında.
            val mappingByExercise = HashMap<String, String?>()
            for (record in records) {
                for (exercise in record.exercises) {
                    if (mappingByExercise.containsKey(exercise.name)) continue
                    val mapping = exerciseMapper?.map(
                        liftosaurName = exercise.name,
                        muscleOverrides = exercise.muscleOverrides.takeIf { it.isNotEmpty() },
                    )
                    mappingByExercise[exercise.name] = mapping?.openGymIdOrNull
                }
            }

            val seenIds = HashSet<String>()
            var addedSessions = 0
            var skippedDuplicates = 0
            var addedSets = 0

            database.withTransaction {
                for (record in records) {
                    val remoteId = LiftosaurRecordIds.dedupeId(record)
                    if (!seenIds.add(remoteId)) {
                        skippedDuplicates++
                        continue
                    }
                    if (sessionDao.getByRemoteId(remoteId) != null) {
                        skippedDuplicates++
                        continue
                    }
                    val date = record.dateEpochMillis.takeIf { it > 0L } ?: clock()
                    val week = (record.week ?: 1).coerceAtLeast(1)
                    val day = (record.dayInWeek ?: 1).coerceAtLeast(1)
                    val phase = ProgramPosition.phaseForWeek(week)
                    val dayName = record.dayName
                    val label = ProgramPosition.formatLabel(phase, week, day, dayName)
                    val tonnage = WeightMath.round2(
                        record.exercises.sumOf { exercise ->
                            exercise.sets.sumOf { set -> set.weightKg * set.reps }
                        },
                    )
                    val sessionId = sessionDao.insert(
                        WorkoutSessionEntity(
                            remoteId = remoteId,
                            dateEpochMillis = date,
                            phase = phase,
                            week = week,
                            day = day,
                            dayName = dayName,
                            label = label,
                            totalTonnageKg = tonnage,
                            notes = null,
                            isDemoData = false,
                        ),
                    )
                    var setOrder = 0
                    val setEntities = ArrayList<CompletedSetEntity>()
                    for (exercise in record.exercises) {
                        val openGymId = mappingByExercise[exercise.name]
                        for (set in exercise.sets) {
                            if (set.isWarmup) continue
                            if (set.reps <= 0 && set.weightKg <= 0.0) continue
                            val weightKg = WeightMath.round2(set.weightKg)
                            setEntities.add(
                                CompletedSetEntity(
                                    sessionId = sessionId,
                                    exerciseName = exercise.name,
                                    openGymId = openGymId,
                                    weightKg = weightKg,
                                    reps = set.reps,
                                    rpe = set.rpe,
                                    estimated1RmKg = WeightMath.estimateOneRepMaxKg(weightKg, set.reps),
                                    timestampEpochMillis = date + setOrder * SET_SPACING_MILLIS,
                                    setOrder = setOrder,
                                ),
                            )
                            setOrder++
                        }
                    }
                    if (setEntities.isNotEmpty()) setDao.insertAll(setEntities)
                    addedSessions++
                    addedSets += setEntities.size
                }
            }
            LiftosaurImportResult.Success(
                addedSessions = addedSessions,
                skippedDuplicates = skippedDuplicates,
                addedSets = addedSets,
                message = "$addedSessions yeni antrenman eklendi, $skippedDuplicates mükerrer atlandı",
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            LiftosaurImportResult.Failure(
                "İçe aktarma sırasında bir hata oluştu; mevcut verileriniz korundu.",
            )
        }
    }

    companion object {
        private const val SET_SPACING_MILLIS = 1000L
    }
}
