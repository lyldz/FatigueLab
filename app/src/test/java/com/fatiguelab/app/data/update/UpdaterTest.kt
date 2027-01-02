package com.fatiguelab.app.data.update

import com.fatiguelab.app.ui.components.formatUpdateProgress
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class UpdaterTest {

    private val baseV011 = "https://github.com/lyldz/FatigueLab/releases/download/v0.1.1/"
    private val baseV010 = "https://github.com/lyldz/FatigueLab/releases/download/v0.1.0/"

    private fun validReleaseJson(
        tag: String = "v0.1.1",
        draft: Boolean = false,
        prerelease: Boolean = false,
        body: String = "- **Düzeltme:** kararlı sürüm\\n- Yeni özellik",
        apkName: String = "FatigueLab-$tag.apk",
        apkUrl: String = "https://github.com/lyldz/FatigueLab/releases/download/$tag/$apkName",
        shaUrl: String? = "https://github.com/lyldz/FatigueLab/releases/download/$tag/$apkName.sha256",
    ): String {
        val shaAsset = if (shaUrl != null) {
            """,{"name":"$apkName.sha256","browser_download_url":"$shaUrl","size":90}"""
        } else {
            ""
        }
        return """
            {"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"$body","assets":[
              {"name":"notes.txt","browser_download_url":"https://github.com/lyldz/FatigueLab/releases/download/$tag/notes.txt","size":5},
              {"name":"$apkName","browser_download_url":"$apkUrl","size":94300000}
              $shaAsset
            ]}
        """.trimIndent()
    }

    @Test
    fun versionComparison_isNumericAndHandlesPrefixAndPrerelease() {
        assertTrue(Updater.isNewer("v0.1.1", "0.1.0"))
        assertTrue(Updater.isNewer("0.1.10", "0.1.9"))
        assertTrue(Updater.isNewer("0.2.0", "0.1.9"))
        assertTrue(Updater.isNewer("0.10.0", "0.9.0"))
        assertTrue(Updater.isNewer("v1.0.0", "0.9.9"))
        assertTrue(Updater.isNewer("V2.0.0", "v1.99.99"))
        assertFalse(Updater.isNewer("v0.1.0", "0.1.0"))
        assertFalse(Updater.isNewer("0.1.0", "0.1.1"))
        assertFalse(Updater.isNewer("0.1.9", "0.1.10"))
        assertFalse(Updater.isNewer("v0.1.1-beta", "0.1.1"))
        assertFalse(Updater.isNewer("v0.1.1-deneme", "0.1.1"))
        assertFalse(Updater.isNewer("bozuk", "0.1.0"))
    }

    @Test
    fun trustedUrl_acceptsOnlyFatigueLabGitHubReleaseDownloads() {
        assertTrue(Updater.isTrustedUrl(baseV011 + "FatigueLab-v0.1.1.apk"))
        assertTrue(Updater.isTrustedUrl("https://github.com:443/lyldz/FatigueLab/releases/download/v1/app-release.apk"))
        assertTrue(Updater.isTrustedUrl(baseV011 + "FatigueLab-v0.1.1.apk.sha256"))

        assertFalse(Updater.isTrustedUrl("http://github.com/lyldz/FatigueLab/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/other/FatigueLab/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/rasit/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl(baseV011 + "a.apk?x=1"))
        assertFalse(Updater.isTrustedUrl(baseV011 + "a.apk#x"))
        assertFalse(Updater.isTrustedUrl("https://github.com.evil.example/lyldz/FatigueLab/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com@evil.example/lyldz/FatigueLab/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/FatigueLab/releases/download/v1/../evil.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/FatigueLab/releases/download/v1/%2e%2e/evil.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/FatigueLab/releases/download/v1/..%2fevil.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/FatigueLab/releases/download/v1/a%5c.apk"))
        assertFalse(Updater.isTrustedUrl("https://github.com/lyldz/FatigueLab/releases/latest"))
        assertFalse(Updater.isTrustedUrl("https://github.com:8443/lyldz/FatigueLab/releases/download/v1/a.apk"))
        assertFalse(Updater.isTrustedUrl("https://api.github.com/repos/lyldz/FatigueLab/releases/latest"))
        assertFalse(Updater.isTrustedUrl("not a url"))
    }

    @Test
    fun redirectAllowlist_isHttps443AndGitHubHostsOnly() {
        assertTrue(Updater.isAllowedRedirectHost("github.com"))
        assertTrue(Updater.isAllowedRedirectHost("api.github.com"))
        assertTrue(Updater.isAllowedRedirectHost("objects.githubusercontent.com"))
        assertTrue(Updater.isAllowedRedirectHost("release-assets.githubusercontent.com"))
        assertTrue(Updater.isAllowedRedirectHost("RELEASE-ASSETS.GITHUBUSERCONTENT.COM"))
        assertFalse(Updater.isAllowedRedirectHost("evil.example"))
        assertFalse(Updater.isAllowedRedirectHost("github.com.evil.example"))
        assertFalse(Updater.isAllowedRedirectHost(null))

        assertTrue(Updater.isAllowedRedirectUrl(URL("https://release-assets.githubusercontent.com/github-production-release-asset/x?sig=1")))
        assertTrue(Updater.isAllowedRedirectUrl(URL("https://objects.githubusercontent.com/foo")))
        assertTrue(Updater.isAllowedRedirectUrl(URL("https://api.github.com/repos/lyldz/FatigueLab/releases/latest")))
        assertFalse(Updater.isAllowedRedirectUrl(URL("http://release-assets.githubusercontent.com/x")))
        assertFalse(Updater.isAllowedRedirectUrl(URL("https://github.com:8443/x")))
        assertFalse(Updater.isAllowedRedirectUrl(URL("https://evil@github.com/x")))
        assertFalse(Updater.isAllowedRedirectUrl(URL("https://evil.example/x")))
    }

    @Test
    fun parseRelease_acceptsStableReleaseAndParsesAssetsAndNotes() {
        val json = validReleaseJson()
        val result = Updater.parseRelease(json)
        assertTrue("Beklenen Ok, gelen $result", result is ReleaseParseResult.Ok)
        val info = (result as ReleaseParseResult.Ok).info
        assertEquals("v0.1.1", info.version)
        assertEquals("${baseV011}FatigueLab-v0.1.1.apk", info.downloadUrl)
        assertEquals("${baseV011}FatigueLab-v0.1.1.apk.sha256", info.sha256Url)
        assertEquals(94300000L, info.sizeBytes)
        assertEquals("• Düzeltme: kararlı sürüm\n• Yeni özellik", info.notes)
    }

    @Test
    fun parseRelease_rejectsDraftPrereleaseAndPrereleaseTag() {
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.NOT_STABLE),
            Updater.parseRelease(validReleaseJson(draft = true)),
        )
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.NOT_STABLE),
            Updater.parseRelease(validReleaseJson(prerelease = true)),
        )
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.NOT_STABLE),
            Updater.parseRelease(validReleaseJson(tag = "v0.1.0-deneme", apkName = "FatigueLab-v0.1.0-deneme.apk")),
        )
    }

    @Test
    fun parseRelease_rejectsMalformedAndMissingApk() {
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED),
            Updater.parseRelease("bozuk json"),
        )
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED),
            Updater.parseRelease("""{"message":"Not Found"}"""),
        )
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.MALFORMED),
            Updater.parseRelease("""{"tag_name":"v0.1.1","draft":"evet","prerelease":false,"assets":[]}"""),
        )
        assertEquals(
            ReleaseParseResult.Failure(ReleaseParseFailure.MISSING_APK),
            Updater.parseRelease("""{"tag_name":"v0.1.1","draft":false,"prerelease":false,"assets":[]}"""),
        )
        val noApk = """
            {"tag_name":"v0.1.1","draft":false,"prerelease":false,"assets":[
              {"name":"notes.txt","browser_download_url":"${baseV011}notes.txt","size":5}
            ]}
        """.trimIndent()
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.MISSING_APK), Updater.parseRelease(noApk))
    }

    @Test
    fun parseRelease_rejectsUntrustedApkAndShaUrls() {
        val evilApk = validReleaseJson(apkUrl = "https://evil.example/FatigueLab-v0.1.1.apk", shaUrl = null)
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL), Updater.parseRelease(evilApk))

        val wrongRepo = validReleaseJson(
            apkUrl = "https://github.com/lyldz/rasit/releases/download/v0.1.1/FatigueLab-v0.1.1.apk",
            shaUrl = null,
        )
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL), Updater.parseRelease(wrongRepo))

        val tagMismatch = validReleaseJson(
            apkUrl = "https://github.com/lyldz/FatigueLab/releases/download/v0.1.2/FatigueLab-v0.1.1.apk",
            shaUrl = null,
        )
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL), Updater.parseRelease(tagMismatch))

        val evilSha = validReleaseJson(shaUrl = "https://evil.example/sha.txt")
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL), Updater.parseRelease(evilSha))

        // Beklenen `<apk>.sha256` adı var ama adresi güvenilir değil: sessizce atlanmaz.
        val wrongShaName = validReleaseJson(
            shaUrl = "https://github.com/lyldz/FatigueLab/releases/download/v0.1.1/other.sha256",
        )
        assertEquals(ReleaseParseResult.Failure(ReleaseParseFailure.UNTRUSTED_URL), Updater.parseRelease(wrongShaName))

        // Farklı adlı bir checksum asset'i yok sayılır; seçilen APK'nın .sha256'sı yoktur.
        val otherShaName = """
            {"tag_name":"v0.1.1","draft":false,"prerelease":false,"assets":[
              {"name":"FatigueLab-v0.1.1.apk","browser_download_url":"${baseV011}FatigueLab-v0.1.1.apk","size":2},
              {"name":"other.sha256","browser_download_url":"${baseV011}other.sha256","size":90}
            ]}
        """.trimIndent()
        val info = (Updater.parseRelease(otherShaName) as ReleaseParseResult.Ok).info
        assertNull(info.sha256Url)
    }

    @Test
    fun parseRelease_withoutShaLeavesShaNullAndPrefersTagNamedApk() {
        val noSha = validReleaseJson(shaUrl = null)
        val infoNoSha = (Updater.parseRelease(noSha) as ReleaseParseResult.Ok).info
        assertNull(infoNoSha.sha256Url)

        val twoApks = """
            {"tag_name":"v0.1.1","draft":false,"prerelease":false,"assets":[
              {"name":"other.apk","browser_download_url":"${baseV011}other.apk","size":1},
              {"name":"FatigueLab-v0.1.1.apk","browser_download_url":"${baseV011}FatigueLab-v0.1.1.apk","size":2}
            ]}
        """.trimIndent()
        val info = (Updater.parseRelease(twoApks) as ReleaseParseResult.Ok).info
        assertEquals("${baseV011}FatigueLab-v0.1.1.apk", info.downloadUrl)
        assertEquals(2L, info.sizeBytes)
    }

    @Test
    fun parsesSha256AndHashesFile() {
        val hash = "a".repeat(64)
        assertEquals(hash, Updater.parseSha256("$hash  FatigueLab-v0.1.1.apk\n"))
        assertEquals(hash, Updater.parseSha256(hash.uppercase()))
        assertNull(Updater.parseSha256("not a hash"))
        assertNull(Updater.parseSha256("abc  file"))
        assertNull(Updater.parseSha256(""))

        val dir = Files.createTempDirectory("fatiguelab-hash-test").toFile()
        try {
            val file = File(dir, "x.apk").apply { writeBytes("fatiguelab".toByteArray()) }
            assertEquals(sha256Hex("fatiguelab".toByteArray()), Updater.sha256Of(file))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun signatureComparison_requiresArchiveCertsAndMatchesReadableInstalledCerts() {
        assertFalse(Updater.signingCertificatesMatch(null, setOf("own")))
        assertFalse(Updater.signingCertificatesMatch(emptySet(), setOf("own")))
        assertFalse(Updater.signingCertificatesMatch(setOf("apk"), setOf("own")))
        assertTrue(Updater.signingCertificatesMatch(setOf("apk"), emptySet()))
        assertTrue(Updater.signingCertificatesMatch(setOf("apk"), null))
        assertTrue(Updater.signingCertificatesMatch(setOf("same"), setOf("same")))
    }

    @Test
    fun cleanupStaleUpdates_deletesOnlyOldFiles() {
        val dir = Files.createTempDirectory("fatiguelab-updates-test").toFile()
        try {
            val now = 1_800_000_000_000L
            val old = File(dir, "old.apk").apply {
                writeText("old")
                setLastModified(now - Updater.STALE_UPDATE_MS - 1000L)
            }
            val fresh = File(dir, "fresh.apk").apply {
                writeText("fresh")
                setLastModified(now - 60_000L)
            }
            assertEquals(1, Updater.cleanupStaleUpdates(dir, now))
            assertFalse(old.exists())
            assertTrue(fresh.exists())
            assertEquals(0, Updater.cleanupStaleUpdates(File(dir, "missing"), now))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun progressFormatting_showsMbAndPercent() {
        assertEquals("0,0 MB", formatUpdateProgress(0L, 0L))
        assertEquals("12,0 MB", formatUpdateProgress(12L * 1024 * 1024, -1L))
        val text = formatUpdateProgress(12L * 1024 * 1024, 52L * 1024 * 1024)
        assertTrue(text.startsWith("12,0 MB / 52,0 MB · %"))
        assertTrue(text.endsWith("%23"))
        assertTrue(formatUpdateProgress(200L, 100L).endsWith("%100"))
    }

    @Test
    fun fetchLatest_sendsHeadersAndParsesStableRelease() {
        val seenAccept = AtomicReference<String?>(null)
        val seenUserAgent = AtomicReference<String?>(null)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/releases/latest") { exchange ->
            seenAccept.set(exchange.requestHeaders.getFirst("Accept"))
            seenUserAgent.set(exchange.requestHeaders.getFirst("User-Agent"))
            val bytes = validReleaseJson(body = "- **Düzeltme:** hata giderildi").toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/releases/latest"
            val result = runBlocking {
                Updater.fetchLatest(url, isAllowedUrl = { it.host == "127.0.0.1" })
            }
            assertTrue(result is UpdateCheckResult.Available)
            val info = (result as UpdateCheckResult.Available).info
            assertEquals("v0.1.1", info.version)
            assertEquals("${baseV011}FatigueLab-v0.1.1.apk", info.downloadUrl)
            assertEquals("${baseV011}FatigueLab-v0.1.1.apk.sha256", info.sha256Url)
            assertEquals("• Düzeltme: hata giderildi", info.notes)
            assertEquals("application/vnd.github+json", seenAccept.get())
            assertEquals(Updater.USER_AGENT, seenUserAgent.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fetchLatest_mapsHttpAndPayloadErrorsWithoutThrowing() {
        val responses = mapOf(
            "/403" to (403 to """{"message":"API rate limit exceeded"}"""),
            "/404" to (404 to """{"message":"Not Found"}"""),
            "/500" to (500 to "server error"),
            "/malformed" to (200 to "bozuk"),
            "/prerelease" to (200 to validReleaseJson(prerelease = true)),
            "/draft" to (200 to validReleaseJson(draft = true)),
            "/missing-apk" to (200 to """{"tag_name":"v0.1.1","draft":false,"prerelease":false,"assets":[]}"""),
            "/untrusted" to (200 to validReleaseJson(apkUrl = "https://evil.example/x.apk", shaUrl = null)),
            "/wrong-tag" to (200 to validReleaseJson(tag = "v0.1.0-deneme", apkName = "FatigueLab-v0.1.0-deneme.apk")),
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        responses.forEach { (path, response) ->
            server.createContext(path) { exchange ->
                val bytes = response.second.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(response.first, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val port = server.address.port
            suspend fun fetch(path: String): UpdateCheckResult = Updater.fetchLatest(
                "http://127.0.0.1:$port$path",
                isAllowedUrl = { it.host == "127.0.0.1" && it.port == port },
            )

            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.RATE_LIMITED), runBlocking { fetch("/403") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.NO_STABLE_RELEASE), runBlocking { fetch("/404") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.HTTP_ERROR), runBlocking { fetch("/500") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.INVALID_RESPONSE), runBlocking { fetch("/malformed") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.NO_STABLE_RELEASE), runBlocking { fetch("/prerelease") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.NO_STABLE_RELEASE), runBlocking { fetch("/draft") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.MISSING_APK), runBlocking { fetch("/missing-apk") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.UNTRUSTED_URL), runBlocking { fetch("/untrusted") })
            assertEquals(UpdateCheckResult.Failed(UpdateCheckError.NO_STABLE_RELEASE), runBlocking { fetch("/wrong-tag") })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fetchLatest_networkErrorIsMappedToNetwork() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        val port = server.address.port
        server.stop(0)
        val result = Updater.fetchLatest(
            "http://127.0.0.1:$port/releases/latest",
            isAllowedUrl = { it.host == "127.0.0.1" && it.port == port },
        )
        assertEquals(UpdateCheckResult.Failed(UpdateCheckError.NETWORK), result)
    }

    @Test
    fun open_appliesHeadersBeforeConnectAcrossRedirects() {
        val recordedHeaders = CopyOnWriteArrayList<Pair<String?, String?>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/start") { exchange ->
            recordedHeaders.add(
                exchange.requestHeaders.getFirst("Accept") to exchange.requestHeaders.getFirst("User-Agent"),
            )
            exchange.responseHeaders.add("Location", "/final")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/final") { exchange ->
            recordedHeaders.add(
                exchange.requestHeaders.getFirst("Accept") to exchange.requestHeaders.getFirst("User-Agent"),
            )
            val bytes = "ok".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val port = server.address.port
            val conn = Updater.open(
                url = "http://127.0.0.1:$port/start",
                timeout = 5000,
                headers = mapOf("Accept" to "application/vnd.github+json"),
                isAllowedUrl = { it.host == "127.0.0.1" && it.port == port },
            )
            try {
                assertEquals(200, conn.responseCode)
                assertEquals("ok", conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
            assertEquals(
                listOf(
                    "application/vnd.github+json" to Updater.USER_AGENT,
                    "application/vnd.github+json" to Updater.USER_AGENT,
                ),
                recordedHeaders.toList(),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun open_rejectsUntrustedInitialUrlAndUntrustedRedirectAndTooManyRedirects() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/start") { exchange ->
            exchange.responseHeaders.add("Location", "/final")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/loop") { exchange ->
            exchange.responseHeaders.add("Location", "/loop")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            val port = server.address.port
            try {
                Updater.open("http://127.0.0.1:$port/start", 5000).disconnect()
                fail("Untrusted URL IOException bekleniyordu")
            } catch (e: IOException) {
                assertEquals("Untrusted URL host", e.message)
            }
            try {
                Updater.open(
                    "http://127.0.0.1:$port/start",
                    5000,
                    isAllowedUrl = { it.path == "/start" },
                ).disconnect()
                fail("Untrusted redirect IOException bekleniyordu")
            } catch (e: IOException) {
                assertEquals("Untrusted redirect host", e.message)
            }
            try {
                Updater.open(
                    "http://127.0.0.1:$port/loop",
                    5000,
                    isAllowedUrl = { it.host == "127.0.0.1" && it.port == port },
                ).disconnect()
                fail("Too many redirects IOException bekleniyordu")
            } catch (e: IOException) {
                assertEquals("Too many redirects", e.message)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun fetchLatest_rethrowsCancellationException() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/start"
            try {
                runBlocking {
                    Updater.fetchLatest(url) { throw CancellationException("cancelled") }
                }
                fail("CancellationException yutulmamalıydı")
            } catch (e: CancellationException) {
                assertEquals("cancelled", e.message)
            }
        } finally {
            server.stop(0)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun localInfo(port: Int, shaPath: String?, size: Long = 16L) = UpdateInfo(
        version = "v0.1.2",
        downloadUrl = "http://127.0.0.1:$port/apk",
        notes = "",
        sizeBytes = size,
        sha256Url = shaPath?.let { "http://127.0.0.1:$port$it" },
    )

    private fun localRedirect(port: Int): (URL) -> Boolean =
        { url -> url.host == "127.0.0.1" && url.port == port }

    @Test
    fun downloadToDir_withSha256_verifiesCleansStaleAndPartialAndReportsProgress() = runBlocking {
        val apkBytes = "fatiguelab-fake-apk-content".toByteArray()
        val hash = sha256Hex(apkBytes)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            exchange.sendResponseHeaders(200, apkBytes.size.toLong())
            exchange.responseBody.use { it.write(apkBytes) }
        }
        server.createContext("/sha") { exchange ->
            val body = "$hash  FatigueLab-v0.1.2.apk\n".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-ok").toFile()
        try {
            val stale = File(dir, "stale.apk").apply {
                writeText("old")
                setLastModified(System.currentTimeMillis() - Updater.STALE_UPDATE_MS - 1000L)
            }
            val partial = File(dir, "fatiguelab-partial.apk").apply { writeText("partial") }
            val port = server.address.port
            val progress = ArrayList<Pair<Long, Long>>()
            val result = Updater.downloadToDir(
                info = localInfo(port, "/sha", apkBytes.size.toLong()),
                dir = dir,
                onProgress = { done, total -> progress.add(done to total) },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
            )
            assertTrue("Beklenen Ok, gelen $result", result is DownloadResult.Ok)
            val file = (result as DownloadResult.Ok).file
            assertTrue(file.exists())
            assertArrayEquals(apkBytes, file.readBytes())
            assertFalse(stale.exists())
            assertFalse(partial.exists())
            assertTrue(progress.isNotEmpty())
            assertEquals(apkBytes.size.toLong(), progress.last().first)
            assertEquals(apkBytes.size.toLong(), progress.last().second)
        } finally {
            dir.deleteRecursively()
            server.stop(0)
        }
    }

    @Test
    fun downloadToDir_hashMismatchDeletesTempAndIsDistinctFromNetworkError() = runBlocking {
        val apkBytes = "apk-bytes".toByteArray()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            exchange.sendResponseHeaders(200, apkBytes.size.toLong())
            exchange.responseBody.use { it.write(apkBytes) }
        }
        server.createContext("/badsha") { exchange ->
            val body = ("b".repeat(64) + "  FatigueLab.apk\n").toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/invalidsha") { exchange ->
            val body = "not-a-sha".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/sha404") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/apk404") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/goodsha") { exchange ->
            val body = (sha256Hex(apkBytes) + "  FatigueLab.apk\n").toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-mismatch").toFile()
        try {
            val port = server.address.port
            suspend fun runDownload(info: UpdateInfo): DownloadResult = Updater.downloadToDir(
                info = info,
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
            )
            val baseInfo = localInfo(port, "/badsha", apkBytes.size.toLong())
            assertEquals(DownloadResult.HashMismatch, runDownload(baseInfo))
            assertTrue(dir.listFiles().orEmpty().isEmpty())
            assertEquals(
                DownloadResult.HashMismatch,
                runDownload(baseInfo.copy(sha256Url = "http://127.0.0.1:$port/invalidsha")),
            )
            assertTrue(dir.listFiles().orEmpty().isEmpty())
            assertEquals(
                DownloadResult.NetworkError,
                runDownload(baseInfo.copy(sha256Url = "http://127.0.0.1:$port/sha404")),
            )
            assertEquals(
                DownloadResult.NetworkError,
                runDownload(
                    localInfo(port, "/goodsha", apkBytes.size.toLong())
                        .copy(downloadUrl = "http://127.0.0.1:$port/apk404"),
                ),
            )
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            dir.deleteRecursively()
            server.stop(0)
        }
    }

    @Test
    fun downloadToDir_withoutSha_acceptsAndIncompatibleApkIsRejected() = runBlocking {
        val apkBytes = "apk-bytes".toByteArray()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            exchange.sendResponseHeaders(200, apkBytes.size.toLong())
            exchange.responseBody.use { it.write(apkBytes) }
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-compat").toFile()
        try {
            val port = server.address.port
            val ok = Updater.downloadToDir(
                info = localInfo(port, shaPath = null, size = apkBytes.size.toLong()),
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
            )
            assertTrue(ok is DownloadResult.Ok)
            (ok as DownloadResult.Ok).file.delete()

            val incompatible = Updater.downloadToDir(
                info = localInfo(port, shaPath = null, size = apkBytes.size.toLong()),
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { false },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
            )
            assertEquals(DownloadResult.IncompatibleApk, incompatible)
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            dir.deleteRecursively()
            server.stop(0)
        }
    }

    @Test
    fun downloadToDir_rejectsOversizedApkByInfoLengthAndStreamingBodyLimit() = runBlocking {
        val apkBytes = ByteArray(64) { 7 }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            exchange.sendResponseHeaders(200, apkBytes.size.toLong())
            exchange.responseBody.use { it.write(apkBytes) }
        }
        server.createContext("/chunked-apk") { exchange ->
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(apkBytes) }
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-size").toFile()
        try {
            val port = server.address.port
            val tooLargeInfo = Updater.downloadToDir(
                info = localInfo(port, shaPath = null, size = 1024L),
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
                maxApkBytes = 32L,
            )
            assertEquals(DownloadResult.Failed, tooLargeInfo)
            assertTrue(dir.listFiles().orEmpty().isEmpty())

            val contentLengthTooLarge = Updater.downloadToDir(
                info = localInfo(port, shaPath = null, size = 16L),
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
                maxApkBytes = 32L,
            )
            assertEquals(DownloadResult.Failed, contentLengthTooLarge)
            assertTrue(dir.listFiles().orEmpty().isEmpty())

            val streamingTooLarge = Updater.downloadToDir(
                info = localInfo(port, shaPath = null, size = 16L)
                    .copy(downloadUrl = "http://127.0.0.1:$port/chunked-apk"),
                dir = dir,
                onProgress = { _, _ -> },
                verifyApk = { true },
                urlValidator = { true },
                redirectValidator = localRedirect(port),
                maxApkBytes = 32L,
            )
            assertEquals(DownloadResult.Failed, streamingTooLarge)
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            dir.deleteRecursively()
            server.stop(0)
        }
    }

    @Test
    fun downloadToDir_cancellationDeletesPartialFileAndRethrows() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        val chunk = ByteArray(64 * 1024)
        server.createContext("/slow") { exchange ->
            exchange.sendResponseHeaders(200, 50_000_000L)
            try {
                exchange.responseBody.use { out ->
                    while (true) {
                        out.write(chunk)
                        out.flush()
                        Thread.sleep(10)
                    }
                }
            } catch (_: IOException) {
                // İstemci iptal edince bağlantı kapanır.
            }
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-cancel").toFile()
        try {
            val port = server.address.port
            val info = UpdateInfo(
                version = "v0.1.2",
                downloadUrl = "http://127.0.0.1:$port/slow",
                notes = "",
                sizeBytes = 50_000_000L,
                sha256Url = null,
            )
            val started = CompletableDeferred<Unit>()
            val job = launch(Dispatchers.Default) {
                Updater.downloadToDir(
                    info = info,
                    dir = dir,
                    onProgress = { done, _ -> if (done > 0L) started.complete(Unit) },
                    verifyApk = { true },
                    urlValidator = { true },
                    redirectValidator = localRedirect(port),
                )
            }
            withTimeout(10_000) { started.await() }
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            dir.deleteRecursively()
            server.stop(0)
            (server.executor as? ExecutorService)?.shutdownNow()
        }
    }

    @Test
    fun downloadToDir_cancellationWhileWaitingForResponseCodeAbortsPromptly() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        val requestSeen = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.createContext("/hang") { exchange ->
            requestSeen.countDown()
            try {
                release.await(15, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            exchange.close()
        }
        server.start()
        val dir = Files.createTempDirectory("fatiguelab-dl-hang").toFile()
        try {
            val port = server.address.port
            val info = UpdateInfo(
                version = "v0.1.2",
                downloadUrl = "http://127.0.0.1:$port/hang",
                notes = "",
                sizeBytes = 4096L,
                sha256Url = null,
            )
            val job = launch(Dispatchers.Default) {
                Updater.downloadToDir(
                    info = info,
                    dir = dir,
                    onProgress = { _, _ -> },
                    verifyApk = { true },
                    urlValidator = { true },
                    redirectValidator = localRedirect(port),
                )
            }
            assertTrue(requestSeen.await(5, TimeUnit.SECONDS))
            withTimeout(3_000) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            release.countDown()
            dir.deleteRecursively()
            server.stop(0)
            (server.executor as? ExecutorService)?.shutdownNow()
        }
    }

    @Test
    fun fetchLatest_cancellationWhileBodyStalledReturnsPromptly() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        val requestSeen = CountDownLatch(1)
        val bodyStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.createContext("/releases") { exchange ->
            requestSeen.countDown()
            try {
                exchange.sendResponseHeaders(200, 1000)
                exchange.responseBody.use { out ->
                    out.write(42)
                    out.flush()
                    bodyStarted.countDown()
                    release.await(10, TimeUnit.SECONDS)
                }
            } catch (_: IOException) {
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        server.start()
        try {
            val port = server.address.port
            val job = launch(Dispatchers.Default) {
                runCatching {
                    Updater.fetchLatest(
                        "http://127.0.0.1:$port/releases",
                        isAllowedUrl = { it.host == "127.0.0.1" && it.port == port },
                    )
                }
            }
            assertTrue(requestSeen.await(5, TimeUnit.SECONDS))
            assertTrue(bodyStarted.await(5, TimeUnit.SECONDS))
            delay(150)
            val start = System.nanoTime()
            job.cancel()
            val cancelMs = (System.nanoTime() - start) / 1_000_000
            assertTrue("fetchLatest cancel() ${cancelMs}ms blokladı", cancelMs < 1_000)
            withTimeout(3_000) { job.join() }
            assertTrue(job.isCancelled)
        } finally {
            release.countDown()
            server.stop(0)
            (server.executor as? ExecutorService)?.shutdownNow()
        }
    }
}
