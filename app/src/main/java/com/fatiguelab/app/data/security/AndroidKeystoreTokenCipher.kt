package com.fatiguelab.app.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Liftosaur API anahtarını Android Keystore'daki AES-256-GCM anahtarıyla
 * şifreler. Anahtar cihaz dışına çıkmaz; her şifrelemede rastgele 12 baytlık
 * IV üretilir ve şifreli metin ile IV Base64 olarak döndürülür.
 *
 * Keystore sıfırlanır veya anahtar geçersizleşirse [decrypt] `null` döner;
 * temizleme sorumluluğu [SecureTokenStore]'dadır.
 */
class AndroidKeystoreTokenCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : TokenCipher {

    override fun encrypt(plaintext: String): EncryptedToken {
        val plainBytes = plaintext.toByteArray(Charsets.UTF_8)
        try {
            val (cipher, iv) = encryptWithKey(plainBytes)
            return EncryptedToken(
                ciphertextBase64 = Base64.encodeToString(cipher, Base64.NO_WRAP),
                ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            )
        } catch (first: GeneralSecurityException) {
            // Anahtar kalıcı olarak geçersizleşmiş olabilir: anahtarı silip bir kez yeniden dene.
            runCatching { deleteKey() }
            try {
                val (cipher, iv) = encryptWithKey(plainBytes)
                return EncryptedToken(
                    ciphertextBase64 = Base64.encodeToString(cipher, Base64.NO_WRAP),
                    ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
                )
            } catch (second: GeneralSecurityException) {
                throw IllegalStateException("API anahtarı güvenli depolamaya şifrelenemedi.", second)
            }
        }
    }

    override fun decrypt(ciphertextBase64: String, ivBase64: String): String? {
        if (ciphertextBase64.isBlank() || ivBase64.isBlank()) return null
        return try {
            val cipherBytes = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            if (cipherBytes.isEmpty() || iv.size < MIN_IV_LENGTH_BYTES) return null

            val key = existingKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (error: Exception) {
            // Bozuk veri, yanlış anahtar veya Keystore sıfırlanması: güvenli null.
            null
        }
    }

    private fun encryptWithKey(plainBytes: ByteArray): Pair<ByteArray, ByteArray> {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plainBytes)
        return encrypted to cipher.iv
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? {
        val store = keyStore()
        return (store.getKey(keyAlias, null) as? SecretKey)?.takeIf { key ->
            runCatching { key.encoded != null || key.algorithm == KeyProperties.KEY_ALGORITHM_AES }.getOrDefault(false)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        existingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun deleteKey() {
        runCatching { keyStore().deleteEntry(keyAlias) }
    }

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "fatiguelab_liftosaur_api_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_LENGTH_BITS = 128
        const val MIN_IV_LENGTH_BYTES = 12
    }
}
