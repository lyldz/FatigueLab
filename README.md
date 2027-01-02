# FatigueLab

![FatigueLab koyu logo](docs/assets/fatiguelab-logo.jpg)

**FatigueLab**, Liftosaur antrenman geçmişinizi ve açık kaynak openGym egzersiz
kataloğunu kullanarak kas grubu yorgunluğunu, MSS/toparlanma yükünü, hacim ve
kuvvet gelişimini takip eden Android uygulamasıdır. Kotlin + Jetpack Compose +
Material 3 ile yazılmıştır; koyu OLED tema ve termal yorgunluk skalasıyla
çevrimdışı öncelikli çalışır.

- **Paket:** `com.fatiguelab.app`
- **SDK:** `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`
- **Dil:** Türkçe arayüz, İngilizce kod/sınıf adları
- **Lisans:** GNU AGPLv3 (bkz. [LICENSE](LICENSE), [NOTICE](NOTICE))

## Ana Ekran Widget'ı (Glance)

FatigueLab, ana ekrana eklenebilen iki farklı boyutta **Glance** widget'ı sunar:

| Boyut | İçerik |
| --- | --- |
| **2×2 kompakt** | Genel hazırlık skoru (`%0–%100`), en yorgun 2 kas grubu ve son güncelleme saati |
| **4×2 geniş** | `FatigueLab` başlığı, genel hazırlık yüzdesi, en yorgun 5 kas grubu (yüzde + termal renk çubuğu) ve son güncelleme saati |

- **Sıfır ağ çağrısı / sıfır Room sorgusu:** Widget, `FatigueSnapshotStore`
  tarafından uygulamanın özel dosya dizinine yazılan küçük
  `fatigue_widget_snapshot.json` özetini okur.
- **Koyu OLED palet:** `#0B0F12` zemin, `ThermalScale` (`InactiveMuscle` →
  `WarmGold` → `ThermalAmber` → `PeakCrimson`) uyumlu yorgunluk renkleri.
- **Boş veri durumu:** *"Henüz veri yok — uygulamayı açın"*.
- **Tıklama:** Widget'a dokununca `MainActivity` açılır.
- **Otomatik güncelleme:** `FatigueSyncWorker` / `FatigueRefreshRunner` (Demo
  ve Liftosaur API senkronizasyonu) ile JSON içe aktarma sonrası yerel
  yenileme akışı özeti yazar ve `FatigueWidget().updateAll(context)` çağırır.
  Widget güncellemesi başarısız olsa bile ana veri/yorgunluk akışı düşmez.
- **Bileşenler:** `FatigueWidget`, `FatigueWidgetReceiver`,
  `WidgetFatigueSnapshotPublisher`, `FatigueSnapshotStore`,
  `FatigueWidgetPresenter`; sağlayıcı bilgisi
  `res/xml/fatigue_widget_info.xml` ve `AndroidManifest.xml` içindeki
  `APPWIDGET_UPDATE` alıcısıdır.

## Ekranlar — 11/11 Barbellistics Ekranı

Uygulamada 4 sekmeli alt gezinme (**Genel Bakış**, **Antrenmanlar**,
**Kas Haritası**, **Gelişim**) ve 3 başlıklı yan menüde **11/11 ekran** yer
alır:

### Antrenmanın

1. **Genel Bakış** — aktif gün, toplam hacim, çalışma seti, Foster efor skoru,
   günlük/haftalık hacim grafikleri, son 14 gün takvimi ve en yorgun kaslar.
2. **Antrenman Yükü** — Foster CR-10 oturum yükü (süre × zorluk), günlük/haftalık
   yük grafikleri ve oturum bazlı döküm.
3. **Tüm Antrenmanlar** — arama, tarih/kas filtresi, oturum detayı, set
   dökümü, e1RM hesabı ve önceki aynı egzersiz oturumuyla kıyas.
4. **Yarışlar & Müsabakalar** — yaklaşan/tamamlanan yarış kayıtları, sonuç ve
   notlar; kayıt varsa menüde otomatik görünür (Ayarlar'dan her zaman
   gösterilebilir/gizlenebilir).
5. **Dönem vs Dönem** — seçili dönemi hemen önceki eş uzunluktaki dönemle
   hacim, set, oturum, efor, aktif gün ve tekrar açısından karşılaştırır.

### Kuvvet

6. **Hacim & Frekans** — kas grubu haftalık setleri, MEV/MRV eşikleri
   (varsayılan 10/20), frekans ve itiş/çekiş/bacak (PPL) dengesi.
7. **Kas Haritası** — 4 görünüm (erkek/kadın × ön/arka), 114 SVG path ile
   etkileşimli anatomik yorgunluk / hacim görünümü ve bölge detayları.
8. **Kişisel Rekorlar** — hareket bazlı en iyi set, e1RM, tekrar rekorları,
   52 haftalık değişim ve mini trend.
9. **Kuvvet Gelişimi** — hareket ve metrik (e1RM, ağırlık, hacim, tekrar, RPE)
   seçimiyle zaman serisi trendleri.
10. **Kuvvet Standartları** — cinsiyet, yaş ve vücut ağırlığına göre 19
    hareket için P25/P50/P75/P100 seviye çubukları ve sonraki seviyeye kalan kg.

### Kondisyon

11. **HIIT** — kondisyon oturumları, haftalık süre/efor özeti ve grafikler;
    kayıt varsa menüde otomatik görünür.

### Alt Bölüm ve Alt Çubuk

- **Gelişim** — kuvvet ekranlarının canlı özetleri ve analiz kısayolları
  (alt çubuk sekmesi).
- **Ayarlar** — veri kaynağı (Demo Modu ↔ Liftosaur API), profil, MEV/MRV
  eşikleri, modül görünürlüğü ve JSON içe aktarma.
- **Egzersiz Takma Adları** — farklı yazılmış aynı egzersiz adlarını yalnızca
  analiz kopyasında birleştirir; özgün antrenman adları asla değiştirilmez.
- **Hakkında** — sürüm, lisanslar, kaynak atıfları ve veri gizliliği notu.

## Veri Kaynakları

### 1. Demo Modu

API anahtarı gerektirmez; cihazda 14 günlük gerçekçi örnek antrenman geçmişini
(demo oturumları ve setleri) yükler. Demo modu açıkken WorkManager işi ağ
kısıtı olmadan yalnızca yerel veriyi işler ve hiçbir ağ isteği yapılmaz.

### 2. Liftosaur Salt-Okunur API

Kullanıcının kendi Liftosaur hesabı, `https://www.liftosaur.com/api/v1`
üzerinden **yalnızca `GET`** istekleriyle okunur: `/programs/current`,
`/workout/next`, sayfalamalı `/history` ve `/exercise-data`. Program adları,
faz/hafta/gün etiketleri salt-okunur kalır; uygulama Liftosaur programlarını
değiştirmez veya yeniden adlandırmaz.

### 3. Çevrimdışı Liftosaur JSON İçe Aktarma

Liftosaur JSON yedeği (`history` / `records` / `storage.history` biçimleri)
SAF dosya seçiciyle seçilir; içerik cihazda ayrıştırılır, mevcut veriler
korunur ve mükerrer oturumlar atlanır (`X yeni antrenman eklendi, Y mükerrer
atlandı`). Onboarding'de içe aktarma başarılı olunca uygulama yerel/çevrimdışı
moda (Demo Modu) geçer. Ayarlar'da başarı özeti aktif kaynak modunu açıkça
gösterir; API modundaysanız çevrimdışı yerel moda geçme bilgisini hatırlatır ve
**kayıtlı API anahtarınız silinmez**. İçe aktarma sonrası yorgunluk önbelleği
ve widget özeti yenilenir.

## Gizlilik ve Güvenlik

- **API anahtarı:** Android Keystore (AES-256-GCM) ile şifrelenip DataStore
  Preferences'ta Base64 `ciphertext` + `iv` olarak saklanır; açık metin
  tutulmaz/loglanmaz. Bozuk veri veya Keystore sıfırlanmasında güvenli `null`
  dönülür.
- **Yedekleme kapalı:** `AndroidManifest.xml` içinde `android:allowBackup="false"`,
  `backup_rules.xml` ve `data_extraction_rules.xml` ile yedekleme/dışa
  aktarma dışı bırakılmıştır.
- **İzinler:** Yalnızca `android.permission.INTERNET` vardır; geniş depolama
  izni (`READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE`) yoktur. JSON
  dosyası SAF (`OpenDocument`) üzerinden kullanıcı onayıyla okunur.
- **Ağ:** `android:usesCleartextTraffic="false"` — yalnızca HTTPS. Liftosaur
  API yalnızca salt-okunur GET istekleriyle kullanılır.
- **Yerel işleme:** Antrenman verileri cihazda Room + DataStore içinde
  işlenir; widget yalnızca küçük yerel JSON özetini okur.
- **Program adları:** Liftosaur program/antrenman adları asla yeniden
  adlandırılmaz.

## Derleme ve Test

Tüm Gradle komutları kaynak sınırı için `--max-workers=2` ile çalıştırılır
(`gradle.properties`: `org.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=512m`,
`org.gradle.workers.max=2`).

```bash
# Birim testleri + Android Lint + Debug APK
./gradlew --max-workers=2 testDebugUnitTest lintDebug assembleDebug

# Yalnızca birim testleri
./gradlew --max-workers=2 testDebugUnitTest

# Release R8 küçültme doğrulaması (imzalama anahtarı/keystore olmadan)
./gradlew --max-workers=2 minifyReleaseWithR8
```

- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Lint raporu:** `app/build/reports/lint-results-debug.html` /
  `lint-results-debug.sarif`
- **Birim test raporu:** `app/build/reports/tests/testDebugUnitTest/`
- Bu depoda release keystore, imzalama anahtarı, şifre veya release tag/APK
  yapılandırması yoktur; yalnızca Debug APK üretilir.
- **Bu sürümdeki doğrulama:** 505 birim test (0 başarısız, 0 atlanan),
  `lintDebug` 0 hata / 94 önemsiz uyarı, `minifyReleaseWithR8` başarılı,
  Debug APK 19.632.176 bayt.

## Proje Yapısı

```
app/src/main/java/com/fatiguelab/app/
├── data/
│   ├── aliases/      # Takma ad deposu
│   ├── cache/        # Yorgunluk önbelleği + widget snapshot deposu
│   ├── importer/     # Çevrimdışı Liftosaur JSON içe aktarma
│   ├── local/        # Room varlıkları, DAO'lar, seeder, openGym kataloğu
│   ├── remote/       # Ktor Liftosaur REST istemcisi + ayrıştırıcılar
│   ├── repository/   # Demo/API depoları, egzersiz eşleme, veri dönüşümü
│   └── security/     # Keystore token cipher, DataStore tercihleri
├── domain/           # Saf analiz motorları (yorgunluk, efor, PR, standartlar)
├── worker/           # FatigueSyncWorker, runner ve WorkManager zamanlayıcı
├── widget/           # Glance FatigueWidget, receiver, sunum ve yayıncı
└── ui/               # Compose tema, bileşenler ve ekranlar
app/src/main/assets/  # openGym kataloğu, egzersiz/standart/kas haritası JSON
docs/assets/          # README logosu
```

## Lisans ve Atıflar

FatigueLab kaynak kodu **GNU Affero General Public License v3.0 (AGPLv3)**
altındadır; tam lisans metni [LICENSE](LICENSE) dosyasındadır. Üçüncü taraf
bildirimleri, türetilen dosyalar ve MIT lisans metinleri [NOTICE](NOTICE)
dosyasında ayrıntılı olarak yer alır; uygulama içinde **Hakkında** ekranı da
aynı atıfları gösterir.

| Kaynak | Lisans | Kullanım |
| --- | --- | --- |
| [DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym) | GNU AGPLv3 | 6.554 egzersizlik gömülü katalog (`app/src/main/assets/opengym_exercises.json`) ve Türkçe adlar/çeviriler |
| [marceauboul/barbellistics](https://github.com/marceauboul/barbellistics) `v0.2.18` | MIT | `EffortEngine`, `PersonalRecordEngine`, `StrengthStandardsEngine` ve `strength_standards.json` (008/012 migration birleşimi), `ExerciseAliases`, `LiftosaurJsonParser`, Liftosaur API/geçmiş istemci kalıpları, MEV/MRV/PPL/period mantığı |
| [Jsplice/MuscleMap](https://github.com/Jsplice/MuscleMap) | MIT | 4 görünümlü (114 SVG path) kas haritası vektörleri (`app/src/main/assets/muscle_map_paths.json`), Barbellistics üzerinden alınmıştır |
| Jetpack Compose, AndroidX (Room, DataStore, WorkManager, Glance, Lifecycle), Ktor, kotlinx.serialization, kotlinx.coroutines | Apache 2.0 (çoğunlukla) | Uygulama altyapısı |

> Liftosaur, Liftoscript ve ilgili marka adları ilgili sahiplerine aittir. Bu
> uygulama Liftosaur tarafından desteklenmemekte veya onaylanmamaktadır.

### Marka Görselleri

- README logosu: [`docs/assets/fatiguelab-logo.jpg`](docs/assets/fatiguelab-logo.jpg)
- Arşiv kopyası: [`docs/branding/fatiguelab-logo.jpg`](docs/branding/fatiguelab-logo.jpg)
