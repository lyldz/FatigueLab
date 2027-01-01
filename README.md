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

### Marka Görseli

Tam logo: [`docs/branding/fatiguelab-logo.jpg`](docs/branding/fatiguelab-logo.jpg)
