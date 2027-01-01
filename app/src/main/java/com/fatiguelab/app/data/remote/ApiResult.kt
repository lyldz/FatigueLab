package com.fatiguelab.app.data.remote

/** Liftosaur REST istemcisinin temiz, sealed sonuç tipi. */
sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>

    /** 401/403: API anahtarı yok/geçersiz veya aktif abonelik yok. */
    data class Unauthorized(
        val statusCode: Int,
        val message: String? = null,
    ) : ApiResult<Nothing>

    /** 429: istek sınırı; `Retry-After` saniye cinsinden opsiyoneldir. */
    data class RateLimited(
        val retryAfterSeconds: Long? = null,
        val message: String? = null,
    ) : ApiResult<Nothing>

    /** Ağ/bağlantı/zaman aşımı hataları. */
    data class NetworkError(
        val message: String,
        val cause: Throwable? = null,
    ) : ApiResult<Nothing>

    /** Gövde bozuk/eksik veya JSON şemaya uymuyor. */
    data class ParseError(
        val message: String,
        val cause: Throwable? = null,
    ) : ApiResult<Nothing>

    /** 2xx dışı diğer HTTP hataları (4xx/5xx). */
    data class HttpError(
        val statusCode: Int,
        val message: String? = null,
        val errorCode: String? = null,
    ) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.mapResult(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data))
    is ApiResult.Unauthorized -> this
    is ApiResult.RateLimited -> this
    is ApiResult.NetworkError -> this
    is ApiResult.ParseError -> this
    is ApiResult.HttpError -> this
}

fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Success)?.data
