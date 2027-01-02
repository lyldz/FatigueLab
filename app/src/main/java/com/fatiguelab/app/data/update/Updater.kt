package com.fatiguelab.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/** GitHub Releases'ta bulunan tek evrensel APK'ya ait güncelleme bilgisi. */
data class UpdateInfo(
    val version: String,
    val downloadUrl: String,
    val notes: String,
    val sizeBytes: Long,
    /** Aynı sürümün `<apk>.sha256` dosyası; asset varsa indirme için zorunludur. */
    val sha256Url: String? = null,
)

sealed interface DownloadResult {
    data class Ok(val file: File) : DownloadResult
    data object Failed : DownloadResult
    data object NetworkError : DownloadResult
    data object HashMismatch : DownloadResult
    data object IncompatibleApk : DownloadResult
}

enum class UpdateCheckError {
    NETWORK,
    RATE_LIMITED,
    NO_STABLE_RELEASE,
    HTTP_ERROR,
    INVALID_RESPONSE,
    MISSING_APK,
    UNTRUSTED_URL,
}

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data class Failed(val error: UpdateCheckError) : UpdateCheckResult
}

internal enum class ReleaseParseFailure {
    MALFORMED,
    NOT_STABLE,
    MISSING_APK,
    UNTRUSTED_URL,
}

internal sealed interface ReleaseParseResult {
    data class Ok(val info: UpdateInfo) : ReleaseParseResult
    data class Failure(val reason: ReleaseParseFailure) : ReleaseParseResult
}

private class HttpStatusException(val statusCode: Int) : IOException("HTTP $statusCode")

/**
 * FatigueLab uygulama içi güncelleyici (lyldz/FatigueLab).
 *
 * Güvenlik sınırları:
 * - Yalnızca HTTPS, 443 portu ve GitHub alan adları (github.com, api.github.com,
 *   objects.githubusercontent.com, release-assets.githubusercontent.com).
 * - İndirme adresi yalnızca `github.com/lyldz/FatigueLab/releases/download/<etiket>/<dosya>`
 *   biçiminde olabilir; sorgu/parça/userinfo ve kodlanmış yol kaçışları reddedilir.
 * - İlk URL ve tüm yönlendirmeler (en fazla 4 adım) her adımda allowlist'e karşı doğrulanır.
 * - Tüm istek başlıkları bağlantı açılmadan (`responseCode` okunmadan) önce uygulanır.
 * - `/releases/latest` yanıtı yalnız kararlı sürüm kabul edilir; `draft`, `prerelease` ve
 *   ön sürüm etiketleri atlanır.
 * - `.sha256` asset'i varsa zorunlu doğrulanır; malformed/uyuşmaz özet dosyayı siler ve
 *   kurulumu reddeder. Kurulum öncesi paket adı, versionCode ve imza sertifikası
 *   kurulu uygulamayla karşılaştırılır.
 * - `CancellationException` yutulmaz; yarım indirmeler ve eski `cacheDir/updates/`
 *   dosyaları temizlenir.
 */
object Updater {
    private const val REPO_OWNER = "lyldz"
    private const val REPO_NAME = "FatigueLab"
    const val EXPECTED_PACKAGE = "com.fatiguelab.app"
    private const val RELEASES_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private val API_HEADERS = mapOf("Accept" to "application/vnd.github+json")
    private const val TRUSTED_HOST = "github.com"
    private val ENCODED_PATH_ESCAPE = Regex("%(?:2e|2f|5c)", RegexOption.IGNORE_CASE)
    private val TRUSTED_DOWNLOAD_HOSTS = setOf(
        TRUSTED_HOST,
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )
    private val API_HOSTS = setOf("api.github.com")
    private val TRUSTED_REDIRECT_HOSTS = TRUSTED_DOWNLOAD_HOSTS + API_HOSTS
    private const val MAX_APK_BYTES = 150L * 1024 * 1024
    private const val MAX_RELEASE_JSON_BYTES = 1024L * 1024
    private const val MAX_SHA_TEXT_BYTES = 16L * 1024
    private const val MAX_REDIRECTS = 4
    private const val STABLE_TAG_PATTERN = "^[vV]?[0-9]+\\.[0-9]+\\.[0-9]+$"
    private val STABLE_TAG = Regex(STABLE_TAG_PATTERN)
    private val json = Json { ignoreUnknownKeys = true }
    internal const val UPDATE_DIR_NAME = "updates"
    internal const val STALE_UPDATE_MS = 24L * 60L * 60L * 1000L
    const val USER_AGENT = "fatiguelab-android"

    /**
     * Sayısal sürüm karşılaştırması: "v" önekini temizler, her parçayı büyük tam sayı
     * olarak karşılaştırır (`0.1.9 < 0.1.10`, `0.9.0 < 0.10.0`). Aynı sayısal sürümde
     * ön sürüm eki (`-alpha`, `-deneme`) kararlı sürümden küçüktür.
     */
    fun isNewer(remote: String, current: String): Boolean = compareVersions(remote, current) > 0

    private data class ParsedVersion(val parts: List<BigInteger>, val prerelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion? {
        val trimmed = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
        if (trimmed.isEmpty()) return null
        val main = trimmed.substringBefore('-')
        val suffix = trimmed.substringAfter('-', "")
        val pieces = main.split('.')
        if (pieces.isEmpty() || pieces.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        val parts = pieces.map { runCatching { BigInteger(it) }.getOrNull() ?: return null }
        return ParsedVersion(parts, suffix.isNotEmpty())
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a) ?: return 0
        val pb = parseVersion(b) ?: return 0
        for (i in 0 until maxOf(pa.parts.size, pb.parts.size)) {
            val x = pa.parts.getOrElse(i) { BigInteger.ZERO }
            val y = pb.parts.getOrElse(i) { BigInteger.ZERO }
            val cmp = x.compareTo(y)
            if (cmp != 0) return cmp
        }
        if (pa.prerelease == pb.prerelease) return 0
        return if (pa.prerelease) -1 else 1
    }

    internal fun isStableTag(tag: String): Boolean = STABLE_TAG.matches(tag)

    /** İndirme adresi yalnızca bu deponun GitHub sürüm adresi olabilir. */
    fun isTrustedUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        if (!uri.scheme.equals("https", ignoreCase = true)) return@runCatching false
        if (!uri.host.equals(TRUSTED_HOST, ignoreCase = true)) return@runCatching false
        if (uri.port != -1 && uri.port != 443) return@runCatching false
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return@runCatching false
        val rawPath = uri.rawPath ?: return@runCatching false
        if (ENCODED_PATH_ESCAPE.containsMatchIn(rawPath)) return@runCatching false
        if (uri.normalize().rawPath != rawPath) return@runCatching false
        val segments = (uri.path ?: return@runCatching false).split('/')
        if (segments.size != 7 || segments[0].isNotEmpty()) return@runCatching false
        if (segments[1] != REPO_OWNER || segments[2] != REPO_NAME ||
            segments[3] != "releases" || segments[4] != "download"
        ) return@runCatching false
        val tag = segments[5]
        val file = segments[6]
        fun unsafe(segment: String): Boolean =
            segment.isEmpty() || segment == "." || segment == ".." ||
                segment.contains('/') || segment.contains('\\')
        !unsafe(tag) && !unsafe(file)
    }.getOrDefault(false)

    private fun urlTagAndFile(url: String): Pair<String, String>? = runCatching {
        val uri = URI(url)
        val segments = (uri.path ?: return@runCatching null).split('/')
        if (segments.size != 7) return@runCatching null
        segments[5] to segments[6]
    }.getOrNull()

    private fun isTrustedAssetUrl(url: String, tag: String, fileName: String): Boolean =
        isTrustedUrl(url) && urlTagAndFile(url) == (tag to fileName)

    internal fun isAllowedRedirectHost(host: String?): Boolean =
        host != null && TRUSTED_REDIRECT_HOSTS.any { it.equals(host, ignoreCase = true) }

    internal fun isAllowedRedirectUrl(url: URL): Boolean =
        url.protocol.equals("https", ignoreCase = true) &&
            (url.port == -1 || url.port == 443) &&
            url.userInfo == null &&
            isAllowedRedirectHost(url.host)

    /** Sürüm notundan okunur bir Türkçe özet çıkarır. */
    fun cleanNotes(body: String): String {
        val bullets = body.lines()
            .map { it.trim() }
            .filter { it.startsWith("- ") || it.startsWith("* ") }
            .joinToString("\n") { "• " + it.drop(2).replace("**", "").replace("`", "") }
        if (bullets.isNotBlank()) return bullets
        return body.replace("**", "")
            .replace("`", "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .joinToString("\n")
            .take(600)
    }

    /** `sha256sum` çıktısından ("<64 hex>  dosya") özeti alır; biçim bozuksa null. */
    fun parseSha256(text: String): String? =
        text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

    fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class ReleaseAsset(
        val name: String,
        val url: String,
        val sizeBytes: Long,
    )

    /**
     * `/releases/latest` tek JSON nesnesini ayrıştırır.
     * - Taslak / ön sürüm (`draft=true`, `prerelease=true`) ve `v0.1.0-deneme` gibi
     *   ön sürüm etiketleri [ReleaseParseFailure.NOT_STABLE] olarak reddedilir.
     * - Güvenilmeyen veya etiket/dosya adıyla uyuşmayan asset URL'leri atlanır;
     *   yalnız güvenilmeyen APK varsa [ReleaseParseFailure.UNTRUSTED_URL] döner.
     * - APK yoksa [ReleaseParseFailure.MISSING_APK] döner.
     */
    internal fun parseRelease(jsonText: String): ReleaseParseResult {
        val root = runCatching { json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject
            ?: return ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED)

        fun boolField(name: String): Boolean? {
            val element = root[name] ?: return false
            val primitive = element as? JsonPrimitive ?: return null
            return primitive.booleanOrNull
        }

        val draft = boolField("draft") ?: return ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED)
        val prerelease = boolField("prerelease") ?: return ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED)
        if (draft || prerelease) {
            return ReleaseParseResult.Failure(ReleaseParseFailure.NOT_STABLE)
        }

        val tag = (root["tag_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (tag.isEmpty()) return ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED)
        if (!isStableTag(tag)) return ReleaseParseResult.Failure(ReleaseParseFailure.NOT_STABLE)

        val assetsElement = root["assets"] ?: return ReleaseParseResult.Failure(ReleaseParseFailure.MISSING_APK)
        val assetsArray = assetsElement as? JsonArray
            ?: return ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED)

        val rawAssets = ArrayList<ReleaseAsset>()
        val rawNames = HashSet<String>()
        for (element in assetsArray) {
            val obj = element as? JsonObject ?: continue
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val url = (obj["browser_download_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val size = (obj["size"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L) ?: 0L
            rawNames.add(name)
            rawAssets.add(ReleaseAsset(name, url, size))
        }

        val trustedAssets = rawAssets.filter { isTrustedAssetUrl(it.url, tag, it.name) }
        val trustedApks = trustedAssets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        val sawUntrustedApk = rawAssets.any {
            it.name.endsWith(".apk", ignoreCase = true) && !isTrustedAssetUrl(it.url, tag, it.name)
        }
        if (trustedApks.isEmpty()) {
            return ReleaseParseResult.Failure(
                if (sawUntrustedApk) ReleaseParseFailure.UNTRUSTED_URL else ReleaseParseFailure.MISSING_APK,
            )
        }
        val preferredName = "FatigueLab-$tag.apk"
        val apk = trustedApks.firstOrNull { it.name == preferredName } ?: trustedApks.first()

        val shaName = "${apk.name}.sha256"
        val shaAsset = trustedAssets.firstOrNull { it.name == shaName }
        if (rawNames.contains(shaName) && shaAsset == null) {
            return ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL)
        }

        val body = (root["body"] as? JsonPrimitive)?.contentOrNull ?: ""
        return ReleaseParseResult.Ok(
            UpdateInfo(
                version = tag,
                downloadUrl = apk.url,
                notes = cleanNotes(body),
                sizeBytes = apk.sizeBytes,
                sha256Url = shaAsset?.url,
            ),
        )
    }

    fun currentVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "0.0.0"

    fun currentVersionCode(ctx: Context): Long =
        runCatching {
            PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        }.getOrDefault(0L)

    /**
     * İlk URL ve her yönlendirme adımı [isAllowedUrl] ile doğrulanır; yönlendirmeler
     * elle izlenir (en fazla 4 adım) ve tüm başlıklar `responseCode` okunmadan önce eklenir.
     */
    internal fun open(
        url: String,
        timeout: Int,
        headers: Map<String, String> = emptyMap(),
        isAllowedUrl: (URL) -> Boolean = ::isAllowedRedirectUrl,
        onConnectionCreated: (HttpURLConnection) -> Unit = {},
    ): HttpURLConnection {
        var current = URL(url)
        if (!isAllowedUrl(current)) throw IOException("Untrusted URL host")
        repeat(MAX_REDIRECTS + 1) { attempt ->
            val conn = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeout
                readTimeout = timeout
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
            onConnectionCreated(conn)
            val code = try {
                conn.responseCode
            } catch (e: Throwable) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399 && code != 304) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (attempt == MAX_REDIRECTS) throw IOException("Too many redirects")
                if (location.isNullOrBlank()) throw IOException("Redirect without location")
                val next = URL(current, location)
                if (!isAllowedUrl(next)) throw IOException("Untrusted redirect host")
                current = next
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects")
    }

    suspend fun fetchLatest(): UpdateCheckResult = fetchLatest(RELEASES_URL)

    /**
     * `/releases/latest` yanıtını getirir. HTTP durum kodları açık hata türlerine
     * eşlenir; ağ/JSON/asset hataları istisna fırlatmadan sonuç olarak döner.
     */
    internal suspend fun fetchLatest(
        url: String,
        isAllowedUrl: (URL) -> Boolean = ::isAllowedRedirectUrl,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cancelScope = HttpCancellation.CancelScope(currentCoroutineContext()[Job])
        try {
            val conn = open(url, 8000, API_HEADERS, isAllowedUrl) { created ->
                cancelScope.attach(created)
            }
            currentCoroutineContext().ensureActive()
            when (val code = conn.responseCode) {
                403 -> UpdateCheckResult.Failed(UpdateCheckError.RATE_LIMITED)
                404 -> UpdateCheckResult.Failed(UpdateCheckError.NO_STABLE_RELEASE)
                200 -> {
                    val body = HttpCancellation.readBodyText(conn, maxBytes = MAX_RELEASE_JSON_BYTES)
                    when (val parsed = parseRelease(body)) {
                        is ReleaseParseResult.Ok -> UpdateCheckResult.Available(parsed.info)
                        is ReleaseParseResult.Failure -> UpdateCheckResult.Failed(
                            when (parsed.reason) {
                                ReleaseParseFailure.MALFORMED -> UpdateCheckError.INVALID_RESPONSE
                                ReleaseParseFailure.NOT_STABLE -> UpdateCheckError.NO_STABLE_RELEASE
                                ReleaseParseFailure.MISSING_APK -> UpdateCheckError.MISSING_APK
                                ReleaseParseFailure.UNTRUSTED_URL -> UpdateCheckError.UNTRUSTED_URL
                            },
                        )
                    }
                }
                else -> UpdateCheckResult.Failed(UpdateCheckError.HTTP_ERROR)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: HttpCancellation.HttpBodyTooLargeException) {
            UpdateCheckResult.Failed(UpdateCheckError.INVALID_RESPONSE)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            UpdateCheckResult.Failed(UpdateCheckError.NETWORK)
        } catch (_: Exception) {
            UpdateCheckResult.Failed(UpdateCheckError.NETWORK)
        } finally {
            cancelScope.disposeAndDisconnect()
        }
    }

    private suspend fun fetchTextBlocking(
        url: String,
        timeoutMs: Int = 8000,
        isAllowedUrl: (URL) -> Boolean = ::isAllowedRedirectUrl,
    ): String {
        val cancelScope = HttpCancellation.CancelScope(currentCoroutineContext()[Job])
        try {
            val conn = open(url, timeoutMs, emptyMap(), isAllowedUrl) { created ->
                cancelScope.attach(created)
            }
            currentCoroutineContext().ensureActive()
            val code = conn.responseCode
            if (code != 200) throw HttpStatusException(code)
            return HttpCancellation.readBodyText(conn, maxBytes = MAX_SHA_TEXT_BYTES)
        } finally {
            cancelScope.disposeAndDisconnect()
        }
    }

    /** APK'lar ve geçici dosyalar `cacheDir/updates/` altında tutulur; yedeklemeye dahil edilmez. */
    internal fun updatesDir(ctx: Context): File = File(ctx.cacheDir, UPDATE_DIR_NAME)

    /** `cacheDir/updates/` içindeki eski APK/geçici dosyaları temizler; silinen dosya sayısını döner. */
    internal fun cleanupStaleUpdates(
        dir: File,
        now: Long = System.currentTimeMillis(),
        maxAgeMs: Long = STALE_UPDATE_MS,
    ): Int {
        if (!dir.isDirectory) return 0
        var deleted = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() > maxAgeMs && file.delete()) {
                deleted++
            }
        }
        return deleted
    }

    private fun cleanupPartialUpdates(dir: File) {
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("fatiguelab-") && file.name.endsWith(".apk")) {
                runCatching { file.delete() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun legacySigningFlags(): Int = PackageManager.GET_SIGNATURES

    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            legacySigningFlags()
        }

    private fun PackageInfo.signerCertificates(): Set<String>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
                ?: legacyCertificates()
        } else {
            legacyCertificates()
        }

    @Suppress("DEPRECATION")
    private fun PackageInfo.legacyCertificates(): Set<String>? =
        signatures?.map { it.toCharsString() }?.toSet()

    private fun isCompatibleUpdate(ctx: Context, apk: File): Boolean {
        return runCatching {
            val pm = ctx.packageManager
            val flags = signingFlags()
            val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
            val installed = pm.getPackageInfo(ctx.packageName, flags)
            if (archive.packageName != EXPECTED_PACKAGE || ctx.packageName != EXPECTED_PACKAGE) return false
            if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) {
                return false
            }
            signingCertificatesMatch(
                archive.signerCertificates(),
                installed.signerCertificates(),
            )
        }.getOrDefault(false)
    }

    /**
     * Yeni APK'nın imza sertifikaları: arşiv imzası boş olamaz; kurulu uygulamanın
     * sertifikası okunabiliyorsa kümeler birebir aynı olmalıdır.
     */
    internal fun signingCertificatesMatch(archive: Set<String>?, installed: Set<String>?): Boolean {
        if (archive.isNullOrEmpty()) return false
        if (installed.isNullOrEmpty()) return true
        return archive == installed
    }

    /**
     * APK'yı `cacheDir/updates/` altına indirir ve doğrular. Ağ işlemleri ve `.sha256`
     * getirimi `Dispatchers.IO` içinde yapılır; [onProgress] indirme iş parçacığından
     * (indirilen bayt, toplam bayt; toplam bilinmiyorsa <= 0) çağrılır.
     */
    suspend fun download(
        ctx: Context,
        info: UpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadResult {
        if (!isTrustedUrl(info.downloadUrl) || info.sizeBytes > MAX_APK_BYTES) return DownloadResult.Failed
        if (info.sha256Url != null && !isTrustedUrl(info.sha256Url)) return DownloadResult.HashMismatch
        return downloadToDir(
            info = info,
            dir = updatesDir(ctx),
            onProgress = onProgress,
            verifyApk = { isCompatibleUpdate(ctx, it) },
            urlValidator = { isTrustedUrl(it) },
            redirectValidator = { isAllowedRedirectUrl(it) },
        )
    }

    /**
     * Ağ çağrılarını içeren indirme çekirdeği; tüm ağ işlemleri `Dispatchers.IO` üzerinde
     * yürür. Birim testlerinde yerel `HttpServer` ile kullanılabilmesi için URL
     * doğrulayıcıları parametredir.
     */
    internal suspend fun downloadToDir(
        info: UpdateInfo,
        dir: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        verifyApk: (File) -> Boolean,
        urlValidator: (String) -> Boolean,
        redirectValidator: (URL) -> Boolean,
        maxApkBytes: Long = MAX_APK_BYTES,
    ): DownloadResult = withContext(Dispatchers.IO) {
        if (!urlValidator(info.downloadUrl) || info.sizeBytes > maxApkBytes) {
            return@withContext DownloadResult.Failed
        }
        val expectedSha: String? = if (info.sha256Url != null) {
            val shaUrl = info.sha256Url.takeIf(urlValidator) ?: return@withContext DownloadResult.HashMismatch
            val shaText = try {
                fetchTextBlocking(shaUrl, 8000, redirectValidator)
            } catch (e: CancellationException) {
                throw e
            } catch (_: HttpCancellation.HttpBodyTooLargeException) {
                return@withContext DownloadResult.HashMismatch
            } catch (_: IOException) {
                return@withContext DownloadResult.NetworkError
            } catch (_: Exception) {
                return@withContext DownloadResult.NetworkError
            }
            parseSha256(shaText) ?: return@withContext DownloadResult.HashMismatch
        } else {
            null
        }
        var destination: File? = null
        var keepFile = false
        val cancelScope = HttpCancellation.CancelScope(currentCoroutineContext()[Job])
        try {
            if (!dir.exists() && !dir.mkdirs()) return@withContext DownloadResult.Failed
            cleanupStaleUpdates(dir, System.currentTimeMillis())
            cleanupPartialUpdates(dir)
            val conn = open(info.downloadUrl, 30_000, emptyMap(), redirectValidator) { created ->
                cancelScope.attach(created)
            }
            currentCoroutineContext().ensureActive()
            if (conn.responseCode != 200) return@withContext DownloadResult.NetworkError
            val total = conn.contentLengthLong
            if (total > maxApkBytes) return@withContext DownloadResult.Failed
            val temp = File.createTempFile("fatiguelab-", ".apk", dir)
            destination = temp
            var done = 0L
            var lastReport = 0L
            temp.outputStream().use { output ->
                HttpCancellation.readBody(
                    connection = conn,
                    bufferSize = 32 * 1024,
                    maxBytes = maxApkBytes,
                ) { buf, n ->
                    done += n
                    output.write(buf, 0, n)
                    val now = System.currentTimeMillis()
                    if (now - lastReport >= 150) {
                        lastReport = now
                        onProgress(done, total)
                    }
                }
            }
            if (done <= 0 || (total > 0 && done != total)) return@withContext DownloadResult.NetworkError
            onProgress(done, total)
            when {
                expectedSha != null && sha256Of(temp) != expectedSha -> DownloadResult.HashMismatch
                !verifyApk(temp) -> DownloadResult.IncompatibleApk
                else -> {
                    keepFile = true
                    DownloadResult.Ok(temp)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: HttpCancellation.HttpBodyTooLargeException) {
            DownloadResult.Failed
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            DownloadResult.NetworkError
        } catch (_: Exception) {
            DownloadResult.Failed
        } finally {
            cancelScope.disposeAndDisconnect()
            if (!keepFile) runCatching { destination?.delete() }
        }
    }

    /**
     * Sistemin paket yükleyicisini FileProvider URI'siyle açar. Bilinmeyen kaynak
     * izni kapalıysa intent başlatılmadan `false` döner; UI kullanıcıyı ayarlara
     * yönlendirir.
     */
    fun install(ctx: Context, apk: File): Boolean {
        if (!apk.exists()) return false
        val canInstall = runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        if (!canInstall) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }
}
