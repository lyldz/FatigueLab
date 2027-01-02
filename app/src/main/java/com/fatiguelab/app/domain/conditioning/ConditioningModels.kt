package com.fatiguelab.app.domain.conditioning

/** Kilitli sahip kararındaki yarış türleri; Room'da Türkçe etiket olarak saklanır. */
enum class RaceCategory(val labelTr: String) {
    POWERLIFTING("Powerlifting"),
    RUNNING("Koşu"),
    CROSSFIT("CrossFit"),
    TRIATHLON("Triatlon"),
    OTHER("Diğer"),
    ;

    companion object {
        fun fromStorage(raw: String?): RaceCategory {
            val value = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.labelTr.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true)
            } ?: OTHER
        }
    }
}

/** Yarış listesi filtresi. */
enum class RaceFilter(val labelTr: String) {
    ALL("Tümü"),
    UPCOMING("Yaklaşan"),
    COMPLETED("Tamamlanan"),
}

/** Yarış kaydının UI/domain gösterimi. */
data class RaceRecord(
    val id: Long = 0L,
    val title: String,
    val category: RaceCategory,
    val dateEpochMillis: Long,
    val location: String? = null,
    val resultText: String? = null,
    val notes: String? = null,
    val isCompleted: Boolean = false,
)

/** Races ekranının özet kartları. */
data class RacesSummary(
    val total: Int = 0,
    val upcoming: Int = 0,
    val completed: Int = 0,
)

/** Kilitli sahip kararındaki HIIT protokolleri. */
enum class HiitProtocol(val labelTr: String) {
    TABATA("Tabata"),
    EMOM("EMOM"),
    AMRAP("AMRAP"),
    INTERVAL("İnterval"),
    OTHER("Diğer"),
    ;

    companion object {
        fun fromStorage(raw: String?): HiitProtocol {
            val value = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.labelTr.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true)
            } ?: OTHER
        }
    }
}

/** HIIT oturumunun UI/domain gösterimi. */
data class HiitSession(
    val id: Long = 0L,
    val title: String,
    val protocol: HiitProtocol,
    val dateEpochMillis: Long,
    val durationSeconds: Int,
    val rounds: Int,
    val workSeconds: Int,
    val restSeconds: Int,
    val rpe: Int? = null,
    val notes: String? = null,
)

/** Mini Canvas grafiğinin tek oturum noktası. */
data class HiitChartPoint(
    val sessionId: Long,
    val dateEpochMillis: Long,
    val durationMinutes: Double?,
    val rpe: Double?,
)

/** Haftalık HIIT özeti + grafik serisi. */
data class HiitWeeklySummary(
    val weekStartEpochMillis: Long,
    val sessionCount: Int,
    val totalMinutes: Double,
    val averageRpe: Double?,
    val chart: List<HiitChartPoint> = emptyList(),
)
