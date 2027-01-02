package com.fatiguelab.app.data.local

import android.content.Context
import androidx.room.withTransaction

/**
 * İlk açılışta `assets/opengym_exercises.json` kataloğunu Room veritabanına
 * yazan yardımcı sınıf.
 *
 * - İdempotenttir: katalog doluysa hiçbir şey yapmaz; tekrar çağrılması
 *   kopya kayıt üretmez.
 * - Tüm seed işlemi tek bir transaction içinde, parçalı (batch) insert ile
 *   yapılır; yarıda kalan bir yazım veritabanını bozuk bırakmaz.
 */
class CatalogSeeder(
    private val database: FatigueLabDatabase,
    private val assetReader: suspend () -> String,
) {
    /**
     * Katalog boşsa asset'i ayrıştırıp yazar.
     *
     * @return Yeni eklenen kayıt sayısı; zaten doluysa `0`.
     */
    suspend fun seedIfNeeded(): Int {
        val dao = database.exerciseDao()
        if (dao.count() > 0) return 0

        val exercises = OpenGymCatalogParser.parseExercises(assetReader())
        if (exercises.isEmpty()) return 0

        var inserted = 0
        database.withTransaction {
            // Transaction içinde tekrar kontrol: eşzamanlı iki çağrıda kopya olmasın.
            if (dao.count() == 0) {
                exercises.chunked(BATCH_SIZE).forEach { chunk ->
                    dao.insertAllIgnore(chunk)
                }
                inserted = dao.count()
            }
        }
        return inserted
    }

    companion object {
        const val ASSET_NAME = "opengym_exercises.json"
        const val BATCH_SIZE = 500

        fun fromContext(context: Context, database: FatigueLabDatabase): CatalogSeeder =
            CatalogSeeder(database) {
                val appContext = context.applicationContext
                appContext.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
    }
}
