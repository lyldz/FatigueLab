# FatigueLab — R8 / ProGuard kuralları
#
# Aşama 2 notu: Veri, güvenlik ve REST API katmanı eklendi. Aşağıdaki kurallar
# şimdilik Room, kotlinx.serialization, Ktor/OkHttp ve DataStore için güvenli
# bir taban sağlar. Ayrıntılı R8 küçültme/optimizasyon doğrulaması ve release
# build testleri Aşama 6'da tamamlanacaktır.

# Kotlin metadata ve coroutines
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

# Ktor Client / OkHttp
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-keepclassmembers class io.ktor.** { volatile <fields>; }
-keep class io.ktor.client.engine.okhttp.** { *; }

# Room: veritabanı, entity ve DAO sınıfları
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.fatiguelab.app.data.local.** { *; }
-dontwarn androidx.room.paging.**

# DataStore Preferences
-dontwarn androidx.datastore.**

# WorkManager
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
