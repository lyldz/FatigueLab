package com.fatiguelab.app.data.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * HTTP iptal yardımcıları.
 *
 * JDK `HttpURLConnection.disconnect()` gövde okuması askıdayken `MeteredStream` kilidini
 * bekleyebilir ve `InputStream.read()` iptal edilemez. Bu nedenle:
 * - İptal handler'ı `disconnect()` çağrısını çağıran thread'de senkron çalıştırmaz;
 *   daemon iş parçacıklarına devreder.
 * - Gövde okuması ayrı bir daemon okuyucu iş parçacığında yapılır ve coroutine'e kanal
 *   üzerinden aktarılır; coroutine iptal edildiğinde çağıran taraf beklemeden sonlanır,
 *   geçici dosya/tampon temizliği hemen yapılır.
 *
 * Okuyucu görevler sınırlı sayıda daemon thread kullanan bir havuza verilir; havuz
 * dolduğunda istek askıda bırakılmaz, hızlı bir `IOException` ile reddedilir. İptal
 * temizliği ayrı, küçük ve garantili bir daemon havuzunda çalışır.
 */
object HttpCancellation {
    internal const val IO_POOL_MAX_THREADS = 8
    internal const val DISCONNECT_POOL_MAX_THREADS = 2

    private const val KEEP_ALIVE_SECONDS = 30L

    private val ioExecutor: ThreadPoolExecutor = ThreadPoolExecutor(
        0,
        IO_POOL_MAX_THREADS,
        KEEP_ALIVE_SECONDS,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        daemonThreadFactory("fatiguelab-http-io"),
    )

    private val disconnectExecutor: ThreadPoolExecutor = ThreadPoolExecutor(
        DISCONNECT_POOL_MAX_THREADS,
        DISCONNECT_POOL_MAX_THREADS,
        KEEP_ALIVE_SECONDS,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(),
        daemonThreadFactory("fatiguelab-http-disconnect"),
    )

    private fun daemonThreadFactory(prefix: String): ThreadFactory {
        val counter = AtomicInteger(0)
        return ThreadFactory { runnable ->
            Thread(runnable, "$prefix-${counter.incrementAndGet()}").apply { isDaemon = true }
        }
    }

    fun disconnectAsync(connection: HttpURLConnection) {
        runCatching {
            disconnectExecutor.execute { runCatching { connection.disconnect() } }
        }
    }

    /**
     * Bir coroutine Job'ına bağlı bağlantıları iptal handler'ıyla yönetir.
     * [attach] edilen her bağlantı için `disconnectAsync` en fazla bir kez çağrılır.
     */
    class CancelScope(private val job: Job?) {
        private val current = AtomicReference<HttpURLConnection?>(null)
        private var handle: DisposableHandle? = null

        @OptIn(InternalCoroutinesApi::class)
        fun attach(connection: HttpURLConnection) {
            val previous = current.getAndSet(connection)
            handle?.dispose()
            if (previous != null && previous !== connection) {
                disconnectAsync(previous)
            }
            val newHandle = job?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) {
                if (current.compareAndSet(connection, null)) {
                    disconnectAsync(connection)
                }
            }
            handle = newHandle
        }

        fun dispose() {
            handle?.dispose()
            handle = null
        }

        fun disposeAndDisconnect() {
            dispose()
            current.getAndSet(null)?.let(::disconnectAsync)
        }
    }

    class HttpBodyTooLargeException : IOException("Yanıt gövdesi boyut sınırını aştı")

    suspend fun readBodyText(
        connection: HttpURLConnection,
        maxBytes: Long = Long.MAX_VALUE,
    ): String {
        val output = ByteArrayOutputStream()
        readBody(connection, maxBytes = maxBytes) { buffer, length ->
            output.write(buffer, 0, length)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    /**
     * Gövdeyi parça parça okur. Blocking okuma ayrı daemon okuyucu thread'dedir; iptal
     * edildiğinde coroutine beklemeden [CancellationException] alır ve `finally`
     * bloklarındaki temizlik hemen çalışır. Gövde [maxBytes] aşılırsa
     * [HttpBodyTooLargeException] fırlatılır.
     */
    suspend fun readBody(
        connection: HttpURLConnection,
        bufferSize: Int = 32 * 1024,
        maxBytes: Long = Long.MAX_VALUE,
        onChunk: suspend (buffer: ByteArray, length: Int) -> Unit,
    ): Long {
        val chunks = Channel<ByteArray>(capacity = 8)
        val reader = Runnable {
            try {
                connection.inputStream.use { input ->
                    val buffer = ByteArray(bufferSize)
                    var produced = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (produced + read > maxBytes) throw HttpBodyTooLargeException()
                        produced += read
                        val result = try {
                            chunks.trySendBlocking(buffer.copyOf(read))
                        } catch (_: Throwable) {
                            break
                        }
                        if (result.isClosed) break
                    }
                }
                chunks.close()
            } catch (t: Throwable) {
                chunks.close(t)
            }
        }
        val submitted = try {
            ioExecutor.execute(reader)
            true
        } catch (_: RejectedExecutionException) {
            false
        }
        if (!submitted) {
            chunks.cancel()
            throw IOException("HTTP okuyucu havuzu dolu; istek askıda bırakılmadı.")
        }
        var total = 0L
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val received = chunks.receiveCatching()
                if (received.isClosed) {
                    received.exceptionOrNull()?.let { throw it }
                    break
                }
                val chunk = received.getOrThrow()
                total += chunk.size
                onChunk(chunk, chunk.size)
            }
        } finally {
            chunks.cancel()
        }
        return total
    }
}
