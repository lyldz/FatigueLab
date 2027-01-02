package com.fatiguelab.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.kotlinx.json.json
import com.fatiguelab.app.domain.model.LiftosaurExerciseData
import com.fatiguelab.app.domain.model.LiftosaurHistoryPage
import com.fatiguelab.app.domain.model.LiftosaurHistoryRecord
import com.fatiguelab.app.domain.model.LiftosaurNextWorkout
import com.fatiguelab.app.domain.model.LiftosaurProgram
import com.fatiguelab.app.domain.model.LiftosaurProgramSummary
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Liftosaur REST API istemcisi (Base URL: `https://www.liftosaur.com/api/v1`).
 *
 * **Yalnızca salt-okunur GET istekleri yapar.** Program değiştiren/yeniden
 * adlandıran POST/PUT/DELETE çağrıları bilinçli olarak yoktur.
 *
 * API anahtarı istek başına `Authorization: Bearer <api_key>` başlığıyla
 * geçirilir; istemci örneğinde saklanmaz, loglanmaz ve `toString()` içinde yer
 * almaz.
 */
class LiftosaurApiClient(
    private val httpClient: HttpClient,
    private val json: Json = DefaultJson,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxHistoryPages: Int = DEFAULT_MAX_HISTORY_PAGES,
) {
    /** Kullanıcının tüm programlarını listeler. */
    suspend fun listPrograms(apiKey: String): ApiResult<List<LiftosaurProgramSummary>> =
        requestData<ProgramsDataDto>(apiKey, "/programs")
            .mapResult { dto -> dto.programs.map { it.toDomain() } }

    /** Aktif programı (`id=current`) program metniyle birlikte getirir. */
    suspend fun getCurrentProgram(apiKey: String): ApiResult<LiftosaurProgram> =
        getProgram(apiKey, CURRENT_PROGRAM_ID)

    /** Belirtilen programı getirir; `programId = "current"` aktif programı döner. */
    suspend fun getProgram(apiKey: String, programId: String): ApiResult<LiftosaurProgram> {
        val safeId = programId.trim().ifEmpty { CURRENT_PROGRAM_ID }.encodeURLPathPart()
        return requestData<ProgramDto>(apiKey, "/programs/$safeId")
            .mapResult { it.toDomain() }
    }

    /** Aktif programın sıradaki antrenman bilgisini (hafta/gün/gün adı) getirir. */
    suspend fun getNextWorkout(apiKey: String): ApiResult<LiftosaurNextWorkout?> =
        requestData<NextWorkoutDataDto>(apiKey, "/workout/next")
            .mapResult { it.workout?.toDomain() }

    /** Tek bir geçmiş sayfası getirir (`cursor` veya `offset` desteğiyle). */
    suspend fun getHistoryPage(
        apiKey: String,
        limit: Int = DEFAULT_HISTORY_PAGE_SIZE,
        startDate: String? = null,
        endDate: String? = null,
        cursor: String? = null,
        offset: Int? = null,
    ): ApiResult<LiftosaurHistoryPage> {
        val safeLimit = limit.coerceIn(1, MAX_HISTORY_PAGE_SIZE)
        return requestData<HistoryDataDto>(apiKey, "/history") {
            parameter("limit", safeLimit)
            startDate?.takeIf { it.isNotBlank() }?.let { parameter("startDate", it) }
            endDate?.takeIf { it.isNotBlank() }?.let { parameter("endDate", it) }
            cursor?.takeIf { it.isNotBlank() }?.let { parameter("cursor", it) }
            offset?.takeIf { it > 0 }?.let { parameter("offset", it) }
        }.mapResult { it.toDomain() }
    }

    /**
     * Tüm geçmiş sayfalarını döngü korumalı biçimde toplar.
     *
     * - Sunucu `nextCursor` döndürdüğünde cursor ile ilerler; aynı cursor
     *   tekrar görülürse veya `maxHistoryPages` aşılırsa durur.
     * - `nextCursor` yok ama `hasMore=true` ise offset ile ilerler; yeni kayıt
     *   eklenmiyorsa (sunucu offset'i yok sayıyorsa) döngüyü kırar.
     */
    suspend fun getAllHistory(
        apiKey: String,
        startDate: String? = null,
        endDate: String? = null,
        pageSize: Int = DEFAULT_HISTORY_PAGE_SIZE,
        maxPages: Int = maxHistoryPages,
    ): ApiResult<List<LiftosaurHistoryRecord>> {
        val safePageSize = pageSize.coerceIn(1, MAX_HISTORY_PAGE_SIZE)
        val safeMaxPages = maxPages.coerceAtLeast(1).coerceAtMost(MAX_SAFE_HISTORY_PAGES)
        val collected = LinkedHashMap<String, LiftosaurHistoryRecord>()
        val seenCursors = HashSet<String>()
        var cursor: String? = null
        var offset = 0
        var pageCount = 0
        var anonymousIndex = 0

        while (pageCount < safeMaxPages) {
            val result = getHistoryPage(
                apiKey = apiKey,
                limit = safePageSize,
                startDate = startDate,
                endDate = endDate,
                cursor = cursor,
                offset = if (cursor == null && offset > 0) offset else null,
            )
            val page = when (result) {
                is ApiResult.Success -> result.data
                is ApiResult.Unauthorized -> return result
                is ApiResult.RateLimited -> return result
                is ApiResult.NetworkError -> return result
                is ApiResult.ParseError -> return result
                is ApiResult.HttpError -> return result
            }
            pageCount++

            var added = 0
            for (record in page.records) {
                if (record.id.isNotBlank()) {
                    if (collected.putIfAbsent(record.id, record) == null) added++
                } else {
                    // ID'siz kayıtları da kaybetmemek için sıralı sentinel anahtar.
                    collected["__anon_${anonymousIndex++}"] = record
                    added++
                }
            }

            val nextCursor = page.nextCursor?.trim()?.takeIf { it.isNotEmpty() }
            val hasMore = page.hasMore || nextCursor != null
            if (!hasMore) break

            if (nextCursor != null) {
                if (nextCursor == cursor || !seenCursors.add(nextCursor)) break
                cursor = nextCursor
            } else {
                if (page.records.isEmpty()) break
                offset += page.records.size
                if (added == 0) break
            }
        }

        return ApiResult.Success(collected.values.toList())
    }

    /** 1RM ve kas eşleşmeleri (`muscleMultipliers`) dahil tüm egzersiz verilerini getirir. */
    suspend fun getExerciseData(apiKey: String): ApiResult<List<LiftosaurExerciseData>> =
        requestData<ExerciseDataListDto>(apiKey, "/exercise-data")
            .mapResult { dto -> dto.all().map { it.toDomain() } }

    /** Tek bir egzersiz anahtarının verisini getirir (`squat_barbell` gibi). */
    suspend fun getExerciseData(apiKey: String, key: String): ApiResult<LiftosaurExerciseData> {
        val safeKey = key.trim().encodeURLPathPart()
        return requestData<ExerciseDataDto>(apiKey, "/exercise-data/$safeKey")
            .mapResult { it.toDomain() }
    }

    override fun toString(): String = "LiftosaurApiClient(baseUrl=$baseUrl)"

    private fun resolveUrl(path: String): String = "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"

    private suspend inline fun <reified T> requestData(
        apiKey: String,
        path: String,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): ApiResult<T> {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return ApiResult.Unauthorized(401, "Liftosaur API anahtarı girilmemiş.")
        }
        if (!key.startsWith(API_KEY_PREFIX)) {
            return ApiResult.Unauthorized(401, "Liftosaur API anahtarı '$API_KEY_PREFIX' ile başlamalıdır.")
        }

        val response: HttpResponse = try {
            httpClient.get(resolveUrl(path)) {
                header(HttpHeaders.Authorization, "Bearer $key")
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                header(HttpHeaders.UserAgent, USER_AGENT)
                configure()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (io: IOException) {
            return ApiResult.NetworkError("Ağ hatası: Liftosaur sunucusuna ulaşılamadı.", io)
        } catch (timeout: Exception) {
            return ApiResult.NetworkError("Ağ hatası veya zaman aşımı oluştu.", timeout)
        }

        val status = response.status.value
        if (status in 200..299) {
            return try {
                val envelope = response.body<LiftosaurEnvelope<T>>()
                val data = envelope.data
                if (data != null) {
                    ApiResult.Success(data)
                } else {
                    val error = envelope.error
                    if (error != null) {
                        ApiResult.HttpError(status, error.message.takeIf { it.isNotBlank() }, error.code.takeIf { it.isNotBlank() })
                    } else {
                        ApiResult.ParseError("API yanıtında beklenen 'data' alanı bulunamadı.")
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (parseFailure: Throwable) {
                ApiResult.ParseError(
                    message = "API yanıtı ayrıştırılamadı (geçersiz JSON veya beklenmeyen şema).",
                    cause = parseFailure,
                )
            }
        }

        val errorText = runCatching { response.bodyAsText() }.getOrNull()
        val parsedError = errorText?.let { parseErrorBody(it) }
        val message = parsedError?.message?.takeIf { it.isNotBlank() }
        val errorCode = parsedError?.code?.takeIf { it.isNotBlank() }

        return when (status) {
            401, 403 -> ApiResult.Unauthorized(
                statusCode = status,
                message = message ?: if (status == 401) {
                    "API anahtarı geçersiz veya eksik."
                } else {
                    "Liftosaur API erişimi için aktif abonelik gerekiyor."
                },
            )

            429 -> ApiResult.RateLimited(
                retryAfterSeconds = parseRetryAfterSeconds(response.headers[HttpHeaders.RetryAfter]),
                message = message ?: "Liftosaur API istek sınırı aşıldı.",
            )

            else -> ApiResult.HttpError(
                statusCode = status,
                message = message ?: "Liftosaur API hatası (HTTP $status).",
                errorCode = errorCode,
            )
        }
    }

    private fun parseErrorBody(text: String): LiftosaurErrorDto? {
        if (text.isBlank()) return null
        return runCatching {
            val envelope = json.decodeFromString<LiftosaurEnvelope<JsonElement>>(text)
            envelope.error
        }.getOrNull()
    }

    private fun parseRetryAfterSeconds(headerValue: String?): Long? {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { return it.coerceAtLeast(0L) }
        return try {
            val target = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            ((target - clock()) / 1000L).coerceAtLeast(0L)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.liftosaur.com/api/v1"
        const val CURRENT_PROGRAM_ID = "current"
        const val USER_AGENT = "FatigueLab-Android/0.1.0"
        const val API_KEY_PREFIX = "lftsk_"
        const val DEFAULT_HISTORY_PAGE_SIZE = 200
        const val MAX_HISTORY_PAGE_SIZE = 200
        const val DEFAULT_MAX_HISTORY_PAGES = 50
        const val MAX_SAFE_HISTORY_PAGES = 200

        const val REQUEST_TIMEOUT_MILLIS = 30_000L
        const val CONNECT_TIMEOUT_MILLIS = 15_000L
        const val SOCKET_TIMEOUT_MILLIS = 30_000L

        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            coerceInputValues = true
        }

        /** OkHttp motoru + ContentNegotiation + makul zaman aşımlarıyla istemci üretir. */
        fun createHttpClient(json: Json = DefaultJson): HttpClient = HttpClient(OkHttp) {
            expectSuccess = false
            install(ContentNegotiation) {
                json(json)
            }
            install(HttpTimeout) {
                requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
                socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
            }
            engine {
                config {
                    retryOnConnectionFailure(true)
                }
            }
        }

        fun createDefault(): LiftosaurApiClient = LiftosaurApiClient(
            httpClient = createHttpClient(DefaultJson),
            json = DefaultJson,
        )
    }
}
