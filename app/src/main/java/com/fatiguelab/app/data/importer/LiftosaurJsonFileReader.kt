package com.fatiguelab.app.data.importer

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * SAF (`ActivityResultContracts.OpenDocument`) ile seçilen dosya için MIME
 * tipleri. `application/json` önceliklidir; bazı dosya sağlayıcıları `.json`
 * dosyalarını `text/plain` veya `application/octet-stream` olarak raporladığı
 * için joker MIME (`*` bölü `*`) geri dönüşü eklenir. Depolama izni istenmez.
 */
object LiftosaurJsonPicker {
    val MIME_TYPES: Array<String> = arrayOf(
        "application/json",
        "text/json",
        "text/plain",
        "*/*",
    )
}

/** SAF dosya okuma sonucu. */
sealed interface LiftosaurFileReadResult {
    data class Success(val text: String) : LiftosaurFileReadResult

    data class Failure(val messageTr: String) : LiftosaurFileReadResult
}

/**
 * Seçilen URI'yi sınırlı bayt sayısıyla güvenli biçimde UTF-8 metne okur.
 * Aşırı büyük dosya, erişim hatası veya bozuk akış Türkçe hatayla döner;
 * uygulama çökmez.
 */
object LiftosaurJsonFileReader {
    const val MAX_BYTES: Int = LiftosaurJsonParser.MAX_JSON_BYTES
    private const val BUFFER_SIZE = 8 * 1024

    fun readText(context: Context, uri: Uri): LiftosaurFileReadResult {
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return LiftosaurFileReadResult.Failure("Dosya açılamadı. Lütfen başka bir dosya seçin.")
            val bytes = stream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(BUFFER_SIZE)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) {
                        return LiftosaurFileReadResult.Failure(LiftosaurJsonParser.ERR_TOO_LARGE)
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            if (text.isBlank()) {
                LiftosaurFileReadResult.Failure(LiftosaurJsonParser.ERR_EMPTY)
            } else {
                LiftosaurFileReadResult.Success(text)
            }
        } catch (_: SecurityException) {
            LiftosaurFileReadResult.Failure("Seçilen dosyaya erişim izni verilmedi. Lütfen dosyayı yeniden seçin.")
        } catch (_: IOException) {
            LiftosaurFileReadResult.Failure("JSON dosyası okunamadı. Lütfen dosyayı yeniden seçin.")
        } catch (_: OutOfMemoryError) {
            LiftosaurFileReadResult.Failure(LiftosaurJsonParser.ERR_TOO_LARGE)
        } catch (_: Exception) {
            LiftosaurFileReadResult.Failure("JSON dosyası okunamadı. Lütfen dosyayı yeniden seçin.")
        }
    }
}
