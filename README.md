# FatigueLab
FatigueLab: Liftosaur API ve openGym veritabanı tabanlı kas yorgunluğu, MSS yükü ve adaptasyon takip uygulaması (Android, Jetpack Compose)

## Aşama 1 — Altyapı, OLED Tema ve Adaptive İkon

Bu sürüm yalnızca temel altyapıyı içerir:

- Kotlin + Jetpack Compose + Material 3, edge-to-edge (`enableEdgeToEdge()`), `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`
- Version Catalog (`gradle/libs.versions.toml`) üzerinden Compose, Navigation Compose, Lifecycle, Room + KSP, Ktor Client, kotlinx.serialization, WorkManager, DataStore ve Coroutines bağımlılıkları
- OLED koyu tema (`ui/theme/Color.kt`, `Theme.kt`, `Typography.kt`) ve termal yorgunluk skalası (`ThermalScale.kt`)
- Android 13+ adaptive + monochrome launcher ikonu (`ic_launcher_foreground.png` 432×432 güvenli alan merkezli, `ic_launcher_monochrome.xml`)
- 4 sekmeli Türkçe alt gezinme: **Antrenman**, **Kas Haritası**, **Analiz**, **Ayarlar**
- Clean Architecture paket iskeleti (`data/`, `domain/`, `worker/`, `ui/`)

### Derleme ve Test

```bash
./gradlew --max-workers=2 testDebugUnitTest assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

## Aşama 2 — Veri, Güvenlik ve Liftosaur REST API Katmanı

Bu sürüm Aşama 2 veri, güvenlik ve API katmanını ekler (Aşama 3–6 kapsam dışıdır):

- **openGym kataloğu:** `DuarteSantos8/openGym` reposundan `scripts/build_opengym_catalog.py` ile üretilen **6.554 egzersizlik** (5.632 temel + 922 çizim varyantı) kompakt `app/src/main/assets/opengym_exercises.json` (≈3,75 MiB). Türkçe ad kapsamı %100 (6.554/6.554); `tr.json`'da Türkçe adımları bulunan 1.248 temel kayıt ve bunların varyantları dahil 1.741 kayıtta Türkçe adımlar, diğerlerinde İngilizce adımlar yer alır. Lisans/kaynak notu: bkz. [NOTICE](NOTICE) (GNU AGPLv3).
  - Yeniden üretmek için: `python3 scripts/build_opengym_catalog.py --source /tmp/openGym-build`
- **Egzersiz eşleştirme:** `app/src/main/assets/exercise_map.json` (89 yaygın Liftosaur adı → gerçek openGym ID) + `ExerciseMapper` öncelik sırası: manuel `ExerciseMappingOverrideEntity` → statik harita → doğrudan `nameEn`/`nameTr` → Liftosaur `muscleMultipliers` fallback → güvenli `Unmapped`.
- **Room (`data/local`):** `ExerciseEntity`, `ProgramStateEntity`, `WorkoutSessionEntity`, `CompletedSetEntity` (FK cascade), `ExerciseMappingOverrideEntity`; DAO'lar, `List<String>` `TypeConverters`, `FatigueLabDatabase` (şema `app/schemas/` altına dışa aktarılır) ve idempotent, transaction'lı `CatalogSeeder`.
- **Güvenlik (`data/security`):** `SecureTokenStore` API anahtarını Android Keystore (AES-256-GCM) ile şifreleyip DataStore Preferences'ta Base64 `ciphertext` + `iv` olarak saklar; açık metin tutmaz/loglamaz, bozuk veri veya Keystore sıfırlanmasında güvenli `null` döner ve temizler. `AppPreferencesStore` onboarding, demo modu, toparlanma hızı çarpanı (0.8–1.2, varsayılan 1.0) ve son senkronizasyon zamanını yönetir.
- **Liftosaur REST API (`data/remote`):** Ktor (OkHttp + ContentNegotiation + kotlinx.serialization, `ignoreUnknownKeys = true`) istemcisi yalnızca **salt-okunur GET** çağrıları yapar: `/programs/current`, `/workout/next`, sayfalamalı `/history` (cursor + offset döngü korumalı), `/exercise-data`. Temiz `ApiResult<T>` sonucu (`Success`, `Unauthorized`, `RateLimited(Retry-After)`, `NetworkError`, `ParseError`, `HttpError`) ve `LiftosaurProgramParser` (Faz/Hafta/Gün) + `LiftosaurHistoryParser` (Liftoscript Workouts → set/ağırlık/tekrar/RPE).
- **Depo katmanı (`data/repository`):** `WorkoutRepository` / `SyncResult`, `RemoteWorkoutRepository`, `MockLiftosaurRepository` + `DemoWorkoutDataProvider` (API anahtarı olmadan 14 günlük gerçekçi geçmiş, aktif konum `"Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi"`).
- **Manifest:** yalnızca `INTERNET` izni; `android:usesCleartextTraffic="false"` (sadece HTTPS). Sabit kodlanmış API anahtarı veya release imzalama eklenmemiştir.
- **Testler:** `OpenGymCatalogTest`, `ExerciseMapperTest`, `LiftosaurProgramParserTest`, `LiftosaurApiClientTest`, `RoomDatabaseTest` (Robolectric), `SecureTokenStoreTest`, `AppPreferencesStoreTest`, `MockLiftosaurRepositoryTest` (Robolectric).

### Derleme ve Test

```bash
./gradlew --max-workers=2 testDebugUnitTest assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

### Marka Görseli

Tam logo: [`docs/branding/fatiguelab-logo.jpg`](docs/branding/fatiguelab-logo.jpg)
