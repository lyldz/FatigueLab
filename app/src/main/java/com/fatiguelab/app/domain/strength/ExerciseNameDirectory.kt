package com.fatiguelab.app.domain.strength

import com.fatiguelab.app.data.repository.ExerciseMapper
import com.fatiguelab.app.domain.engine.MuscleGroups
import com.fatiguelab.app.domain.model.Exercise
import java.util.Locale

/** Bir hareketin ekranda gösterilen Türkçe/İngilizce adı ve kas grubu. */
data class ExerciseDisplayInfo(
    val nameTr: String,
    /** Analizdeki özgün (Liftosaur) ad; hiçbir zaman yeniden adlandırılmaz. */
    val nameEn: String,
    val muscleGroup: String,
) {
    val muscleGroupTr: String
        get() = when (muscleGroup) {
            MuscleGroups.CHEST -> "Göğüs"
            MuscleGroups.BACK -> "Sırt"
            MuscleGroups.SHOULDERS -> "Omuz"
            MuscleGroups.ARMS -> "Kollar"
            MuscleGroups.LEGS -> "Bacaklar"
            MuscleGroups.CORE -> "Karın"
            else -> "Diğer"
        }
}

/**
 * openGym kataloğundan hareket adı/kas grubu çözen saf yardımcı.
 *
 * Lookup sırası: `openGymId` → `nameEn`/`nameTr` (normalize edilmiş, kanonik
 * varyant öncelikli). Katalogda bulunamazsa ad aynen Türkçe ad olarak kullanılır
 * ve kas grubu [MuscleGroups.classifyName] ile tahmin edilir.
 */
class ExerciseNameDirectory(catalog: List<Exercise>) {
    private val byId: Map<String, Exercise> = catalog.associateBy { it.id }
    private val byName: Map<String, Exercise> = LinkedHashMap<String, Exercise>().apply {
        val ordered = catalog.sortedWith(
            compareBy<Exercise> { if (it.variantOf == null) 0 else 1 }.thenBy { it.id },
        )
        for (exercise in ordered) {
            val en = key(exercise.nameEn)
            if (en.isNotEmpty()) putIfAbsent(en, exercise)
            val tr = key(exercise.nameTr)
            if (tr.isNotEmpty()) putIfAbsent(tr, exercise)
        }
    }

    fun resolve(openGymId: String?, rawName: String): Exercise? {
        val id = openGymId?.trim().orEmpty()
        if (id.isNotEmpty()) byId[id]?.let { return it }
        return byName[key(rawName)]
    }

    fun displayInfo(
        openGymId: String?,
        analysisName: String,
        originalName: String = analysisName,
    ): ExerciseDisplayInfo {
        val trimmedAnalysis = analysisName.trim().ifEmpty { originalName.trim() }
        val exercise = resolve(openGymId, trimmedAnalysis) ?: resolve(null, originalName)
        val nameTr = exercise?.displayName?.takeIf { it.isNotBlank() } ?: trimmedAnalysis
        val muscleGroup = if (exercise != null) {
            MuscleGroups.fromCatalogMuscles(
                primaryMuscles = exercise.primaryMuscles,
                secondaryMuscles = exercise.secondaryMuscles,
                fallbackExerciseName = trimmedAnalysis,
            ).primary
        } else {
            MuscleGroups.classifyName(trimmedAnalysis).primary
        }
        return ExerciseDisplayInfo(
            nameTr = nameTr,
            nameEn = trimmedAnalysis,
            muscleGroup = muscleGroup,
        )
    }

    companion object {
        fun key(raw: String): String = ExerciseMapper.normalizeExerciseName(raw)

        fun queryTokens(raw: String): List<String> =
            com.fatiguelab.app.domain.aliases.ExerciseAliases.nfc(raw)
                .trim()
                .lowercase(Locale.ROOT)
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
    }
}
