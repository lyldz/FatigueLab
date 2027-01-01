package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Liftosaur API anahtarını (`lftsk_...`) Android Keystore (AES-256-GCM) ile
 * şifreleyip DataStore Preferences'ta Base64 `ciphertext` + `iv` olarak saklar.
 *
 * Güvenlik kuralları:
 * - Açık metin anahtar hiçbir alanda/logda/`toString()` çıktısında tutulmaz.
 * - Bozuk/geçersiz şifreli veri veya Keystore sıfırlanması durumunda
 *   [getToken] güvenli biçimde `null` döner ve kalan şifreli artıkları temizler.
 * - Kaydetme ve okuma [cipher] üzerinden yapılır; testler sahte cipher enjekte eder.
 */
class SecureTokenStore(
    private val preferences: DataStore<Preferences>,
    private val cipher: TokenCipher,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** UI'ın "anahtar girildi mi?" durumunu gözlemlemesi için. */
    fun observeHasToken(): Flow<Boolean> = preferences.data
        .map { prefs ->
            !prefs[KEY_CIPHERTEXT].isNullOrBlank() && !prefs[KEY_IV].isNullOrBlank()
        }
        .distinctUntilChanged()

    suspend fun hasToken(): Boolean {
        val prefs = preferences.data.first()
        return !prefs[KEY_CIPHERTEXT].isNullOrBlank() && !prefs[KEY_IV].isNullOrBlank()
    }

    /**
     * API anahtarını doğrular, şifreler ve DataStore'a yazar.
     * Eski token varsa atomik olarak değiştirilir; şifreleme başarısız olursa
     * eski değer korunur ve açık metin diske yazılmaz.
     */
    suspend fun saveToken(apiKey: String) {
        val trimmed = apiKey.trim()
        require(trimmed.isNotEmpty()) { "API anahtarı boş olamaz." }
        require(trimmed.startsWith(TOKEN_PREFIX)) {
            "Liftosaur API anahtarı '$TOKEN_PREFIX' ile başlamalıdır."
        }

        val encrypted = withContext(dispatcher) { cipher.encrypt(trimmed) }
        preferences.edit { prefs ->
            prefs[KEY_CIPHERTEXT] = encrypted.ciphertextBase64
            prefs[KEY_IV] = encrypted.ivBase64
        }
    }

    /**
     * Kayıtlı API anahtarını çözer. Kayıt yoksa, veri bozuksa veya cipher
     * çözemediyse (ör. Keystore sıfırlandı) `null` döner ve bozuk/artık
     * şifreli kayıtları temizler.
     */
    suspend fun getToken(): String? {
        val prefs = preferences.data.first()
        val ciphertext = prefs[KEY_CIPHERTEXT]
        val iv = prefs[KEY_IV]

        if (ciphertext.isNullOrBlank() || iv.isNullOrBlank()) {
            if (!ciphertext.isNullOrBlank() || !iv.isNullOrBlank()) {
                clearStoredFields()
            }
            return null
        }

        val decrypted = runCatching {
            withContext(dispatcher) { cipher.decrypt(ciphertext, iv) }
        }.getOrNull()

        if (decrypted.isNullOrBlank()) {
            clearStoredFields()
            return null
        }
        return decrypted
    }

    /** Kayıtlı API anahtarını ve şifreli alanları siler. */
    suspend fun clearToken() {
        clearStoredFields()
    }

    private suspend fun clearStoredFields() {
        preferences.edit { prefs ->
            prefs.remove(KEY_CIPHERTEXT)
            prefs.remove(KEY_IV)
        }
    }

    override fun toString(): String = "SecureTokenStore(cipher=${cipher::class.simpleName})"

    companion object {
        const val TOKEN_PREFIX = "lftsk_"

        val KEY_CIPHERTEXT: Preferences.Key<String> =
            stringPreferencesKey("liftosaur_token_ciphertext")
        val KEY_IV: Preferences.Key<String> =
            stringPreferencesKey("liftosaur_token_iv")
    }
}
