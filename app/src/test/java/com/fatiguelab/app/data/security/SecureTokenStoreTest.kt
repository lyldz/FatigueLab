package com.fatiguelab.app.data.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class SecureTokenStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var tempDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var cipher: FakeTokenCipher
    private lateinit var store: SecureTokenStore

    @Before
    fun setUp() {
        tempDir = temporaryFolder.newFolder("datastore")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempDir, "secure.preferences_pb") },
        )
        cipher = FakeTokenCipher()
        store = SecureTokenStore(dataStore, cipher, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun saveAndRead_returnsOriginalToken() = runBlocking {
        val apiKey = "lftsk_live_example_1234567890"

        store.saveToken(apiKey)

        assertEquals(apiKey, store.getToken())
        assertTrue(store.hasToken())
        assertEquals(1, cipher.encryptCalls)
        assertEquals(1, cipher.decryptCalls)
    }

    @Test
    fun saveToken_trimsWhitespaceBeforeStoring() = runBlocking {
        store.saveToken("  lftsk_trimmed_key  ")

        assertEquals("lftsk_trimmed_key", store.getToken())
    }

    @Test
    fun storedData_doesNotContainPlaintextToken() = runBlocking {
        val apiKey = "lftsk_super_secret_value_987654321"

        store.saveToken(apiKey)

        val prefs = dataStore.data.first()
        val ciphertext = prefs[SecureTokenStore.KEY_CIPHERTEXT]
        val iv = prefs[SecureTokenStore.KEY_IV]
        assertNotNull("Şifreli metin saklanmalı", ciphertext)
        assertNotNull("IV saklanmalı", iv)

        assertFalse("Ciphertext açık metin olmamalı", ciphertext!!.contains(apiKey))
        assertFalse("IV açık metin olmamalı", iv!!.contains(apiKey))
        assertFalse("Açık metin ciphertext içine gömülmemeli", ciphertext == apiKey)

        val decodedCipherBytes = Base64.getDecoder().decode(ciphertext)
        val decodedAsString = String(decodedCipherBytes, Charsets.ISO_8859_1)
        assertFalse("Şifreli baytlar açık metni içermemeli", decodedAsString.contains(apiKey))

        val rawFile = File(tempDir, "secure.preferences_pb")
        if (rawFile.exists()) {
            val rawBytes = String(rawFile.readBytes(), Charsets.ISO_8859_1)
            assertFalse("DataStore dosyası açık metin anahtar içermemeli", rawBytes.contains(apiKey))
        }

        assertFalse("toString() anahtarı içermemeli", store.toString().contains(apiKey))
        assertFalse("toString() şifreli metni içermemeli", store.toString().contains(ciphertext))
    }

    @Test
    fun saveToken_rejectsBlankAndInvalidPrefixWithoutPersisting() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store.saveToken("   ") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store.saveToken("sk_not_liftosaur_prefix") }
        }

        assertFalse(store.hasToken())
        assertNull(store.getToken())
        assertEquals(0, cipher.encryptCalls)
        assertNull(dataStore.data.first()[SecureTokenStore.KEY_CIPHERTEXT])
    }

    @Test
    fun saveToken_replacesPreviousToken() = runBlocking {
        store.saveToken("lftsk_first_key")
        store.saveToken("lftsk_second_key")

        assertEquals("lftsk_second_key", store.getToken())
        assertEquals(2, cipher.encryptCalls)
        assertNotNull(dataStore.data.first()[SecureTokenStore.KEY_CIPHERTEXT])
    }

    @Test
    fun clearToken_removesStoredFieldsAndReturnsNull() = runBlocking {
        store.saveToken("lftsk_to_clear")

        store.clearToken()

        assertNull(store.getToken())
        assertFalse(store.hasToken())
        val prefs = dataStore.data.first()
        assertNull(prefs[SecureTokenStore.KEY_CIPHERTEXT])
        assertNull(prefs[SecureTokenStore.KEY_IV])
    }

    @Test
    fun corruptedCiphertext_returnsNullAndCleansUp() = runBlocking {
        store.saveToken("lftsk_valid_key")
        dataStore.edit { it[SecureTokenStore.KEY_CIPHERTEXT] = "!!!not-base64***" }

        assertNull(store.getToken())
        val prefs = dataStore.data.first()
        assertNull("Bozuk ciphertext temizlenmeli", prefs[SecureTokenStore.KEY_CIPHERTEXT])
        assertNull("Bozuk kayda ait IV temizlenmeli", prefs[SecureTokenStore.KEY_IV])
        assertFalse(store.hasToken())
    }

    @Test
    fun corruptedIv_returnsNullAndCleansUp() = runBlocking {
        store.saveToken("lftsk_valid_key")
        dataStore.edit { it[SecureTokenStore.KEY_IV] = "tampered-iv" }

        assertNull(store.getToken())
        assertFalse(store.hasToken())
        assertNull(dataStore.data.first()[SecureTokenStore.KEY_CIPHERTEXT])
    }

    @Test
    fun halfStoredData_returnsNullAndRemovesOrphanField() = runBlocking {
        dataStore.edit { it[SecureTokenStore.KEY_CIPHERTEXT] = "only-ciphertext" }

        assertNull(store.getToken())
        assertNull(dataStore.data.first()[SecureTokenStore.KEY_CIPHERTEXT])
        assertNull(dataStore.data.first()[SecureTokenStore.KEY_IV])
    }

    @Test
    fun keystoreResetSimulation_returnsNullAndClearsSoNewTokenCanBeSaved() = runBlocking {
        store.saveToken("lftsk_old_key")
        // Keystore sıfırlandığında cipher eski şifreli veriyi çözemez.
        cipher.failDecrypt = true

        assertNull("Keystore sıfırlanınca güvenli null dönmeli", store.getToken())
        assertFalse("Bozuk kayıt temizlenmeli", store.hasToken())
        assertNull(dataStore.data.first()[SecureTokenStore.KEY_CIPHERTEXT])

        // Yeni anahtar kaydı sorunsuz çalışmalı.
        cipher.failDecrypt = false
        store.saveToken("lftsk_new_key")
        assertEquals("lftsk_new_key", store.getToken())
    }

    @Test
    fun cipherEncryptFailure_doesNotPersistPlaintextOrThrowSecret() = runBlocking {
        val failingStore = SecureTokenStore(
            preferences = dataStore,
            cipher = object : TokenCipher {
                override fun encrypt(plaintext: String): EncryptedToken =
                    throw IllegalStateException("API anahtarı güvenli depolamaya şifrelenemedi.")

                override fun decrypt(ciphertextBase64: String, ivBase64: String): String? = null
            },
            dispatcher = Dispatchers.Unconfined,
        )

        val error = runCatching { failingStore.saveToken("lftsk_never_stored") }.exceptionOrNull()
        assertNotNull(error)
        assertFalse("Hata mesajı anahtarı sızdırmamalı", error!!.message.orEmpty().contains("lftsk_never_stored"))
        assertFalse(failingStore.hasToken())
        val prefs = dataStore.data.first()
        assertNull(prefs[SecureTokenStore.KEY_CIPHERTEXT])
        assertNull(prefs[SecureTokenStore.KEY_IV])
    }

    @Test
    fun observeHasToken_reflectsSaveAndClear() = runBlocking {
        assertFalse(store.observeHasToken().first())

        store.saveToken("lftsk_observed")
        assertTrue(store.observeHasToken().first())

        store.clearToken()
        assertFalse(store.observeHasToken().first())
    }

    @Test
    fun getToken_whenNoTokenSaved_returnsNullWithoutDecryptCall() = runBlocking {
        assertNull(store.getToken())
        assertEquals(0, cipher.decryptCalls)
    }

    private class FakeTokenCipher(
        private val key: ByteArray = "fatiguelab-deterministic-fake-key".toByteArray(Charsets.UTF_8),
        private val fixedIvBase64: String = Base64.getEncoder().encodeToString("fake-iv-1234".toByteArray(Charsets.UTF_8)),
    ) : TokenCipher {
        var encryptCalls = 0
        var decryptCalls = 0
        var failDecrypt = false

        override fun encrypt(plaintext: String): EncryptedToken {
            encryptCalls++
            val bytes = plaintext.toByteArray(Charsets.UTF_8)
            val encrypted = ByteArray(bytes.size) { index ->
                (bytes[index].toInt() xor key[index % key.size].toInt()).toByte()
            }
            return EncryptedToken(
                ciphertextBase64 = Base64.getEncoder().encodeToString(encrypted),
                ivBase64 = fixedIvBase64,
            )
        }

        override fun decrypt(ciphertextBase64: String, ivBase64: String): String? {
            decryptCalls++
            if (failDecrypt) return null
            if (ivBase64 != fixedIvBase64) return null
            return try {
                val encrypted = Base64.getDecoder().decode(ciphertextBase64)
                val decrypted = ByteArray(encrypted.size) { index ->
                    (encrypted[index].toInt() xor key[index % key.size].toInt()).toByte()
                }
                String(decrypted, Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }
}
