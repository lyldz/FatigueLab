package com.fatiguelab.app.data.security

/** Bir token'ın şifrelenmiş hâli; her ikisi de Base64 (NO_WRAP) kodlanmıştır. */
data class EncryptedToken(
    val ciphertextBase64: String,
    val ivBase64: String,
)

/**
 * Anahtar şifreleme soyutlaması. Üretimde [AndroidKeystoreTokenCipher]
 * (Android Keystore, AES-256-GCM) kullanılır; JVM testlerinde deterministik
 * sahte bir uygulama enjekte edilir.
 *
 * Sözleşme:
 * - [encrypt] açık metni asla loglamaz/istisna mesajına koymaz.
 * - [decrypt] bozuk veri, yanlış anahtar veya Keystore sıfırlanması gibi
 *   durumlarda istisna fırlatmak yerine güvenli biçimde `null` döner.
 */
interface TokenCipher {
    fun encrypt(plaintext: String): EncryptedToken

    fun decrypt(ciphertextBase64: String, ivBase64: String): String?
}
