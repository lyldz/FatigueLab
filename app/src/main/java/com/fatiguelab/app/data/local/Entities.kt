package com.fatiguelab.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * openGym kataloğundaki egzersizler. İlk açılışta
 * `assets/opengym_exercises.json` dosyasından [CatalogSeeder] ile doldurulur.
 */
@Entity(
    tableName = "exercises",
    indices = [
        Index(value = ["nameEn"]),
        Index(value = ["nameTr"]),
        Index(value = ["bodyPart"]),
    ],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val nameEn: String,
    val nameTr: String,
    val bodyPart: String,
    val equipment: String,
    val category: String,
    val primaryMuscles: List<String>,
    val secondaryMuscles: List<String>,
    val instructionsTr: List<String>,
    /** openGym female/male çizim varyantıysa temel egzersizin kimliği. */
    val variantOf: String? = null,
)

/**
 * Aktif programın tek satırlık durumu (tekillik [SINGLETON_ID] ile garanti edilir).
 * `rawLabel` örnek: `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"`.
 */
@Entity(tableName = "program_state")
data class ProgramStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val activeProgramName: String,
    val phase: Int,
    val week: Int,
    val day: Int,
    val rawLabel: String,
    val lastSyncEpochMillis: Long,
    val isDemoData: Boolean,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/** Tamamlanmış bir antrenman oturumu. */
@Entity(
    tableName = "workout_sessions",
    indices = [
        Index(value = ["remoteId"], unique = true),
        Index(value = ["dateEpochMillis"]),
        Index(value = ["isDemoData"]),
    ],
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** Liftosaur geçmiş kaydı kimliği; demo/yerel kayıtlarda null olabilir. */
    val remoteId: String? = null,
    val dateEpochMillis: Long,
    val phase: Int,
    val week: Int,
    val day: Int,
    val dayName: String?,
    /** Ham etiket: `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"`. */
    val label: String,
    val totalTonnageKg: Double,
    val notes: String? = null,
    val isDemoData: Boolean = false,
)

/** Bir oturuma ait tamamlanmış set; oturum silinince cascade ile silinir. */
@Entity(
    tableName = "completed_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["exerciseName"]),
        Index(value = ["openGymId"]),
        Index(value = ["timestampEpochMillis"]),
    ],
)
data class CompletedSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val exerciseName: String,
    val openGymId: String?,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?,
    val estimated1RmKg: Double?,
    val timestampEpochMillis: Long,
    val setOrder: Int,
)

/**
 * Kullanıcının belirli bir Liftosaur egzersiz adı için manuel openGym eşleştirmesi.
 * [liftosaurName] normalize edilmiş (küçük harf, tek boşluk) anahtardır.
 */
@Entity(tableName = "exercise_mapping_overrides")
data class ExerciseMappingOverrideEntity(
    @PrimaryKey val liftosaurName: String,
    val originalLiftosaurName: String,
    val openGymId: String,
    val updatedAtEpochMillis: Long,
)
