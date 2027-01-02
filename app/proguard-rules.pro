# FatigueLab — R8 / ProGuard kuralları
#
# Aşama 8: Room, kotlinx.serialization, Ktor/OkHttp, WorkManager, Glance
# widget'ı ve JSON varlık veri sınıfları için keep kuralları. Release
# imzalama anahtarı/keystore bu depoda yer almaz; yalnızca küçültme ve lint
# doğrulaması yapılır.

# Kotlin metadata, coroutines ve anotasyonlar
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-dontwarn kotlinx.coroutines.**

# kotlinx.serialization: @Serializable sınıfların üretilen serializer'larını koru
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn kotlinx.serialization.**

# Ktor Client / OkHttp
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keepclassmembers class io.ktor.** { volatile <fields>; }
-keep class io.ktor.client.engine.okhttp.** { *; }

# Room: @Database, @Entity, @Dao ve migration sınıfları
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * extends androidx.room.migration.Migration { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    abstract ** getOpenHelper();
    ** getOpenHelper();
}
-keep class com.fatiguelab.app.data.local.** { *; }
-dontwarn androidx.room.paging.**

# DataStore Preferences
-dontwarn androidx.datastore.**

# WorkManager: periyodik/tek seferlik yorgunluk senkronizasyon işçisi
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.fatiguelab.app.worker.FatigueSyncWorker { *; }
-keep class com.fatiguelab.app.worker.** { *; }

# Glance ana ekran widget'ı: receiver, widget ve action trampoline sınıfları
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class com.fatiguelab.app.widget.FatigueWidget { *; }
-keep class com.fatiguelab.app.widget.FatigueWidgetReceiver { *; }
-keep class com.fatiguelab.app.widget.** { *; }
-keep class androidx.glance.appwidget.action.** { *; }
-dontwarn androidx.glance.**

# Uygulama içi güncelleyici (GitHub Releases denetimi, APK indirme/doğrulama)
# kotlinx.serialization JsonElement ile çalışır; olası yansıma tabanlı çağrılara karşı koru.
-keep class com.fatiguelab.app.data.update.** { *; }

# JSON varlık / serileştirme DTO'ları:
# - assets/opengym_exercises.json (OpenGymCatalogDto, OpenGymExerciseDto,
#   OpenGymCatalogMetaDto)
# - assets/exercise_map.json (ExerciseMapDto)
# - assets/muscle_map_paths.json (MuscleMapPathsDto, MuscleViewAsset,
#   MusclePathAsset, MuscleMapMeta)
# - assets/strength_standards.json (StrengthStandardsAsset,
#   StrengthStandardsMetaDto)
# - data/remote/LiftosaurDtos.kt (Liftosaur REST API yanıt DTO'ları)
# - data/importer/LiftosaurJsonParser.kt (ParsedLiftosaurSet/Exercise/Record)
# - data/cache/FatigueSnapshotStore.kt (FatigueWidgetSnapshot DTO'ları)
-keep class com.fatiguelab.app.data.local.OpenGymCatalogDto { *; }
-keep class com.fatiguelab.app.data.local.OpenGymCatalogMetaDto { *; }
-keep class com.fatiguelab.app.data.local.OpenGymExerciseDto { *; }
-keep class com.fatiguelab.app.data.repository.ExerciseMapDto { *; }
-keep class com.fatiguelab.app.domain.musclemap.MuscleMapPathsDto { *; }
-keep class com.fatiguelab.app.domain.musclemap.MuscleMapMeta { *; }
-keep class com.fatiguelab.app.domain.musclemap.MuscleViewAsset { *; }
-keep class com.fatiguelab.app.domain.musclemap.MusclePathAsset { *; }
-keep class com.fatiguelab.app.domain.engine.StrengthStandardsAsset { *; }
-keep class com.fatiguelab.app.domain.engine.StrengthStandardsMetaDto { *; }
-keep class com.fatiguelab.app.data.remote.** { *; }
-keep class com.fatiguelab.app.data.importer.** { *; }
-keep class com.fatiguelab.app.data.cache.** { *; }
