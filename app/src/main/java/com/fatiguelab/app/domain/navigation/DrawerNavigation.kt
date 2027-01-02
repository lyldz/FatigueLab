package com.fatiguelab.app.domain.navigation

/**
 * Aşama 5 gezinme iskeletinin saf (Android'siz) tanımları.
 *
 * Mobil düzen: altta dört ana sekme (`Genel Bakış`, `Antrenmanlar`,
 * `Kas Haritası`, `Gelişim`) ve yan menüde üç başlıklı 11 ekran + alt
 * bölümde `Ayarlar` / `Hakkında`. Tüm görünürlük kuralları burada saf
 * fonksiyonlar olarak tutulur; böylece JVM birim testleriyle doğrulanır.
 */

/** Aşama 7 ile gelecek, kayıt varlığına göre otomatik gizlenebilen modüller. */
enum class ModuleKey(val titleTr: String) {
    RACES("Yarışlar & Müsabakalar"),
    HIIT("HIIT"),
}

/**
 * Modül görünürlüğü tercihi. Kilitli sahip kararı (2027-01-01): `Yarışlar &
 * Müsabakalar` ve `HIIT` varsayılan olarak [AUTO] modundadır ve yalnızca kayıt
 * varsa menüde görünür; kullanıcı Ayarlar'dan her zaman gösterebilir/gizleyebilir.
 */
enum class ModuleVisibility(val labelTr: String) {
    AUTO("Otomatik"),
    SHOW("Göster"),
    HIDE("Gizle"),
    ;

    companion object {
        fun fromStorage(raw: String?): ModuleVisibility =
            entries.firstOrNull { it.name == raw?.trim() } ?: AUTO
    }
}

/** İki modül için görünürlük tercihleri. */
data class ModuleVisibilityPreferences(
    val races: ModuleVisibility = ModuleVisibility.AUTO,
    val hiit: ModuleVisibility = ModuleVisibility.AUTO,
) {
    fun preferenceFor(module: ModuleKey): ModuleVisibility = when (module) {
        ModuleKey.RACES -> races
        ModuleKey.HIIT -> hiit
    }

    fun with(module: ModuleKey, visibility: ModuleVisibility): ModuleVisibilityPreferences = when (module) {
        ModuleKey.RACES -> copy(races = visibility)
        ModuleKey.HIIT -> copy(hiit = visibility)
    }
}

/** Aşama 7 modüllerinde kayıt bulunup bulunmadığı bilgisi. */
data class ModuleRecordFlags(
    val hasRaces: Boolean = false,
    val hasHiit: Boolean = false,
) {
    fun hasRecords(module: ModuleKey): Boolean = when (module) {
        ModuleKey.RACES -> hasRaces
        ModuleKey.HIIT -> hasHiit
    }

    companion object {
        val NONE = ModuleRecordFlags()
    }
}

/** Yan menüdeki üç kategori başlığı. */
enum class DrawerCategory(val titleTr: String) {
    TRAINING("Antrenmanın"),
    STRENGTH("Kuvvet"),
    CONDITIONING("Kondisyon"),
}

/** Aşama 6/7 yer tutucu ekranlarının hangi aşamaya ait olduğu. */
enum class ScreenStage(val badgeTr: String, val stageNumber: Int) {
    STAGE_6("AŞAMA 6 • KUVVET EKRANLARI", 6),
    STAGE_7("AŞAMA 7 • KONDİSYON & YARIŞLAR", 7),
}

/** Alt çubuktaki dört ana sekme. */
enum class BottomTab(
    val titleTr: String,
    val route: String,
) {
    OVERVIEW("Genel Bakış", "overview"),
    WORKOUTS("Antrenmanlar", "workouts"),
    MUSCLE_MAP("Kas Haritası", "muscle_map"),
    PROGRESS("Gelişim", "progress"),
    ;

    /**
     * Sekmenin bağlı olduğu ekran. Döngüsel enum başlatmayı önlemek için
     * route üzerinden tek yönlü çözülür.
     */
    val screen: FatigueLabScreen
        get() = FatigueLabScreen.fromRoute(route)
            ?: error("BottomTab '$name' için ekran bulunamadı: $route")
}

/**
 * Uygulamadaki tüm navigasyon hedefleri.
 *
 * Yan menüde 3 başlık altında **11 ekran** (`category != null`), alt çubukta
 * 4 ana sekme ve bunlara ek `Ayarlar` / `Hakkında` bulunur.
 */
enum class FatigueLabScreen(
    val route: String,
    val titleTr: String,
    val category: DrawerCategory?,
    val bottomTab: BottomTab? = null,
    val module: ModuleKey? = null,
    val stage: ScreenStage? = null,
) {
    // Antrenmanın
    OVERVIEW("overview", "Genel Bakış", DrawerCategory.TRAINING, bottomTab = BottomTab.OVERVIEW),
    TRAINING_LOAD("training_load", "Antrenman Yükü", DrawerCategory.TRAINING),
    WORKOUTS("workouts", "Tüm Antrenmanlar", DrawerCategory.TRAINING, bottomTab = BottomTab.WORKOUTS),
    RACES("races", "Yarışlar & Müsabakalar", DrawerCategory.TRAINING, module = ModuleKey.RACES, stage = ScreenStage.STAGE_7),
    PERIOD_COMPARE("period_compare", "Dönem vs Dönem", DrawerCategory.TRAINING),

    // Kuvvet
    VOLUME_FREQUENCY("volume_frequency", "Hacim & Frekans", DrawerCategory.STRENGTH, stage = ScreenStage.STAGE_6),
    MUSCLE_MAP("muscle_map", "Kas Haritası", DrawerCategory.STRENGTH, bottomTab = BottomTab.MUSCLE_MAP),
    PERSONAL_RECORDS("personal_records", "Kişisel Rekorlar", DrawerCategory.STRENGTH, stage = ScreenStage.STAGE_6),
    STRENGTH_PROGRESS("strength_progress", "Kuvvet Gelişimi", DrawerCategory.STRENGTH, stage = ScreenStage.STAGE_6),
    STRENGTH_STANDARDS("strength_standards", "Kuvvet Standartları", DrawerCategory.STRENGTH, stage = ScreenStage.STAGE_6),

    // Kondisyon
    HIIT("hiit", "HIIT", DrawerCategory.CONDITIONING, module = ModuleKey.HIIT, stage = ScreenStage.STAGE_7),

    // Alt bölüm ve alt çubuk yardımcı hedefleri
    SETTINGS("settings", "Ayarlar", null),
    ABOUT("about", "Hakkında", null),
    EXERCISE_ALIASES("exercise_aliases", "Egzersiz Takma Adları", null),
    PROGRESS("progress", "Gelişim", null, bottomTab = BottomTab.PROGRESS),
    ;

    /**
     * Henüz gerçek içeriği gelmemiş Aşama 7 ekranları. Yan menüde `A7`
     * rozeti yalnızca bu ekranlarda gösterilir; Aşama 6 kuvvet ekranları
     * gerçek ekranlarla değiştirildi.
     */
    val isPlaceholder: Boolean
        get() = this == RACES || this == HIIT

    companion object {
        /** Yan menüde listelenen 11 ekran (kategori başlığı olanlar). */
        val drawerScreens: List<FatigueLabScreen> = entries.filter { it.category != null }

        /** Yan menünün alt bölümü. */
        val drawerFooterScreens: List<FatigueLabScreen> = listOf(SETTINGS, ABOUT)

        /** Gelişim sekmesindeki 4 kuvvet özet kartının hedef ekranları. */
        val progressHubStrengthScreens: List<FatigueLabScreen> = listOf(
            VOLUME_FREQUENCY,
            PERSONAL_RECORDS,
            STRENGTH_PROGRESS,
            STRENGTH_STANDARDS,
        )

        /** Gelişim sekmesindeki 2 analiz kısayolunun hedef ekranları. */
        val progressHubAnalysisScreens: List<FatigueLabScreen> = listOf(
            PERIOD_COMPARE,
            TRAINING_LOAD,
        )

        fun fromRoute(route: String?): FatigueLabScreen? =
            entries.firstOrNull { it.route == route }
    }
}

/** Yan menüde bir kategori başlığı ve görünür ekranları. */
data class DrawerSection(
    val category: DrawerCategory,
    val screens: List<FatigueLabScreen>,
)

/** Yan menünün hesaplanmış içeriği. */
data class DrawerContent(
    val sections: List<DrawerSection>,
    val footer: List<FatigueLabScreen>,
) {
    /** Menüde görünen toplam ekran sayısı (alt bölüm dahil). */
    val visibleCount: Int
        get() = sections.sumOf { it.screens.size } + footer.size
}

/**
 * Tek bir modülün görünürlüğünü çözer:
 * - [ModuleVisibility.AUTO] → yalnız [hasRecords] doğruysa görünür.
 * - [ModuleVisibility.SHOW] → her zaman görünür.
 * - [ModuleVisibility.HIDE] → her zaman gizli.
 */
fun resolveModuleVisibility(
    preference: ModuleVisibility,
    hasRecords: Boolean,
): Boolean = when (preference) {
    ModuleVisibility.AUTO -> hasRecords
    ModuleVisibility.SHOW -> true
    ModuleVisibility.HIDE -> false
}

/** Bir ekranın yan menüde görünür olup olmadığını hesaplar. */
fun isScreenVisibleInDrawer(
    screen: FatigueLabScreen,
    preferences: ModuleVisibilityPreferences,
    records: ModuleRecordFlags,
): Boolean {
    val module = screen.module ?: return true
    return resolveModuleVisibility(
        preference = preferences.preferenceFor(module),
        hasRecords = records.hasRecords(module),
    )
}

/**
 * Yan menü içeriğini hesaplar. Görünür ekranı kalmayan kategori başlığı
 * tamamen gizlenir (ör. HIIT gizliyken "Kondisyon" başlığı gösterilmez).
 */
fun buildDrawerContent(
    preferences: ModuleVisibilityPreferences = ModuleVisibilityPreferences(),
    records: ModuleRecordFlags = ModuleRecordFlags.NONE,
): DrawerContent {
    val sections = DrawerCategory.entries.mapNotNull { category ->
        val screens = FatigueLabScreen.drawerScreens.filter { screen ->
            screen.category == category &&
                isScreenVisibleInDrawer(screen, preferences, records)
        }
        if (screens.isEmpty()) null else DrawerSection(category = category, screens = screens)
    }
    return DrawerContent(
        sections = sections,
        footer = FatigueLabScreen.drawerFooterScreens,
    )
}
